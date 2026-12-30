package com.hfq.poolball.game

import com.hfq.poolball.physics.AimGuide
import com.hfq.poolball.physics.PoolSpec
import com.hfq.poolball.physics.PoolWorld
import com.hfq.poolball.physics.computeAimGuide
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot

enum class GameMode { MATCH, PRACTICE }

enum class Difficulty { EASY, NORMAL, HARD }

/** 人类玩家固定 0 号位，AI 固定 1 号位。 */
object Players {
    const val HUMAN = 0
    const val AI = 1
}

enum class Phase {
    /** 人类自由球：拖动母球后确认放置。 */
    PLACE_CUE,
    /** 人类瞄准，可调力度/旋转并击球。 */
    AIM,
    /** 球在运动，物理模拟中。 */
    MOVING,
    /** 轮到 AI：思考、计算并出杆。 */
    AI_THINKING,
    GAME_OVER,
}

enum class BallGroup(val index: Int) {
    SOLIDS(0),
    STRIPES(1);

    fun other(): BallGroup = if (this == SOLIDS) STRIPES else SOLIDS

    companion object {
        fun fromIndex(i: Int): BallGroup? = entries.firstOrNull { it.index == i }
    }
}

enum class WinReason {
    /** 清完己方球后合法打进 8 号球。 */
    LEGAL_EIGHT,
    /** 己方球未清完就提前打进 8 号球。 */
    EARLY_EIGHT,
    /** 8 号球与己方最后一颗球同杆落袋（按常见规则判负）。 */
    EIGHT_WITH_LAST_BALL,
    /** 打进 8 号球的那杆同时犯规。 */
    EIGHT_ON_FOUL,
}

enum class NoticeType {
    POT,
    FOUL_SCRATCH,
    FOUL_ILLEGAL_BREAK,
    FOUL_NO_BALL_HIT,
    FOUL_WRONG_FIRST,
    FOUL_NO_RAIL,
    BREAK_EIGHT_RESPOT,
    CONTINUE_TURN,
    TURN_PASSES,
    BALL_IN_HAND,
    GROUP_ASSIGNED,
    WIN_EIGHT,
    LOSE_EARLY_EIGHT,
    LOSE_EIGHT_WITH_LAST,
    LOSE_EIGHT_ON_FOUL,
    PRACTICE_CUE_SCRATCH,
    PRACTICE_CONTINUE,
    PRACTICE_ALL_CLEARED,
    PLACED_CUE,
}

/**
 * 一条结构化对局记录/提示，由 UI 按当前语言格式化，不在引擎中写死文案。
 * [actor] 为相关玩家（0 人类 / 1 AI / -1 中性）。
 */
data class Notice(
    val type: NoticeType,
    val a: Int = 0,
    val b: Int = 0,
    val actor: Int = -1,
)

/** 一杆开始时的上下文，用于结束时判定规则。 */
internal data class ShotContext(
    val shooter: Int,
    val wasBreak: Boolean,
    val openBefore: Boolean,
    val shooterGroupBefore: BallGroup?,
    val groupRemainingAtStart: Int,
    val eightActiveBefore: Boolean,
)

/**
 * 美式八球对局（也支持无规则自由练习）。
 *
 * 负责：轮流、开球、选组、犯规与自由球、8 号球胜负、重摆、自动存档 JSON。
 * 物理全部委托给 [PoolWorld]；规则只读取物理事件，不反向干预球速。
 */
class PoolMatch(
    val mode: GameMode,
    val difficulty: Difficulty,
    val seed: Long,
    var breaker: Int = Players.HUMAN,
) {
    val world: PoolWorld = PoolWorld()

    var currentPlayer: Int = Players.HUMAN
    var humanGroup: BallGroup? = null
    var aiGroup: BallGroup? = null
    var breakDone: Boolean = false
    var phase: Phase = Phase.PLACE_CUE
    var ballInHand: Boolean = true
    var kitchenOnly: Boolean = true
    var placeX: Double = DEFAULT_PLACE_X
    var placeZ: Double = 0.0
    var winner: Int? = null
    var winReason: WinReason? = null
    var shotCount: Int = 0
    var lastShotFoul: Boolean = false
    /** 最近一杆的出杆方（用于只统计人类玩家的生涯数据；旧存档缺省为人类）。 */
    var lastShotShooter: Int = Players.HUMAN
    var lastPotted: List<Int> = emptyList()
    var lastShotNotices: List<Notice> = emptyList()
    val log: MutableList<Notice> = ArrayList()
    var resultSeq: Long = 0L

    internal var shotContext: ShotContext? = null
    private var accumulator: Double = 0.0
    private var elapsed: Double = 0.0

    init {
        world.collectSounds = true
        setupNewRack()
    }

    private fun setupNewRack() {
        world.resetRackPositions(seed = seed)
        world.takeCueOffTable()
        world.resetEvents()
        val starter = if (isPractice()) Players.HUMAN else if (breaker == Players.AI) Players.AI else Players.HUMAN
        currentPlayer = starter
        humanGroup = null
        aiGroup = null
        breakDone = false
        phase = if (starter == Players.AI) Phase.AI_THINKING else Phase.PLACE_CUE
        ballInHand = true
        kitchenOnly = true
        placeX = DEFAULT_PLACE_X
        placeZ = 0.0
        winner = null
        winReason = null
        shotCount = 0
        lastShotFoul = false
        lastShotShooter = Players.HUMAN
        lastPotted = emptyList()
        lastShotNotices = emptyList()
        log.clear()
        resultSeq = 0L
        shotContext = null
        accumulator = 0.0
        elapsed = 0.0
    }

    /** 重新摆球，按 [mode]/[difficulty]/[seed] 开新局（在现有实例上重置，便于“重新开球”）。 */
    fun restart() {
        setupNewRack()
    }

    // ---------------------------------------------------------------- 状态查询

    fun isPractice(): Boolean = mode == GameMode.PRACTICE

    fun isHumanTurn(): Boolean = currentPlayer == Players.HUMAN

    fun groupOfPlayer(player: Int): BallGroup? = if (player == Players.HUMAN) humanGroup else aiGroup

    fun setGroupOfPlayer(player: Int, group: BallGroup) {
        if (player == Players.HUMAN) {
            humanGroup = group
            aiGroup = group.other()
        } else {
            aiGroup = group
            humanGroup = group.other()
        }
    }

    fun groupRemaining(group: BallGroup): Int =
        (1..15).count { !world.balls[it].pocketed && PoolSpec.groupOf(it) == group.index }

    fun ownGroupRemaining(player: Int): Int = groupOfPlayer(player)?.let { groupRemaining(it) } ?: 0

    fun eightActive(): Boolean = !world.balls[8].pocketed

    fun activeObjectBalls(): List<Int> = (1..15).filter { !world.balls[it].pocketed }

    /** 当前玩家合法首先击打的目标球。开台时任意非 8 号球；清组后只剩 8 号。 */
    fun legalTargets(player: Int = currentPlayer): List<Int> {
        val active = activeObjectBalls()
        if (active.isEmpty()) return emptyList()
        if (mode == GameMode.PRACTICE) return active
        val g = groupOfPlayer(player)
        if (g == null) {
            val nonEight = active.filter { it != 8 }
            return if (nonEight.isNotEmpty()) nonEight else listOf(8)
        }
        val own = active.filter { PoolSpec.groupOf(it) == g.index }
        return if (own.isNotEmpty()) own else if (8 in active) listOf(8) else emptyList()
    }

    fun isLegalFirstHit(ballId: Int, player: Int = currentPlayer): Boolean =
        ballId in legalTargets(player)

    fun isBallLegalTarget(ballId: Int, player: Int = currentPlayer): Boolean =
        ballId in legalTargets(player)

    fun aimGuide(dirX: Double, dirZ: Double): AimGuide = computeAimGuide(world, dirX, dirZ)

    // ---------------------------------------------------------------- 自由球放置

    fun maxPlaceX(): Double = PoolSpec.PLAY_L - PoolSpec.BALL_R - 0.001

    fun maxPlaceZ(): Double = PoolSpec.PLAY_W - PoolSpec.BALL_R - 0.001

    /** 把任意坐标夹到可放置范围（开球时限制在开球线后）。 */
    fun clampPlacement(x: Double, z: Double): Pair<Double, Double> {
        val maxX = maxPlaceX()
        val maxZ = maxPlaceZ()
        var cx = x.coerceIn(-maxX, maxX)
        val cz = z.coerceIn(-maxZ, maxZ)
        if (kitchenOnly) cx = cx.coerceAtMost(PoolSpec.HEAD_X)
        return cx to cz
    }

    /**
     * 当前位置是否允许放置母球：台内、开球线限制、避开袋口捕获区、不与任何球重叠。
     */
    fun isPlacementValid(x: Double, z: Double): Boolean {
        val maxX = maxPlaceX()
        val maxZ = maxPlaceZ()
        if (x < -maxX - 1e-9 || x > maxX + 1e-9 || z < -maxZ - 1e-9 || z > maxZ + 1e-9) return false
        if (kitchenOnly && x > PoolSpec.HEAD_X + 1e-9) return false
        for (p in PoolSpec.pockets) {
            if (hypot(x - p.captureX, z - p.captureZ) <= p.captureRadius + 0.010) return false
        }
        for (i in 1..15) {
            val b = world.balls[i]
            if (b.pocketed) continue
            if (hypot(x - b.x, z - b.z) < PoolSpec.BALL_D + 0.0015) return false
        }
        return true
    }

    fun isPlacementValid(): Boolean = isPlacementValid(placeX, placeZ)

    /** 更新自由球预览位置（自动夹到合法范围），返回是否可确认放置。 */
    fun movePlacement(x: Double, z: Double): Boolean {
        val (cx, cz) = clampPlacement(x, z)
        placeX = cx
        placeZ = cz
        return isPlacementValid(cx, cz)
    }

    /** 为人类玩家找一个可用的默认自由球位置，避免预览停在袋口/球堆里。 */
    fun resetPlacementSuggestion() {
        fun tryAt(x: Double, z: Double): Boolean {
            val (cx, cz) = clampPlacement(x, z)
            if (isPlacementValid(cx, cz)) {
                placeX = cx; placeZ = cz
                return true
            }
            return false
        }
        val cue = world.cue()
        if (tryAt(cue.x, cue.z)) return
        if (tryAt(PoolSpec.HEAD_X - 0.08, 0.0)) return
        val xs = doubleArrayOf(0.0, -0.35, 0.35, -0.7, 0.7, -1.0, 1.0, 0.5, -0.5)
        val zs = doubleArrayOf(0.0, -0.22, 0.22, -0.42, 0.42)
        for (x in xs) for (z in zs) if (tryAt(x, z)) return
        // 极端情况兜底：按 4cm 网格扫描
        var x = -maxPlaceX()
        while (x <= maxPlaceX()) {
            var z = -maxPlaceZ()
            while (z <= maxPlaceZ()) {
                if (tryAt(x, z)) return
                z += 0.04
            }
            x += 0.04
        }
    }

    /**
     * 确认母球放置。人类回合只能在 [Phase.PLACE_CUE]；AI 在 [Phase.AI_THINKING] 且持自由球时由
     * 思考结果调用。成功后母球回到台面，进入瞄准/出杆阶段。
     */
    fun confirmPlacement(): Boolean {
        val allowed = (phase == Phase.PLACE_CUE && currentPlayer == Players.HUMAN && ballInHand) ||
            (phase == Phase.AI_THINKING && currentPlayer == Players.AI && ballInHand) ||
            (isPractice() && phase == Phase.PLACE_CUE && currentPlayer == Players.HUMAN)
        if (!allowed) return false
        if (!isPlacementValid(placeX, placeZ)) return false
        world.placeCue(placeX, placeZ)
        ballInHand = false
        kitchenOnly = false
        phase = if (currentPlayer == Players.AI) Phase.AI_THINKING else Phase.AIM
        return true
    }

    // ---------------------------------------------------------------- 出杆与推进

    /**
     * 出杆。人类回合需在 [Phase.AIM]，AI 回合在 [Phase.AI_THINKING]。
     * @param power 0..1，映射到母球初速度
     * @param sideTip 右塞，-0.5..0.5（单位 R）
     * @param topTip 高/低杆，-0.5..0.5（单位 R）
     */
    fun strike(dirX: Double, dirZ: Double, power: Double, sideTip: Double = 0.0, topTip: Double = 0.0): Boolean {
        val human = currentPlayer == Players.HUMAN
        val allowed = (phase == Phase.AIM && human) || (phase == Phase.AI_THINKING && !human)
        if (!allowed) return false
        if (world.cue().pocketed) return false
        if (hypot(dirX, dirZ) < 1e-9) return false
        val p = power.coerceIn(0.04, 1.0)
        val shooter = currentPlayer
        lastShotShooter = shooter
        val g = groupOfPlayer(shooter)
        val ctx = ShotContext(
            shooter = shooter,
            wasBreak = !breakDone,
            openBefore = humanGroup == null && aiGroup == null,
            shooterGroupBefore = g,
            groupRemainingAtStart = if (g == null) 0 else groupRemaining(g),
            eightActiveBefore = eightActive(),
        )
        world.resetEvents()
        world.strikeCue(dirX, dirZ, PoolSpec.powerToSpeed(p), sideTip, topTip)
        shotContext = ctx
        shotCount++
        phase = Phase.MOVING
        accumulator = 0.0
        elapsed = 0.0
        lastShotNotices = emptyList()
        lastShotFoul = false
        lastPotted = emptyList()
        return true
    }

    /** 实时推进：根据真实经过时间步进固定物理子步，球全停后结算。 */
    fun advance(dtSeconds: Double) {
        if (phase != Phase.MOVING) return
        accumulator += dtSeconds.coerceIn(0.0, 0.1)
        var steps = 0
        while (phase == Phase.MOVING && accumulator >= PoolSpec.FIXED_DT && steps < 480) {
            world.step(PoolSpec.FIXED_DT)
            elapsed += PoolSpec.FIXED_DT
            accumulator -= PoolSpec.FIXED_DT
            steps++
            if (world.allStopped() || elapsed >= MAX_SHOT_SECONDS) {
                if (!world.allStopped()) world.stopAll()
                finishShot()
                break
            }
        }
        if (phase == Phase.MOVING && elapsed >= MAX_SHOT_SECONDS) {
            world.stopAll()
            finishShot()
        }
    }

    /** 同步跑完整杆（AI 推演、单测）。 */
    fun runToRest(maxSeconds: Double = MAX_SHOT_SECONDS) {
        if (phase != Phase.MOVING) return
        var t = 0.0
        while (phase == Phase.MOVING && t < maxSeconds) {
            world.step(PoolSpec.FIXED_DT)
            t += PoolSpec.FIXED_DT
            if (world.allStopped()) {
                finishShot()
                break
            }
        }
        if (phase == Phase.MOVING) {
            world.stopAll()
            finishShot()
        }
    }

    private fun finishShot() {
        val ctx = shotContext ?: return
        world.stopAll()
        val ev = world.events
        applyShotRules(
            shooter = ctx.shooter,
            wasBreak = ctx.wasBreak,
            openBefore = ctx.openBefore,
            groupRemainingAtStart = ctx.groupRemainingAtStart,
            firstHit = ev.firstHit,
            pottedOrder = ev.pottedOrder.toList(),
            railAfterContact = ev.railAfterContact,
            railBallsCount = ev.railBalls.size,
        )
    }

    // ---------------------------------------------------------------- 规则裁决

    /**
     * 规则核心（纯逻辑，可单测）：根据一杆的事件更新分组、球权、自由球和胜负。
     * 调用前 [world] 中落袋球已被标记 pocketed，母球落袋也已标记。
     */
    internal fun applyShotRules(
        shooter: Int,
        wasBreak: Boolean,
        openBefore: Boolean,
        groupRemainingAtStart: Int,
        firstHit: Int,
        pottedOrder: List<Int>,
        railAfterContact: Boolean,
        railBallsCount: Int,
    ) {
        val opp = 1 - shooter
        val cuePotted = 0 in pottedOrder
        val eightPotted = 8 in pottedOrder
        val objectPotted = pottedOrder.filter { it in 1..15 }
        val notices = ArrayList<Notice>()
        val shooterGroup = groupOfPlayer(shooter)

        // 1) 落袋提示（8 号在开球时单独提示重摆）
        for (id in objectPotted) {
            if (id == 8) continue
            notices.add(Notice(NoticeType.POT, a = id, actor = shooter))
        }

        lastPotted = objectPotted.toList()

        // 2) 自由练习：不判负、不换人
        if (isPractice()) {
            if (cuePotted) {
                notices.add(Notice(NoticeType.PRACTICE_CUE_SCRATCH, actor = shooter))
                world.takeCueOffTable()
                ballInHand = true
                kitchenOnly = false
                currentPlayer = Players.HUMAN
                phase = Phase.PLACE_CUE
                resetPlacementSuggestion()
                notices.add(Notice(NoticeType.BALL_IN_HAND, actor = Players.HUMAN))
                lastShotFoul = true
            } else {
                currentPlayer = Players.HUMAN
                ballInHand = false
                kitchenOnly = false
                phase = Phase.AIM
                notices.add(Notice(NoticeType.PRACTICE_CONTINUE, actor = Players.HUMAN))
                if (activeObjectBalls().isEmpty()) {
                    notices.add(Notice(NoticeType.PRACTICE_ALL_CLEARED, actor = Players.HUMAN))
                }
                lastShotFoul = false
            }
            commitNotices(notices)
            return
        }

        // 3) 开球
        if (wasBreak) {
            breakDone = true
            if (eightPotted) {
                // 开球 8 号落袋：重摆，不判负
                val spot = world.findFreeSpot(PoolSpec.FOOT_X, 0.0)
                world.placeBall(8, spot.first, spot.second)
                notices.add(Notice(NoticeType.BREAK_EIGHT_RESPOT, actor = shooter))
            }
            val nonEightPotted = objectPotted.any { it != 8 }
            val legalBreak = nonEightPotted || railBallsCount >= 4
            if (cuePotted) {
                applyFoulAndTurnPass(notices, shooter, NoticeType.FOUL_SCRATCH)
            } else if (!legalBreak) {
                applyFoulAndTurnPass(notices, shooter, NoticeType.FOUL_ILLEGAL_BREAK)
            } else {
                // 开球后球台保持开放，不选组
                if (nonEightPotted) {
                    continueTurn(notices, shooter)
                } else {
                    passTurn(notices, shooter)
                }
            }
            commitNotices(notices)
            return
        }

        // 4) 非开球，开台阶段（尚未分组）
        if (openBefore) {
            var foul: NoticeType? = null
            if (firstHit == -1) {
                foul = NoticeType.FOUL_NO_BALL_HIT
            } else if (firstHit == 8) {
                foul = NoticeType.FOUL_WRONG_FIRST
            } else if (cuePotted) {
                foul = NoticeType.FOUL_SCRATCH
            } else if (objectPotted.isEmpty() && !railAfterContact) {
                foul = NoticeType.FOUL_NO_RAIL
            }

            if (eightPotted) {
                if (foul != null) {
                    notices.add(foulNotice(foul, shooter))
                    loseGame(notices, shooter, WinReason.EIGHT_ON_FOUL, NoticeType.LOSE_EIGHT_ON_FOUL)
                } else {
                    // 开台阶段没有“己方球组”，提前打进 8 号球直接判负
                    loseGame(notices, shooter, WinReason.EARLY_EIGHT, NoticeType.LOSE_EARLY_EIGHT)
                }
                commitNotices(notices)
                return
            }
            if (foul != null) {
                applyFoulAndTurnPass(notices, shooter, foul)
                commitNotices(notices)
                return
            }
            // 合法进球：按第一颗落袋的非 8 球确定组别
            val firstPot = pottedOrder.firstOrNull { it in 1..15 && it != 8 }
            if (firstPot != null) {
                val grp = BallGroup.fromIndex(PoolSpec.groupOf(firstPot))!!
                setGroupOfPlayer(shooter, grp)
                notices.add(Notice(NoticeType.GROUP_ASSIGNED, a = grp.index, actor = shooter))
                // 该杆已经打进己方组别的球（firstPot 本身），继续击球
                continueTurn(notices, shooter)
            } else {
                passTurn(notices, shooter)
            }
            commitNotices(notices)
            return
        }

        // 5) 已分组阶段
        val ownTargetsAtStart = groupRemainingAtStart > 0
        var foul: NoticeType? = null
        if (firstHit == -1) {
            foul = NoticeType.FOUL_NO_BALL_HIT
        } else if (ownTargetsAtStart) {
            if (PoolSpec.groupOf(firstHit) != shooterGroup?.index) {
                foul = NoticeType.FOUL_WRONG_FIRST
            }
        } else {
            if (firstHit != 8) {
                foul = NoticeType.FOUL_WRONG_FIRST
            }
        }
        if (foul == null && cuePotted) foul = NoticeType.FOUL_SCRATCH
        if (foul == null && objectPotted.isEmpty() && !railAfterContact) foul = NoticeType.FOUL_NO_RAIL

        if (eightPotted) {
            if (foul != null) {
                notices.add(foulNotice(foul, shooter))
                loseGame(notices, shooter, WinReason.EIGHT_ON_FOUL, NoticeType.LOSE_EIGHT_ON_FOUL)
            } else if (!ownTargetsAtStart) {
                // 清组后合法打进 8 号球：胜
                winner = shooter
                winReason = WinReason.LEGAL_EIGHT
                phase = Phase.GAME_OVER
                currentPlayer = shooter
                ballInHand = false
                notices.add(Notice(NoticeType.WIN_EIGHT, actor = shooter))
            } else {
                val ownRemainingAfter = shooterGroup?.let { groupRemaining(it) } ?: 0
                if (ownRemainingAfter == 0) {
                    loseGame(notices, shooter, WinReason.EIGHT_WITH_LAST_BALL, NoticeType.LOSE_EIGHT_WITH_LAST)
                } else {
                    loseGame(notices, shooter, WinReason.EARLY_EIGHT, NoticeType.LOSE_EARLY_EIGHT)
                }
            }
            commitNotices(notices)
            return
        }

        if (foul != null) {
            applyFoulAndTurnPass(notices, shooter, foul)
            commitNotices(notices)
            return
        }

        if (ownTargetsAtStart) {
            val ownPotted = pottedOrder.any { it in 1..15 && it != 8 && PoolSpec.groupOf(it) == shooterGroup?.index }
            if (ownPotted) continueTurn(notices, shooter) else passTurn(notices, shooter)
        } else {
            // 目标只有 8 号球，本杆没进 8：换人（袋进对手球也不连击）
            passTurn(notices, shooter)
        }
        commitNotices(notices)
    }

    private fun foulNotice(type: NoticeType, shooter: Int): Notice = Notice(type, actor = shooter)

    private fun continueTurn(notices: MutableList<Notice>, shooter: Int) {
        currentPlayer = shooter
        ballInHand = false
        kitchenOnly = false
        phase = if (shooter == Players.AI) Phase.AI_THINKING else Phase.AIM
        notices.add(Notice(NoticeType.CONTINUE_TURN, actor = shooter))
    }

    private fun passTurn(notices: MutableList<Notice>, shooter: Int) {
        val opp = 1 - shooter
        currentPlayer = opp
        ballInHand = false
        kitchenOnly = false
        phase = if (opp == Players.AI) Phase.AI_THINKING else Phase.AIM
        notices.add(Notice(NoticeType.TURN_PASSES, actor = opp))
    }

    private fun applyFoulAndTurnPass(notices: MutableList<Notice>, shooter: Int, foul: NoticeType) {
        notices.add(foulNotice(foul, shooter))
        val opp = 1 - shooter
        // 对手获得全台自由球：母球拿回手中
        world.takeCueOffTable()
        ballInHand = true
        kitchenOnly = false
        currentPlayer = opp
        phase = if (opp == Players.AI) Phase.AI_THINKING else Phase.PLACE_CUE
        resetPlacementSuggestion()
        notices.add(Notice(NoticeType.BALL_IN_HAND, actor = opp))
        lastShotFoul = true
    }

    private fun loseGame(notices: MutableList<Notice>, shooter: Int, reason: WinReason, noticeType: NoticeType) {
        winner = 1 - shooter
        winReason = reason
        phase = Phase.GAME_OVER
        currentPlayer = shooter
        ballInHand = false
        notices.add(Notice(noticeType, actor = shooter))
    }

    private fun commitNotices(notices: List<Notice>) {
        lastShotNotices = notices.toList()
        log.addAll(notices)
        while (log.size > MAX_LOG) log.removeAt(0)
        resultSeq++
    }

    // ---------------------------------------------------------------- 推演与拷贝

    /** 深拷贝整个对局，用来在后台线程做 AI 推演，不影响真实对局。 */
    fun deepCopy(silent: Boolean = true): PoolMatch {
        val m = PoolMatch(mode, difficulty, seed, breaker)
        copyStateInto(m)
        if (silent) {
            m.world.collectSounds = false
            m.world.sounds.clear()
        }
        return m
    }

    private fun copyStateInto(dst: PoolMatch) {
        val srcWorld = world
        val dw = dst.world
        for (i in 0 until 16) {
            val s = srcWorld.balls[i]
            val d = dw.balls[i]
            d.x = s.x; d.z = s.z; d.vx = s.vx; d.vz = s.vz
            d.wx = s.wx; d.wy = s.wy; d.wz = s.wz
            d.qw = s.qw; d.qx = s.qx; d.qy = s.qy; d.qz = s.qz
            d.pocketed = s.pocketed; d.pocketIndex = s.pocketIndex
        }
        run {
            dw.events.firstHit = srcWorld.events.firstHit
            dw.events.pottedOrder.clear(); dw.events.pottedOrder.addAll(srcWorld.events.pottedOrder)
            dw.events.railAfterContact = srcWorld.events.railAfterContact
            dw.events.railBalls.clear(); dw.events.railBalls.addAll(srcWorld.events.railBalls)
            dw.sounds.clear()
            dw.collectSounds = false
        }
        dst.breaker = breaker
        dst.currentPlayer = currentPlayer
        dst.humanGroup = humanGroup
        dst.aiGroup = aiGroup
        dst.breakDone = breakDone
        dst.phase = phase
        dst.ballInHand = ballInHand
        dst.kitchenOnly = kitchenOnly
        dst.placeX = placeX
        dst.placeZ = placeZ
        dst.winner = winner
        dst.winReason = winReason
        dst.shotCount = shotCount
        dst.lastShotFoul = lastShotFoul
        dst.lastShotShooter = lastShotShooter
        dst.lastPotted = lastPotted
        dst.lastShotNotices = lastShotNotices
        dst.log.clear(); dst.log.addAll(log)
        dst.resultSeq = resultSeq
        dst.shotContext = shotContext
        dst.accumulator = accumulator
        dst.elapsed = elapsed
    }

    // ---------------------------------------------------------------- JSON 存档

    fun toJson(): JSONObject {
        val root = JSONObject()
        root.put("version", SAVE_VERSION)
        root.put("mode", mode.name)
        root.put("difficulty", difficulty.name)
        root.put("seed", seed)
        root.put("currentPlayer", currentPlayer)
        root.put("humanGroup", humanGroup?.name ?: JSONObject.NULL)
        root.put("aiGroup", aiGroup?.name ?: JSONObject.NULL)
        root.put("breakDone", breakDone)
        root.put("breaker", breaker)
        root.put("phase", phase.name)
        root.put("ballInHand", ballInHand)
        root.put("kitchenOnly", kitchenOnly)
        root.put("placeX", placeX)
        root.put("placeZ", placeZ)
        root.put("winner", winner ?: JSONObject.NULL)
        root.put("winReason", winReason?.name ?: JSONObject.NULL)
        root.put("shotCount", shotCount)
        root.put("lastShotFoul", lastShotFoul)
        root.put("lastShotShooter", lastShotShooter)
        val balls = JSONArray()
        for (b in world.balls) {
            val o = JSONObject()
            o.put("id", b.id)
            o.put("x", b.x)
            o.put("z", b.z)
            o.put("qw", b.qw); o.put("qx", b.qx); o.put("qy", b.qy); o.put("qz", b.qz)
            o.put("pocketed", b.pocketed)
            o.put("pocketIndex", b.pocketIndex)
            balls.put(o)
        }
        root.put("balls", balls)
        val logArr = JSONArray()
        for (n in log) {
            val o = JSONObject()
            o.put("type", n.type.name)
            o.put("a", n.a)
            o.put("b", n.b)
            o.put("actor", n.actor)
            logArr.put(o)
        }
        root.put("log", logArr)
        return root
    }

    companion object {
        const val SAVE_VERSION = 1
        const val MAX_LOG = 120
        const val MAX_SHOT_SECONDS = 26.0
        const val DEFAULT_PLACE_X = PoolSpec.HEAD_X - 0.08

        /**
         * 从存档恢复。字段缺失一律使用安全默认值，保证旧版本存档可读。
         * 若存档处于运动/非法阶段，会回退到安全可继续状态（母球静止）。
         */
        fun fromJson(root: JSONObject): PoolMatch? {
            return try {
                val mode = runCatching { GameMode.valueOf(root.optString("mode", "MATCH")) }.getOrDefault(GameMode.MATCH)
                val difficulty = runCatching { Difficulty.valueOf(root.optString("difficulty", "NORMAL")) }.getOrDefault(Difficulty.NORMAL)
                val seed = root.optLong("seed", 1L)
                val breaker = if (root.optInt("breaker", Players.HUMAN) == Players.AI) Players.AI else Players.HUMAN
                val m = PoolMatch(mode, difficulty, seed, breaker)
                m.currentPlayer = if (root.optInt("currentPlayer", 0) == 1) 1 else 0
                m.humanGroup = root.optString("humanGroup", "").takeIf { it == "SOLIDS" || it == "STRIPES" }?.let { BallGroup.valueOf(it) }
                m.aiGroup = root.optString("aiGroup", "").takeIf { it == "SOLIDS" || it == "STRIPES" }?.let { BallGroup.valueOf(it) }
                m.breakDone = root.optBoolean("breakDone", false)
                m.ballInHand = root.optBoolean("ballInHand", false)
                m.kitchenOnly = root.optBoolean("kitchenOnly", false)
                m.placeX = root.optDouble("placeX", DEFAULT_PLACE_X)
                m.placeZ = root.optDouble("placeZ", 0.0)
                m.winner = if (root.isNull("winner")) null else root.optInt("winner", -1).takeIf { it == 0 || it == 1 }
                m.winReason = root.optString("winReason", "").takeIf { it.isNotEmpty() && it != "null" }
                    ?.let { runCatching { WinReason.valueOf(it) }.getOrNull() }
                m.shotCount = root.optInt("shotCount", 0)
                m.lastShotFoul = root.optBoolean("lastShotFoul", false)
                m.lastShotShooter = if (root.optInt("lastShotShooter", Players.HUMAN) == Players.AI) Players.AI else Players.HUMAN

                val balls = root.optJSONArray("balls")
                if (balls != null) {
                    for (i in 0 until balls.length()) {
                        val o = balls.optJSONObject(i) ?: continue
                        val id = o.optInt("id", i)
                        if (id !in 0..15) continue
                        val b = m.world.balls[id]
                        b.x = o.optDouble("x", b.x)
                        b.z = o.optDouble("z", b.z)
                        b.vx = 0.0; b.vz = 0.0; b.wx = 0.0; b.wy = 0.0; b.wz = 0.0
                        var qw = o.optDouble("qw", 1.0)
                        var qx = o.optDouble("qx", 0.0)
                        var qy = o.optDouble("qy", 0.0)
                        var qz = o.optDouble("qz", 0.0)
                        val len = hypot(hypot(qw, qx), hypot(qy, qz))
                        if (len < 1e-6 || len.isNaN()) { qw = 1.0; qx = 0.0; qy = 0.0; qz = 0.0 }
                        else { qw /= len; qx /= len; qy /= len; qz /= len }
                        b.qw = qw; b.qx = qx; b.qy = qy; b.qz = qz
                        b.pocketed = o.optBoolean("pocketed", false)
                        b.pocketIndex = o.optInt("pocketIndex", -1)
                    }
                }
                // 分组必须成对存在
                if ((m.humanGroup == null) != (m.aiGroup == null)) {
                    m.humanGroup = null; m.aiGroup = null
                }
                if (m.humanGroup != null && m.humanGroup == m.aiGroup) {
                    m.humanGroup = null; m.aiGroup = null
                }

                // 存档日志
                val logArr = root.optJSONArray("log")
                if (logArr != null) {
                    for (i in 0 until logArr.length()) {
                        val o = logArr.optJSONObject(i) ?: continue
                        val type = runCatching { NoticeType.valueOf(o.optString("type", "")) }.getOrNull() ?: continue
                        m.log.add(Notice(type, o.optInt("a", 0), o.optInt("b", 0), o.optInt("actor", -1)))
                    }
                    while (m.log.size > MAX_LOG) m.log.removeAt(0)
                }

                // 归一化阶段：运动中的存档回退到该玩家的稳定回合
                val savedPhase = runCatching { Phase.valueOf(root.optString("phase", "AIM")) }.getOrDefault(Phase.AIM)
                m.phase = when {
                    m.winner != null -> Phase.GAME_OVER
                    m.currentPlayer == Players.HUMAN -> {
                        if (m.ballInHand) Phase.PLACE_CUE else Phase.AIM
                    }
                    else -> Phase.AI_THINKING
                }
                // 若存档称人类 AIM 但母球不在台面，退回放置
                if (m.currentPlayer == Players.HUMAN && !m.ballInHand && m.world.cue().pocketed) {
                    m.ballInHand = true
                    m.phase = Phase.PLACE_CUE
                }
                // 若 AI 回合且母球不在台面，保持自由球状态等待 AI 放置
                if (m.currentPlayer == Players.AI && m.world.cue().pocketed && !m.ballInHand) {
                    m.ballInHand = true
                }
                if (m.phase == Phase.PLACE_CUE && !m.isPlacementValid(m.placeX, m.placeZ)) {
                    if (m.kitchenOnly) {
                        m.placeX = DEFAULT_PLACE_X.coerceAtLeast(-m.maxPlaceX())
                        m.placeZ = 0.0
                    } else {
                        m.resetPlacementSuggestion()
                    }
                }
                if (m.phase == Phase.GAME_OVER && m.winner == null) return null
                if (savedPhase == Phase.MOVING) {
                    // 杀进程发生在球运动途中：丢掉这一杆的中间状态，回到击球前已保存的稳定状态由上层处理
                    m.world.stopAll()
                }
                m.world.resetEvents()
                m.world.collectSounds = true
                m
            } catch (e: Exception) {
                null
            }
        }
    }
}
