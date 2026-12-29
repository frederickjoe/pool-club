package com.hfq.poolball.ui.gl

import android.content.Context
import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/** Compose 里的 3D 球台视图：持有 GL 渲染器、相机与手势。 */
class PoolGLView(
    context: Context,
    val camera: CameraController,
) : GLSurfaceView(context) {
    val renderer = PoolRenderer(context.applicationContext, camera)

    /** 单指自由球拖动时回调世界坐标 (x,z)。 */
    var onTablePoint: ((Float, Float) -> Unit)? = null

    /** 单指滑动屏幕瞄准时回调水平位移比例（dx / viewWidth，可负）。 */
    var onAimDrag: ((Float) -> Unit)? = null

    /** 首帧渲染完成（主线程回调）。 */
    var onFirstFrame: (() -> Unit)? = null
        set(value) {
            field = value
            val cb = value
            if (cb == null) {
                renderer.onFirstFrame = null
            } else {
                renderer.onFirstFrame = { post { cb() } }
            }
        }

    @Volatile
    private var interaction: GlInteraction = GlInteraction.ORBIT_ONLY

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(MsaaConfigChooser())
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
        camera.onChanged = { requestRender() }
        renderer.requestRender = { requestRender() }
        setOnTouchListener(
            PoolOrbitTouchListener(
                view = this,
                camera = camera,
                interaction = { interaction },
                onTablePoint = { x, z -> onTablePoint?.invoke(x, z) },
                onAimDrag = { dx -> onAimDrag?.invoke(dx) },
                cameraMatrices = {
                    val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
                    PoolCamera.buildFrame(
                        camera.renderPose,
                        camera.renderFirstPerson,
                        renderer.latestSnapshot,
                        aspect,
                        camera.renderOrbitTarget,
                        camera.renderFpBack,
                    )
                },
            ),
        )
    }

    fun updateSnapshot(snapshot: PoolSnapshot) {
        interaction = snapshot.interaction
        if (snapshot.isReplay) {
            if (!camera.interactingReplay) camera.onReplayEnter()
            val rc = snapshot.replayCamera
            if (rc != null) {
                camera.setReplayAutoCamera(rc.targetX, rc.targetZ, rc.yawDeg, rc.pitchDeg, rc.distance)
            }
        } else if (camera.interactingReplay) {
            camera.onReplayExit()
        }
        camera.interactingReplay = snapshot.isReplay
        renderer.latestSnapshot = snapshot
        camera.onSnapshot(snapshot)
        requestRender()
    }

    override fun onResume() {
        super.onResume()
        requestRender()
    }
}

/** 优先 4x MSAA 的 RGB888 + 24 位深度 EGL 配置，失败时退回 2x、无 MSAA。 */
private class MsaaConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig? {
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        for (samples in intArrayOf(4, 2, 0)) {
            val attrs = intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24,
                EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0,
                EGL10.EGL_SAMPLES, samples,
                EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                EGL10.EGL_NONE,
            )
            if (egl.eglChooseConfig(display, attrs, configs, 1, num) && num[0] > 0) {
                configs[0]?.let { return it }
            }
        }
        val fallback = intArrayOf(
            EGL10.EGL_RED_SIZE, 8,
            EGL10.EGL_GREEN_SIZE, 8,
            EGL10.EGL_BLUE_SIZE, 8,
            EGL10.EGL_DEPTH_SIZE, 24,
            EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
            EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL10.EGL_NONE,
        )
        if (egl.eglChooseConfig(display, fallback, configs, 1, num) && num[0] > 0) {
            return configs[0]
        }
        return null
    }

    private companion object {
        const val EGL_RENDERABLE_TYPE = 0x3040
        const val EGL_OPENGL_ES3_BIT = 0x0040
    }
}
