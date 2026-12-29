package com.hfq.poolball.ui.gl

import android.animation.ValueAnimator
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import androidx.compose.runtime.mutableStateOf
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** 可拖拽旋转/缩放的相机姿态（角度制）。yaw=180° 时相机位于母球端（-X）沿球台长轴望向摆球端。 */
data class CameraPose(
    val yawDeg: Float = 180f,
    val pitchDeg: Float = 37f,
    val distance: Float = 5.05f,
) {
    companion object {
        val Default = CameraPose()
        const val MIN_PITCH = 18f
        const val MAX_PITCH = 82f
        const val MIN_DISTANCE = 1.5f
        const val MAX_DISTANCE = 10.5f
    }
}

data class CameraMatrices(
    val eye: Vec3,
    val target: Vec3,
    val view: FloatArray,
    val proj: FloatArray,
    val viewProj: FloatArray,
    val fovYDeg: Float,
    val aspect: Float,
)

object PoolCamera {
    const val FOV_Y = 38f
    const val FP_FOV_Y = 64f
    const val NEAR = 0.08f
    const val FAR = 45f
    val target = Vec3(-0.23f, 0.0f, 0.0f)
    val worldUp = Vec3(0f, 1f, 0f)

    // 第一人称：眼睛在母球后方、略高于球面，沿球杆方向看向前方。
    const val FP_BACK = 1.28f
    const val FP_MIN_BACK = 0.72f
    const val FP_MAX_BACK = 2.35f
    private const val FP_EYE_H = 0.46f
    private const val FP_AHEAD = 1.15f
    private const val FP_TARGET_Y = 0.02f

    // 第三人称旋转中心向母球靠拢的比例（保留少量球桌基准偏移）
    private const val ORBIT_CUE_FOLLOW = 0.70f

    fun eyeOf(pose: CameraPose, orbitTarget: Vec3 = target): Vec3 {
        val yaw = pose.yawDeg * PI.toFloat() / 180f
        val pitch = pose.pitchDeg * PI.toFloat() / 180f
        val cp = cos(pitch)
        return Vec3(
            orbitTarget.x + pose.distance * cp * cos(yaw),
            orbitTarget.y + pose.distance * sin(pitch),
            orbitTarget.z + pose.distance * cp * sin(yaw),
        )
    }

    fun build(pose: CameraPose, aspect: Float, orbitTarget: Vec3 = target): CameraMatrices {
        val eye = eyeOf(pose, orbitTarget)
        val view = GlMath.lookAt(eye, orbitTarget, worldUp)
        val a = aspect.coerceAtLeast(0.05f)
        val proj = GlMath.perspective(FOV_Y, a, NEAR, FAR)
        val viewProj = GlMath.multiply(proj, view)
        return CameraMatrices(eye, orbitTarget, view, proj, viewProj, FOV_Y, a)
    }

    /** 回放追踪相机：围绕追踪目标，水平方位 yaw 与球前进方向相反（相机在球后方看向前方）。 */
    fun buildReplay(
        targetX: Float,
        targetZ: Float,
        yawDeg: Float,
        pitchDeg: Float,
        distance: Float,
        aspect: Float,
    ): CameraMatrices {
        val yaw = yawDeg * PI.toFloat() / 180f
        val pitch = pitchDeg * PI.toFloat() / 180f
        val look = Vec3(targetX, 0f, targetZ)
        val cp = cos(pitch)
        val d = distance.coerceIn(1.2f, 9f)
        val eye = Vec3(
            look.x + d * cp * cos(yaw),
            d * sin(pitch),
            look.z + d * cp * sin(yaw),
        )
        val view = GlMath.lookAt(eye, look, worldUp)
        val a = aspect.coerceAtLeast(0.05f)
        val proj = GlMath.perspective(FOV_Y, a, NEAR, FAR)
        val viewProj = GlMath.multiply(proj, view)
        return CameraMatrices(eye, look, view, proj, viewProj, FOV_Y, a)
    }

    /**
     * 第三人称轨道相机的旋转中心：随母球位置做 70% 靠拢，
     * 保留 30% 球台基准偏移，在保证母球可见的同时保留更多球台整体构图。
     */
    fun orbitTargetFor(snap: PoolSnapshot?): Vec3 {
        if (snap == null) return target
        // 自由球放置阶段相机保持球台基准中心，避免拖动预览时相机跟随造成指针映射反馈漂移
        if (snap.ghostCue != null) return target
        val cue = snap.balls.firstOrNull { it.id == 0 }
        val cx: Float
        val cz: Float
        when {
            cue != null && !cue.pocketed -> { cx = cue.x; cz = cue.z }
            snap.aiming -> { cx = snap.cueX; cz = snap.cueZ }
            else -> { cx = snap.shotCueX; cz = snap.shotCueZ }
        }
        return Vec3(
            target.x + (cx - target.x) * ORBIT_CUE_FOLLOW,
            target.y,
            target.z + (cz - target.z) * ORBIT_CUE_FOLLOW,
        )
    }

    /**
     * 第一人称相机：机位在母球后方 [FP_BACK]、离台面 [FP_EYE_H]，
     * 朝向与球杆/瞄准方向完全一致（视线水平投影 = 球杆方向）。
     * 俯仰只略微向下压，保证既能看到母球、球杆，也能看清前方目标球。
     */
    fun buildFirstPerson(
        cueX: Float, cueZ: Float, dirX: Float, dirZ: Float, aspect: Float,
        back: Float = FP_BACK,
    ): CameraMatrices {
        val len = sqrt(dirX * dirX + dirZ * dirZ)
        val dx = if (len > 1e-5f) dirX / len else 1f
        val dz = if (len > 1e-5f) dirZ / len else 0f
        val b = back.coerceIn(FP_MIN_BACK, FP_MAX_BACK)
        val eye = Vec3(cueX - dx * b, FP_EYE_H, cueZ - dz * b)
        val look = Vec3(cueX + dx * FP_AHEAD, FP_TARGET_Y, cueZ + dz * FP_AHEAD)
        val view = GlMath.lookAt(eye, look, worldUp)
        val a = aspect.coerceAtLeast(0.05f)
        val proj = GlMath.perspective(FP_FOV_Y, a, NEAR, FAR)
        val viewProj = GlMath.multiply(proj, view)
        return CameraMatrices(eye, look, view, proj, viewProj, FP_FOV_Y, a)
    }

    /**
     * 按当前视图模式构造相机矩阵：
     * - 第一人称瞄准/放球：跟随母球（或放置预览）与当前瞄准方向；
     * - 第一人称击球/球滚动/对手回合：冻结在最近一次击球站位，沿击球方向观看，避免镜头跟着球飞；
     * - 否则使用轨道相机。
     */
    fun buildFrame(
        pose: CameraPose,
        firstPerson: Boolean,
        snap: PoolSnapshot?,
        aspect: Float,
        orbitTarget: Vec3 = orbitTargetFor(snap),
        fpBack: Float = FP_BACK,
    ): CameraMatrices {
        if (firstPerson && snap != null && !snap.isReplay) {
            val g = snap.ghostCue
            if (g != null) {
                // 自由球放置阶段母球暂离台面（pocketed=true），以全息预览位置为机位锚点
                return buildFirstPerson(g.x, g.z, snap.aimDirX, snap.aimDirZ, aspect, fpBack)
            }
            if (snap.aiming) {
                val cuePocketed = snap.balls.any { it.id == 0 && it.pocketed }
                if (!cuePocketed) {
                    return buildFirstPerson(snap.cueX, snap.cueZ, snap.aimDirX, snap.aimDirZ, aspect, fpBack)
                }
            }
            if (!snap.aiming) {
                return buildFirstPerson(snap.shotCueX, snap.shotCueZ, snap.shotDirX, snap.shotDirZ, aspect, fpBack)
            }
        }
        return build(pose, aspect, orbitTarget)
    }

    /**
     * 屏幕像素坐标 → 世界空间射线，再与水平面 y=[planeY] 求交。
     * 返回台面 (x,z)；如果射线不命中或交点在相机后方则返回 null。
     */
    fun screenToPlane(cam: CameraMatrices, px: Float, py: Float, viewW: Float, viewH: Float, planeY: Float): Pair<Float, Float>? {
        if (viewW <= 1f || viewH <= 1f) return null
        val forward = GlMath.normalize(GlMath.sub(cam.target, cam.eye))
        val right = GlMath.normalize(GlMath.cross(forward, worldUp))
        val upCam = GlMath.cross(right, forward)
        val ndcX = (px / viewW) * 2f - 1f
        val ndcY = 1f - (py / viewH) * 2f
        val tanHalf = tan(cam.fovYDeg * PI.toFloat() / 360f)
        var dx = forward.x + right.x * (ndcX * tanHalf * cam.aspect) + upCam.x * (ndcY * tanHalf)
        var dy = forward.y + right.y * (ndcX * tanHalf * cam.aspect) + upCam.y * (ndcY * tanHalf)
        var dz = forward.z + right.z * (ndcX * tanHalf * cam.aspect) + upCam.z * (ndcY * tanHalf)
        val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-6f)
        dx /= len; dy /= len; dz /= len
        if (abs(dy) < 1e-5f) return null
        val t = (planeY - cam.eye.y) / dy
        if (t <= 0f) return null
        return (cam.eye.x + dx * t) to (cam.eye.z + dz * t)
    }
}

/**
 * 共享相机状态：Compose 只读取 [poseState]（极少变化）；GL 线程读取 [renderPose]。
 * 所有写入都在主线程完成。
 */
class CameraController {
    val poseState = mutableStateOf(CameraPose.Default)

    /** 第一人称开关（Compose 读取用于切换按钮高亮；GL 线程读取 renderFirstPerson）。 */
    val firstPersonState = mutableStateOf(false)

    @Volatile
    var renderPose: CameraPose = CameraPose.Default
        private set

    @Volatile
    var renderFirstPerson: Boolean = false
        private set

    /** 正在播放回放时强制使用第三人称轨道交互（即使当前选的是 1P）。 */
    @Volatile
    var interactingReplay: Boolean = false

    /** 回放追踪相机的缩放倍数（双指捏合）。 */
    @Volatile
    var replayZoom: Float = 1f
        private set

    /** 回放手动自由视角状态（Compose 读取用于显示「恢复自动追踪」提示）。 */
    val replayManualState = mutableStateOf(false)

    /** 用户拖动后进入手动自由视角：停止自动追踪路线，保留当前相机位置无跳变接管。 */
    @Volatile
    var replayManual: Boolean = false
        private set

    @Volatile
    var renderReplayPose: CameraPose = CameraPose.Default
        private set

    @Volatile
    var renderReplayTarget: Vec3 = PoolCamera.target
        private set

    @Volatile
    private var replayAutoTargetX: Float = 0f
    @Volatile
    private var replayAutoTargetZ: Float = 0f
    @Volatile
    private var replayAutoYawDeg: Float = 180f
    @Volatile
    private var replayAutoPitchDeg: Float = 41f
    @Volatile
    private var replayAutoDistance: Float = 3.7f

    fun zoomReplay(factor: Float) {
        if (!interactingReplay) return
        val z = (replayZoom * factor).coerceIn(0.55f, 1.8f)
        if (z == replayZoom) return
        replayZoom = z
        onChanged?.invoke()
    }

    fun onReplayEnter() {
        replayManual = false
        replayManualState.value = false
        replayZoom = 1f
    }

    fun onReplayExit() {
        replayManual = false
        replayManualState.value = false
        replayZoom = 1f
    }

    /** 每次回放快照到达时记录自动追踪相机的最新参数，供用户拖动时无缝接管。 */
    fun setReplayAutoCamera(targetX: Float, targetZ: Float, yawDeg: Float, pitchDeg: Float, distance: Float) {
        replayAutoTargetX = targetX
        replayAutoTargetZ = targetZ
        replayAutoYawDeg = yawDeg
        replayAutoPitchDeg = pitchDeg
        replayAutoDistance = distance
    }

    /** 首次拖动时从当前自动镜头状态无缝切到手动自由视角。 */
    fun enterReplayManualIfNeeded() {
        if (replayManual) return
        replayManual = true
        replayManualState.value = true
        renderReplayPose = CameraPose(
            yawDeg = replayAutoYawDeg,
            pitchDeg = replayAutoPitchDeg.coerceIn(CameraPose.MIN_PITCH, CameraPose.MAX_PITCH),
            distance = (replayAutoDistance * replayZoom).coerceIn(CameraPose.MIN_DISTANCE, CameraPose.MAX_DISTANCE),
        )
        renderReplayTarget = Vec3(replayAutoTargetX, 0f, replayAutoTargetZ)
        onChanged?.invoke()
    }

    fun rotateReplayManual(deltaYawDeg: Float, deltaPitchDeg: Float) {
        if (!replayManual) return
        val p = renderReplayPose
        renderReplayPose = p.copy(
            yawDeg = p.yawDeg + deltaYawDeg,
            pitchDeg = (p.pitchDeg + deltaPitchDeg).coerceIn(CameraPose.MIN_PITCH, CameraPose.MAX_PITCH),
        )
        onChanged?.invoke()
    }

    fun zoomReplayManual(factor: Float) {
        if (!replayManual) return
        val p = renderReplayPose
        val nd = (p.distance * factor).coerceIn(CameraPose.MIN_DISTANCE, CameraPose.MAX_DISTANCE)
        if (nd == p.distance) return
        renderReplayPose = p.copy(distance = nd)
        onChanged?.invoke()
    }

    fun resumeReplayAuto() {
        if (!replayManual) return
        replayManual = false
        replayManualState.value = false
        onChanged?.invoke()
    }

    fun resetReplayView() {
        replayManual = false
        replayManualState.value = false
        replayZoom = 1f
        onChanged?.invoke()
    }

    /** 第一人称机位后移距离（1P 下双指捏合缩放，不复位轨道相机姿态）。 */
    @Volatile
    var renderFpBack: Float = PoolCamera.FP_BACK
        private set

    fun zoomFirstPerson(factor: Float) {
        if (!renderFirstPerson || interactingReplay) return
        val newBack = (renderFpBack * factor).coerceIn(PoolCamera.FP_MIN_BACK, PoolCamera.FP_MAX_BACK)
        if (newBack == renderFpBack) return
        renderFpBack = newBack
        onChanged?.invoke()
    }

    /** 第三人称当前使用的轨道中心（GL 线程读取；主线程平滑更新）。 */
    @Volatile
    var renderOrbitTarget: Vec3 = PoolCamera.target
        private set

    var onChanged: (() -> Unit)? = null
    private var resetAnimator: ValueAnimator? = null
    private var targetAnimator: ValueAnimator? = null
    private var givenFirstSnapshot = false
    private var wasMoving = false
    private var targetAnimEnd: Vec3 = PoolCamera.target

    private fun distSq(a: Vec3, b: Vec3): Float {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return dx * dx + dz * dz
    }

    private fun snapOrbitTarget(v: Vec3) {
        renderOrbitTarget = Vec3(v.x, PoolCamera.target.y, v.z)
        targetAnimEnd = renderOrbitTarget
    }

    /**
     * 每帧 UI 快照到达时更新第三人称轨道中心：
     * - 球滚动期间（MOVING）完全冻结中心，镜头不跟随母球；
     * - 球停止后再以 560ms 缓动平滑移动到新的母球位置（自由球放置阶段回到球台基准中心）；
     * - 首次快照直接对齐，避免启动/读档时镜头从默认点漂移。
     */
    fun onSnapshot(snap: PoolSnapshot) {
        if (!givenFirstSnapshot) {
            givenFirstSnapshot = true
            wasMoving = snap.isMoving
            targetAnimator?.cancel()
            targetAnimator = null
            snapOrbitTarget(PoolCamera.orbitTargetFor(snap))
            return
        }
        if (snap.isMoving) {
            // 滚动期间取消尚未完成的移动并冻结在当前位置
            targetAnimator?.cancel()
            targetAnimator = null
            if (!wasMoving) {
                targetAnimEnd = renderOrbitTarget
            }
            wasMoving = true
            return
        }
        wasMoving = false
        val desired = PoolCamera.orbitTargetFor(snap)
        if (distSq(desired, targetAnimEnd) < 1e-7f) return
        animateOrbitTargetTo(Vec3(desired.x, PoolCamera.target.y, desired.z))
    }

    private fun animateOrbitTargetTo(end: Vec3) {
        targetAnimator?.cancel()
        val start = renderOrbitTarget
        targetAnimEnd = end
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 560L
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                renderOrbitTarget = Vec3(
                    start.x + (end.x - start.x) * t,
                    PoolCamera.target.y,
                    start.z + (end.z - start.z) * t,
                )
                onChanged?.invoke()
            }
        }
        targetAnimator = animator
        animator.start()
    }

    fun setFirstPerson(enabled: Boolean) {
        if (firstPersonState.value == enabled) return
        firstPersonState.value = enabled
        renderFirstPerson = enabled
        onChanged?.invoke()
    }

    fun toggleFirstPerson() {
        setFirstPerson(!firstPersonState.value)
    }

    fun update(newPose: CameraPose) {
        val clamped = newPose.copy(
            pitchDeg = newPose.pitchDeg.coerceIn(CameraPose.MIN_PITCH, CameraPose.MAX_PITCH),
            distance = newPose.distance.coerceIn(CameraPose.MIN_DISTANCE, CameraPose.MAX_DISTANCE),
        )
        if (clamped == poseState.value) return
        poseState.value = clamped
        renderPose = clamped
        onChanged?.invoke()
    }

    fun cancelReset() {
        resetAnimator?.cancel()
        resetAnimator = null
    }

    /** 缓动回到默认第三人称视角（yaw 走最短路径）；第一人称下点击重置也会退出第一人称。 */
    fun resetAnimated() {
        cancelReset()
        setFirstPerson(false)
        if (renderFpBack != PoolCamera.FP_BACK) {
            renderFpBack = PoolCamera.FP_BACK
            onChanged?.invoke()
        }
        val start = poseState.value
        val targetYaw = nearestEquivalentYaw(start.yawDeg, CameraPose.Default.yawDeg)
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 460L
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                update(
                    CameraPose(
                        yawDeg = start.yawDeg + (targetYaw - start.yawDeg) * t,
                        pitchDeg = start.pitchDeg + (CameraPose.Default.pitchDeg - start.pitchDeg) * t,
                        distance = start.distance + (CameraPose.Default.distance - start.distance) * t,
                    ),
                )
            }
        }
        resetAnimator = animator
        animator.start()
    }

    private fun nearestEquivalentYaw(from: Float, target: Float): Float {
        var t = target
        while (t - from > 180f) t -= 360f
        while (t - from < -180f) t += 360f
        return t
    }
}

/** 触摸交互模式：由 UI 状态决定单指是瞄准、放球还是仅旋转相机。 */
enum class GlInteraction { ORBIT_ONLY, AIM, PLACE }

/**
 * GL 视图触摸：
 * - 单指：AIM 模式拖动台面瞄准；PLACE 模式拖动母球；其他模式拖动旋转相机（带惯性，双击复位）。
 * - 双指：任意模式均可旋转相机 + 捏合缩放。
 */
class PoolOrbitTouchListener(
    private val view: View,
    private val camera: CameraController,
    private val interaction: () -> GlInteraction,
    private val onTablePoint: (x: Float, z: Float) -> Unit,
    private val onAimDrag: (dxFraction: Float) -> Unit,
    private val cameraMatrices: () -> CameraMatrices,
) : View.OnTouchListener {
    private val touchSlop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()

    private var mode = 0 // 0 idle, 1 single-orbit, 2 multi, 3 wait-until-all-up, 4 single-interactive
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastCentroidX = 0f
    private var lastCentroidY = 0f
    private var prevPinch = 0f
    private var moved = false
    private var velYaw = 0f
    private var velPitch = 0f
    private var lastMoveTime = 0L
    private var lastTapTime = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f

    private val inertiaRunnable = object : Runnable {
        override fun run() {
            if (!inertiaActive) return
            val now = System.nanoTime()
            val dt = ((now - lastInertiaNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            lastInertiaNanos = now
            val pose = camera.poseState.value
            camera.update(
                pose.copy(
                    yawDeg = pose.yawDeg + velYaw * dt,
                    pitchDeg = pose.pitchDeg + velPitch * dt,
                ),
            )
            val decay = exp(-3.6f * dt)
            velYaw *= decay
            velPitch *= decay
            if (abs(velYaw) < 3f && abs(velPitch) < 3f) {
                inertiaActive = false
                return
            }
            view.postOnAnimation(this)
        }
    }
    private var inertiaActive = false
    private var lastInertiaNanos = 0L

    private fun stopInertia() {
        inertiaActive = false
        view.removeCallbacks(inertiaRunnable)
    }

    private fun startInertia() {
        if (abs(velYaw) < 28f && abs(velPitch) < 28f) return
        inertiaActive = true
        lastInertiaNanos = System.nanoTime()
        view.removeCallbacks(inertiaRunnable)
        view.postOnAnimation(inertiaRunnable)
    }

    private fun centroidX(event: MotionEvent): Float {
        var s = 0f
        for (i in 0 until event.pointerCount) s += event.getX(i)
        return s / event.pointerCount
    }

    private fun centroidY(event: MotionEvent): Float {
        var s = 0f
        for (i in 0 until event.pointerCount) s += event.getY(i)
        return s / event.pointerCount
    }

    private fun pointerDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        return hypot(dx.toDouble(), dy.toDouble()).toFloat()
    }

    /** 把屏幕坐标映射到 y=BALL_R 平面并回调 (x,z)；落在台面外则夹到台面边缘，方便拖动。 */
    private fun dispatchTablePoint(x: Float, y: Float) {
        val cam = cameraMatrices()
        val hit = PoolCamera.screenToPlane(cam, x, y, view.width.toFloat(), view.height.toFloat(), com.hfq.poolball.physics.PoolSpec.BALL_R.toFloat())
            ?: return
        onTablePoint(hit.first, hit.second)
    }

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        val width = v.width.coerceAtLeast(1).toFloat()
        val height = v.height.coerceAtLeast(1).toFloat()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                camera.cancelReset()
                stopInertia()
                val inter = interaction()
                downX = event.x; downY = event.y
                lastX = event.x; lastY = event.y
                lastCentroidX = event.x; lastCentroidY = event.y
                moved = false
                velYaw = 0f; velPitch = 0f
                lastMoveTime = event.eventTime
                mode = if (inter == GlInteraction.ORBIT_ONLY) {
                    // 第一人称下视角固定跟随球杆；回放中单指按下先待命，拖动后接管为手动自由视角
                    if (camera.interactingReplay) 5
                    else if (camera.renderFirstPerson) 0 else 1
                } else 4 // 4 = interactive single (aim/place)
                if (inter == GlInteraction.PLACE) {
                    dispatchTablePoint(event.x, event.y)
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    mode = 2
                    prevPinch = pointerDistance(event)
                    lastCentroidX = centroidX(event)
                    lastCentroidY = centroidY(event)
                    moved = true
                    velYaw = 0f; velPitch = 0f
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (mode == 2 && event.pointerCount >= 2) {
                    val cx = centroidX(event)
                    val cy = centroidY(event)
                    val dx = cx - lastCentroidX
                    val dy = cy - lastCentroidY
                    val dist = pointerDistance(event)
                    if (camera.interactingReplay) {
                        // 回放：自动追踪时双指只缩放；已进入手动自由视角后双指可同时旋转+缩放
                        if (prevPinch > 1f && dist > 1f) {
                            val factor = prevPinch / dist
                            if (camera.replayManual) camera.zoomReplayManual(factor) else camera.zoomReplay(factor)
                        }
                        if (camera.replayManual && (dx != 0f || dy != 0f)) {
                            camera.rotateReplayManual((dx / width) * 280f, (dy / height) * 150f)
                        }
                    } else if (camera.renderFirstPerson) {
                        // 第一人称：只允许双指捏合缩放（改变机位后移距离），不旋转视角，保持视角=球杆方向
                        if (prevPinch > 1f && dist > 1f) {
                            camera.zoomFirstPerson(prevPinch / dist)
                        }
                    } else {
                        val pose = camera.poseState.value
                        var newDist = pose.distance
                        if (prevPinch > 1f && dist > 1f) {
                            newDist = pose.distance * (prevPinch / dist)
                        }
                        camera.update(
                            pose.copy(
                                // 双指右拖 → 场景跟随手指向右旋转（相机绕台向左），与常见 3D 看图/地图方向一致
                                yawDeg = pose.yawDeg + (dx / width) * 280f,
                                pitchDeg = pose.pitchDeg + (dy / height) * 150f,
                                distance = newDist,
                            ),
                        )
                    }
                    prevPinch = dist
                    lastCentroidX = cx; lastCentroidY = cy
                } else if (mode == 5) {
                    // 回放单指拖动：超过 touchSlop 后从当前自动追踪镜头无缝切到手动自由视角
                    val dist = hypot((event.x - downX).toDouble(), (event.y - downY).toDouble())
                    if (!moved && dist > touchSlop) {
                        moved = true
                        camera.enterReplayManualIfNeeded()
                        lastX = event.x; lastY = event.y
                    }
                    if (moved) {
                        val dx = event.x - lastX
                        val dy = event.y - lastY
                        camera.rotateReplayManual((dx / width) * 300f, (dy / height) * 150f)
                        lastX = event.x; lastY = event.y
                    }
                } else if (mode == 4) {
                    if (interaction() == GlInteraction.AIM) {
                        // 单指相对滑动控制球杆方向转动，不做绝对落点定位
                        val dx = event.x - lastX
                        if (dx != 0f) onAimDrag(dx / width)
                        lastX = event.x; lastY = event.y
                    } else if (interaction() == GlInteraction.PLACE) {
                        // 自由球：拖动母球到屏幕对应台面位置
                        dispatchTablePoint(event.x, event.y)
                    }
                } else if (mode == 1) {
                    if (!moved && hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()) > touchSlop) {
                        moved = true
                    }
                    if (moved) {
                        rotateByDrag(event, event.x - lastX, event.y - lastY, width, height)
                        lastX = event.x; lastY = event.y
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // 双指变单指：忽略剩余手指，直到全部抬起，避免视角跳变
                mode = 3
                velYaw = 0f; velPitch = 0f
            }

            MotionEvent.ACTION_UP -> {
                val wasMode = mode
                mode = 0
                if (wasMode == 1) {
                    if (!moved) {
                        val now = System.currentTimeMillis()
                        val isDouble = now - lastTapTime < 340L && lastTapTime > 0 &&
                            hypot((event.x - lastTapX).toDouble(), (event.y - lastTapY).toDouble()) < 120.0
                        if (isDouble) {
                            lastTapTime = 0L
                            camera.resetAnimated()
                        } else {
                            lastTapTime = now
                            lastTapX = event.x; lastTapY = event.y
                        }
                    } else {
                        if (System.currentTimeMillis() - lastMoveTime > 140L) {
                            velYaw = 0f; velPitch = 0f
                        }
                        startInertia()
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                mode = 0
                inertiaActive = false
                view.removeCallbacks(inertiaRunnable)
            }
        }
        return true
    }

    private fun rotateByDrag(event: MotionEvent, dx: Float, dy: Float, width: Float, height: Float) {
        val yawDelta = (dx / width) * 300f
        val pitchDelta = (dy / height) * 150f
        val pose = camera.poseState.value
        camera.update(
            pose.copy(
                yawDeg = pose.yawDeg + yawDelta,
                pitchDeg = pose.pitchDeg + pitchDelta,
            ),
        )
        val dtMs = (event.eventTime - lastMoveTime).coerceAtLeast(1L)
        val dtSec = dtMs / 1000f
        velYaw = (yawDelta / dtSec * 0.65f + velYaw * 0.35f).coerceIn(-900f, 900f)
        velPitch = (pitchDelta / dtSec * 0.65f + velPitch * 0.35f).coerceIn(-700f, 700f)
        lastMoveTime = event.eventTime
    }
}
