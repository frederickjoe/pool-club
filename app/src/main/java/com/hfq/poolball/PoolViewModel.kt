package com.hfq.poolball

import android.app.Application
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hfq.poolball.ai.AiPlan
import com.hfq.poolball.ai.PoolAi
import com.hfq.poolball.data.AppSettings
import com.hfq.poolball.data.CareerStats
import com.hfq.poolball.data.PoolStore
import com.hfq.poolball.data.SoundFx
import com.hfq.poolball.game.Difficulty
import com.hfq.poolball.game.GameMode
import com.hfq.poolball.game.Phase
import com.hfq.poolball.game.Players
import com.hfq.poolball.game.PoolMatch
import com.hfq.poolball.game.WinReason
import com.hfq.poolball.physics.PhysicsSound
import com.hfq.poolball.physics.PoolSpec
import com.hfq.poolball.physics.SoundKind
import com.hfq.poolball.ui.AppScreen
import com.hfq.poolball.ui.Banner
import com.hfq.poolball.ui.GameUi
import com.hfq.poolball.ui.HomeUi
import com.hfq.poolball.ui.PoolUi
import com.hfq.poolball.ui.ReplayUi
import com.hfq.poolball.ui.ShotTag
import com.hfq.poolball.ui.gl.BallSnap
import com.hfq.poolball.ui.gl.GuideSnap
import com.hfq.poolball.ui.gl.ReplayCameraSnap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Random
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** 一帧回放录像：时间（秒）与全部球的状态。 */
private data class ReplayFrame(val t: Float, val balls: List<BallSnap>)

/** 一杆精彩度分析：星级、标签与综合评分（用于挑选本局最佳球）。 */
private data class ShotAnalysis(
    val stars: Int,
    val tags: List<ShotTag>,
    val score: Int,
)

/** 完整一杆录像：录制帧序列、总时长、进球数与精彩度信息。 */
private class ReplayRecording(
    val frames: List<ReplayFrame>,
    val duration: Float,
    val pottedCount: Int,
    val stars: Int,
    val tags: List<ShotTag>,
    /** 回放追踪主角球：0=母球；进球后切到被打进的球（无进球时退化为第一颗被击中的球）。 */
    val trackBallId: Int,
    /** 追踪目标从母球切换到 [trackBallId] 的录像时间点（秒）。 */
    val trackSwitchT: Float,
    /** 本杆全部落袋目标球 id（用于多球落袋时拉远镜头展示多球）。 */
    val pottedIds: List<Int>,
)

/** 正在播放的回放状态。 */
private class ReplayPlayback(
    val recording: ReplayRecording,
    val kind: Int,
    var t: Float = 0f,
    var speed: Float = 0.5f,
    var finished: Boolean = false,
) {
    // 默认追踪相机状态（主线程更新；位置与朝向均平滑过渡，避免切球/反弹时角度突变）
    var camInit: Boolean = false
    var camTargetX: Float = 0f
    var camTargetZ: Float = 0f
    var camYaw: Float = Math.PI.toFloat()
    var camHasDir: Boolean = false
    var camLastNanos: Long = 0L
    var camDist: Float = 3.7f
}

/** 供 GL 出杆动画使用的最近一次击球信息（击球瞬间的母球位置与方向）。 */
private data class StrikeInfo(
    val cueX: Float,
    val cueZ: Float,
    val dirX: Float,
    val dirZ: Float,
    val power: Float,
    val side: Float,
    val top: Float,
)

/**
 * 全局 ViewModel：首页/对局路由、对局循环（固定物理子步）、人类输入（瞄准/力度/旋转/放球）、
 * AI 后台推演、音效、自动存档与生涯统计。离开 Activity 重建时仍保留整局状态。
 */
class PoolViewModel(app: Application) : AndroidViewModel(app) {
    private companion object {
        const val AIM_SWIPE_DEG = 150.0
        const val AIM_FINE_STEP_DEG = 0.03
    }

    private val store = PoolStore(app)
    private val sfx = SoundFx(app)

    private var settings: AppSettings = store.loadSettings()
    private var career: CareerStats = store.loadCareer()

    private var screen: AppScreen = AppScreen.HOME
    private var match: PoolMatch? = null
    private var matchSerial: Long = 0L
    private var nextSerial: Long = 1L

    private var aimAngleRad: Double = 0.0
    private var power: Float = 0.62f
    private var sideTip: Float = 0.0f
    private var topTip: Float = 0.0f

    private var banner: Banner? = null
    private var bannerSeq: Long = 0L
    private var lastStrike: StrikeInfo? = null
    private var careerRecordedFor: Long = -1L

    // 精彩回放：每杆自动录制球路，保留最近一杆与本局最佳进球
    private var recFrames: MutableList<ReplayFrame>? = null
    private var recTime: Float = 0f
    private var recLastT: Float = -1f
    private var lastReplay: ReplayRecording? = null
    private var bestReplay: ReplayRecording? = null
    private var bestReplayScore: Int = -1
    private var replayPlayback: ReplayPlayback? = null

    private var aiJob: Job? = null
    @Volatile
    private var foreground: Boolean = false
    private var lastPublishNanos: Long = 0L

    private val _ui = mutableStateOf(
        PoolUi(
            screen = AppScreen.HOME,
            home = HomeUi(settings, career),
            game = null,
        ),
    )
    val ui: State<PoolUi> = _ui

    init {
        restoreSavedGame()
        startTicker()
    }

    // ------------------------------------------------------------ 生命周期

    fun onForeground() {
        foreground = true
        val m = match
        if (screen == AppScreen.GAME && m != null && m.phase == Phase.AI_THINKING &&
            m.currentPlayer == Players.AI && m.winner == null && aiJob?.isActive != true
        ) {
            scheduleAiTurn()
        }
        publish()
    }

    fun onBackground() {
        foreground = false
        aiJob?.cancel()
        aiJob = null
    }

    override fun onCleared() {
        aiJob?.cancel()
        sfx.release()
        super.onCleared()
    }

    // ------------------------------------------------------------ 恢复与循环

    private fun restoreSavedGame() {
        clearReplayState()
        val saved = store.loadSavedMatch()
        if (saved != null && saved.winner == null) {
            match = saved
            matchSerial = nextSerial++
            careerRecordedFor = -1L
            screen = AppScreen.GAME
            banner = null
            lastStrike = null
            power = 0.62f
            sideTip = 0f
            topTip = 0f
            // 恢复后的稳定状态：人类 AIM 重置一个合法初始瞄准；放球状态修正非法位置
            if (saved.phase == Phase.AIM && saved.currentPlayer == Players.HUMAN) {
                suggestAim(forceNearest = true)
            } else if (saved.phase == Phase.PLACE_CUE) {
                if (!saved.isPlacementValid()) saved.resetPlacementSuggestion()
                aimAngleRad = nearestTargetAngle(saved) ?: aimAngleRad
            }
            publish()
        } else {
            if (saved != null) store.clearSavedMatch()
            publish()
        }
    }

    private fun startTicker() {
        viewModelScope.launch {
            var last = System.nanoTime()
            while (isActive) {
                delay(8)
                val now = System.nanoTime()
                val dt = ((now - last) / 1_000_000_000.0).coerceIn(0.0, 0.05)
                last = now
                if (!foreground) continue
                if (screen != AppScreen.GAME) continue
                val rp = replayPlayback
                if (rp != null) {
                    if (!rp.finished) {
                        val next = rp.t + dt.toFloat() * rp.speed
                        if (next >= rp.recording.duration) {
                            rp.t = rp.recording.duration
                            rp.finished = true
                        } else {
                            rp.t = next
                        }
                        if (rp.finished || now - lastPublishNanos >= 15_000_000L) publish()
                    }
                    continue
                }
                val m = match ?: continue
                if (m.phase == Phase.MOVING) {
                    if (recFrames == null) {
                        recFrames = mutableListOf(ReplayFrame(0f, ballsSnapshot(m)))
                        recTime = 0f
                        recLastT = 0f
                    }
                    val before = m.resultSeq
                    m.advance(dt)
                    recTime += dt.toFloat()
                    val frames = recFrames
                    if (frames != null && recTime - recLastT >= 0.024f) {
                        frames.add(ReplayFrame(recTime, ballsSnapshot(m)))
                        recLastT = recTime
                        // 最多保留约 30 秒录像（30fps），避免极端长时间滚动占用过多内存
                        if (frames.size > 900) frames.removeAt(1)
                    }
                    drainPhysicsSounds()
                    if (m.resultSeq != before) {
                        finishShotRecording(m)
                        onShotResolved(m)
                        publish()
                    } else if (now - lastPublishNanos >= 15_000_000L) {
                        publish()
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------ 对局开始/结束

    private fun newSeed(): Long {
        val r = Random()
        var seed = r.nextLong()
        if (seed == 0L) seed = 20261227L
        return seed
    }

    private fun startMatchInternal(mode: GameMode, difficulty: Difficulty, breaker: Int = Players.HUMAN) {
        aiJob?.cancel()
        aiJob = null
        val m = PoolMatch(mode, difficulty, newSeed(), breaker)
        match = m
        matchSerial = nextSerial++
        careerRecordedFor = -1L
        screen = AppScreen.GAME
        banner = null
        lastStrike = null
        clearReplayState()
        aimAngleRad = 0.0
        power = 0.62f
        sideTip = 0f
        topTip = 0f
        if (m.phase == Phase.PLACE_CUE && !m.isPlacementValid()) m.resetPlacementSuggestion()
        store.saveMatch(m)
        publish()
        if (m.phase == Phase.AI_THINKING) scheduleAiTurn()
    }

    fun startMatch(practice: Boolean, difficulty: Difficulty) {
        settings = settings.copy(practiceMode = practice, difficulty = difficulty)
        store.saveSettings(settings)
        playClick()
        val breaker = if (practice) Players.HUMAN else if (settings.humanBreaks) Players.HUMAN else Players.AI
        startMatchInternal(if (practice) GameMode.PRACTICE else GameMode.MATCH, difficulty, breaker)
    }

    /** 菜单/结算：按当前模式与难度重新开一局（新摆球随机种子）。 */
    fun restartCurrent() {
        val m = match ?: return
        val mode = if (m.isPractice()) GameMode.PRACTICE else GameMode.MATCH
        playClick()
        startMatchInternal(mode, m.difficulty, m.breaker)
    }

    /** 离开对局返回大厅并清除自动存档。 */
    fun leaveToHome() {
        aiJob?.cancel()
        aiJob = null
        store.clearSavedMatch()
        match = null
        screen = AppScreen.HOME
        banner = null
        lastStrike = null
        clearReplayState()
        publish()
    }

    fun updateSettings(s: AppSettings) {
        settings = s
        store.saveSettings(s)
        publish()
    }

    fun playClick() {
        if (settings.soundEnabled) sfx.play(R.raw.sfx_ui_click, 0.35f, 1f)
    }

    // ------------------------------------------------------------ 人类输入

    private fun cueDir(): Pair<Float, Float> = cos(aimAngleRad).toFloat() to sin(aimAngleRad).toFloat()

    private fun nearestTargetAngle(m: PoolMatch): Double? {
        val cue = m.world.cue()
        if (cue.pocketed) return null
        val targets = m.legalTargets(Players.HUMAN).filter { !m.world.balls[it].pocketed }
        if (targets.isEmpty()) return null
        val t = targets.minByOrNull { id ->
            val b = m.world.balls[id]
            hypot(b.x - cue.x, b.z - cue.z)
        } ?: return null
        val b = m.world.balls[t]
        return atan2(b.z - cue.z, b.x - cue.x)
    }

    /** 若当前方向仍能第一颗打到合法目标则保留；否则重新对准最近的合法目标球。 */
    private fun suggestAim(forceNearest: Boolean) {
        val m = match ?: return
        val cue = m.world.cue()
        if (cue.pocketed) return
        val targets = m.legalTargets(Players.HUMAN)
        if (targets.isEmpty()) return
        if (!forceNearest) {
            val (dx, dz) = cueDir()
            val g = m.aimGuide(dx.toDouble(), dz.toDouble())
            if (g.hitBallId != -1 && g.hitBallId in targets) return
        }
        nearestTargetAngle(m)?.let { aimAngleRad = it }
    }

    /**
     * 单指滑动屏幕旋转球杆方向：dxFraction 为水平位移 / 屏幕宽度。
     * 整屏宽度约旋转 [AIM_SWIPE_DEG] 度，采用相对增量而非绝对落点。
     */
    fun rotateAimBySwipe(dxFraction: Float) {
        val m = match ?: return
        if (screen != AppScreen.GAME || m.phase != Phase.AIM || m.currentPlayer != Players.HUMAN) return
        if (m.world.cue().pocketed) return
        if (dxFraction == 0f) return
        aimAngleRad = normalizeAngle(aimAngleRad + dxFraction * Math.toRadians(AIM_SWIPE_DEG))
        publish()
    }

    private fun normalizeAngle(a: Double): Double = atan2(sin(a), cos(a))

    /** 微调瞄准：负数为向左，正数为向右。 */
    fun nudgeAim(deltaDeg: Double) {
        val m = match ?: return
        if (screen != AppScreen.GAME || m.phase != Phase.AIM || m.currentPlayer != Players.HUMAN) return
        aimAngleRad = normalizeAngle(aimAngleRad + Math.toRadians(deltaDeg))
        publish()
    }

    /** 瞄准微调按钮：每次仅转动 [AIM_FINE_STEP_DEG] 度，便于精细瞄准。 */
    fun nudgeAimFine(direction: Int) {
        if (direction == 0) return
        nudgeAim(if (direction < 0) -AIM_FINE_STEP_DEG else AIM_FINE_STEP_DEG)
    }

    fun setPower(p: Float) {
        val v = p.coerceIn(0.04f, 1f)
        if (v == power) return
        power = v
        val m = match
        if (screen == AppScreen.GAME && m != null && m.phase == Phase.AIM && m.currentPlayer == Players.HUMAN) publish()
    }

    /** 设置杆尖偏心（单位 R，范围 ±0.52，径向不超过 0.52）。 */
    fun setSpin(side: Float, top: Float) {
        var s = side.coerceIn(-PoolSpec.MAX_TIP_OFFSET.toFloat(), PoolSpec.MAX_TIP_OFFSET.toFloat())
        var t = top.coerceIn(-PoolSpec.MAX_TIP_OFFSET.toFloat(), PoolSpec.MAX_TIP_OFFSET.toFloat())
        val r = hypot(s, t)
        if (r > PoolSpec.MAX_TIP_OFFSET) {
            val k = PoolSpec.MAX_TIP_OFFSET.toFloat() / r
            s *= k; t *= k
        }
        if (s == sideTip && t == topTip) return
        sideTip = s
        topTip = t
        val m = match
        if (screen == AppScreen.GAME && m != null && m.phase == Phase.AIM && m.currentPlayer == Players.HUMAN) publish()
    }

    /** 单指在台面拖动自由球预览位置（引擎自动夹到合法范围）。 */
    fun placeAtTable(worldX: Float, worldZ: Float) {
        val m = match ?: return
        if (screen != AppScreen.GAME || m.phase != Phase.PLACE_CUE || m.currentPlayer != Players.HUMAN) return
        m.movePlacement(worldX.toDouble(), worldZ.toDouble())
        publish()
    }

    fun confirmPlacement() {
        val m = match ?: return
        if (screen != AppScreen.GAME || m.phase != Phase.PLACE_CUE || m.currentPlayer != Players.HUMAN) return
        if (m.confirmPlacement()) {
            playClick()
            suggestAim(forceNearest = true)
            store.saveMatch(m)
            publish()
        }
    }

    fun shoot() {
        val m = match ?: return
        if (screen != AppScreen.GAME || m.phase != Phase.AIM || m.currentPlayer != Players.HUMAN) return
        if (m.world.cue().pocketed) return
        // 出杆前保存稳定局面：若进程在球滚动中被杀，重开回到击球前同一状态
        store.saveMatch(m)
        banner = null
        val (dx, dz) = cueDir()
        val cue = m.world.cue()
        val p = power.coerceIn(0.04f, 1f)
        val info = StrikeInfo(cue.x.toFloat(), cue.z.toFloat(), dx, dz, p, sideTip, topTip)
        if (!m.strike(dx.toDouble(), dz.toDouble(), p.toDouble(), sideTip.toDouble(), topTip.toDouble())) return
        lastStrike = info
        if (settings.soundEnabled) {
            sfx.play(R.raw.sfx_cue_strike, 0.42f + 0.52f * p, 0.96f + 0.08f * p)
        }
        drainPhysicsSounds()
        publish()
    }

    fun dismissBanner(id: Long) {
        if (banner?.id == id) {
            banner = null
            if (screen == AppScreen.GAME) publish()
        }
    }

    // ------------------------------------------------------------ 精彩回放

    private fun clearReplayState() {
        recFrames = null
        recTime = 0f
        recLastT = -1f
        lastReplay = null
        bestReplay = null
        bestReplayScore = -1
        replayPlayback = null
    }

    private fun ballsSnapshot(m: PoolMatch): List<BallSnap> = m.world.balls.map { b ->
        BallSnap(
            id = b.id,
            x = b.x.toFloat(), z = b.z.toFloat(),
            qw = b.qw.toFloat(), qx = b.qx.toFloat(), qy = b.qy.toFloat(), qz = b.qz.toFloat(),
            pocketed = b.pocketed, pocketIndex = b.pocketIndex,
            // 下落开始瞬间需要保留入袋速度：falling 时用 pocketVx/Vz，pocketed 后仍可取入袋速度
            vx = (if (b.pocketed) b.pocketVx else b.vx).toFloat(),
            vz = (if (b.pocketed) b.pocketVz else b.vz).toFloat(),
            falling = b.falling,
        )
    }

    /** 一杆结束时补上最终静止帧，并更新最近一杆/本局最佳录像。 */
    private fun finishShotRecording(m: PoolMatch) {
        val frames = recFrames ?: return
        recFrames = null
        val finalBalls = ballsSnapshot(m)
        val lastT = frames.last().t
        val endT = max(recTime, lastT + 0.01f)
        frames.add(ReplayFrame(endT, finalBalls))
        var duration = endT
        if (duration < 0.25f) {
            duration = 0.25f
            frames[frames.size - 1] = ReplayFrame(duration, finalBalls)
        }
        val potted = m.lastPotted.count { it in 1..15 }
        val finalFrames = frames.toList()
        val analysis = analyzeShotComplexity(finalFrames, m, potted)
        val tracking = chooseTrackedBall(finalFrames, m)
        val rec = ReplayRecording(
            finalFrames, duration, potted, analysis.stars, analysis.tags,
            tracking.first, tracking.second,
            m.lastPotted.filter { it in 1..15 }.toList(),
        )
        lastReplay = rec
        val lostMatch = m.phase == Phase.GAME_OVER && m.winner != null && m.winner != m.lastShotShooter
        val validHighlight = potted > 0 && !m.lastShotFoul && !lostMatch
        if (validHighlight && analysis.score > bestReplayScore) {
            bestReplayScore = analysis.score
            bestReplay = rec
        }
    }

    /**
     * 选择回放追踪的主角球与切换时刻：优先第一颗被打进的目标球（从母球视角切到进球轨迹），
     * 没进球时跟随第一颗被母球击中的球；都没有则始终跟随母球。
     */
    private fun chooseTrackedBall(frames: List<ReplayFrame>, m: PoolMatch): Pair<Int, Float> {
        if (frames.isEmpty()) return 0 to 0f
        val firstBalls = frames.first().balls.associateBy { it.id }
        var candidateId = 0
        var potT = Float.MAX_VALUE
        // 1) 优先最早落袋的目标球（忽略开球前已经落袋的球）
        for (id in m.lastPotted) {
            if (id !in 1..15) continue
            val start = firstBalls[id] ?: continue
            if (start.pocketed || start.falling) continue
            var t: Float? = null
            for (i in 1 until frames.size) {
                val b = frames[i].balls.firstOrNull { it.id == id } ?: continue
                if (b.falling || b.pocketed) { t = frames[i].t; break }
            }
            if (t != null && t < potT) { potT = t; candidateId = id }
        }
        // 2) 没有进球时退化到第一颗被母球击中的目标球
        if (candidateId == 0) {
            val hit = m.world.events.firstHit
            if (hit in 1..15) {
                val start = firstBalls[hit]
                if (start != null && !start.pocketed && !start.falling) candidateId = hit
            }
        }
        if (candidateId == 0) return 0 to 0f
        // 3) 找到该球第一次明显移动的帧作为镜头切换点（母球→目标球）
        val start = firstBalls[candidateId] ?: return 0 to 0f
        for (i in 1 until frames.size) {
            val b = frames[i].balls.firstOrNull { it.id == candidateId } ?: continue
            val moved = hypot((b.x - start.x).toDouble(), (b.z - start.z).toDouble())
            if (moved > 0.018) return candidateId to frames[i].t
        }
        return if (candidateId == 0) 0 to 0f else candidateId to (if (potT < Float.MAX_VALUE) maxOf(0f, potT - 0.03f) else 0f)
    }

    /**
     * 最佳球不只看进球数：按每颗进球的角度、距离、翻袋/碰库、组合球、多球连进、
     * 母球走位距离与制胜 8 号综合评分；犯规或输球的杆不计入最佳。
     */
    private fun analyzeShotComplexity(frames: List<ReplayFrame>, m: PoolMatch, pottedCount: Int): ShotAnalysis {
        if (frames.isEmpty()) return ShotAnalysis(1, emptyList(), 0)
        val firstFrame = frames.first().balls
        val cueStart = firstFrame.firstOrNull { it.id == 0 }
        val pottedIds = m.lastPotted.filter { it in 1..15 }
        val firstHit = m.world.events.firstHit
        val tags = LinkedHashSet<ShotTag>()
        // 开球杆只按进球数与母球行程计分，不套用薄球/翻袋/组合球等标签（开球碰撞链随机性大）
        val isBreakShot = m.shotCount <= 1
        var score = 100f + pottedCount * 22f
        if (pottedCount >= 2) {
            tags += ShotTag.MULTI_POT
            score += (pottedCount - 1) * 12f
        }
        // 母球走位距离：走位越远、控制越难，适度加分（封顶避免无限膨胀）
        var cueTravel = 0f
        var prevCue = cueStart
        for (i in 1 until frames.size) {
            val cur = frames[i].balls.firstOrNull { it.id == 0 } ?: continue
            if (prevCue != null && !cur.pocketed && !cur.falling) {
                cueTravel += hypot((cur.x - prevCue.x).toDouble(), (cur.z - prevCue.z).toDouble()).toFloat()
            }
            prevCue = cur
        }
        score += cueTravel.coerceAtMost(4.5f) * 5f
        if (isBreakShot) {
            val orderedBreakTags = ShotTag.entries.filter { it in tags }
            val breakScore = score.toInt().coerceAtLeast(0)
            val breakStars = when {
                breakScore >= 380 -> 5
                breakScore >= 300 -> 4
                breakScore >= 230 -> 3
                breakScore >= 175 -> 2
                else -> 1
            }
            return ShotAnalysis(breakStars, orderedBreakTags, breakScore)
        }

        var potIndex = 0
        for (id in pottedIds) {
            val start = firstFrame.firstOrNull { it.id == id } ?: continue
            // 找到该球开始下落的帧与所进袋口
            var potFrame = -1
            var pocketIdx = -1
            for (i in 1 until frames.size) {
                val b = frames[i].balls.firstOrNull { it.id == id } ?: continue
                if (b.falling || b.pocketed) {
                    potFrame = i
                    pocketIdx = b.pocketIndex
                    break
                }
            }
            if (pocketIdx !in PoolSpec.pockets.indices) {
                pocketIdx = m.world.balls[id].pocketIndex
            }
            if (pocketIdx !in PoolSpec.pockets.indices) { potIndex++; continue }
            val pocket = PoolSpec.pockets[pocketIdx]
            val px = pocket.captureX.toFloat()
            val pz = pocket.captureZ.toFloat()
            val cueX = cueStart?.x ?: start.x
            val cueZ = cueStart?.z ?: start.z
            val inX = start.x - cueX
            val inZ = start.z - cueZ
            val outX = px - start.x
            val outZ = pz - start.z
            val inLen = hypot(inX.toDouble(), inZ.toDouble()).toFloat()
            val outLen = hypot(outX.toDouble(), outZ.toDouble()).toFloat()
            var cutDeg = 0f
            if (inLen > 1e-4f && outLen > 1e-4f) {
                val dot = ((inX * outX + inZ * outZ) / (inLen * outLen)).coerceIn(-1f, 1f)
                cutDeg = Math.toDegrees(acos(dot.toDouble())).toFloat().coerceIn(0f, 90f)
            }
            val distNorm = (outLen / 1.0f).coerceIn(0f, 1.5f)
            var potScore = 20f + cutDeg * 0.9f + distNorm * 22f
            if (cutDeg >= 48f) {
                tags += ShotTag.THIN_CUT
                potScore += 12f
            }
            if (outLen > 0.85f || inLen > 0.9f) {
                tags += ShotTag.LONG
                potScore += 8f
            }
            // 翻袋/碰库：目标球在入袋前贴近库边，并且轨迹在库边发生明显折返（排除单纯贴库进袋）
            var nearRail = false
            var turnSum = 0f
            var prevHeading: Float? = null
            var prevX = start.x
            var prevZ = start.z
            val traceEnd = if (potFrame > 0) potFrame else frames.size - 1
            for (i in 1..traceEnd) {
                val b = frames[i].balls.firstOrNull { it.id == id } ?: break
                if (b.falling || b.pocketed) break
                val dx = b.x - prevX
                val dz = b.z - prevZ
                val d = hypot(dx.toDouble(), dz.toDouble()).toFloat()
                if (d > 0.004f) {
                    if (kotlin.math.abs(b.x) >= PoolSpec.PLAY_L - 0.06f ||
                        kotlin.math.abs(b.z) >= PoolSpec.PLAY_W - 0.06f
                    ) {
                        nearRail = true
                    }
                    val heading = atan2(dz, dx)
                    val prevH = prevHeading
                    if (prevH != null) {
                        var diff = heading - prevH
                        while (diff > Math.PI.toFloat()) diff -= (2.0 * Math.PI).toFloat()
                        while (diff < -Math.PI.toFloat()) diff += (2.0 * Math.PI).toFloat()
                        if (kotlin.math.abs(diff) > 0.18f) {
                            turnSum += kotlin.math.abs(diff)
                        }
                    }
                    prevHeading = heading
                    prevX = b.x
                    prevZ = b.z
                }
            }
            if (nearRail && turnSum > 0.35f) {
                tags += ShotTag.BANK
                potScore += 35f
            }
            if (firstHit != -1 && id != firstHit) {
                tags += ShotTag.COMBINATION
                potScore += 28f
            }
            score += potScore * (if (potIndex == 0) 1f else 0.85f)
            potIndex++
        }
        val wonMatch = m.phase == Phase.GAME_OVER && m.winner != null && m.winner == m.lastShotShooter
        if (wonMatch) {
            tags += ShotTag.WINNING_EIGHT
            score += 45f
        }
        if (m.lastShotFoul) score -= 200f
        val finalScore = score.toInt().coerceAtLeast(0)
        val orderedTags = ShotTag.entries.filter { it in tags }
        val stars = when {
            finalScore >= 380 -> 5
            finalScore >= 300 -> 4
            finalScore >= 230 -> 3
            finalScore >= 175 -> 2
            else -> 1
        }
        return ShotAnalysis(stars, orderedTags, finalScore)
    }

    fun playLastReplay() = startReplay(lastReplay, 0)

    fun playBestReplay() = startReplay(bestReplay, 1)

    private fun startReplay(rec: ReplayRecording?, kind: Int) {
        val m = match ?: return
        if (screen != AppScreen.GAME || rec == null || rec.frames.isEmpty() || m.phase == Phase.MOVING) return
        if (m.phase == Phase.AI_THINKING) {
            aiJob?.cancel()
            aiJob = null
        }
        banner = null
        replayPlayback = ReplayPlayback(rec, kind)
        playClick()
        publish()
    }

    fun restartReplay() {
        val rp = replayPlayback ?: return
        rp.t = 0f
        rp.finished = false
        rp.camInit = false
        playClick()
        publish()
    }

    /** 慢动作倍率循环：0.5× → 0.25× → 1× → 0.5×。 */
    fun cycleReplaySpeed() {
        val rp = replayPlayback ?: return
        rp.speed = when (rp.speed) {
            0.5f -> 0.25f
            0.25f -> 1f
            else -> 0.5f
        }
        playClick()
        publish()
    }

    fun stopReplay() {
        if (replayPlayback == null) return
        replayPlayback = null
        playClick()
        publish()
        val m = match ?: return
        if (screen == AppScreen.GAME && foreground && m.phase == Phase.AI_THINKING &&
            m.currentPlayer == Players.AI && m.winner == null && aiJob?.isActive != true
        ) {
            scheduleAiTurn()
        }
    }

    /** 线性插值两条录像帧（位置/速度/四元数 nlerp）；落袋/下落帧直接切换避免插值穿袋。 */
    private fun sampleReplay(rec: ReplayRecording, t: Float): List<BallSnap> {
        val frames = rec.frames
        if (frames.size <= 1 || t <= frames.first().t) return frames.first().balls
        if (t >= frames.last().t) return frames.last().balls
        var lo = 0
        var hi = frames.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (frames[mid].t <= t) lo = mid else hi = mid
        }
        val a = frames[lo]
        val b = frames[hi]
        val span = (b.t - a.t).coerceAtLeast(1e-4f)
        val alpha = ((t - a.t) / span).coerceIn(0f, 1f)
        if (alpha <= 0.001f) return a.balls
        if (alpha >= 0.999f) return b.balls
        return a.balls.mapIndexed { idx, ba ->
            val bb = b.balls.getOrNull(idx) ?: return@mapIndexed ba
            if (ba.pocketed || ba.falling || bb.pocketed || bb.falling) {
                return@mapIndexed if (alpha < 0.5f) ba else bb
            }
            var bqw = bb.qw; var bqx = bb.qx; var bqy = bb.qy; var bqz = bb.qz
            val dot = ba.qw * bqw + ba.qx * bqx + ba.qy * bqy + ba.qz * bqz
            if (dot < 0f) { bqw = -bqw; bqx = -bqx; bqy = -bqy; bqz = -bqz }
            var qw = ba.qw + (bqw - ba.qw) * alpha
            var qx = ba.qx + (bqx - ba.qx) * alpha
            var qy = ba.qy + (bqy - ba.qy) * alpha
            var qz = ba.qz + (bqz - ba.qz) * alpha
            val qlen = kotlin.math.sqrt(qw * qw + qx * qx + qy * qy + qz * qz)
            if (qlen > 1e-6f) { qw /= qlen; qx /= qlen; qy /= qlen; qz /= qlen } else { qw = 1f; qx = 0f; qy = 0f; qz = 0f }
            BallSnap(
                id = ba.id,
                x = ba.x + (bb.x - ba.x) * alpha,
                z = ba.z + (bb.z - ba.z) * alpha,
                qw = qw, qx = qx, qy = qy, qz = qz,
                pocketed = false, pocketIndex = ba.pocketIndex,
                vx = ba.vx + (bb.vx - ba.vx) * alpha,
                vz = ba.vz + (bb.vz - ba.vz) * alpha,
                falling = false,
            )
        }
    }

    /** 目标球在录像时刻 t 的前进方向角（弧度）；球静止/下落时返回 null，保持上一朝向避免抖动。 */
    private fun trackDirection(rec: ReplayRecording, ballId: Int, t: Float): Float? {
        val cur = sampleReplay(rec, t).firstOrNull { it.id == ballId } ?: return null
        fun dirFrom(dtSign: Float): Float? {
            val t2 = (t + dtSign * 0.055f).coerceIn(0f, rec.duration)
            if (kotlin.math.abs(t2 - t) < 0.015f) return null
            val other = sampleReplay(rec, t2).firstOrNull { it.id == ballId } ?: return null
            val dx = if (dtSign > 0) other.x - cur.x else cur.x - other.x
            val dz = if (dtSign > 0) other.z - cur.z else cur.z - other.z
            if (hypot(dx.toDouble(), dz.toDouble()) < 0.004) return null
            return atan2(dz.toDouble(), dx.toDouble()).toFloat()
        }
        return dirFrom(-1f) ?: dirFrom(1f)
    }

    private fun buildReplayUi(): ReplayUi? {
        val rp = replayPlayback ?: return null
        val rec = rp.recording
        val dur = rec.duration.coerceAtLeast(0.01f)
        val balls = sampleReplay(rec, rp.t)
        // 追踪主角：母球 -> 被打进的球（无进球时第一颗被击中的球），切换点在录像中预先计算
        val switched = rec.trackBallId != 0 && rp.t >= rec.trackSwitchT
        val trackId = if (switched && rec.trackBallId != 0) rec.trackBallId else 0
        val targetBall = balls.firstOrNull { it.id == trackId }
            ?: balls.firstOrNull { it.id == 0 }
            ?: balls.firstOrNull()
        val dir = if (targetBall != null) trackDirection(rec, targetBall.id, rp.t) else null
        // 多球落袋：取所有落袋球的位置质心作为构图中心，并按落点散布程度拉远镜头
        val multiPotted = rec.pottedIds.size >= 2
        val pottedPositions = if (multiPotted) rec.pottedIds.mapNotNull { id -> balls.firstOrNull { it.id == id } } else emptyList()
        var desiredX = targetBall?.x ?: 0f
        var desiredZ = targetBall?.z ?: 0f
        var desiredDist = 3.7f
        if (pottedPositions.isNotEmpty()) {
            val cx = pottedPositions.map { it.x }.average().toFloat()
            val cz = pottedPositions.map { it.z }.average().toFloat()
            var spread = 0f
            for (b in pottedPositions) {
                spread = maxOf(spread, hypot((b.x - cx).toDouble(), (b.z - cz).toDouble()).toFloat())
            }
            if (switched) {
                desiredX = cx
                desiredZ = cz
            }
            // 2 球落袋至少拉到 1.45 倍距离，每多一球再远一些，并按落点散布补充距离
            val countFactor = 1.45f + 0.25f * (rec.pottedIds.size - 2).coerceAtLeast(0)
            desiredDist = (3.7f * countFactor + maxOf(0f, spread - 0.25f) * 1.6f).coerceIn(3.7f, 8.6f)
        }
        val now = System.nanoTime()
        if (targetBall != null) {
            if (!rp.camInit) {
                rp.camTargetX = desiredX
                rp.camTargetZ = desiredZ
                rp.camDist = desiredDist
                rp.camYaw = if (dir != null) normalizeAngle((dir + Math.PI).toDouble()).toFloat() else Math.PI.toFloat()
                rp.camHasDir = dir != null
                rp.camLastNanos = now
                rp.camInit = true
            } else {
                val dt = ((now - rp.camLastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                rp.camLastNanos = now
                if (dt > 0f) {
                    // 位置平滑追赶：切到目标球/多球质心时柔和滑过去，不跳镜
                    val kPos = 1f - exp(-dt / 0.15f)
                    rp.camTargetX += (desiredX - rp.camTargetX) * kPos
                    rp.camTargetZ += (desiredZ - rp.camTargetZ) * kPos
                    // 多球拉远也做平滑变焦，避免距离突变
                    val kDist = 1f - exp(-dt / 0.60f)
                    rp.camDist += (desiredDist - rp.camDist) * kDist
                    // 朝向平滑跟随球前进方向：指数收敛 + 最大角速度限制，碰撞/反弹不突变
                    if (dir != null) {
                        rp.camHasDir = true
                        val desiredYaw = normalizeAngle((dir + Math.PI).toDouble()).toFloat()
                        val diff = normalizeAngle((desiredYaw - rp.camYaw).toDouble()).toFloat()
                        // 更柔和的视角跟随：时间常数 0.75s + 最大角速度 0.85 rad/s（约 49°/s）
                        val kYaw = 1f - exp(-dt / 0.75f)
                        var step = diff * kYaw
                        val maxStep = 0.85f * dt
                        if (step > maxStep) step = maxStep
                        else if (step < -maxStep) step = -maxStep
                        rp.camYaw = normalizeAngle((rp.camYaw + step).toDouble()).toFloat()
                    }
                }
            }
        }
        return ReplayUi(
            kind = rp.kind,
            balls = balls,
            progress = (rp.t / dur).coerceIn(0f, 1f),
            speed = rp.speed,
            finished = rp.finished,
            pottedCount = rec.pottedCount,
            themeId = settings.theme,
            stars = rec.stars,
            tags = rec.tags,
            camera = ReplayCameraSnap(
                targetX = rp.camTargetX,
                targetZ = rp.camTargetZ,
                yawDeg = Math.toDegrees(rp.camYaw.toDouble()).toFloat(),
                distance = rp.camDist,
            ),
        )
    }

    // ------------------------------------------------------------ 一杆结算

    private fun onShotResolved(m: PoolMatch) {
        if (screen != AppScreen.GAME) return
        val practice = m.isPractice()
        if (!practice) {
            val potted = m.lastPotted.count { it in 1..15 }
            val updated = career.withShot(potted, m.lastShotFoul, m.lastShotShooter)
            if (updated != career) {
                career = updated
                store.saveCareer(career)
            }
        }
        if (m.phase == Phase.GAME_OVER && m.winner != null) {
            if (!practice && careerRecordedFor != matchSerial) {
                val humanWon = m.winner == Players.HUMAN
                career = career.withMatchResult(humanWon, humanWon && m.winReason == WinReason.LEGAL_EIGHT)
                store.saveCareer(career)
                careerRecordedFor = matchSerial
            }
            store.clearSavedMatch()
            banner = null
            if (settings.soundEnabled) {
                if (m.winner == Players.HUMAN) sfx.play(R.raw.sfx_win, 0.85f, 1f)
                else sfx.play(R.raw.sfx_lose, 0.8f, 1f)
            }
            lastPublishNanos = System.nanoTime()
            return
        }
        banner = if (m.lastShotNotices.isNotEmpty()) Banner(++bannerSeq, m.lastShotNotices) else null
        // 结算后的稳定阶段立即落盘（击杀进程可恢复到当前回合）
        store.saveMatch(m)
        when (m.phase) {
            Phase.AI_THINKING -> if (foreground) scheduleAiTurn()
            Phase.AIM -> if (m.currentPlayer == Players.HUMAN) suggestAim(forceNearest = false)
            Phase.PLACE_CUE -> if (m.currentPlayer == Players.HUMAN) {
                if (!m.isPlacementValid()) m.resetPlacementSuggestion()
                nearestTargetAngle(m)?.let { aimAngleRad = it }
            }
            else -> {}
        }
        lastPublishNanos = System.nanoTime()
    }

    // ------------------------------------------------------------ AI 回合

    private fun scheduleAiTurn() {
        val m = match ?: return
        if (screen != AppScreen.GAME || m.currentPlayer != Players.AI || m.phase != Phase.AI_THINKING || m.winner != null) return
        aiJob?.cancel()
        val serial = matchSerial
        val expectedShotCount = m.shotCount
        val base = m.deepCopy(silent = true)
        val seed = m.seed * 31L + expectedShotCount * 0x9E3779B9L +
            (m.aiGroup?.index?.toLong() ?: 7L) * 131L + (if (m.ballInHand) 977L else 0L) + m.breakDone.hashCode()
        val thinkMs = when (m.difficulty) {
            Difficulty.EASY -> 520L + (seed and 0xFFL)
            Difficulty.NORMAL -> 760L + (seed and 0x7FL)
            Difficulty.HARD -> 900L + (seed and 0x7FL)
        }
        aiJob = viewModelScope.launch {
            val startMs = System.currentTimeMillis()
            val plan: AiPlan = async(Dispatchers.Default) {
                PoolAi.plan(base, Random(seed))
            }.await()
            val used = System.currentTimeMillis() - startMs
            if (used < thinkMs) delay(thinkMs - used)
            // 回到主线程后核对对局未被替换/切换
            val live = match ?: return@launch
            if (!isActive) return@launch
            if (serial != matchSerial || live.currentPlayer != Players.AI || live.phase != Phase.AI_THINKING ||
                live.shotCount != expectedShotCount || live.winner != null
            ) return@launch
            if (live.ballInHand) {
                val px = plan.placeX ?: live.placeX
                val pz = plan.placeZ ?: live.placeZ
                live.movePlacement(px, pz)
                if (!live.isPlacementValid()) live.resetPlacementSuggestion()
                live.confirmPlacement()
            }
            if (live.currentPlayer == Players.AI && live.phase == Phase.AI_THINKING) {
                val cue = live.world.cue()
                val info = StrikeInfo(
                    cue.x.toFloat(), cue.z.toFloat(),
                    plan.dirX.toFloat(), plan.dirZ.toFloat(),
                    plan.power.toFloat(), plan.sideTip.toFloat(), plan.topTip.toFloat(),
                )
                if (live.strike(plan.dirX, plan.dirZ, plan.power, plan.sideTip, plan.topTip)) {
                    lastStrike = info
                    if (settings.soundEnabled) {
                        sfx.play(R.raw.sfx_cue_strike, 0.42f + 0.52f * plan.power.toFloat(), 0.96f + 0.08f * plan.power.toFloat())
                    }
                    drainPhysicsSounds()
                }
            }
            publish()
        }
    }

    // ------------------------------------------------------------ 音效

    private fun drainPhysicsSounds() {
        val sounds: List<PhysicsSound> = match?.world?.drainSounds() ?: return
        if (!settings.soundEnabled || sounds.isEmpty()) return
        val picked = sounds.sortedByDescending { it.intensity }.take(5)
        for (s in picked) {
            val i = s.intensity.toFloat().coerceIn(0f, 1f)
            when (s.kind) {
                // 球碰球音量按强度 1.5 次幂做更大动态对比：慢速轻碰很轻，快速撞击才响亮
                SoundKind.BALL_HIT -> sfx.play(R.raw.sfx_ball_hit, 0.98f * i.pow(1.5f), 0.94f + 0.14f * i)
                // 撞库录音本身能量偏低频，适当提高播放音量，让听感与球碰球更平衡
                SoundKind.CUSHION -> sfx.play(R.raw.sfx_cushion, 0.36f + 0.64f * i, 0.93f + 0.12f * i)
                SoundKind.POCKET -> Unit // 落袋静音：按要求不播放落袋音效
                SoundKind.CUE_STRIKE -> sfx.play(R.raw.sfx_cue_strike, 0.42f + 0.52f * i, 1f)
            }
        }
    }

    // ------------------------------------------------------------ 发布 UI 状态

    private fun publish() {
        lastPublishNanos = System.nanoTime()
        val m = match
        val game = if (screen == AppScreen.GAME && m != null) buildGameUi(m) else null
        val replay = if (screen == AppScreen.GAME) buildReplayUi() else null
        _ui.value = PoolUi(
            screen = screen,
            home = HomeUi(settings = settings, career = career),
            game = game,
            replay = replay,
        )
    }

    private fun buildGameUi(m: PoolMatch): GameUi {
        val balls = ballsSnapshot(m)
        val cue = m.world.cue()
        val active = m.activeObjectBalls()
        val hg = m.humanGroup
        val ag = m.aiGroup
        val remainingHuman = if (hg != null) active.filter { PoolSpec.groupOf(it) == hg.index } else emptyList()
        val remainingAi = if (ag != null) active.filter { PoolSpec.groupOf(it) == ag.index } else emptyList()

        val humanAiming = m.phase == Phase.AIM && m.currentPlayer == Players.HUMAN && !cue.pocketed
        val dirX = cos(aimAngleRad)
        val dirZ = sin(aimAngleRad)
        var guide: GuideSnap? = null
        if (humanAiming && settings.guideEnabled) {
            val g = m.aimGuide(dirX, dirZ)
            val legal = g.hitBallId == -1 || m.isLegalFirstHit(g.hitBallId, Players.HUMAN)
            guide = GuideSnap(g, legal)
        }
        val legalTargets = if (m.currentPlayer == Players.HUMAN) m.legalTargets(Players.HUMAN) else emptyList()
        val st = lastStrike
        return GameUi(
            matchId = matchSerial,
            practice = m.isPractice(),
            difficulty = m.difficulty,
            balls = balls,
            cueX = cue.x.toFloat(), cueZ = cue.z.toFloat(), cuePocketed = cue.pocketed,
            phase = m.phase,
            currentPlayer = m.currentPlayer,
            humanGroup = hg, aiGroup = ag,
            openTable = hg == null && ag == null,
            breakDone = m.breakDone,
            winner = m.winner, winReason = m.winReason,
            ballInHand = m.ballInHand,
            kitchenOnly = m.kitchenOnly,
            placeX = m.placeX.toFloat(), placeZ = m.placeZ.toFloat(),
            placeValid = m.isPlacementValid(m.placeX, m.placeZ),
            aimAngleRad = aimAngleRad.toFloat(),
            power = power,
            sideTip = sideTip, topTip = topTip,
            guide = guide,
            legalTargets = legalTargets,
            remainingHuman = remainingHuman,
            remainingAi = remainingAi,
            pottedCount = 15 - active.size,
            shots = m.shotCount,
            log = m.log.toList(),
            banner = banner,
            shotSeq = m.shotCount,
            shotCueX = st?.cueX ?: cue.x.toFloat(),
            shotCueZ = st?.cueZ ?: cue.z.toFloat(),
            shotDirX = st?.dirX ?: dirX.toFloat(),
            shotDirZ = st?.dirZ ?: dirZ.toFloat(),
            shotPower = st?.power ?: power,
            shotSide = st?.side ?: sideTip,
            shotTop = st?.top ?: topTip,
            themeId = settings.theme,
            hasLastReplay = lastReplay != null,
            hasBestReplay = bestReplay != null,
        )
    }

    // ------------------------------------------------------------ 调试自动化钩子（仅 debug 包接收广播）

    fun debugStart(practice: Boolean, difficultyName: String) {
        val d = runCatching { Difficulty.valueOf(difficultyName.uppercase()) }.getOrDefault(Difficulty.NORMAL)
        startMatchInternal(if (practice) GameMode.PRACTICE else GameMode.MATCH, d)
    }

    fun debugShoot(angleDeg: Double?, power: Float?, side: Float?, top: Float?) {
        val m = match ?: return
        if (screen != AppScreen.GAME) return
        if (m.phase == Phase.PLACE_CUE && m.currentPlayer == Players.HUMAN) {
            if (!m.confirmPlacement()) return
            suggestAim(forceNearest = true)
        }
        if (m.phase != Phase.AIM || m.currentPlayer != Players.HUMAN) return
        if (angleDeg != null) aimAngleRad = Math.toRadians(angleDeg) else suggestAim(forceNearest = true)
        if (power != null) this.power = power.coerceIn(0.04f, 1f)
        if (side != null) this.sideTip = side.coerceIn(-0.52f, 0.52f)
        if (top != null) this.topTip = top.coerceIn(-0.52f, 0.52f)
        publish()
        shoot()
    }

    fun debugPlace(x: Float, z: Float) {
        val m = match ?: return
        if (screen != AppScreen.GAME) return
        if (m.phase == Phase.PLACE_CUE && m.currentPlayer == Players.HUMAN) {
            m.movePlacement(x.toDouble(), z.toDouble())
            if (m.confirmPlacement()) {
                suggestAim(forceNearest = true)
                store.saveMatch(m)
                publish()
            }
        }
    }
}
