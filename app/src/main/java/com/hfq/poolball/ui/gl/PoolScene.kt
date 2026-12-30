package com.hfq.poolball.ui.gl

import com.hfq.poolball.data.TableTheme
import kotlin.math.cos
import kotlin.math.sin

/** 场景材质贴图类型（最终映射到 PoolRenderer 的 GL 贴图）。 */
enum class SceneTex { NONE, WOOD, MAPLE }

/** 程序化场景材质：颜色/高光/环境反射/自发光等，直接喂给现有 lit shader。 */
data class SceneMat(
    val tex: SceneTex = SceneTex.NONE,
    val r: Float,
    val g: Float,
    val b: Float,
    val spec: Float = 0.08f,
    val shininess: Float = 24f,
    val env: Float = 0.12f,
    val coat: Float = 0f,
    val metal: Float = 0f,
    val emR: Float = 0f,
    val emG: Float = 0f,
    val emB: Float = 0f,
    val bump: Float = 0f,
    val fog: Float = 0.28f,
)

/** 主题场景的局部真实光源（壁灯/落地灯/霓虹），参与 lit 着色器的漫反射与高光。 */
data class SceneLight(
    val x: Float, val y: Float, val z: Float,
    val r: Float, val g: Float, val b: Float,
    val intensity: Float,
    val range: Float,
    /** 依附的墙面 id；该墙被隐藏（相机在其外侧）时此光源随之关闭；-1 表示始终点亮（落地灯）。 */
    val wallSide: Int = -1,
)

/** 一个已按材质/墙面可见性分组的场景批次。 */
data class ScenePartData(
    val mesh: MeshData,
    val mat: SceneMat,
    /** -1 = 始终可见；0..3 = 依附于 +X/-X/+Z/-Z 墙，随该墙一起显示/剔除。 */
    val wallSide: Int = -1,
)

/**
 * 四个主题各自的房间外壳与灯光（只保留地板、墙面与灯具，不再摆放其它家具道具）：
 * - 经典黑胡桃：暖木护墙板墙面 + 黄铜褶皱灯罩壁灯 + 两盏落地灯；
 * - 午夜蓝：深蓝墙面 + 蓝色霓虹灯带/圆环灯牌；
 * - 霓虹夜：暗紫墙面 + 巨型粉/青霓虹 8 号灯牌与霓虹灯带/菱形灯饰；
 * - 樱桃红：酒红墙面 + 琥珀壁灯。
 * 所有灯具同时作为 `SceneLight` 局部真实光源照亮墙面与球台。
 */
object PoolScene {
    const val HALF_X = 3.28f
    const val HALF_Z = 2.92f
    const val FLOOR_Y = -0.80f
    const val WALL_TOP = 2.30f

    const val SIDE_PX = 0   // +X 墙
    const val SIDE_NX = 1   // -X 墙
    const val SIDE_PZ = 2   // +Z 墙
    const val SIDE_NZ = 3   // -Z 墙

    fun build(themeId: String): List<ScenePartData> {
        val b = SceneBuilder()
        when (TableTheme.fromId(themeId)) {
            TableTheme.CLASSIC -> buildClassic(b)
            TableTheme.MIDNIGHT -> buildMidnight(b)
            TableTheme.NEON -> buildNeon(b)
            TableTheme.CHERRY -> buildCherry(b)
        }
        return b.build()
    }

    /** 每个主题的局部真实光源（最多 4 盏），位置与场景中的壁灯/落地灯/霓虹灯对应。 */
    fun lights(themeId: String): List<SceneLight> = when (TableTheme.fromId(themeId)) {
        TableTheme.CLASSIC -> listOf(
            SceneLight(HALF_X - 0.24f, 1.54f, -0.72f, 1.0f, 0.70f, 0.36f, 2.2f, 3.0f, SIDE_PX),
            SceneLight(HALF_X - 0.24f, 1.54f, 0.72f, 1.0f, 0.70f, 0.36f, 2.2f, 3.0f, SIDE_PX),
            SceneLight(-2.55f, 0.58f, 2.38f, 1.0f, 0.72f, 0.40f, 2.2f, 3.4f),
            SceneLight(-2.55f, 0.58f, -2.38f, 1.0f, 0.72f, 0.40f, 2.2f, 3.4f),
        )
        TableTheme.MIDNIGHT -> listOf(
            SceneLight(HALF_X - 0.28f, 1.67f, 0f, 0.20f, 0.55f, 1.0f, 3.0f, 4.0f, SIDE_PX),
            SceneLight(HALF_X - 0.22f, 0.35f, 0f, 0.14f, 0.40f, 1.0f, 1.8f, 3.2f, SIDE_PX),
            SceneLight(0.8f, 1.0f, HALF_Z - 0.32f, 0.15f, 0.45f, 1.0f, 1.8f, 3.4f, SIDE_PZ),
            SceneLight(0.8f, 1.0f, -HALF_Z + 0.32f, 0.15f, 0.45f, 1.0f, 1.8f, 3.4f, SIDE_NZ),
        )
        TableTheme.NEON -> listOf(
            SceneLight(HALF_X - 0.30f, 1.58f, 0f, 1.0f, 0.12f, 0.72f, 3.2f, 4.2f, SIDE_PX),
            SceneLight(HALF_X - 0.30f, 1.13f, 0f, 0.10f, 0.82f, 1.0f, 2.8f, 3.8f, SIDE_PX),
            SceneLight(-0.8f, 1.45f, HALF_Z - 0.30f, 1.0f, 0.12f, 0.72f, 1.8f, 3.2f, SIDE_PZ),
            SceneLight(0.8f, 1.45f, -HALF_Z + 0.30f, 0.10f, 0.82f, 1.0f, 1.8f, 3.2f, SIDE_NZ),
        )
        TableTheme.CHERRY -> listOf(
            SceneLight(HALF_X - 0.24f, 1.54f, -0.68f, 1.0f, 0.62f, 0.28f, 2.2f, 3.0f, SIDE_PX),
            SceneLight(HALF_X - 0.24f, 1.54f, 0.68f, 1.0f, 0.62f, 0.28f, 2.2f, 3.0f, SIDE_PX),
            SceneLight(1.55f, 1.52f, HALF_Z - 0.24f, 1.0f, 0.62f, 0.28f, 2.0f, 3.0f, SIDE_PZ),
            SceneLight(-1.55f, 1.52f, -HALF_Z + 0.24f, 1.0f, 0.62f, 0.28f, 2.0f, 3.0f, SIDE_NZ),
        )
    }

    // ------------------------------------------------------------ 几何构造

    private class SceneBuilder {
        private val groups = LinkedHashMap<Pair<SceneMat, Int>, MeshBuilder>()

        private fun mb(mat: SceneMat, side: Int): MeshBuilder = groups.getOrPut(mat to side) { MeshBuilder() }

        private fun append(target: MeshBuilder, src: MeshData, m: FloatArray) {
            val base = target.vertexCount
            val v = src.vertices
            var i = 0
            while (i < v.size) {
                val x = v[i]; val y = v[i + 1]; val z = v[i + 2]
                val nx = v[i + 3]; val ny = v[i + 4]; val nz = v[i + 5]
                target.addVertex(
                    m[0] * x + m[4] * y + m[8] * z + m[12],
                    m[1] * x + m[5] * y + m[9] * z + m[13],
                    m[2] * x + m[6] * y + m[10] * z + m[14],
                    m[0] * nx + m[4] * ny + m[8] * nz,
                    m[1] * nx + m[5] * ny + m[9] * nz,
                    m[2] * nx + m[6] * ny + m[10] * nz,
                    v[i + 6], v[i + 7],
                )
                i += 8
            }
            val idx = src.indices
            var k = 0
            while (k < idx.size) {
                target.addTri(base + idx[k], base + idx[k + 1], base + idx[k + 2])
                k += 3
            }
        }

        fun box(
            mat: SceneMat, cx: Float, cy: Float, cz: Float,
            hx: Float, hy: Float, hz: Float,
            rotX: Float = 0f, rotY: Float = 0f, rotZ: Float = 0f,
            bevel: Float = 0.006f, side: Int = -1,
        ) {
            val src = PoolMeshes.beveledBox(hx, hy, hz, bevel.coerceAtMost(minOf(hx, hy, hz) * 0.45f))
            var m = GlMath.rotationY(rotY)
            if (rotX != 0f) m = GlMath.multiply(m, GlMath.rotationX(rotX))
            if (rotZ != 0f) m = GlMath.multiply(m, GlMath.rotationZ(rotZ))
            m = GlMath.multiply(GlMath.translation(cx, cy, cz), m)
            append(mb(mat, side), src, m)
        }

        /** 竖直圆柱（轴向 Y，中心在 cy，高 h）。 */
        fun cyl(
            mat: SceneMat, cx: Float, cy: Float, cz: Float,
            r: Float, h: Float, rTop: Float = r, seg: Int = 12, side: Int = -1,
        ) {
            val src = PoolMeshes.taperedCylinder(r, rTop, h, seg, true, true)
            val m = GlMath.multiply(GlMath.translation(cx, cy - h * 0.5f, cz), GlMath.rotationX((-Math.PI / 2.0).toFloat()))
            append(mb(mat, side), src, m)
        }

        /** 实心球（灯泡/顶饰）。 */
        fun sphere(
            mat: SceneMat, cx: Float, cy: Float, cz: Float, r: Float,
            side: Int = -1,
        ) {
            val src = PoolMeshes.sphere(16, 10)
            val m = GlMath.multiply(
                GlMath.translation(cx, cy, cz),
                GlMath.scaling(r, r, r),
            )
            append(mb(mat, side), src, m)
        }

        /** 竖立在 YZ 平面的圆环灯管（面向 -X/+X 墙面）。 */
        fun torusYZ(
            mat: SceneMat, cx: Float, cy: Float, cz: Float,
            majorR: Float, tubeR: Float, segU: Int = 28, segV: Int = 7, side: Int = -1,
        ) {
            val mb = mb(mat, side)
            val base = mb.vertexCount
            for (iu in 0..segU) {
                val u = 2.0 * Math.PI * iu / segU
                val cu = cos(u).toFloat(); val su = sin(u).toFloat()
                for (iv in 0..segV) {
                    val v = 2.0 * Math.PI * iv / segV
                    val cv = cos(v).toFloat(); val sv = sin(v).toFloat()
                    val rr = majorR + tubeR * sv
                    val px = cx + tubeR * cv
                    val py = cy + rr * cu
                    val pz = cz + rr * su
                    mb.addVertex(px, py, pz, cv, sv * cu, sv * su, iu.toFloat() / segU, iv.toFloat() / segV)
                }
            }
            val stride = segV + 1
            for (iu in 0 until segU) {
                for (iv in 0 until segV) {
                    val a = base + iu * stride + iv
                    val bb = base + (iu + 1) * stride + iv
                    val c = base + (iu + 1) * stride + iv + 1
                    val d = base + iu * stride + iv + 1
                    mb.addQuad(a, bb, c, d)
                }
            }
        }

        /** 贴着某面墙向内凸出的盒子（lat 沿墙面水平方向，y 为高度）。 */
        fun wallEl(
            mat: SceneMat, side: Int, lat: Float, latHalf: Float,
            yCenter: Float, halfY: Float, depth: Float, bevel: Float = 0.004f,
        ) {
            when (side) {
                SIDE_PX -> box(mat, HALF_X - depth * 0.5f, yCenter, lat, depth * 0.5f, halfY, latHalf, bevel = bevel, side = side)
                SIDE_NX -> box(mat, -HALF_X + depth * 0.5f, yCenter, lat, depth * 0.5f, halfY, latHalf, bevel = bevel, side = side)
                SIDE_PZ -> box(mat, lat, yCenter, HALF_Z - depth * 0.5f, latHalf, halfY, depth * 0.5f, bevel = bevel, side = side)
                SIDE_NZ -> box(mat, lat, yCenter, -HALF_Z + depth * 0.5f, latHalf, halfY, depth * 0.5f, bevel = bevel, side = side)
            }
        }

        fun wallSurface(mat: SceneMat, side: Int) {
            val midY = (FLOOR_Y + WALL_TOP) * 0.5f
            val halfY = (WALL_TOP - FLOOR_Y) * 0.5f
            when (side) {
                SIDE_PX -> box(mat, HALF_X + 0.05f, midY, 0f, 0.05f, halfY, HALF_Z + 0.10f, bevel = 0.002f, side = side)
                SIDE_NX -> box(mat, -HALF_X - 0.05f, midY, 0f, 0.05f, halfY, HALF_Z + 0.10f, bevel = 0.002f, side = side)
                SIDE_PZ -> box(mat, 0f, midY, HALF_Z + 0.05f, HALF_X + 0.10f, halfY, 0.05f, bevel = 0.002f, side = side)
                SIDE_NZ -> box(mat, 0f, midY, -HALF_Z - 0.05f, HALF_X + 0.10f, halfY, 0.05f, bevel = 0.002f, side = side)
            }
        }

        fun wallXZ(side: Int, lat: Float, inward: Float): Pair<Float, Float> = when (side) {
            SIDE_PX -> (HALF_X - inward) to lat
            SIDE_NX -> (-HALF_X + inward) to lat
            SIDE_PZ -> lat to (HALF_Z - inward)
            SIDE_NZ -> lat to (-HALF_Z + inward)
            else -> lat to 0f
        }

        fun build(): List<ScenePartData> = groups.map { (key, mb) ->
            ScenePartData(mb.build(), key.first, key.second)
        }
    }

    // ------------------------------------------------------------ 墙面外壳与灯具

    private fun buildRoomShell(
        b: SceneBuilder,
        wallMat: SceneMat,
        wainscotMat: SceneMat,
        trimMat: SceneMat,
        coveMat: SceneMat? = null,
    ) {
        val wainTop = 0.15f
        val wainBottom = FLOOR_Y
        val wainCenter = (wainTop + wainBottom) * 0.5f
        val wainHalf = (wainTop - wainBottom) * 0.5f
        for (side in 0..3) {
            b.wallSurface(wallMat, side)
            val wallLen = if (side <= 1) HALF_Z else HALF_X
            b.wallEl(wainscotMat, side, 0f, wallLen - 0.02f, wainCenter, wainHalf, 0.028f, 0.003f)
            b.wallEl(trimMat, side, 0f, wallLen - 0.01f, wainTop + 0.025f, 0.03f, 0.050f, 0.006f)
            b.wallEl(trimMat, side, 0f, wallLen, FLOOR_Y + 0.075f, 0.075f, 0.055f, 0.006f)
            b.wallEl(trimMat, side, 0f, wallLen, WALL_TOP - 0.055f, 0.055f, 0.065f, 0.008f)
            val n = 7
            for (i in 1 until n) {
                val lat = -wallLen + (2f * wallLen) * i / n
                b.wallEl(wainscotMat, side, lat, 0.022f, wainCenter, wainHalf * 0.94f, 0.040f, 0.004f)
            }
            if (coveMat != null) {
                b.wallEl(coveMat, side, 0f, wallLen - 0.06f, 0.235f, 0.013f, 0.066f, 0.003f)
                b.wallEl(coveMat, side, 0f, wallLen - 0.10f, FLOOR_Y + 0.16f, 0.011f, 0.070f, 0.003f)
            }
        }
    }

    private fun addWallSconce(
        b: SceneBuilder, side: Int, lat: Float, y: Float, metal: SceneMat, glow: SceneMat,
    ) {
        val bulb = glow.copy(r = 1.0f, g = 0.90f, b = 0.72f, emR = 1.0f, emG = 0.86f, emB = 0.56f, fog = 0.0f)
        b.wallEl(metal, side, lat, 0.058f, y, 0.105f, 0.028f, 0.012f)
        b.wallEl(metal, side, lat, 0.016f, y + 0.010f, 0.012f, 0.155f, 0.005f)
        val (sx, sz) = b.wallXZ(side, lat, 0.155f)
        b.cyl(metal, sx, y + 0.055f, sz, 0.010f, 0.115f, seg = 10, side = side)
        b.cyl(glow, sx, y + 0.165f, sz, 0.096f, 0.165f, rTop = 0.062f, seg = 20, side = side)
        b.cyl(metal, sx, y + 0.252f, sz, 0.064f, 0.016f, seg = 18, side = side)
        b.sphere(bulb, sx, y + 0.13f, sz, 0.040f, side = side)
        b.sphere(metal, sx, y + 0.272f, sz, 0.014f, side = side)
    }

    private fun addFloorLamp(b: SceneBuilder, metal: SceneMat, glow: SceneMat, cx: Float, cz: Float) {
        val bulb = glow.copy(r = 1.0f, g = 0.88f, b = 0.68f, emR = 1.0f, emG = 0.82f, emB = 0.50f, fog = 0.0f)
        val floor = FLOOR_Y
        val shadeHeight = 1.46f
        b.cyl(metal, cx, floor + 0.025f, cz, 0.17f, 0.05f, seg = 20)
        b.cyl(metal, cx, floor + (shadeHeight - 0.18f) * 0.5f, cz, 0.020f, shadeHeight - 0.18f, seg = 12)
        val shadeY = floor + shadeHeight - 0.10f
        b.cyl(glow, cx, shadeY, cz, 0.19f, 0.28f, rTop = 0.115f, seg = 22)
        b.cyl(metal, cx, shadeY + 0.145f, cz, 0.045f, 0.016f, seg = 16)
        b.sphere(bulb, cx, shadeY - 0.02f, cz, 0.055f)
        b.cyl(metal, cx, shadeY + 0.17f, cz, 0.018f, 0.045f, seg = 10)
    }

    // ------------------------------------------------------------ 四个主题：仅墙面 + 灯

    private fun buildClassic(b: SceneBuilder) {
        val wall = SceneMat(r = 0.17f, g = 0.145f, b = 0.112f, spec = 0.03f, env = 0.04f, emR = 0.010f, emG = 0.008f, emB = 0.006f, fog = 0.22f)
        val wainscot = SceneMat(SceneTex.WOOD, 0.72f, 0.66f, 0.60f, spec = 0.22f, env = 0.18f, coat = 0.10f, bump = 0.36f, fog = 0.18f)
        val darkWood = SceneMat(SceneTex.WOOD, 0.48f, 0.42f, 0.38f, spec = 0.30f, env = 0.22f, coat = 0.15f, bump = 0.40f, fog = 0.15f)
        val brass = SceneMat(r = 0.58f, g = 0.46f, b = 0.24f, spec = 0.85f, shininess = 42f, env = 0.65f, metal = 0.85f, coat = 0.35f, fog = 0.10f)
        val glow = SceneMat(r = 0.70f, g = 0.52f, b = 0.30f, spec = 0.1f, env = 0.1f, emR = 0.95f, emG = 0.64f, emB = 0.30f, fog = 0.04f)
        buildRoomShell(b, wall, wainscot, darkWood)
        addWallSconce(b, SIDE_PX, -0.72f, 1.38f, brass, glow)
        addWallSconce(b, SIDE_PX, 0.72f, 1.38f, brass, glow)
        addFloorLamp(b, brass, glow, -2.55f, 2.38f)
        addFloorLamp(b, brass, glow, -2.55f, -2.38f)
    }

    private fun buildMidnight(b: SceneBuilder) {
        val wall = SceneMat(r = 0.070f, g = 0.095f, b = 0.155f, spec = 0.04f, env = 0.05f, emR = 0.006f, emG = 0.009f, emB = 0.018f, fog = 0.20f)
        val wainscot = SceneMat(SceneTex.WOOD, 0.42f, 0.42f, 0.46f, spec = 0.24f, env = 0.20f, coat = 0.12f, bump = 0.32f, fog = 0.18f)
        val darkWood = SceneMat(SceneTex.WOOD, 0.30f, 0.32f, 0.38f, spec = 0.28f, env = 0.22f, coat = 0.15f, bump = 0.34f, fog = 0.15f)
        val neonBlue = SceneMat(r = 0.10f, g = 0.34f, b = 0.62f, spec = 0.1f, env = 0.1f, emR = 0.18f, emG = 0.55f, emB = 1.0f, fog = 0.02f)
        val neonCyan = SceneMat(r = 0.10f, g = 0.45f, b = 0.52f, spec = 0.1f, env = 0.1f, emR = 0.22f, emG = 0.78f, emB = 0.95f, fog = 0.02f)
        val chrome = SceneMat(r = 0.62f, g = 0.68f, b = 0.76f, spec = 0.9f, shininess = 48f, env = 0.75f, metal = 0.85f, coat = 0.35f, fog = 0.10f)
        buildRoomShell(b, wall, wainscot, darkWood, coveMat = neonBlue)
        val side = SIDE_PX
        // 背墙霓虹圆环灯牌 + 竖向/横向灯带
        b.torusYZ(neonCyan, HALF_X - 0.075f, 1.67f, 0f, 0.25f, 0.018f, side = side)
        b.torusYZ(neonBlue, HALF_X - 0.085f, 1.67f, 0f, 0.145f, 0.012f, side = side)
        for (lat in floatArrayOf(-1.32f, 1.32f)) {
            b.wallEl(neonBlue, side, lat, 0.018f, 0.95f, 1.15f, 0.045f, 0.004f)
        }
        b.wallEl(neonCyan, side, 0f, 0.95f, 0.62f, 0.016f, 0.052f, 0.004f)
        b.wallEl(neonBlue, side, 0f, 0.95f, 2.10f, 0.016f, 0.052f, 0.004f)
        // 侧墙细霓虹条
        for (s in intArrayOf(SIDE_PZ, SIDE_NZ)) {
            b.wallEl(neonCyan, s, 1.45f, 0.016f, 1.35f, 0.85f, 0.045f, 0.004f)
            b.wallEl(neonBlue, s, -1.45f, 0.016f, 1.35f, 0.85f, 0.045f, 0.004f)
        }
    }

    private fun buildNeon(b: SceneBuilder) {
        val wall = SceneMat(r = 0.052f, g = 0.042f, b = 0.080f, spec = 0.05f, env = 0.06f, emR = 0.010f, emG = 0.008f, emB = 0.018f, fog = 0.16f)
        val wainscot = SceneMat(SceneTex.WOOD, 0.34f, 0.31f, 0.42f, spec = 0.30f, env = 0.26f, coat = 0.18f, bump = 0.32f, fog = 0.14f)
        val darkWood = SceneMat(SceneTex.WOOD, 0.30f, 0.28f, 0.38f, spec = 0.34f, env = 0.28f, coat = 0.22f, bump = 0.32f, fog = 0.12f)
        val pink = SceneMat(r = 0.60f, g = 0.08f, b = 0.46f, spec = 0.1f, env = 0.1f, emR = 1.0f, emG = 0.12f, emB = 0.72f, fog = 0.01f)
        val cyan = SceneMat(r = 0.08f, g = 0.42f, b = 0.48f, spec = 0.1f, env = 0.1f, emR = 0.10f, emG = 0.88f, emB = 1.0f, fog = 0.01f)
        val yellow = SceneMat(r = 0.55f, g = 0.42f, b = 0.08f, spec = 0.1f, env = 0.1f, emR = 0.95f, emG = 0.72f, emB = 0.12f, fog = 0.01f)
        buildRoomShell(b, wall, wainscot, darkWood, coveMat = cyan)
        for (side in 0..3) {
            val wallLen = if (side <= 1) HALF_Z else HALF_X
            b.wallEl(pink, side, 0f, wallLen - 0.14f, WALL_TOP - 0.135f, 0.012f, 0.070f, 0.003f)
        }
        val side = SIDE_PX
        // 背墙巨型霓虹 8 号灯牌 + 横向/竖向灯条 + 菱形灯饰
        b.torusYZ(pink, HALF_X - 0.075f, 1.58f, 0f, 0.165f, 0.022f, segU = 30, segV = 8, side = side)
        b.torusYZ(cyan, HALF_X - 0.075f, 1.13f, 0f, 0.255f, 0.024f, segU = 34, segV = 8, side = side)
        b.wallEl(pink, side, 0f, 0.92f, 0.72f, 0.018f, 0.052f, 0.004f)
        b.wallEl(cyan, side, 0f, 0.92f, 2.05f, 0.018f, 0.052f, 0.004f)
        for (lat in floatArrayOf(-1.18f, 1.18f)) {
            b.wallEl(cyan, side, lat, 0.018f, 1.40f, 0.85f, 0.050f, 0.004f)
        }
        for (lat in floatArrayOf(-1.65f, 1.65f)) {
            b.box(pink, HALF_X - 0.065f, 1.42f, lat, 0.018f, 0.42f, 0.018f, rotX = 0.785f, bevel = 0.008f, side = side)
            b.box(pink, HALF_X - 0.065f, 1.42f, lat, 0.018f, 0.42f, 0.018f, rotX = -0.785f, bevel = 0.008f, side = side)
        }
        // 侧墙霓虹灯条
        b.wallEl(yellow, SIDE_PZ, 1.55f, 0.32f, 1.55f, 0.018f, 0.050f, 0.004f)
        b.wallEl(cyan, SIDE_PZ, -1.55f, 0.32f, 1.55f, 0.018f, 0.050f, 0.004f)
        b.wallEl(pink, SIDE_NZ, -1.55f, 0.32f, 1.55f, 0.018f, 0.050f, 0.004f)
        b.wallEl(cyan, SIDE_NZ, 1.55f, 0.32f, 1.55f, 0.018f, 0.050f, 0.004f)
    }

    private fun buildCherry(b: SceneBuilder) {
        val wall = SceneMat(r = 0.185f, g = 0.062f, b = 0.068f, spec = 0.04f, env = 0.05f, emR = 0.018f, emG = 0.005f, emB = 0.006f, fog = 0.22f)
        val wainscot = SceneMat(SceneTex.WOOD, 0.72f, 0.56f, 0.48f, spec = 0.26f, env = 0.22f, coat = 0.14f, bump = 0.36f, fog = 0.18f)
        val darkWood = SceneMat(SceneTex.WOOD, 0.48f, 0.34f, 0.27f, spec = 0.30f, env = 0.22f, coat = 0.15f, bump = 0.38f, fog = 0.15f)
        val brass = SceneMat(r = 0.60f, g = 0.46f, b = 0.24f, spec = 0.86f, shininess = 44f, env = 0.65f, metal = 0.85f, coat = 0.35f, fog = 0.10f)
        val amberGlow = SceneMat(r = 0.65f, g = 0.44f, b = 0.20f, spec = 0.1f, env = 0.1f, emR = 0.95f, emG = 0.56f, emB = 0.20f, fog = 0.03f)
        buildRoomShell(b, wall, wainscot, darkWood)
        addWallSconce(b, SIDE_PX, -0.68f, 1.38f, brass, amberGlow)
        addWallSconce(b, SIDE_PX, 0.68f, 1.38f, brass, amberGlow)
        addWallSconce(b, SIDE_PZ, 1.55f, 1.35f, brass, amberGlow)
        addWallSconce(b, SIDE_NZ, -1.55f, 1.35f, brass, amberGlow)
    }
}
