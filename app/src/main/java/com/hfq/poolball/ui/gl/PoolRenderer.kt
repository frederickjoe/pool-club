package com.hfq.poolball.ui.gl

import android.content.Context
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import androidx.core.content.res.ResourcesCompat
import com.hfq.poolball.R
import com.hfq.poolball.data.TableTheme
import com.hfq.poolball.physics.PoolSpec
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private class GlProgram(val id: Int) {
    private val locations = HashMap<String, Int>()

    fun use() {
        GLES30.glUseProgram(id)
    }

    fun loc(name: String): Int = locations.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

    fun setInt(name: String, value: Int) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniform1i(l, value)
    }

    fun setFloat(name: String, value: Float) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniform1f(l, value)
    }

    fun setVec2(name: String, x: Float, y: Float) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniform2f(l, x, y)
    }

    fun setVec3(name: String, x: Float, y: Float, z: Float) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniform3f(l, x, y, z)
    }

    fun setVec4(name: String, x: Float, y: Float, z: Float, w: Float) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniform4f(l, x, y, z, w)
    }

    fun setMat4(name: String, m: FloatArray) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniformMatrix4fv(l, 1, false, m, 0)
    }

    fun setVec3Array(name: String, data: FloatArray) {
        var l = loc("$name[0]")
        if (l < 0) l = loc(name)
        if (l >= 0) GLES30.glUniform3fv(l, data.size / 3, data, 0)
    }

    fun setFloatArray(name: String, data: FloatArray) {
        var l = loc("$name[0]")
        if (l < 0) l = loc(name)
        if (l >= 0) GLES30.glUniform1fv(l, data.size, data, 0)
    }

    companion object {
        fun compile(vertexSrc: String, fragmentSrc: String, label: String, attrs: List<Pair<Int, String>>): GlProgram {
            val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSrc, "$label.vert")
            val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSrc, "$label.frag")
            val program = GLES30.glCreateProgram()
            GLES30.glAttachShader(program, vs)
            GLES30.glAttachShader(program, fs)
            for ((location, name) in attrs) GLES30.glBindAttribLocation(program, location, name)
            GLES30.glLinkProgram(program)
            val status = IntArray(1)
            GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
            if (status[0] == 0) {
                val log = GLES30.glGetProgramInfoLog(program)
                GLES30.glDeleteProgram(program)
                GLES30.glDeleteShader(vs)
                GLES30.glDeleteShader(fs)
                throw RuntimeException("GL program link failed ($label): $log")
            }
            GLES30.glDeleteShader(vs)
            GLES30.glDeleteShader(fs)
            return GlProgram(program)
        }

        private fun compileShader(type: Int, src: String, label: String): Int {
            val shader = GLES30.glCreateShader(type)
            GLES30.glShaderSource(shader, src)
            GLES30.glCompileShader(shader)
            val status = IntArray(1)
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                val log = GLES30.glGetShaderInfoLog(shader)
                GLES30.glDeleteShader(shader)
                throw RuntimeException("GL shader compile failed ($label): $log")
            }
            return shader
        }
    }
}

private class GlMesh(val vao: Int, val vbo: Int, val ebo: Int, val indexCount: Int)

/** 顶点色动态网格（辅助线/阴影线/光环），pos3 + rgba4。 */
private class ColorBuilder(capacity: Int = 32768) {
    var data: FloatArray = FloatArray(capacity)
        private set
    var count: Int = 0
        private set

    fun clear() {
        count = 0
    }

    private fun ensure(extra: Int) {
        if (count + extra > data.size) {
            data = data.copyOf(maxOf(data.size * 2, count + extra))
        }
    }

    fun vertex(x: Float, y: Float, z: Float, col: FloatArray) {
        ensure(7)
        val d = data
        var i = count
        d[i++] = x; d[i++] = y; d[i++] = z
        d[i++] = col[0]; d[i++] = col[1]; d[i++] = col[2]; d[i++] = col[3]
        count = i
    }

    fun tri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, col: FloatArray) {
        vertex(ax, ay, az, col); vertex(bx, by, bz, col); vertex(cx, cy, cz, col)
    }

    fun quad(
        ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float, col: FloatArray,
    ) {
        tri(ax, ay, az, bx, by, bz, cx, cy, cz, col)
        tri(ax, ay, az, cx, cy, cz, dx, dy, dz, col)
    }

    fun line(x0: Float, z0: Float, x1: Float, z1: Float, y: Float, width: Float, col: FloatArray) {
        val vx = x1 - x0
        val vz = z1 - z0
        val len = hypot(vx, vz)
        if (len < 1e-5f) return
        val nx = -vz / len * width * 0.5f
        val nz = vx / len * width * 0.5f
        quad(
            x0 + nx, y, z0 + nz,
            x1 + nx, y, z1 + nz,
            x1 - nx, y, z1 - nz,
            x0 - nx, y, z0 - nz,
            col,
        )
    }

    fun dashedLine(
        ox: Float, oz: Float, dx: Float, dz: Float, length: Float, y: Float,
        width: Float, dash: Float, gap: Float, col: FloatArray,
    ) {
        if (length <= 0f) return
        var s = 0f
        while (s < length) {
            val e = min(length, s + dash)
            line(ox + dx * s, oz + dz * s, ox + dx * e, oz + dz * e, y, width, col)
            s += dash + gap
        }
    }

    fun ring(cx: Float, cz: Float, radius: Float, thickness: Float, y: Float, col: FloatArray) {
        val segs = 48
        val ro = radius + thickness * 0.5f
        val ri = radius - thickness * 0.5f
        for (i in 0 until segs) {
            val a0 = 2.0 * Math.PI * i / segs
            val a1 = 2.0 * Math.PI * (i + 1) / segs
            val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
            val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()
            quad(
                cx + ro * c0, y, cz + ro * s0,
                cx + ro * c1, y, cz + ro * s1,
                cx + ri * c1, y, cz + ri * s1,
                cx + ri * c0, y, cz + ri * s0,
                col,
            )
        }
    }
}

/**
 * 3D 球台渲染器（OpenGL ES 3.0，照片风格）：
 * - 深色胡桃木球台 + 倒角/铜质袋口/珍珠贝瞄点 + 锦标赛台呢
 * - 16 颗高细分球体：PBR 风格环境反射 + 清漆高光 + 四元数真实旋转
 * - 三点暖色顶灯 + 半球环境光 + 菲涅尔 + 金属反射 + 柔边接触/落袋/球台阴影
 * - 真实球杆（出杆/收杆动画）、瞄准辅助线、自由球全息预览
 */
class PoolRenderer(
    private val context: Context,
    private val camera: CameraController,
) : GLSurfaceView.Renderer {
    @Volatile
    var latestSnapshot: PoolSnapshot? = null

    @Volatile
    var requestRender: (() -> Unit)? = null

    /** 首帧绘制完成后回调一次（用于关闭加载遮罩）。在 GL 线程触发。 */
    @Volatile
    var onFirstFrame: (() -> Unit)? = null
    private var firstFrameReported = false

    private var ready = false
    private var viewW = 1
    private var viewH = 1
    private var themeSpec: TableThemeSpec = TableThemes.CLASSIC
    private var sceneLights: List<SceneLight> = PoolScene.lights(TableTheme.CLASSIC.id)
    private var displayTypeface: Typeface? = null

    private lateinit var litProg: GlProgram
    private lateinit var ballProg: GlProgram
    private lateinit var unlitProg: GlProgram
    private lateinit var colorProg: GlProgram
    private lateinit var vignetteProg: GlProgram

    private lateinit var sphere: GlMesh
    private lateinit var pocketWoodBevel: GlMesh
    private lateinit var pocketWoodWalls: GlMesh
    private lateinit var pocketDarkWalls: GlMesh
    private lateinit var pocketFloor: GlMesh
    private lateinit var plane: GlMesh
    private lateinit var disc: GlMesh
    private lateinit var cushions: GlMesh
    private lateinit var cubeDeck: GlMesh
    private lateinit var cubeApronLong: GlMesh
    private lateinit var cubeApronEnd: GlMesh
    private lateinit var railsMesh: GlMesh
    private lateinit var cubeLeg: GlMesh
    private lateinit var cubeLegCap: GlMesh
    private lateinit var cubeLegFoot: GlMesh
    private lateinit var cubeDiamond: GlMesh
    private lateinit var cubeChalk: GlMesh
    private lateinit var cueGrip: GlMesh
    private lateinit var cueJoint: GlMesh
    private lateinit var cueShaft: GlMesh
    private lateinit var cueFerrule: GlMesh
    private lateinit var cueTip: GlMesh

    private var texFelt = 0
    private var texCloth = 0
    private var texWood = 0
    private var texWoodN = 0
    private var texFloor = 0
    private var texRug = 0
    private var texLeather = 0
    private var texMaple = 0
    private var texMapleN = 0
    private var texEnv = 0
    private var texFeltN = 0
    private var texShadowTable = 0
    private var texShadowBall = 0
    private var texShadowFloor = 0
    private var texPocketInner = 0
    private var texPocketCut = 0
    private val ballTex = IntArray(16)

    private var dynVao = 0
    private var dynVbo = 0
    private var vignetteVao = 0

    // 袋内下落物理动画状态（GL 线程独占）：球落入袋兜后在重力、杯壁和袋底间反弹/滚动直至停稳
    private val sinkActive = BooleanArray(16)
    private val sinkX = FloatArray(16)
    private val sinkY = FloatArray(16)
    private val sinkZ = FloatArray(16)
    private val sinkVx = FloatArray(16)
    private val sinkVy = FloatArray(16)
    private val sinkVz = FloatArray(16)
    private val sinkLastNanos = LongArray(16)
    private val sinkPocket = IntArray(16) { -1 }
    private val prevPocketed = BooleanArray(16)
    private var pocketStateInit = false

    private data class CueAnim(
        val startNanos: Long,
        val cueX: Float,
        val cueZ: Float,
        val dirX: Float,
        val dirZ: Float,
        val power: Float,
        val side: Float,
        val top: Float,
    )

    private var cueAnim: CueAnim? = null
    private var lastShotSeq = -1

    private val colorBuilder = ColorBuilder()

    private class ScenePart(val mesh: GlMesh, val mat: SceneMat, val side: Int)
    private var sceneParts: List<ScenePart> = emptyList()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        initGl()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1)
        viewH = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewW, viewH)
    }

    private fun initGl() {
        litProg = GlProgram.compile(LIT_VERTEX, LIT_FRAGMENT, "lit", listOf(0 to "aPos", 1 to "aNormal", 2 to "aUv"))
        ballProg = GlProgram.compile(LIT_VERTEX, BALL_FRAGMENT, "ball", listOf(0 to "aPos", 1 to "aNormal", 2 to "aUv"))
        // 网格顶点布局：0=位置、1=法线、2=UV。unlit 不读法线，UV 必须绑定到 location 2，
        // 否则会把法线 (0,1,0) 当 UV 采样到阴影贴图边角（alpha=0）导致阴影完全不显示。
        unlitProg = GlProgram.compile(UNLIT_VERTEX, UNLIT_FRAGMENT, "unlit", listOf(0 to "aPos", 2 to "aUv"))
        colorProg = GlProgram.compile(COLOR_VERTEX, COLOR_FRAGMENT, "color", listOf(0 to "aPos", 1 to "aColor"))
        vignetteProg = GlProgram.compile(VIGNETTE_VERTEX, VIGNETTE_FRAGMENT, "vignette", emptyList())

        sphere = uploadMesh(PoolMeshes.sphere(64, 44))
        val cavity = PoolMeshes.pocketCavityMeshes()
        pocketWoodBevel = uploadMesh(cavity.woodBevel)
        pocketWoodWalls = uploadMesh(cavity.woodWalls)
        pocketDarkWalls = uploadMesh(cavity.darkWalls)
        pocketFloor = uploadMesh(cavity.floor)
        plane = uploadMesh(PoolMeshes.plane(1f, 1f))
        disc = uploadMesh(PoolMeshes.disc())
        cushions = uploadMesh(PoolMeshes.cushions())

        val visL = PoolSpec.VIS_L.toFloat()
        val visW = PoolSpec.VIS_W.toFloat()
        val railW = PoolSpec.RAIL_W.toFloat()
        cubeDeck = uploadMesh(PoolMeshes.beveledBox(1.28f, 0.03f, 0.645f, 0.006f))
        cubeApronLong = uploadMesh(PoolMeshes.beveledBox(1.418f, 0.075f, 0.035f, 0.006f))
        cubeApronEnd = uploadMesh(PoolMeshes.beveledBox(0.035f, 0.075f, 0.725f, 0.006f, true))
        railsMesh = uploadMesh(PoolMeshes.rails())
        cubeLeg = uploadMesh(PoolMeshes.beveledBox(0.062f, 0.255f, 0.062f, 0.012f))
        cubeLegCap = uploadMesh(PoolMeshes.beveledBox(0.105f, 0.032f, 0.105f, 0.008f))
        cubeLegFoot = uploadMesh(PoolMeshes.beveledBox(0.092f, 0.035f, 0.092f, 0.008f))
        cubeDiamond = uploadMesh(PoolMeshes.beveledBox(0.0115f, 0.0011f, 0.0115f, 0.0005f))
        cubeChalk = uploadMesh(PoolMeshes.beveledBox(0.0105f, 0.0105f, 0.0105f, 0.0022f))

        cueGrip = uploadMesh(PoolMeshes.taperedCylinder(0.0148f, 0.0138f, 0.34f, 18, true, false))
        cueJoint = uploadMesh(PoolMeshes.taperedCylinder(0.0140f, 0.0140f, 0.026f, 18, false, false))
        cueShaft = uploadMesh(PoolMeshes.taperedCylinder(0.0132f, 0.0062f, 1.040f, 18, false, false))
        cueFerrule = uploadMesh(PoolMeshes.taperedCylinder(0.0063f, 0.0061f, 0.028f, 16, false, true))
        cueTip = uploadMesh(PoolMeshes.taperedCylinder(0.0061f, 0.0048f, 0.012f, 16, false, true))

        val typeface = try {
            ResourcesCompat.getFont(context, R.font.display_serif)
        } catch (e: Exception) {
            null
        } ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)

        displayTypeface = typeface
        themeSpec = TableThemes.spec(null)
        sceneLights = PoolScene.lights(themeSpec.id)
        texWoodN = PoolTextures.upload(PoolTextures.woodNormalBitmap(), true, true)
        texLeather = PoolTextures.upload(PoolTextures.leatherBitmap(), true, true)
        texMapleN = PoolTextures.upload(PoolTextures.mapleNormalBitmap(), true, true)
        texFeltN = PoolTextures.upload(PoolTextures.feltNormalBitmap(), true, true)
        texShadowTable = PoolTextures.upload(PoolTextures.tableShadowBitmap(), false, false)
        texShadowBall = PoolTextures.upload(PoolTextures.shadowBitmap(128, 0.90f, 0.75f), false, false, mipmaps = false)
        texShadowFloor = PoolTextures.upload(PoolTextures.shadowBitmap(256, 0.76f, 1.30f), false, false, mipmaps = false)
        texPocketInner = PoolTextures.upload(PoolTextures.pocketInteriorBitmap(), true, true)
        texPocketCut = PoolTextures.upload(PoolTextures.pocketCutMaskBitmap(), false, false, mipmaps = false)
        uploadThemeTextures(themeSpec)
        uploadScene(themeSpec.id)
        for (i in 0 until 16) {
            ballTex[i] = PoolTextures.upload(PoolTextures.ballBitmap(i, typeface), true, false)
        }

        // 动态顶点色网格
        val ids = IntArray(2)
        GLES30.glGenVertexArrays(1, ids, 0)
        dynVao = ids[0]
        GLES30.glGenBuffers(1, ids, 1)
        dynVbo = ids[1]
        GLES30.glBindVertexArray(dynVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dynVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 28, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, 28, 12)
        GLES30.glBindVertexArray(0)
        val vig = IntArray(1)
        GLES30.glGenVertexArrays(1, vig, 0)
        vignetteVao = vig[0]

        cueAnim = null
        lastShotSeq = -1
        pocketStateInit = false
        for (i in 0 until 16) {
            sinkActive[i] = false; sinkPocket[i] = -1
            prevPocketed[i] = false
        }

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glClearColor(0.006f, 0.014f, 0.012f, 1f)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(true)
        firstFrameReported = false
        ready = true
    }

    /** 上传主题相关彩色贴图（木纹/台呢/库边/地板/地毯/环境反射/枫木）；切换主题时重新生成。 */
    private fun uploadThemeTextures(spec: TableThemeSpec) {
        val tf = displayTypeface ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
        texWood = PoolTextures.upload(PoolTextures.woodBitmap(spec), true, true)
        texFloor = PoolTextures.upload(PoolTextures.floorBitmap(spec), true, true)
        texRug = PoolTextures.upload(PoolTextures.rugBitmap(spec), false, false)
        texMaple = PoolTextures.upload(PoolTextures.mapleBitmap(spec), true, true)
        texEnv = PoolTextures.upload(PoolTextures.envBitmap(spec), true, false)
        texCloth = PoolTextures.upload(PoolTextures.clothBitmap(spec), true, true)
        texFelt = PoolTextures.upload(PoolTextures.feltBitmap(tf, spec), false, false)
    }

    private fun uploadScene(themeId: String) {
        sceneParts = PoolScene.build(themeId).map { part ->
            ScenePart(uploadMesh(part.mesh), part.mat, part.wallSide)
        }
    }

    private fun deleteScene() {
        for (part in sceneParts) {
            val vao = intArrayOf(part.mesh.vao)
            GLES30.glDeleteVertexArrays(1, vao, 0)
            val bo = intArrayOf(part.mesh.vbo, part.mesh.ebo)
            GLES30.glDeleteBuffers(2, bo, 0)
        }
        sceneParts = emptyList()
    }

    private fun applyThemeIfNeeded(id: String?) {
        val spec = TableThemes.spec(id)
        if (spec.id == themeSpec.id) return
        themeSpec = spec
        sceneLights = PoolScene.lights(spec.id)
        deleteScene()
        val old = intArrayOf(texWood, texFloor, texRug, texEnv, texCloth, texFelt, texMaple)
        GLES30.glDeleteTextures(old.size, old, 0)
        uploadThemeTextures(spec)
        uploadScene(spec.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    private fun uploadMesh(data: MeshData): GlMesh {
        val ids = IntArray(3)
        GLES30.glGenVertexArrays(1, ids, 0)
        GLES30.glGenBuffers(1, ids, 1)
        GLES30.glGenBuffers(1, ids, 2)
        val vao = ids[0]; val vbo = ids[1]; val ebo = ids[2]
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.vertices.size * 4, FloatBuffer.wrap(data.vertices), GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, data.indices.size * 4, java.nio.IntBuffer.wrap(data.indices), GLES30.GL_STATIC_DRAW)
        val stride = 8 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 24)
        GLES30.glBindVertexArray(0)
        return GlMesh(vao, vbo, ebo, data.indices.size)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!ready) return
        val snap = latestSnapshot
        applyThemeIfNeeded(snap?.themeId)
        GLES30.glClearColor(themeSpec.clearColor[0], themeSpec.clearColor[1], themeSpec.clearColor[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        val now = System.nanoTime()
        val pose = camera.renderPose
        val aspect = viewW.toFloat() / viewH.coerceAtLeast(1).toFloat()
        val rc = snap?.replayCamera
        val cam = if (snap != null && snap.isReplay) {
            when {
                camera.replayManual -> PoolCamera.build(camera.renderReplayPose, aspect, camera.renderReplayTarget)
                rc != null -> PoolCamera.buildReplay(
                    rc.targetX, rc.targetZ, rc.yawDeg, rc.pitchDeg,
                    rc.distance * camera.replayZoom, aspect,
                )
                else -> PoolCamera.buildFrame(pose, camera.renderFirstPerson, snap, aspect, camera.renderOrbitTarget, camera.renderFpBack)
            }
        } else {
            PoolCamera.buildFrame(pose, camera.renderFirstPerson, snap, aspect, camera.renderOrbitTarget, camera.renderFpBack)
        }
        frameViewProj = cam.viewProj
        frameCamPos = cam.eye
        if (snap != null) {
            updatePocketTransitions(snap, now)
            updateSinkPhysics(now)
            updateShotAnim(snap, now)
        }

        // 1) 地面与地毯
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        litProg.use()
        bindLitFrame(cam)
        drawArenaBase(cam)

        // 2) 球台投在地面/地毯上的阴影与桌腿脚垫阴影（先画，台身随后覆盖内部）
        if (snap != null) {
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            drawGroundShadows(cam)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        }

        // 2.5) 房间墙面与主题布景（吧台、座椅、霓虹、球杆架等）；依附当前朝向镜头内侧的墙面
        litProg.use()
        bindLitFrame(cam)
        drawRoom(cam)

        // 3) 桌腿/裙板/台呢
        litProg.use()
        bindLitFrame(cam)
        drawTableBody()

        // 4) 台呢上的球影、球杆影（在球/库边/木框之前叠在台呢上，避开深度精度问题）
        if (snap != null) {
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            drawFeltShadows(cam, snap, now)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        }

        // 5) 木框顶轨/巧粉/库边/袋口/瞄点（覆盖溢出到台面边缘的阴影）
        litProg.use()
        bindLitFrame(cam)
        drawTableTrim()
        drawPocketsAndSights()

        // 6) 球、球杆与瞄准辅助线
        if (snap != null) {
            drawBallsOpaque(snap, now)
            // 球体使用独立着色器，画完球后切回通用 lit 程序继续画球杆
            litProg.use()
            bindLitFrame(cam)
            drawCueIfNeeded(snap, now)
            drawBlendPass(cam, snap, now)
        }
        drawVignette()

        if (!firstFrameReported) {
            firstFrameReported = true
            onFirstFrame?.invoke()
        }
        val needsMore = cueAnim != null || hasActiveSinkAnimation(now)
        if (needsMore) requestRender?.invoke()
    }

    // ------------------------------------------------------------ 每帧光照

    private fun bindLitFrame(cam: CameraMatrices) {
        litProg.setMat4("uViewProj", cam.viewProj)
        litProg.setVec3("uCamPos", cam.eye.x, cam.eye.y, cam.eye.z)
        // 单个大平面顶灯（宽 1.32m × 深 0.48m，离台面约 1.36m）：统一光源，投下单一柔和阴影
        litProg.setVec3("uL0", 0f, 1.36f, 0f)
        litProg.setVec3("uLightColor", themeSpec.lightColor[0], themeSpec.lightColor[1], themeSpec.lightColor[2])
        litProg.setInt("uTex", 0)
        litProg.setInt("uNormalTex", 2)
        litProg.setInt("uCutMask", 3)
        litProg.setVec4(
            "uCutRect",
            PoolMeshes.POCKET_CUT_MIN_X, PoolMeshes.POCKET_CUT_MIN_Z,
            PoolMeshes.POCKET_CUT_MAX_X - PoolMeshes.POCKET_CUT_MIN_X,
            PoolMeshes.POCKET_CUT_MAX_Z - PoolMeshes.POCKET_CUT_MIN_Z,
        )
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texPocketCut)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        // 主题局部真实光源：壁灯/霓虹/落地灯；依附墙面的灯在该墙被隐藏时一起关闭
        val pos = FloatArray(12)
        val col = FloatArray(12)
        val range = FloatArray(4)
        var n = 0
        for (l in sceneLights) {
            if (n >= 4) break
            if (l.wallSide >= 0 && !wallVisible(l.wallSide, cam.eye)) continue
            pos[n * 3] = l.x; pos[n * 3 + 1] = l.y; pos[n * 3 + 2] = l.z
            col[n * 3] = l.r * l.intensity; col[n * 3 + 1] = l.g * l.intensity; col[n * 3 + 2] = l.b * l.intensity
            range[n] = l.range
            n++
        }
        litProg.setInt("uPLCount", n)
        if (n > 0) {
            litProg.setVec3Array("uPLPos", pos)
            litProg.setVec3Array("uPLColor", col)
            litProg.setFloatArray("uPLRange", range)
        }
    }

    private fun wallVisible(side: Int, eye: Vec3): Boolean = when (side) {
        PoolScene.SIDE_PX -> eye.x < PoolScene.HALF_X - 0.12f
        PoolScene.SIDE_NX -> eye.x > -PoolScene.HALF_X + 0.12f
        PoolScene.SIDE_PZ -> eye.z < PoolScene.HALF_Z - 0.12f
        PoolScene.SIDE_NZ -> eye.z > -PoolScene.HALF_Z + 0.12f
        else -> true
    }

    private fun drawMesh(
        mesh: GlMesh,
        model: FloatArray,
        tex: Int = 0,
        useTex: Boolean = false,
        tintR: Float = 1f, tintG: Float = 1f, tintB: Float = 1f,
        spec: Float = 0f,
        shininess: Float = 32f,
        uvScaleU: Float = 1f, uvScaleV: Float = 1f,
        rimR: Float = 0f, rimG: Float = 0f, rimB: Float = 0f, rim: Float = 0f,
        emissiveR: Float = 0f, emissiveG: Float = 0f, emissiveB: Float = 0f,
        alpha: Float = 1f,
        env: Float = 0f,
        metal: Float = 0f,
        coat: Float = 0f,
        fog: Float = 0f,
        normalTex: Int = 0,
        bump: Float = 0f,
        nrmScaleU: Float = 1f,
        nrmScaleV: Float = 1f,
        sheen: Float = 0f,
        sheenPower: Float = 3f,
        sheenR: Float = 0f,
        sheenG: Float = 0f,
        sheenB: Float = 0f,
        cutPocket: Boolean = false,
    ) {
        if (useTex && tex != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        }
        val useBump = normalTex != 0 && bump > 0.001f
        if (useBump) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, normalTex)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        }
        litProg.setFloat("uBump", if (useBump) bump else 0f)
        litProg.setVec2("uNormalScale", nrmScaleU, nrmScaleV)
        litProg.setFloat("uSheen", sheen)
        litProg.setFloat("uSheenPower", sheenPower)
        litProg.setVec3("uSheenColor", sheenR, sheenG, sheenB)
        litProg.setMat4("uModel", model)
        litProg.setFloat("uUseTex", if (useTex) 1f else 0f)
        litProg.setVec2("uUvScale", uvScaleU, uvScaleV)
        litProg.setVec4("uTint", tintR, tintG, tintB, 1f)
        litProg.setFloat("uAlpha", alpha)
        litProg.setFloat("uSpec", spec)
        litProg.setFloat("uShininess", shininess)
        litProg.setFloat("uEnv", env)
        litProg.setFloat("uMetal", metal)
        litProg.setFloat("uCoat", coat)
        litProg.setFloat("uFog", fog)
        litProg.setVec3("uRimColor", rimR, rimG, rimB)
        litProg.setFloat("uRim", rim)
        litProg.setVec3("uEmissive", emissiveR, emissiveG, emissiveB)
        litProg.setFloat("uUseCut", if (cutPocket) 1f else 0f)
        GLES30.glBindVertexArray(mesh.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    // ------------------------------------------------------------ 场景

    /** 地面与地毯（最先绘制，作为所有地面阴影的底层）。 */
    private fun drawArenaBase(cam: CameraMatrices) {
        val floorModel = mul(t(0f, PoolSpec.FLOOR_Y.toFloat(), 0f), s(7f, 1f, 7f))
        drawMesh(
            plane, floorModel, tex = texFloor, useTex = true,
            tintR = themeSpec.floorTint[0], tintG = themeSpec.floorTint[1], tintB = themeSpec.floorTint[2],
            spec = 0.34f, shininess = 30f, uvScaleU = 9f, uvScaleV = 9f,
            env = 0.52f, coat = 0.28f, fog = 1f,
        )
        val rugModel = mul(t(0f, PoolSpec.FLOOR_Y.toFloat() + 0.004f, 0f), s(2.55f, 1f, 1.75f))
        drawMesh(
            plane, rugModel, tex = texRug, useTex = true,
            tintR = themeSpec.rugTint[0], tintG = themeSpec.rugTint[1], tintB = themeSpec.rugTint[2],
            spec = 0.06f, shininess = 10f, env = 0.02f,
        )
    }

    /** 主题房间布景：自动跳过位于相机身后的墙面及其挂载物，形成可环绕观察的剖面房间。 */
    private fun drawRoom(cam: CameraMatrices) {
        val eye = cam.eye
        val identity = GlMath.identity()
        for (part in sceneParts) {
            if (part.side >= 0 && !wallVisible(part.side, eye)) continue
            val m = part.mat
            val texId = when (m.tex) {
                SceneTex.WOOD -> texWood
                SceneTex.MAPLE -> texMaple
                else -> 0
            }
            val normalId = when (m.tex) {
                SceneTex.WOOD -> texWoodN
                SceneTex.MAPLE -> texMapleN
                else -> 0
            }
            drawMesh(
                part.mesh, identity,
                tex = texId, useTex = m.tex != SceneTex.NONE,
                tintR = m.r, tintG = m.g, tintB = m.b,
                spec = m.spec, shininess = m.shininess, env = m.env, coat = m.coat, metal = m.metal,
                emissiveR = m.emR, emissiveG = m.emG, emissiveB = m.emB,
                fog = m.fog,
                normalTex = normalId,
                bump = if (normalId != 0) m.bump else 0f,
            )
        }
    }

    /** 桌腿、底板、裙板与台呢（画在地面阴影之上）。 */
    private fun drawTableBody() {
        val legX = 1.32f
        val legZ = 0.685f
        val legY = -0.485f
        val capY = -0.196f
        val footY = PoolSpec.FLOOR_Y.toFloat() + 0.035f
        for (sx in intArrayOf(-1, 1)) {
            for (sz in intArrayOf(-1, 1)) {
                val lx = legX * sx
                val lz = legZ * sz
                drawMesh(cubeLeg, t(lx, legY, lz), tex = texWood, useTex = true, tintR = 0.84f, tintG = 0.78f, tintB = 0.73f,
                    spec = 0.56f, shininess = 28f, env = 0.50f, coat = 0.38f,
                    normalTex = texWoodN, bump = 0.50f)
                drawMesh(cubeLegCap, t(lx, capY, lz), tex = texWood, useTex = true, tintR = 0.90f, tintG = 0.83f, tintB = 0.77f,
                    spec = 0.60f, shininess = 30f, env = 0.54f, coat = 0.42f,
                    normalTex = texWoodN, bump = 0.52f)
                drawMesh(cubeLegFoot, t(lx, footY, lz), tex = texWood, useTex = true, tintR = 0.78f, tintG = 0.72f, tintB = 0.67f,
                    spec = 0.54f, shininess = 28f, env = 0.46f, coat = 0.34f,
                    normalTex = texWoodN, bump = 0.50f)
            }
        }
        drawMesh(cubeDeck, t(0f, -0.032f, 0f), tex = texWood, useTex = true, tintR = 0.62f, tintG = 0.55f, tintB = 0.50f,
            spec = 0.30f, shininess = 20f, env = 0.28f, coat = 0.18f,
            normalTex = texWoodN, bump = 0.36f, cutPocket = true)
        for (sz in intArrayOf(-1, 1)) {
            drawMesh(cubeApronLong, t(0f, -0.095f, 0.76f * sz), tex = texWood, useTex = true, tintR = 0.84f, tintG = 0.76f, tintB = 0.70f,
                spec = 0.58f, shininess = 28f, env = 0.52f, coat = 0.40f,
                normalTex = texWoodN, bump = 0.52f)
        }
        for (sx in intArrayOf(-1, 1)) {
            drawMesh(cubeApronEnd, t(1.395f * sx, -0.095f, 0f), tex = texWood, useTex = true, tintR = 0.84f, tintG = 0.76f, tintB = 0.70f,
                spec = 0.58f, shininess = 28f, env = 0.52f, coat = 0.40f,
                normalTex = texWoodN, bump = 0.52f)
        }
        // 台呢：绒布微织纹法线 + 掠射绒光（velvet sheen）+ 细纤维贴图
        val feltModel = s(PoolSpec.VIS_L.toFloat(), 1f, PoolSpec.VIS_W.toFloat())
        drawMesh(plane, feltModel, tex = texFelt, useTex = true,
            tintR = themeSpec.feltTint[0], tintG = themeSpec.feltTint[1], tintB = themeSpec.feltTint[2],
            spec = 0.032f, shininess = 10f, env = 0.025f,
            normalTex = texFeltN, bump = 0.42f, nrmScaleU = 16f, nrmScaleV = 8f,
            sheen = 0.44f, sheenPower = 3.0f,
            sheenR = themeSpec.feltSheen[0], sheenG = themeSpec.feltSheen[1], sheenB = themeSpec.feltSheen[2],
            cutPocket = true)
    }

    /** 木框顶轨、巧粉、库边（画在台呢阴影之后，覆盖边缘阴影）。 */
    private fun drawTableTrim() {
        drawMesh(railsMesh, GlMath.identity(), tex = texWood, useTex = true, tintR = 0.97f, tintG = 0.88f, tintB = 0.81f,
            spec = 0.78f, shininess = 32f, env = 0.64f, coat = 0.56f,
            normalTex = texWoodN, bump = 0.60f, cutPocket = true)
        val chalkZ = PoolSpec.VIS_W.toFloat() + PoolSpec.RAIL_W.toFloat() * 0.56f
        val chalkModel = mul(
            mul(t(-0.22f, PoolSpec.RAIL_TOP.toFloat() + 0.0105f, chalkZ), GlMath.rotationY(0.52f)),
            GlMath.rotationX(-0.06f),
        )
        drawMesh(cubeChalk, chalkModel,
            tintR = themeSpec.chalkTint[0], tintG = themeSpec.chalkTint[1], tintB = themeSpec.chalkTint[2],
            spec = 0.16f, shininess = 12f, env = 0.10f, coat = 0.05f)
        // 库边与台呢使用同一套绒布材质参数：同色绒布贴图 + 同密度织纹法线 + 同强度掠射绒光
        drawMesh(cushions, GlMath.identity(), tex = texCloth, useTex = true,
            tintR = themeSpec.feltTint[0], tintG = themeSpec.feltTint[1], tintB = themeSpec.feltTint[2],
            spec = 0.032f, shininess = 10f, env = 0.025f,
            normalTex = texFeltN, bump = 0.42f, nrmScaleU = 8f, nrmScaleV = 8f,
            sheen = 0.44f, sheenPower = 3.0f,
            sheenR = themeSpec.feltSheen[0], sheenG = themeSpec.feltSheen[1], sheenB = themeSpec.feltSheen[2])
    }

    /**
     * 地面/地毯上的投影（调用时深度测试关闭、混合开启、深度写入关闭）：
     * 1) 极宽柔和环境遮蔽；2) 球台轮廓 SDF 半影大阴影；3) 四条桌腿脚垫的接触阴影。
     * 台身随后绘制会自然覆盖阴影内部，只留下台外的一圈真实投影。
     */
    private fun drawGroundShadows(cam: CameraMatrices) {
        unlitProg.use()
        unlitProg.setMat4("uViewProj", cam.viewProj)
        unlitProg.setInt("uTex", 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        val floorY = PoolSpec.FLOOR_Y.toFloat()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texShadowFloor)
        unlitProg.setVec4("uColor", 1f, 1f, 1f, 0.24f)
        drawUnlit(plane, mul(t(0f, floorY + 0.0081f, 0f), s(3.42f, 1f, 2.34f)))
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texShadowTable)
        unlitProg.setVec4("uColor", 1f, 1f, 1f, 0.64f)
        drawUnlit(plane, mul(t(0f, floorY + 0.0084f, 0f), s(1.95f, 1f, 1.30f)))
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texShadowFloor)
        unlitProg.setVec4("uColor", 1f, 1f, 1f, 0.40f)
        for (sx in intArrayOf(-1, 1)) {
            for (sz in intArrayOf(-1, 1)) {
                drawUnlit(plane, mul(t(1.32f * sx, floorY + 0.0088f, 0.685f * sz), s(0.25f, 1f, 0.22f)))
            }
        }
    }

    /**
     * 台呢上的阴影（调用时深度测试关闭、混合开启、深度写入关闭）：球体与球杆的投影。
     * 每颗球由三层构成：紧实接触核心、柔和环境晕、背离顶灯方向拉长的投影；
     * 球杆按高度与灯光位置投射向远离灯的方向，杆尾更远更虚。
     */
    private fun drawFeltShadows(cam: CameraMatrices, snap: PoolSnapshot, now: Long) {
        val r = PoolSpec.BALL_R.toFloat()
        unlitProg.use()
        unlitProg.setMat4("uViewProj", cam.viewProj)
        unlitProg.setInt("uTex", 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texShadowBall)
        val lightX = 0f
        val lightZ = 0f
        val lightY = 1.36f
        for (b in snap.balls) {
            if (b.pocketed) continue
            // 1) 轻而窄的环境遮蔽晕：只在球底边缘外留一圈很淡的柔影
            unlitProg.setVec4("uColor", 1f, 1f, 1f, 0.18f)
            val halo = 1.42f * r
            drawUnlit(plane, mul(t(b.x, 0.0015f, b.z), s(halo, 1f, halo)))
            // 2) 紧贴球底的接触核心：直径仅略大于球体，避免出现大黑圈
            unlitProg.setVec4("uColor", 1f, 1f, 1f, 0.82f)
            val core = 1.12f * r
            drawUnlit(plane, mul(t(b.x, 0.0018f, b.z), s(core, 1f, core)))
            // 3) 单个大平面顶灯的投影：影心沿远离灯心的方向轻微偏移，带大面光源的柔和椭圆
            val k = r / (lightY - r)
            val ox = (b.x - lightX) * k
            val oz = (b.z - lightZ) * k
            val offLen = hypot(ox, oz)
            if (offLen > 0.0005f) {
                val ang = atan2(oz, ox)
                val cx = b.x + ox * 0.65f
                val cz = b.z + oz * 0.65f
                val longHalf = 1.02f * r + offLen * 0.32f
                val shortHalf = 1.00f * r + offLen * 0.10f
                val sm = mul(mul(t(cx, 0.0014f, cz), GlMath.rotationY(-ang)), s(longHalf, 1f, shortHalf))
                unlitProg.setVec4("uColor", 1f, 1f, 1f, 0.16f)
                drawUnlit(plane, sm)
            }
        }
        // 球杆投影
        colorBuilder.clear()
        val cuePlacement = if (snap.aiming || cueAnim != null) currentCuePlacement(snap, now) else null
        if (cuePlacement != null) appendCueShadow(colorBuilder, cuePlacement)
        if (colorBuilder.count > 0) drawColorMesh(cam, colorBuilder)
    }

    private fun drawPocketsAndSights() {
        // 真实开孔内的袋兜：木框位置的内壁用原木纹贴图，台呢侧内壁与袋底用深色网篮纹理。
        // 无任何皮革圆环/黄铜圈/黑色包边。
        drawMesh(pocketWoodBevel, GlMath.identity(), tex = texWood, useTex = true,
            tintR = 0.98f, tintG = 0.88f, tintB = 0.77f,
            spec = 0.40f, shininess = 22f, env = 0.32f, coat = 0.22f,
            normalTex = texWoodN, bump = 0.55f,
            emissiveR = 0.070f, emissiveG = 0.051f, emissiveB = 0.034f)
        drawMesh(pocketWoodWalls, GlMath.identity(), tex = texWood, useTex = true,
            tintR = 0.90f, tintG = 0.79f, tintB = 0.68f,
            spec = 0.34f, shininess = 20f, env = 0.30f, coat = 0.22f,
            normalTex = texWoodN, bump = 0.44f,
            emissiveR = 0.060f, emissiveG = 0.042f, emissiveB = 0.028f)
        drawMesh(pocketDarkWalls, GlMath.identity(), tex = texPocketInner, useTex = true,
            tintR = 0.92f, tintG = 0.85f, tintB = 0.77f,
            spec = 0.14f, shininess = 16f, env = 0.10f,
            emissiveR = 0.038f, emissiveG = 0.030f, emissiveB = 0.022f)
        drawMesh(pocketFloor, GlMath.identity(), tex = texPocketInner, useTex = true,
            tintR = 0.98f, tintG = 0.90f, tintB = 0.81f,
            spec = 0.18f, shininess = 18f, env = 0.14f,
            emissiveR = 0.048f, emissiveG = 0.038f, emissiveB = 0.028f)
        // 木框上的珍珠贝菱形瞄点
        val rot45 = GlMath.rotationY((45.0 * Math.PI / 180.0).toFloat())
        val diamondY = PoolSpec.RAIL_TOP.toFloat() + 0.0004f
        val railZ = PoolSpec.VIS_W.toFloat() + PoolSpec.RAIL_W.toFloat() * 0.5f
        val railX = PoolSpec.VIS_L.toFloat() + PoolSpec.RAIL_W.toFloat() * 0.5f
        val xs = floatArrayOf(-0.9525f, -0.635f, -0.3175f, 0.3175f, 0.635f, 0.9525f)
        for (sz in intArrayOf(-1, 1)) {
            for (x in xs) {
                val m = mul(t(x, diamondY, railZ * sz), rot45)
                drawMesh(cubeDiamond, m, tintR = 0.94f, tintG = 0.92f, tintB = 0.84f,
                    spec = 0.9f, shininess = 44f, env = 0.85f, metal = 0.18f, coat = 0.55f)
            }
        }
        val zs = floatArrayOf(-0.3175f, 0f, 0.3175f)
        for (sx in intArrayOf(-1, 1)) {
            for (z in zs) {
                val m = mul(t(railX * sx, diamondY, z), rot45)
                drawMesh(cubeDiamond, m, tintR = 0.94f, tintG = 0.92f, tintB = 0.84f,
                    spec = 0.9f, shininess = 44f, env = 0.85f, metal = 0.18f, coat = 0.55f)
            }
        }
    }

    // ------------------------------------------------------------ 球与球杆

    /**
     * 专用球体光照：线性空间 PBR 风格。
     * 3 盏暖色顶灯按面光源多采样拉出真实高光斑；Fresnel 环境反射（暖色窗带 + 绿色台呢反光）；
     * 底部接触 AO 与邻近球接触 AO；ACES 影调映射 + gamma。
     */
    private fun drawBallMesh(
        model: FloatArray,
        tex: Int,
        tintR: Float, tintG: Float, tintB: Float,
        alpha: Float = 1f,
        neighborDirX: Float = 0f, neighborDirY: Float = -1f, neighborDirZ: Float = 0f,
        neighborAO: Float = 0f,
        neighborShade: Float = 1f,
    ) {
        ballProg.use()
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        ballProg.setInt("uTex", 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texEnv)
        ballProg.setInt("uEnvTex", 1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        ballProg.setMat4("uViewProj", frameViewProj)
        ballProg.setVec3("uCamPos", frameCamPos.x, frameCamPos.y, frameCamPos.z)
        ballProg.setVec3("uL0", 0f, 1.36f, 0f)
        ballProg.setVec3("uBallLight", themeSpec.ballLight[0], themeSpec.ballLight[1], themeSpec.ballLight[2])
        ballProg.setMat4("uModel", model)
        ballProg.setVec3("uTint", tintR, tintG, tintB)
        ballProg.setFloat("uAlpha", alpha)
        ballProg.setVec3("uNeighborDir", neighborDirX, neighborDirY, neighborDirZ)
        ballProg.setFloat("uNeighborAO", neighborAO)
        ballProg.setFloat("uNeighborShade", neighborShade)
        GLES30.glBindVertexArray(sphere.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, sphere.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    private var frameViewProj: FloatArray = GlMath.identity()
    private var frameCamPos: Vec3 = Vec3(0f, 3f, 4f)

    private fun drawBall(
        x: Float, y: Float, z: Float, qw: Float, qx: Float, qy: Float, qz: Float, id: Int,
        radius: Float = PoolSpec.BALL_R.toFloat(),
        neighborDirX: Float = 0f, neighborDirZ: Float = 0f, neighborAO: Float = 0f, neighborShade: Float = 1f,
    ) {
        val rot = GlMath.rotationQuat(qw, qx, qy, qz)
        val model = mul(mul(t(x, y, z), rot), s(radius, radius, radius))
        // 母球在线性空间略压暗，避免白球高光/暗部全部过曝成一片白，保留立体感与高光层次
        // 母球：略偏冷的白平衡抵消暖色顶灯，保持象牙白而非发黄/发灰
        val tr = if (id == 0) 0.72f else 1f
        val tg = if (id == 0) 0.76f else 1f
        val tb = if (id == 0) 0.93f else 1f
        drawBallMesh(
            model, ballTex[id], tr, tg, tb,
            neighborDirX = neighborDirX, neighborDirY = 0f, neighborDirZ = neighborDirZ,
            neighborAO = neighborAO, neighborShade = neighborShade,
        )
    }

    private fun drawBallsOpaque(snap: PoolSnapshot, now: Long) {
        val r = PoolSpec.BALL_R.toFloat()
        // 先画活动球；根据邻近球计算接触遮蔽方向与强度，让球堆缝隙和接触面更立体
        for (b in snap.balls) {
            if (b.pocketed || b.falling) continue
            var nx = 0f
            var nz = 0f
            var wsum = 0f
            var count = 0
            for (o in snap.balls) {
                if (o.pocketed || o.id == b.id) continue
                val dx = o.x - b.x
                val dz = o.z - b.z
                val d = hypot(dx, dz)
                if (d > 1e-4f && d < 2f * r + 0.052f) {
                    val w = (1f - (d - 2f * r) / 0.052f).coerceIn(0f, 1f)
                    nx += dx / d * w
                    nz += dz / d * w
                    wsum += w
                    count++
                }
            }
            val nlen = hypot(nx, nz)
            val dirX = if (nlen > 1e-4f) nx / nlen else 0f
            val dirZ = if (nlen > 1e-4f) nz / nlen else 0f
            val dirAmt = (nlen.coerceAtMost(1.8f) / 1.8f) * 0.50f + (wsum.coerceAtMost(2.2f) / 2.2f) * 0.10f
            val shade = 1f - (count * 0.03f).coerceAtMost(0.16f)
            drawBall(
                b.x, r, b.z, b.qw, b.qx, b.qy, b.qz, b.id,
                neighborDirX = dirX, neighborDirZ = dirZ, neighborAO = dirAmt, neighborShade = shade,
            )
        }
        for (id in 0 until 16) {
            if (!sinkActive[id]) continue
            val pi = sinkPocket[id]
            if (pi !in PoolSpec.pockets.indices) continue
            val b = snap.balls.firstOrNull { it.id == id }
            drawBall(sinkX[id], sinkY[id], sinkZ[id],
                b?.qw ?: 1f, b?.qx ?: 0f, b?.qy ?: 0f, b?.qz ?: 0f, id, r)
        }
    }

    private fun hasActiveSinkAnimation(now: Long): Boolean {
        for (id in 0 until 16) if (sinkActive[id]) return true
        return false
    }

    /** 袋内下落物理：重力 + 袋底反弹 + 收缩的袋壁碰撞 + 摩擦，停稳后静置在袋底（仍可透过洞口看到）。 */
    private fun stepSink(id: Int, dt: Float) {
        val pi = sinkPocket[id]
        if (pi !in PoolSpec.pockets.indices) { sinkActive[id] = false; return }
        val p = PoolSpec.pockets[pi]
        val px = p.captureX.toFloat(); val pz = p.captureZ.toFloat()
        val r = PoolSpec.BALL_R.toFloat()
        var x = sinkX[id]; var y = sinkY[id]; var z = sinkZ[id]
        var vx = sinkVx[id]; var vy = sinkVy[id]; var vz = sinkVz[id]
        vy -= 9.81f * dt
        // 空气/台呢边缘轻微阻力
        vx *= (1f - 0.35f * dt); vz *= (1f - 0.35f * dt)
        x += vx * dt; y += vy * dt; z += vz * dt
        // 袋兜杯壁：往下逐渐收窄
        val fallT = ((r - y) / (r + 0.0272f)).coerceIn(0f, 1f)
        val topR = p.captureRadius.toFloat() + 0.002f
        val wallR = lerp(topR, 0.034f, fallT)
        var dx = x - px; var dz = z - pz
        var dist = kotlin.math.hypot(dx.toDouble(), dz.toDouble()).toFloat()
        if (dist > wallR && dist > 1e-5f) {
            val nx = dx / dist; val nz = dz / dist
            x = px + nx * wallR; z = pz + nz * wallR
            val vn = vx * nx + vz * nz
            if (vn > 0f) {
                vx -= (1f + 0.36f) * vn * nx
                vz -= (1f + 0.36f) * vn * nz
            }
            vx *= 0.84f; vz *= 0.84f
        }
        sinkX[id] = x; sinkY[id] = y; sinkZ[id] = z
        sinkVx[id] = vx; sinkVy[id] = vy; sinkVz[id] = vz
        // 球沉入袋兜/网底以下（低于袋底网格）后不再绘制，视为完全消失在袋内
        if (y < -0.092f) {
            sinkActive[id] = false
            sinkPocket[id] = -1
        }
    }

    private fun updateSinkPhysics(now: Long) {
        val maxStep = 1f / 240f
        for (id in 0 until 16) {
            if (!sinkActive[id]) continue
            val last = sinkLastNanos[id]
            if (last <= 0L) { sinkLastNanos[id] = now; continue }
            var remaining = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
            sinkLastNanos[id] = now
            while (remaining > 1e-5f && sinkActive[id]) {
                val dt = kotlin.math.min(maxStep, remaining)
                stepSink(id, dt)
                remaining -= dt
            }
        }
    }

    private fun updatePocketTransitions(snap: PoolSnapshot, now: Long) {
        if (!pocketStateInit) {
            for (b in snap.balls) {
                prevPocketed[b.id] = b.pocketed || b.falling
                sinkActive[b.id] = false
                sinkPocket[b.id] = -1
            }
            pocketStateInit = true
            return
        }
        for (b in snap.balls) {
            val was = prevPocketed[b.id]
            val inPocket = b.pocketed || b.falling
            if (inPocket && !was && b.pocketIndex in PoolSpec.pockets.indices) {
                val r = PoolSpec.BALL_R.toFloat()
                sinkX[b.id] = b.x
                sinkY[b.id] = r
                sinkZ[b.id] = b.z
                // 入袋瞬间保留水平速度（限制上限避免穿壁弹飞）
                val sp = kotlin.math.hypot(b.vx.toDouble(), b.vz.toDouble()).toFloat()
                val k = if (sp > 2.6f) 2.6f / sp else 1f
                sinkVx[b.id] = b.vx * k
                sinkVy[b.id] = -0.05f
                sinkVz[b.id] = b.vz * k
                sinkPocket[b.id] = b.pocketIndex
                sinkActive[b.id] = true
                sinkLastNanos[b.id] = now
            }
            if (!inPocket) {
                sinkActive[b.id] = false
                sinkPocket[b.id] = -1
            }
            prevPocketed[b.id] = inPocket
        }
    }

    private fun updateShotAnim(snap: PoolSnapshot, now: Long) {
        if (snap.isReplay) {
            cueAnim = null
            return
        }
        if (lastShotSeq == -1) {
            lastShotSeq = snap.shotSeq
            return
        }
        if (snap.shotSeq > lastShotSeq) {
            lastShotSeq = snap.shotSeq
            cueAnim = CueAnim(
                startNanos = now,
                cueX = snap.shotCueX, cueZ = snap.shotCueZ,
                dirX = snap.shotDirX, dirZ = snap.shotDirZ,
                power = snap.shotPower, side = snap.shotSide, top = snap.shotTop,
            )
        } else if (snap.shotSeq < lastShotSeq) {
            lastShotSeq = snap.shotSeq
            cueAnim = null
        }
    }

    private data class CuePlacement(
        val cueX: Float,
        val cueZ: Float,
        val dirX: Float,
        val dirZ: Float,
        val gap: Float,
        val side: Float,
        val top: Float,
        val lift: Float,
        /** 杆身仰角（弧度）：杆尾抬高，让球杆越过库边/木框而不“切进”桌面。 */
        val elevation: Float,
    )

    /**
     * 计算瞄准时的俯仰角：从杆尖向后沿水平投影找最近离开木框内沿的位置，
     * 要求该处杆身高度高于木框顶面（若经过袋口铜圈则更高），至少 5.5°。
     * 普通台面中部击球只需 5.5°；贴库/贴袋击球会自动抬高杆尾（最多约 58°）。
     */
    private fun cueElevation(cueX: Float, cueZ: Float, dx: Float, dz: Float, gap: Float, side: Float, top: Float, lift: Float): Float {
        val r = PoolSpec.BALL_R.toFloat()
        val rx = -dz
        val rz = dx
        val tipX = cueX + rx * side * r - dx * (r + gap)
        val tipZ = cueZ + rz * side * r - dz * (r + gap)
        val tipY = r + top * r + lift
        val visL = PoolSpec.VIS_L.toFloat()
        val visW = PoolSpec.VIS_W.toFloat()
        var tEdge = Float.MAX_VALUE
        // 反向射线 P(t) = tip - dir * t，求离开木框内沿 |x|<=VIS_L, |z|<=VIS_W 的最小时刻
        if (dx > 1e-4f) {
            val t = (tipX + visL) / dx
            if (t > 0.001f) tEdge = min(tEdge, t)
        } else if (dx < -1e-4f) {
            val t = (visL - tipX) / (-dx)
            if (t > 0.001f) tEdge = min(tEdge, t)
        }
        if (dz > 1e-4f) {
            val t = (tipZ + visW) / dz
            if (t > 0.001f) tEdge = min(tEdge, t)
        } else if (dz < -1e-4f) {
            val t = (visW - tipZ) / (-dz)
            if (t > 0.001f) tEdge = min(tEdge, t)
        }
        val base = Math.toRadians(5.5).toFloat()
        if (tEdge == Float.MAX_VALUE || tEdge > CUE_LENGTH) return base
        val ex = tipX - dx * tEdge
        val ez = tipZ - dz * tEdge
        // 杆身半径约 7~14mm，这里按 11.5mm + 4.5mm 间隙估算
        var needY = 0.060f + 0.0115f + 0.0045f
        for (p in PoolSpec.pockets) {
            if (hypot(ex - p.x.toFloat(), ez - p.z.toFloat()) < 0.108f) {
                // 袋口铜圈/皮圈顶面约 0.0753m
                needY = max(needY, 0.0753f + 0.0115f + 0.0055f)
            }
        }
        val t = tEdge.coerceAtLeast(0.045f)
        val tanReq = ((needY - tipY) / t).coerceAtLeast(0f)
        val req = atan(tanReq.toDouble()).toFloat()
        return req.coerceIn(base, Math.toRadians(58.0).toFloat())
    }

    private fun makeCuePlacement(
        cueX: Float, cueZ: Float, dirX0: Float, dirZ0: Float,
        gap: Float, side0: Float, top0: Float, lift: Float,
    ): CuePlacement? {
        val len = hypot(dirX0, dirZ0)
        if (len < 1e-5f) return null
        val dx = dirX0 / len
        val dz = dirZ0 / len
        var side = side0
        var top = top0
        val off = hypot(side, top)
        if (off > 0.55f) {
            side *= 0.55f / off; top *= 0.55f / off
        }
        val elev = cueElevation(cueX, cueZ, dx, dz, gap, side, top, lift)
        return CuePlacement(cueX, cueZ, dx, dz, gap, side, top, lift, elev)
    }

    private fun aimGap(power: Float): Float = 0.008f + 0.030f * power.coerceIn(0f, 1f)

    /** 当前帧球杆姿态：瞄准时的静态拉杆，或出杆/收杆动画。 */
    private fun currentCuePlacement(snap: PoolSnapshot, now: Long): CuePlacement? {
        val anim = cueAnim
        if (anim != null) {
            val elapsed = (now - anim.startNanos) / 1_000_000_000f
            if (elapsed >= CUE_ANIM_SECONDS) {
                cueAnim = null
            } else {
                val pulled = aimGap(anim.power)
                var gap: Float
                var lift = 0f
                if (elapsed < CUE_CONTACT_SECONDS) {
                    val k = (elapsed / CUE_CONTACT_SECONDS).coerceIn(0f, 1f)
                    gap = lerp(pulled, 0.004f, k * k)
                } else {
                    val u = ((elapsed - CUE_CONTACT_SECONDS) / (CUE_ANIM_SECONDS - CUE_CONTACT_SECONDS)).coerceIn(0f, 1f)
                    gap = 0.004f + 0.30f * u.pow(1.35f)
                    lift = 0.09f * u
                }
                return makeCuePlacement(anim.cueX, anim.cueZ, anim.dirX, anim.dirZ, gap, anim.side, anim.top, lift)
            }
        }
        if (snap.aiming) {
            return makeCuePlacement(
                snap.cueX, snap.cueZ, snap.aimDirX, snap.aimDirZ,
                aimGap(snap.power), snap.sideTip, snap.topTip, 0f,
            )
        }
        return null
    }

    private fun drawCueIfNeeded(snap: PoolSnapshot, now: Long) {
        val p = currentCuePlacement(snap, now) ?: return
        val dx = p.dirX
        val dz = p.dirZ
        val rx = -dz
        val rz = dx
        val r = PoolSpec.BALL_R.toFloat()
        val offX = rx * p.side * r
        val offZ = rz * p.side * r
        val offY = p.top * r
        val tipX = p.cueX + offX - dx * (r + p.gap)
        val tipY = r + offY + p.lift
        val tipZ = p.cueZ + offZ - dz * (r + p.gap)
        val ce = cos(p.elevation)
        val se = sin(p.elevation)
        // 右手正交基：局部 +Z 由杆尾指向杆尖（朝前下方），+X 约向左，+Y 约向上
        val zAxis = Vec3(dx * ce, -se, dz * ce)
        val xAxis = GlMath.normalize(GlMath.cross(Vec3(0f, 1f, 0f), zAxis))
        val yAxis = GlMath.cross(zAxis, xAxis)
        val butt = Vec3(tipX - zAxis.x * CUE_LENGTH, tipY - zAxis.y * CUE_LENGTH, tipZ - zAxis.z * CUE_LENGTH)
        val basis = GlMath.basis(xAxis, yAxis, zAxis, butt)
        fun section(startZ: Float): FloatArray = GlMath.multiply(basis, GlMath.translation(0f, 0f, startZ))
        // 球杆关闭深度测试绘制：杆尾越过库边/木框时自然覆盖在木框之上，不再被木框几何切开造成穿模。
        // 同时开启背面剔除（圆台网格的外表面绕序在 GL 定义下为顺时针，故剔除 FRONT）：
        // 否则关闭深度测试后圆柱背面会覆盖受光的正面，导致球杆发黑。
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_FRONT)
        // 握把（深色亚麻缠线）
        drawMesh(cueGrip, section(0f),
            tintR = themeSpec.cueGrip[0], tintG = themeSpec.cueGrip[1], tintB = themeSpec.cueGrip[2],
            spec = 0.30f, shininess = 18f, env = 0.36f, coat = 0.12f)
        // 金属接牙环
        drawMesh(cueJoint, section(0.326f),
            tintR = themeSpec.cueJoint[0], tintG = themeSpec.cueJoint[1], tintB = themeSpec.cueJoint[2],
            spec = 0.95f, shininess = 44f, env = 1.0f, metal = 0.88f, coat = 0.5f)
        // 枫木前肢（为主题可调的木色 + 细顺纹 + 柔和半哑光清漆）
        drawMesh(cueShaft, section(0.34f), tex = texMaple, useTex = true,
            tintR = themeSpec.cueShaft[0], tintG = themeSpec.cueShaft[1], tintB = themeSpec.cueShaft[2],
            spec = 0.52f, shininess = 26f, env = 0.46f, coat = 0.42f,
            normalTex = texMapleN, bump = 0.30f)
        // 象牙白先角（真实长度约 28mm）
        drawMesh(cueFerrule, section(1.380f),
            tintR = themeSpec.cueFerrule[0], tintG = themeSpec.cueFerrule[1], tintB = themeSpec.cueFerrule[2],
            spec = 0.68f, shininess = 30f, env = 0.58f, coat = 0.58f)
        // 皮头（真实长度约 12mm，圆润收口）
        drawMesh(cueTip, section(1.408f),
            tintR = themeSpec.cueTip[0], tintG = themeSpec.cueTip[1], tintB = themeSpec.cueTip[2],
            spec = 0.24f, shininess = 22f, env = 0.18f, coat = 0.10f)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    // ------------------------------------------------------------ 半透明层

    /** 球与球杆之上的半透明层：瞄准辅助线（被球/库边遮挡）与自由球全息预览。 */
    private fun drawBlendPass(cam: CameraMatrices, snap: PoolSnapshot, now: Long) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)

        colorBuilder.clear()
        if (snap.aiming && snap.guide != null) appendGuide(colorBuilder, snap.guide)
        snap.ghostCue?.let { appendPlacementRing(colorBuilder, it) }
        if (colorBuilder.count > 0) drawColorMesh(cam, colorBuilder)

        val ghost = snap.ghostCue
        if (ghost != null) {
            val r = PoolSpec.BALL_R.toFloat()
            val model = mul(t(ghost.x, r, ghost.z), s(r, r, r))
            drawBallMesh(model, ballTex[0], 0.72f, 0.76f, 0.92f, alpha = 0.50f)
        }

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /** 全屏暗角：镜头暗角把视觉重心收拢到球台，同时压暗四周地板。 */
    private fun drawVignette() {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        vignetteProg.use()
        vignetteProg.setVec2("uResolution", viewW.toFloat(), viewH.toFloat())
        GLES30.glBindVertexArray(vignetteVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawUnlit(mesh: GlMesh, model: FloatArray) {
        unlitProg.setMat4("uModel", model)
        GLES30.glBindVertexArray(mesh.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun drawColorMesh(cam: CameraMatrices, cb: ColorBuilder) {
        colorProg.use()
        colorProg.setMat4("uViewProj", cam.viewProj)
        GLES30.glBindVertexArray(dynVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dynVbo)
        val buf = FloatBuffer.wrap(cb.data, 0, cb.count)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, cb.count * 4, buf, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, cb.count / 7)
        GLES30.glBindVertexArray(0)
    }

    // ------------------------------------------------------------ 球杆投影 / 辅助线 / 自由球标记

    /** 线段裁剪到台呢可玩矩形（Liang–Barsky），避免球杆阴影飘到台外半空。 */
    private fun clipSegment(
        x0: Float, z0: Float, x1: Float, z1: Float,
        minX: Float, maxX: Float, minZ: Float, maxZ: Float,
    ): FloatArray? {
        var t0 = 0f
        var t1 = 1f
        val dx = x1 - x0
        val dz = z1 - z0
        fun clip(p: Float, q: Float): Boolean {
            if (abs(p) < 1e-9f) return q >= 0f
            val r = q / p
            if (p < 0f) {
                if (r > t1) return false
                if (r > t0) t0 = r
            } else {
                if (r < t0) return false
                if (r < t1) t1 = r
            }
            return true
        }
        if (!clip(-dx, x0 - minX)) return null
        if (!clip(dx, maxX - x0)) return null
        if (!clip(-dz, z0 - minZ)) return null
        if (!clip(dz, maxZ - z0)) return null
        if (t0 > t1) return null
        return floatArrayOf(x0 + dx * t0, z0 + dz * t0, x0 + dx * t1, z0 + dz * t1)
    }

    /**
     * 球杆在台呢上的投影：球杆尾端抬高后，离顶灯越远的部分投影越向远离灯的方向偏移拉长；
     * 多层由宽到窄的柔边黑线叠出半影，Liang–Barsky 裁剪到台面内，不飘到台外。
     */
    private fun appendCueShadow(cb: ColorBuilder, p: CuePlacement) {
        val dx = p.dirX
        val dz = p.dirZ
        val rx = -dz
        val rz = dx
        val r = PoolSpec.BALL_R.toFloat()
        val offX = rx * p.side * r
        val offZ = rz * p.side * r
        val ce = cos(p.elevation)
        val se = sin(p.elevation)
        val tipX = p.cueX - dx * (r + p.gap) + offX
        val tipZ = p.cueZ - dz * (r + p.gap) + offZ
        val tipY = r + p.top * r + p.lift
        val footLen = CUE_LENGTH * ce

        // 单个大平面顶灯（中心 0,1.36,0）：只投下一条连续软影；
        // 灯面尺寸大，半影随杆身高度迅速变宽变虚，横向用多车道 alpha 渐变避免马赛克。
        val lightX = 0f
        val lightY = 1.36f
        val lightZ = 0f
        val steps = 26
        val t0 = 0.02f
        val t1 = 0.93f
        val lanes = floatArrayOf(-1f, -0.72f, -0.46f, -0.22f, 0f, 0.22f, 0.46f, 0.72f, 1f)
        val laneFalloff = floatArrayOf(0f, 0.10f, 0.30f, 0.64f, 1f, 0.64f, 0.30f, 0.10f, 0f)
        val maxX = PoolSpec.PLAY_L.toFloat() - 0.004f
        val maxZ = PoolSpec.PLAY_W.toFloat() - 0.004f

        fun cueRadiusAt(t: Float): Float = when {
            t < 0.30f -> lerp(0.0058f, 0.0130f, t / 0.30f)
            else -> lerp(0.0130f, 0.0148f, ((t - 0.30f) / 0.70f).coerceIn(0f, 1f))
        }
        fun shadowPointAndK(t: Float): Triple<Float, Float, Float> {
            val hx = tipX - dx * footLen * t
            val hz = tipZ - dz * footLen * t
            val hy = (tipY + se * CUE_LENGTH * t).coerceAtMost(lightY - 0.15f)
            val k = hy / (lightY - hy)
            return Triple(hx + (hx - lightX) * k, hz + (hz - lightZ) * k, k)
        }
        fun addSoftShadow(widthScale: Float, alpha: Float) {
            val pts = Array(steps + 1) { i ->
                val t = lerp(t0, t1, i.toFloat() / steps)
                val (x, z, k) = shadowPointAndK(t)
                val rad = cueRadiusAt(t)
                // 大平面灯的几何半影：约 0.46m 等效光源半径按高度比例投影 + 杆半径放大
                val halfW = (rad * (1f + k) + 0.46f * k) * widthScale
                Triple(x to z, halfW, k)
            }
            val col = floatArrayOf(0.0f, 0.010f, 0.008f)
            val y = 0.0014f
            for (i in 0 until steps) {
                val (c0, w0, _) = pts[i]
                val (c1, w1, _) = pts[i + 1]
                val mx = (c0.first + c1.first) * 0.5f
                val mz = (c0.second + c1.second) * 0.5f
                if (kotlin.math.abs(mx) > maxX || kotlin.math.abs(mz) > maxZ) continue
                var tx = c1.first - c0.first; var tz = c1.second - c0.second
                val l = hypot(tx, tz)
                if (l < 1e-5f) continue
                tx /= l; tz /= l
                val nx = -tz; val nz = tx
                for (k in 0 until lanes.size - 1) {
                    val f0 = lanes[k]; val f1 = lanes[k + 1]
                    val a0 = alpha * laneFalloff[k]; val a1 = alpha * laneFalloff[k + 1]
                    val x00 = c0.first + nx * w0 * f0; val z00 = c0.second + nz * w0 * f0
                    val x10 = c1.first + nx * w1 * f0; val z10 = c1.second + nz * w1 * f0
                    val x11 = c1.first + nx * w1 * f1; val z11 = c1.second + nz * w1 * f1
                    val x01 = c0.first + nx * w0 * f1; val z01 = c0.second + nz * w0 * f1
                    cb.vertex(x00, y, z00, floatArrayOf(col[0], col[1], col[2], a0))
                    cb.vertex(x10, y, z10, floatArrayOf(col[0], col[1], col[2], a0))
                    cb.vertex(x11, y, z11, floatArrayOf(col[0], col[1], col[2], a1))
                    cb.vertex(x00, y, z00, floatArrayOf(col[0], col[1], col[2], a0))
                    cb.vertex(x11, y, z11, floatArrayOf(col[0], col[1], col[2], a1))
                    cb.vertex(x01, y, z01, floatArrayOf(col[0], col[1], col[2], a1))
                }
            }
        }
        // 宽柔半影 + 较实的本影核心，单一光源叠出一条自然的软杆影
        addSoftShadow(1.0f, 0.20f)
        addSoftShadow(0.52f, 0.16f)
    }

    private fun appendGuide(cb: ColorBuilder, gs: GuideSnap) {
        val g = gs.guide
        val legal = gs.hitLegal
        val y = 0.0042f
        val r = PoolSpec.BALL_R.toFloat()
        val cueCol = if (legal) floatArrayOf(0.95f, 0.98f, 0.94f, 0.90f) else floatArrayOf(1f, 0.36f, 0.30f, 0.92f)
        val objCol = if (legal) floatArrayOf(1f, 0.82f, 0.42f, 0.95f) else floatArrayOf(1f, 0.42f, 0.34f, 0.88f)
        val defCol = if (legal) floatArrayOf(0.48f, 0.90f, 1f, 0.76f) else floatArrayOf(1f, 0.48f, 0.40f, 0.65f)
        val cueX = g.cueX.toFloat(); val cueZ = g.cueZ.toFloat()
        val dx = g.dirX.toFloat(); val dz = g.dirZ.toFloat()
        val total = hypot(g.endX - g.cueX, g.endZ - g.cueZ).toFloat()
        val stop = if (g.hitBallId != -1) (total - r * 0.98f).coerceAtLeast(0f) else total
        cb.dashedLine(cueX, cueZ, dx, dz, stop, y, 0.0064f, 0.036f, 0.024f, cueCol)

        if (g.hitBallId != -1) {
            val gx = g.ghostX.toFloat(); val gz = g.ghostZ.toFloat()
            cb.ring(gx, gz, r, 0.0052f, y, cueCol)
            val odx = g.objectDirX.toFloat(); val odz = g.objectDirZ.toFloat()
            val tx = gx + odx * 2f * r
            val tz = gz + odz * 2f * r
            var objLen = 0.52f
            if (g.predictedPocket in PoolSpec.pockets.indices) {
                val p = PoolSpec.pockets[g.predictedPocket]
                val d = hypot(p.captureX.toFloat() - tx, p.captureZ.toFloat() - tz) - PoolSpec.HOLE_R.toFloat() * 0.55f
                objLen = d.coerceIn(0.16f, 1.35f)
            }
            val ex = tx + odx * objLen
            val ez = tz + odz * objLen
            cb.line(tx, tz, ex, ez, y + 0.0002f, 0.0074f, objCol)
            val px = -odz; val pz = odx
            val back = 0.048f; val wing = 0.034f
            cb.line(ex, ez, ex - odx * back + px * wing, ez - odz * back + pz * wing, y + 0.0002f, 0.0062f, objCol)
            cb.line(ex, ez, ex - odx * back - px * wing, ez - odz * back - pz * wing, y + 0.0002f, 0.0062f, objCol)

            val tlen = hypot(g.cueDeflectX, g.cueDeflectZ).toFloat()
            if (tlen > 0.15f) {
                val tdx = (g.cueDeflectX / tlen).toFloat()
                val tdz = (g.cueDeflectZ / tlen).toFloat()
                val sx = gx + tdx * r * 1.12f
                val sz = gz + tdz * r * 1.12f
                cb.dashedLine(sx, sz, tdx, tdz, 0.30f, y, 0.0056f, 0.028f, 0.022f, defCol)
            }
        } else {
            val rx = g.railX.toFloat(); val rz = g.railZ.toFloat()
            cb.ring(rx, rz, 0.020f, 0.0042f, y, floatArrayOf(cueCol[0], cueCol[1], cueCol[2], 0.75f))
            val rdx = g.railDirX.toFloat(); val rdz = g.railDirZ.toFloat()
            val maxX = PoolSpec.PLAY_L.toFloat() - r
            val maxZ = PoolSpec.PLAY_W.toFloat() - r
            val sx = rx + rdx * 0.026f
            val sz = rz + rdz * 0.026f
            var tMax = 1.6f
            if (rdx > 1e-4f) tMax = min(tMax, (maxX - sx) / rdx)
            else if (rdx < -1e-4f) tMax = min(tMax, (-maxX - sx) / rdx)
            if (rdz > 1e-4f) tMax = min(tMax, (maxZ - sz) / rdz)
            else if (rdz < -1e-4f) tMax = min(tMax, (-maxZ - sz) / rdz)
            val len = (min(0.72f, tMax) - 0.01f).coerceAtLeast(0f)
            if (len > 0.03f) {
                cb.dashedLine(sx, sz, rdx, rdz, len, y, 0.0056f, 0.032f, 0.026f,
                    floatArrayOf(cueCol[0], cueCol[1], cueCol[2], 0.55f))
            }
        }
    }

    private fun appendPlacementRing(cb: ColorBuilder, ghost: GhostCueSnap) {
        val r = PoolSpec.BALL_R.toFloat()
        val col = if (ghost.valid) {
            floatArrayOf(1f, 0.82f, 0.40f, 0.95f)
        } else {
            floatArrayOf(1f, 0.32f, 0.26f, 0.95f)
        }
        cb.ring(ghost.x, ghost.z, r * 1.62f, 0.0058f, 0.0045f, col)
        val tickIn = r * 1.90f
        val tickOut = r * 2.28f
        for (k in 0 until 4) {
            val a = k * Math.PI * 0.5
            val c = cos(a).toFloat(); val sn = sin(a).toFloat()
            cb.line(ghost.x + c * tickIn, ghost.z + sn * tickIn, ghost.x + c * tickOut, ghost.z + sn * tickOut, 0.0045f, 0.0052f, col)
        }
    }

    // ------------------------------------------------------------ 小工具

    private fun t(x: Float, y: Float, z: Float): FloatArray = GlMath.translation(x, y, z)
    private fun s(x: Float, y: Float, z: Float): FloatArray = GlMath.scaling(x, y, z)
    private fun mul(a: FloatArray, b: FloatArray): FloatArray = GlMath.multiply(a, b)
    private fun lerp(a: Float, b: Float, k: Float): Float = a + (b - a) * k

    companion object {
        private const val CUE_LENGTH = 1.42f
        private const val CUE_CONTACT_SECONDS = 0.07f
        private const val CUE_ANIM_SECONDS = 0.52f

        private val BALL_FRAGMENT = """
            #version 300 es
            precision highp float;
            in vec3 vWorldPos;
            in vec3 vNormal;
            in vec2 vUv;
            uniform sampler2D uTex;
            uniform sampler2D uEnvTex;
            uniform vec3 uTint;
            uniform float uAlpha;
            uniform vec3 uCamPos;
            uniform vec3 uL0;
            uniform vec3 uBallLight;
            uniform vec3 uNeighborDir;
            uniform float uNeighborAO;
            uniform float uNeighborShade;
            out vec4 outColor;

            const float BALL_R = 0.028575;
            const float F0 = 0.06;

            vec3 aces(vec3 x) {
                const float a = 2.51;
                const float b = 0.03;
                const float c = 2.43;
                const float d = 0.59;
                const float e = 0.14;
                return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
            }

            // 真实球厅环境反射贴图（等距柱状投影，绕 +Y 轴，u=0.5 对准 -X 母球端/镜头侧）
            vec3 envBall(vec3 R) {
                float u = atan(R.z, -R.x) * 0.159154943 + 0.5;
                float v = acos(clamp(R.y, -1.0, 1.0)) * 0.318309886;
                vec3 e = texture(uEnvTex, vec2(u, v)).rgb;
                return pow(e, vec3(2.2));
            }

            void main() {
                vec3 N = normalize(vNormal);
                vec3 V = normalize(uCamPos - vWorldPos);
                float ndv = clamp(dot(N, V), 0.0, 1.0);
                vec3 R = reflect(-V, N);

                // sRGB 贴图 → 线性空间；最后 ACES + gamma，得到真实漆面球的对比度与色彩
                vec3 texCol = texture(uTex, vUv).rgb;
                vec3 albedo = pow(texCol, vec3(2.2)) * uTint;

                // 底部贴台接触 AO + 邻近球接触 AO
                float height = clamp((vWorldPos.y - BALL_R) / BALL_R, -1.0, 1.0);
                float bottomAO = smoothstep(-0.99, -0.30, height);
                float contactAO = mix(0.22, 1.0, bottomAO);
                float nFacing = smoothstep(-0.35, 0.85, dot(N, uNeighborDir));
                float neighborAO = (1.0 - uNeighborAO * nFacing) * uNeighborShade;
                float ao = contactAO * neighborAO;

                // 单个大平面顶灯：漫反射 + 宽阔柔和的面光源镜面反射
                vec3 toL = uL0 - vWorldPos;
                float ld2 = dot(toL, toL);
                vec3 L = toL * inversesqrt(max(ld2, 1e-6));
                float att = 1.0 / (0.50 + 0.62 * ld2);
                float ndl = max(dot(N, L), 0.0);
                vec3 directDiff = vec3(ndl * att * 3.0);
                float r0 = max(dot(R, L), 0.0);
                // 大平面灯等效宽高光：小热核 + 宽柔中光斑 + 大范围掠射光晕
                float core = pow(r0, 140.0);
                float mid = pow(r0, 20.0);
                float halo = pow(r0, 4.0);
                vec3 directSpec = vec3((core * 85.0 + mid * 32.0 + halo * 0.55) * att);

                float fresnel = F0 + (1.0 - F0) * pow(1.0 - ndv, 4.5);
                vec3 lightColor = uBallLight;
                // 底部与邻近球遮挡同样削弱直射光，让球体下半部与球堆接触面更暗、更立体
                float directOcc = mix(0.30, 1.0, bottomAO) * (1.0 - 0.45 * uNeighborAO * nFacing);
                vec3 directLight = directDiff * lightColor * 0.64 * directOcc;

                // 环境光：上方暖灰、下方带绿色台呢反弹
                float upN = N.y * 0.5 + 0.5;
                vec3 ambientIrr = mix(vec3(0.022, 0.070, 0.046), vec3(0.112, 0.106, 0.098), smoothstep(0.0, 0.92, upN));
                // 反射光源比漫反射更接近白色（真实灯罩高光在有色球面上依然是白色）
                vec3 specLight = mix(lightColor, vec3(1.0), 0.70);

                vec3 col = albedo * (directLight + ambientIrr * ao);
                col += fresnel * directSpec * specLight;
                col += envBall(R) * fresnel * 2.05;

                // 影调映射（ACES）后做 gamma 输出
                col = aces(col * 1.0);
                col = pow(col, vec3(1.0 / 2.2));
                outColor = vec4(col, uAlpha);
            }
        """.trimIndent()

        private val LIT_VERTEX = """
            #version 300 es
            uniform mat4 uViewProj;
            uniform mat4 uModel;
            in vec3 aPos;
            in vec3 aNormal;
            in vec2 aUv;
            out vec3 vWorldPos;
            out vec3 vNormal;
            out vec2 vUv;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNormal = mat3(uModel) * aNormal;
                vUv = aUv;
                gl_Position = uViewProj * wp;
            }
        """.trimIndent()

        private val LIT_FRAGMENT = """
            #version 300 es
            precision highp float;
            in vec3 vWorldPos;
            in vec3 vNormal;
            in vec2 vUv;
            uniform sampler2D uTex;
            uniform float uUseTex;
            uniform vec2 uUvScale;
            uniform vec4 uTint;
            uniform float uAlpha;
            uniform vec3 uCamPos;
            uniform vec3 uL0;
            uniform vec3 uLightColor;
            uniform float uSpec;
            uniform float uShininess;
            uniform float uEnv;
            uniform float uMetal;
            uniform float uCoat;
            uniform float uFog;
            uniform vec3 uEmissive;
            uniform vec3 uRimColor;
            uniform float uRim;
            uniform sampler2D uNormalTex;
            uniform sampler2D uCutMask;
            uniform vec4 uCutRect;
            uniform float uUseCut;
            uniform int uPLCount;
            uniform vec3 uPLPos[4];
            uniform vec3 uPLColor[4];
            uniform float uPLRange[4];
            uniform float uBump;
            uniform vec2 uNormalScale;
            uniform float uSheen;
            uniform float uSheenPower;
            uniform vec3 uSheenColor;
            out vec4 outColor;

            float specAt(vec3 N, vec3 L, vec3 V, float shin) {
                vec3 H = normalize(L + V);
                return pow(max(dot(N, H), 0.0), shin) * max(dot(N, L), 0.0);
            }

            // 程序化“台球厅”环境：暗色室内 + 顶部暖色柔光灯带
            vec3 envSample(vec3 d) {
                float up = clamp(d.y * 0.5 + 0.5, 0.0, 1.0);
                vec3 c = mix(vec3(0.018, 0.024, 0.028), vec3(0.085, 0.075, 0.060), smoothstep(0.08, 0.92, up));
                vec3 l0 = normalize(vec3(-0.42, 0.78, 0.30));
                vec3 l1 = normalize(vec3(0.44, 0.78, -0.30));
                vec3 l2 = normalize(vec3(0.02, 0.90, 0.16));
                float s0 = pow(max(dot(d, l0), 0.0), 11.0);
                float s1 = pow(max(dot(d, l1), 0.0), 11.0);
                float s2 = pow(max(dot(d, l2), 0.0), 22.0);
                c += vec3(1.0, 0.86, 0.66) * (s0 * 1.15 + s1 * 1.00 + s2 * 1.00);
                float band = pow(max(d.y, 0.0), 6.0) * (0.40 + 0.60 * (1.0 - abs(d.x) * 0.7));
                c += vec3(0.32, 0.26, 0.19) * band;
                // 台呢的绿色反光从下方弹回球体/木框底面
                c += vec3(0.045, 0.20, 0.13) * smoothstep(0.06, -0.65, d.y) * 0.60;
                return c;
            }

            void main() {
                if (uUseCut > 0.5) {
                    vec2 cuv = (vWorldPos.xz - uCutRect.xy) / uCutRect.zw;
                    if (cuv.x > 0.0 && cuv.x < 1.0 && cuv.y > 0.0 && cuv.y < 1.0) {
                        if (texture(uCutMask, cuv).a > 0.5) discard;
                    }
                }
                vec4 base = uTint;
                if (uUseTex > 0.5) {
                    vec4 tex = texture(uTex, vUv * uUvScale);
                    base.rgb *= tex.rgb;
                    base.a *= tex.a;
                }
                vec3 Ngeom = normalize(vNormal);
                vec3 N = Ngeom;
                float glossMul = 1.0;
                if (uBump > 0.001) {
                    // dFdx/dFdy 构造切线空间：法线贴图的 RGB 为切线空间法线，A 为光泽变化
                    vec2 nUv = vUv * uNormalScale;
                    vec3 dp1 = dFdx(vWorldPos);
                    vec3 dp2 = dFdy(vWorldPos);
                    vec2 duv1 = dFdx(nUv);
                    vec2 duv2 = dFdy(nUv);
                    vec3 dp2perp = cross(dp2, Ngeom);
                    vec3 dp1perp = cross(Ngeom, dp1);
                    vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;
                    vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;
                    float invmax = inversesqrt(max(dot(T, T), dot(B, B)) + 1e-12);
                    T *= invmax;
                    B *= invmax;
                    vec4 nTex = texture(uNormalTex, nUv);
                    vec3 mapN = nTex.xyz * 2.0 - 1.0;
                    mapN.xy *= uBump;
                    N = normalize(T * mapN.x + B * mapN.y + Ngeom * mapN.z);
                    glossMul = 1.0;
                }
                vec3 V = normalize(uCamPos - vWorldPos);
                float ndv = max(dot(N, V), 0.0);

                // 单个大平面顶灯（中心 uL0，1.32m×0.48m）：3×3 面积采样平均，得到宽阔柔和的光池
                float diff = 0.0;
                float spAcc = 0.0;
                float spCoatAcc = 0.0;
                float spSoftAcc = 0.0;
                float softShin = max(uShininess * 0.24, 2.0);
                for (int ix = -1; ix <= 1; ix++) {
                    for (int iz = -1; iz <= 1; iz++) {
                        vec3 lp = uL0 + vec3(float(ix) * 0.66, 0.0, float(iz) * 0.24);
                        vec3 Lw = lp - vWorldPos;
                        float d2 = dot(Lw, Lw);
                        vec3 L = Lw * inversesqrt(max(d2, 1e-6));
                        float att = 1.0 / (0.55 + 0.68 * d2);
                        float ndl = max(dot(N, L), 0.0);
                        diff += ndl * att;
                        spAcc += specAt(N, L, V, uShininess) * att;
                        spCoatAcc += specAt(N, L, V, uShininess * 4.5) * att;
                        spSoftAcc += specAt(N, L, V, softShin) * att;
                    }
                }
                // 9 个采样点平均后乘 3（保持与旧三灯总光通量相近的曝光）
                float wLight = 3.0 / 9.0;
                diff *= wLight;
                float sp = spAcc * wLight * uSpec * glossMul;
                float spCoat = spCoatAcc * wLight * uCoat * glossMul;
                float spSoft = spSoftAcc * wLight * uCoat * glossMul * 0.16;

                // 半球环境光：顶部偏暖、底部偏冷暗
                vec3 hemi = mix(vec3(0.045, 0.055, 0.072), vec3(0.175, 0.160, 0.135), N.y * 0.5 + 0.5);
                vec3 col = base.rgb * (hemi + diff * uLightColor);
                col += (vec3(sp) + vec3(spCoat) + vec3(spSoft)) * uLightColor;

                // 冷色补光（模拟相机侧/球厅环境漫反射），让朝向镜头的球面与球杆更立体
                vec3 Lfill = normalize(vec3(-0.42, 0.38, 0.30));
                col += base.rgb * vec3(0.145, 0.165, 0.195) * max(dot(N, Lfill), 0.0);

                // 环境反射：介电材质菲涅尔 + 金属染色
                vec3 R = reflect(-V, N);
                vec3 env = envSample(R);
                float fres = pow(1.0 - ndv, 4.0);
                float f0 = mix(0.10, 0.88, uMetal);
                float envWeight = (f0 + (1.0 - f0) * fres) * uEnv;
                vec3 envCol = env * mix(vec3(1.0), base.rgb * 1.8 + 0.15, uMetal);
                col += envCol * envWeight * mix(1.0, glossMul, 0.55);

                // 绒布/台呢掠射绒光（velvet sheen）：掠射角越大、受光越强越明显
                if (uSheen > 0.001) {
                    float grazing = pow(1.0 - ndv, uSheenPower);
                    col += uSheenColor * grazing * uSheen * (0.55 + 0.45 * min(diff, 1.6));
                }

                // 细微轮廓光
                col += uRimColor * pow(1.0 - ndv, 3.0) * uRim;
                // 主题局部真实光源：壁灯/霓虹/吧台灯照亮墙面、家具与球台
                for (int li = 0; li < 4; li++) {
                    if (li >= uPLCount) break;
                    vec3 Lp = uPLPos[li] - vWorldPos;
                    float pd2 = dot(Lp, Lp);
                    float pd = sqrt(max(pd2, 1e-5));
                    float rng = max(uPLRange[li], 0.05);
                    float cut = 1.0 - smoothstep(rng * 0.62, rng, pd);
                    if (cut > 0.001) {
                        vec3 Ld = Lp / pd;
                        float nl = max(dot(N, Ld), 0.0);
                        float att = cut / (0.34 + 1.15 * pd2);
                        col += base.rgb * uPLColor[li] * (nl * att);
                        float lb = max(dot(N, normalize(Ld + V)), 0.0);
                        float lspec = pow(lb, max(uShininess, 4.0)) * att * uSpec * 1.4;
                        col += uPLColor[li] * lspec;
                    }
                }
                col += uEmissive;

                // 远处雾化到暗色背景
                float dist = length(vWorldPos - uCamPos);
                float fog = smoothstep(6.2, 13.5, dist) * uFog;
                col = mix(col, vec3(0.008, 0.016, 0.013), fog);

                // 轻微高光肩部压缩，避免过曝
                col = col / (1.0 + max(col - vec3(0.86), vec3(0.0)) * 0.55);
                outColor = vec4(col, base.a * uAlpha);
            }
        """.trimIndent()

        private val UNLIT_VERTEX = """
            #version 300 es
            uniform mat4 uViewProj;
            uniform mat4 uModel;
            in vec3 aPos;
            in vec2 aUv;
            out vec2 vUv;
            void main() {
                vUv = aUv;
                gl_Position = uViewProj * uModel * vec4(aPos, 1.0);
            }
        """.trimIndent()

        private val UNLIT_FRAGMENT = """
            #version 300 es
            precision mediump float;
            in vec2 vUv;
            uniform sampler2D uTex;
            uniform vec4 uColor;
            out vec4 outColor;
            void main() {
                outColor = texture(uTex, vUv) * uColor;
            }
        """.trimIndent()

        private val VIGNETTE_VERTEX = """
            #version 300 es
            void main() {
                vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
        """.trimIndent()

        private val VIGNETTE_FRAGMENT = """
            #version 300 es
            precision mediump float;
            uniform vec2 uResolution;
            out vec4 outColor;
            void main() {
                vec2 p = gl_FragCoord.xy / uResolution * 2.0 - 1.0;
                float r = length(vec2(p.x * 0.92, p.y * 0.64));
                float a = smoothstep(0.55, 1.22, r) * 0.56;
                outColor = vec4(0.004, 0.010, 0.008, clamp(a, 0.0, 0.60));
            }
        """.trimIndent()

        private val COLOR_VERTEX = """
            #version 300 es
            uniform mat4 uViewProj;
            in vec3 aPos;
            in vec4 aColor;
            out vec4 vColor;
            void main() {
                vColor = aColor;
                gl_Position = uViewProj * vec4(aPos, 1.0);
            }
        """.trimIndent()

        private val COLOR_FRAGMENT = """
            #version 300 es
            precision mediump float;
            in vec4 vColor;
            out vec4 outColor;
            void main() {
                outColor = vColor;
            }
        """.trimIndent()
    }
}
