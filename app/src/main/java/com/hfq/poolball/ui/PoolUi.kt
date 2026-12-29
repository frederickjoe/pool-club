package com.hfq.poolball.ui

import com.hfq.poolball.data.AppSettings
import com.hfq.poolball.data.CareerStats
import com.hfq.poolball.game.BallGroup
import com.hfq.poolball.game.Difficulty
import com.hfq.poolball.game.Notice
import com.hfq.poolball.game.Phase
import com.hfq.poolball.game.Players
import com.hfq.poolball.game.WinReason
import com.hfq.poolball.ui.gl.BallSnap
import com.hfq.poolball.ui.gl.GhostCueSnap
import com.hfq.poolball.ui.gl.GlInteraction
import com.hfq.poolball.ui.gl.GuideSnap
import com.hfq.poolball.ui.gl.PoolSnapshot
import com.hfq.poolball.ui.gl.ReplayCameraSnap
import kotlin.math.cos
import kotlin.math.sin

enum class AppScreen { HOME, GAME }

/** 对局中短暂显示的提示条（一杆结算后的关键事件）。 */
data class Banner(val id: Long, val notices: List<Notice>)

data class HomeUi(
    val settings: AppSettings,
    val career: CareerStats,
)

/**
 * 一帧游戏 UI 状态（不可变）。屏内所有视图、顶部 HUD、底部控制面板与 GL 快照都由它派生。
 */
data class GameUi(
    val matchId: Long,
    val practice: Boolean,
    val difficulty: Difficulty,
    val balls: List<BallSnap>,
    val cueX: Float,
    val cueZ: Float,
    val cuePocketed: Boolean,
    val phase: Phase,
    val currentPlayer: Int,
    val humanGroup: BallGroup?,
    val aiGroup: BallGroup?,
    val openTable: Boolean,
    val breakDone: Boolean,
    val winner: Int?,
    val winReason: WinReason?,
    val ballInHand: Boolean,
    val kitchenOnly: Boolean,
    val placeX: Float,
    val placeZ: Float,
    val placeValid: Boolean,
    val aimAngleRad: Float,
    val power: Float,
    val sideTip: Float,
    val topTip: Float,
    val guide: GuideSnap?,
    val legalTargets: List<Int>,
    val remainingHuman: List<Int>,
    val remainingAi: List<Int>,
    val pottedCount: Int,
    val shots: Int,
    val log: List<Notice>,
    val banner: Banner?,
    val shotSeq: Int,
    val shotCueX: Float,
    val shotCueZ: Float,
    val shotDirX: Float,
    val shotDirZ: Float,
    val shotPower: Float,
    val shotSide: Float,
    val shotTop: Float,
    val themeId: String,
    val hasLastReplay: Boolean = false,
    val hasBestReplay: Boolean = false,
)

/** 回放录像的难度标签（展示用，顺序即展示顺序）。 */
enum class ShotTag { THIN_CUT, BANK, COMBINATION, LONG, MULTI_POT, WINNING_EIGHT }

/** 正在播放的精彩回放：由 ViewModel 按时间轴从录像采样当前帧。 */
data class ReplayUi(
    val kind: Int,
    val balls: List<BallSnap>,
    val progress: Float,
    val speed: Float,
    val finished: Boolean,
    val pottedCount: Int,
    val themeId: String,
    val stars: Int = 0,
    val tags: List<ShotTag> = emptyList(),
    val camera: ReplayCameraSnap = ReplayCameraSnap(0f, 0f, 180f),
)

data class PoolUi(
    val screen: AppScreen,
    val home: HomeUi,
    val game: GameUi?,
    val replay: ReplayUi? = null,
)

/** 由 GameUi 构造 GL 帧快照。 */
fun GameUi.toGlSnapshot(): PoolSnapshot {
    val dirX = cos(aimAngleRad)
    val dirZ = sin(aimAngleRad)
    val humanAiming = phase == Phase.AIM && currentPlayer == Players.HUMAN && !cuePocketed
    val humPlacing = phase == Phase.PLACE_CUE && currentPlayer == Players.HUMAN
    return PoolSnapshot(
        balls = balls,
        ghostCue = if (humPlacing) GhostCueSnap(placeX, placeZ, placeValid, kitchenOnly) else null,
        interaction = when {
            humanAiming -> GlInteraction.AIM
            humPlacing -> GlInteraction.PLACE
            else -> GlInteraction.ORBIT_ONLY
        },
        aiming = humanAiming,
        cueX = cueX,
        cueZ = cueZ,
        aimDirX = dirX,
        aimDirZ = dirZ,
        power = power,
        sideTip = sideTip,
        topTip = topTip,
        guide = if (humanAiming) guide else null,
        isMoving = phase == Phase.MOVING,
        shotSeq = shotSeq,
        shotCueX = shotCueX,
        shotCueZ = shotCueZ,
        shotDirX = shotDirX,
        shotDirZ = shotDirZ,
        shotPower = shotPower,
        shotSide = shotSide,
        shotTop = shotTop,
        themeId = themeId,
    )
}

/** 回放帧快照：只渲染球台与球，不显示球杆/辅助线/力度，相机强制使用第三人称轨道并冻结中心。 */
fun ReplayUi.toGlSnapshot(shotSeq: Int): PoolSnapshot = PoolSnapshot(
    balls = balls,
    ghostCue = null,
    interaction = GlInteraction.ORBIT_ONLY,
    aiming = false,
    cueX = 0f,
    cueZ = 0f,
    aimDirX = 1f,
    aimDirZ = 0f,
    power = 0f,
    sideTip = 0f,
    topTip = 0f,
    guide = null,
    isMoving = true,
    shotSeq = shotSeq,
    shotCueX = 0f,
    shotCueZ = 0f,
    shotDirX = 1f,
    shotDirZ = 0f,
    shotPower = 0f,
    shotSide = 0f,
    shotTop = 0f,
    themeId = themeId,
    isReplay = true,
    replayCamera = camera,
)
