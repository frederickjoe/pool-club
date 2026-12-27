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
    const val NEAR = 0.08f
    const val FAR = 45f
    val target = Vec3(-0.23f, 0.0f, 0.0f)
    val worldUp = Vec3(0f, 1f, 0f)

    fun eyeOf(pose: CameraPose): Vec3 {
        val yaw = pose.yawDeg * PI.toFloat() / 180f
        val pitch = pose.pitchDeg * PI.toFloat() / 180f
        val cp = cos(pitch)
        return Vec3(
            target.x + pose.distance * cp * cos(yaw),
            target.y + pose.distance * sin(pitch),
            target.z + pose.distance * cp * sin(yaw),
        )
    }

    fun build(pose: CameraPose, aspect: Float): CameraMatrices {
        val eye = eyeOf(pose)
        val view = GlMath.lookAt(eye, target, worldUp)
        val a = aspect.coerceAtLeast(0.05f)
        val proj = GlMath.perspective(FOV_Y, a, NEAR, FAR)
        val viewProj = GlMath.multiply(proj, view)
        return CameraMatrices(eye, target, view, proj, viewProj, FOV_Y, a)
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

    @Volatile
    var renderPose: CameraPose = CameraPose.Default
        private set

    var onChanged: (() -> Unit)? = null
    private var resetAnimator: ValueAnimator? = null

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

    /** 缓动回到默认视角（yaw 走最短路径）。 */
    fun resetAnimated() {
        cancelReset()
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
        val cam = PoolCamera.build(camera.renderPose, view.width.toFloat() / view.height.coerceAtLeast(1).toFloat())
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
                mode = if (inter == GlInteraction.ORBIT_ONLY) 1 else 4 // 4 = interactive single (aim/place)
                if (inter == GlInteraction.AIM || inter == GlInteraction.PLACE) {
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
                    prevPinch = dist
                    lastCentroidX = cx; lastCentroidY = cy
                } else if (mode == 4) {
                    // 瞄准 / 放球：实时更新台面点
                    dispatchTablePoint(event.x, event.y)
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
