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
)

data class PoolUi(
    val screen: AppScreen,
    val home: HomeUi,
    val game: GameUi?,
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
    )
}
