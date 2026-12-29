package com.hfq.poolball.ui.gl

import com.hfq.poolball.data.TableTheme
import com.hfq.poolball.physics.AimGuide

data class BallSnap(
    val id: Int,
    val x: Float,
    val z: Float,
    val qw: Float,
    val qx: Float,
    val qy: Float,
    val qz: Float,
    val pocketed: Boolean,
    val pocketIndex: Int,
    /** 当前/入袋瞬间的水平速度（m/s），供袋内下落物理动画使用。 */
    val vx: Float = 0f,
    val vz: Float = 0f,
    /** 已越过袋口、正在袋内下落（尚未判定落袋）。 */
    val falling: Boolean = false,
)

/** 回放追踪相机参数：目标点、绕目标水平方位角（度）与俯仰/距离。 */
data class ReplayCameraSnap(
    val targetX: Float,
    val targetZ: Float,
    val yawDeg: Float,
    val pitchDeg: Float = 41f,
    val distance: Float = 3.7f,
)

/** 自由球预览：半透明母球 + 合法性光环。 */
data class GhostCueSnap(
    val x: Float,
    val z: Float,
    val valid: Boolean,
    val kitchenOnly: Boolean,
)

/** 瞄准辅助线数据：几何预览（假想球/目标线/分离线/撞库反弹），hitLegal 决定配色。 */
data class GuideSnap(
    val guide: AimGuide,
    val hitLegal: Boolean,
)

/**
 * UI → GL 的一帧快照。所有角度/方向为弧度制；物理朝向以弧度角度表示。
 */
data class PoolSnapshot(
    val balls: List<BallSnap>,
    val ghostCue: GhostCueSnap?,
    val interaction: GlInteraction,
    /** 当前是否显示瞄准球杆（人类瞄准阶段）。 */
    val aiming: Boolean,
    val cueX: Float,
    val cueZ: Float,
    val aimDirX: Float,
    val aimDirZ: Float,
    val power: Float,
    val sideTip: Float,
    val topTip: Float,
    /** 仅当瞄准且开启辅助线时非空。 */
    val guide: GuideSnap?,
    /** 当前是否处于球滚动阶段（MOVING）：第三人称轨道中心此时冻结，停止后再平滑跟随母球。 */
    val isMoving: Boolean,
    /** 每次出杆自增；GL 侧检测到递增后播放出杆动画。 */
    val shotSeq: Int,
    val shotCueX: Float,
    val shotCueZ: Float,
    val shotDirX: Float,
    val shotDirZ: Float,
    val shotPower: Float,
    val shotSide: Float,
    val shotTop: Float,
    /** 球桌/球杆主题 id。 */
    val themeId: String = TableTheme.CLASSIC.id,
    /** true 时表示正在回放录像：不触发球杆动画/1P 相机，允许自由轨道旋转。 */
    val isReplay: Boolean = false,
    /** 回放专用默认追踪相机（非空时忽略轨道相机姿态）。 */
    val replayCamera: ReplayCameraSnap? = null,
)
