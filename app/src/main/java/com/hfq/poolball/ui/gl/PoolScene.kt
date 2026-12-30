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

/** 一个已按材质/墙面可见性分组的场景批次。 */
data class ScenePartData(
    val mesh: MeshData,
    val mat: SceneMat,
    /** -1 = 始终可见；0..3 = 依附于 +X/-X/+Z/-Z 墙，随该墙一起显示/剔除。 */
    val wallSide: Int = -1,
)

/**
 * 四个主题各自的房间布景（全部程序化几何，不引入外部模型/贴图）：
 * - 经典黑胡桃：暖木护墙板球房 + 胡桃木边柜、油画、壁灯、棕皮扶手椅、落地球杆架；
 * - 午夜蓝：蓝调酒廊 + 背光吧台与酒柜、吧凳、蓝色霓虹灯带/圆环、深蓝皮椅；
 * - 霓虹夜：暗紫赛博酒吧 + 巨型粉/青霓虹 8 号灯牌、霓虹踢脚线、发光吧台、吧凳；
 * - 樱桃红：复古红酒吧 + 酒柜与木桶、琥珀壁灯/油画、酒红皮扶手椅、小圆桌与酒瓶。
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

    // ------------------------------------------------------------ 通用几何构造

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
                    val nx = cv; val ny = sv * cu; val nz = sv * su
                    mb.addVertex(px, py, pz, nx, ny, nz, iu.toFloat() / segU, iv.toFloat() / segV)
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

        fun build(): List<ScenePartData> = groups.map { (key, mb) ->
            ScenePartData(mb.build(), key.first, key.second)
        }
    }

    // ------------------------------------------------------------ 房间外壳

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
            // 木质护墙板 + 踢脚线 + 腰线 + 顶角线
            b.wallEl(wainscotMat, side, 0f, wallLen - 0.02f, wainCenter, wainHalf, 0.028f, 0.003f)
            b.wallEl(trimMat, side, 0f, wallLen - 0.01f, wainTop + 0.025f, 0.03f, 0.050f, 0.006f)
            b.wallEl(trimMat, side, 0f, wallLen, FLOOR_Y + 0.075f, 0.075f, 0.055f, 0.006f)
            b.wallEl(trimMat, side, 0f, wallLen, WALL_TOP - 0.055f, 0.055f, 0.065f, 0.008f)
            // 护墙板竖向分格条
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

    private fun addArmchair(
        b: SceneBuilder, wood: SceneMat, upholstery: SceneMat, metal: SceneMat? = null,
        cx: Float, cz: Float, yaw: Float, side: Int = -1,
    ) {
        val cy = cos(yaw); val sy = sin(yaw)
        fun lx(x: Float, z: Float) = cx + x * cy + z * sy
        fun lz(x: Float, z: Float) = cz - x * sy + z * cy
        // 椅腿
        for (sx in floatArrayOf(-1f, 1f)) {
            for (sz in floatArrayOf(-1f, 1f)) {
                b.box(wood, lx(sx * 0.26f, -sz * 0.24f), FLOOR_Y + 0.15f, lz(sx * 0.26f, -sz * 0.24f),
                    0.035f, 0.15f, 0.035f, rotY = yaw, bevel = 0.006f, side = side)
            }
        }
        // 座垫、靠背、扶手
        b.box(upholstery, lx(0f, 0f), -0.38f, lz(0f, 0f), 0.30f, 0.085f, 0.29f, rotY = yaw, bevel = 0.045f, side = side)
        b.box(upholstery, lx(0f, 0.27f), -0.11f, lz(0f, 0.27f), 0.31f, 0.31f, 0.075f, rotY = yaw, bevel = 0.050f, side = side)
        for (sx in floatArrayOf(-1f, 1f)) {
            b.box(upholstery, lx(sx * 0.345f, 0.02f), -0.20f, lz(sx * 0.345f, 0.02f), 0.065f, 0.19f, 0.28f, rotY = yaw, bevel = 0.040f, side = side)
            b.box(wood, lx(sx * 0.345f, -0.14f), -0.37f, lz(sx * 0.345f, -0.14f), 0.040f, 0.035f, 0.25f, rotY = yaw, bevel = 0.008f, side = side)
        }
        if (metal != null) {
            // 金属包边小装饰
            b.box(metal, lx(0f, -0.22f), FLOOR_Y + 0.32f, lz(0f, -0.22f), 0.25f, 0.012f, 0.012f, rotY = yaw, side = side)
        }
    }

    private fun addStool(
        b: SceneBuilder, leg: SceneMat, seat: SceneMat, accent: SceneMat? = null,
        cx: Float, cz: Float, side: Int = -1,
    ) {
        val floor = FLOOR_Y
        b.cyl(leg, cx, floor + 0.36f, cz, 0.032f, 0.72f, seg = 12, side = side)
        b.cyl(leg, cx, floor + 0.018f, cz, 0.17f, 0.036f, seg = 18, side = side)
        b.cyl(seat, cx, floor + 0.75f, cz, 0.165f, 0.07f, rTop = 0.18f, seg = 18, side = side)
        if (accent != null) {
            b.cyl(accent, cx, floor + 0.79f, cz, 0.135f, 0.012f, seg = 18, side = side)
            b.cyl(accent, cx, floor + 0.25f, cz, 0.095f, 0.022f, seg = 16, side = side)
        }
    }

    private fun addRoundTable(
        b: SceneBuilder, wood: SceneMat, cx: Float, cz: Float, topY: Float = -0.28f, side: Int = -1,
    ) {
        val floor = FLOOR_Y
        b.cyl(wood, cx, floor + 0.03f, cz, 0.18f, 0.06f, seg = 18, side = side)
        b.cyl(wood, cx, (floor + 0.06f + topY) * 0.5f, cz, 0.035f, topY - floor - 0.06f, seg = 12, side = side)
        b.cyl(wood, cx, topY + 0.02f, cz, 0.22f, 0.04f, seg = 24, side = side)
    }

    private fun addBottle(
        b: SceneBuilder, body: SceneMat, cap: SceneMat,
        x: Float, baseY: Float, z: Float, side: Int = -1, scale: Float = 1f,
    ) {
        val h = 0.23f * scale
        val nh = 0.085f * scale
        b.cyl(body, x, baseY + h * 0.5f, z, 0.030f * scale, h, rTop = 0.027f * scale, seg = 10, side = side)
        b.cyl(body, x, baseY + h + nh * 0.5f, z, 0.012f * scale, nh, rTop = 0.010f * scale, seg = 8, side = side)
        b.cyl(cap, x, baseY + h + nh + 0.009f * scale, z, 0.0125f * scale, 0.018f * scale, seg = 8, side = side)
    }

    private fun addGlass(
        b: SceneBuilder, glass: SceneMat, x: Float, baseY: Float, z: Float, side: Int = -1,
    ) {
        b.cyl(glass, x, baseY + 0.045f, z, 0.032f, 0.09f, rTop = 0.038f, seg = 12, side = side)
    }

    private fun addCueRack(
        b: SceneBuilder, frame: SceneMat, dark: SceneMat, maple: SceneMat, tipMat: SceneMat, metal: SceneMat,
        cx: Float, cz: Float, yaw: Float = 0f, side: Int = -1,
    ) {
        val cy = cos(yaw); val sy = sin(yaw)
        fun lx(x: Float, z: Float) = cx + x * cy + z * sy
        fun lz(x: Float, z: Float) = cz - x * sy + z * cy
        // 底座与立柱、顶梁
        b.box(frame, lx(0f, 0f), FLOOR_Y + 0.035f, lz(0f, 0f), 0.34f, 0.035f, 0.17f, rotY = yaw, bevel = 0.012f, side = side)
        for (sx in floatArrayOf(-1f, 1f)) {
            b.box(frame, lx(sx * 0.30f, 0.03f), FLOOR_Y + 0.47f, lz(sx * 0.30f, 0.03f), 0.030f, 0.47f, 0.045f, rotY = yaw, bevel = 0.008f, side = side)
        }
        b.box(frame, lx(0f, 0.03f), FLOOR_Y + 0.86f, lz(0f, 0.03f), 0.32f, 0.035f, 0.050f, rotY = yaw, bevel = 0.010f, side = side)
        b.box(dark, lx(0f, 0.03f), FLOOR_Y + 0.20f, lz(0f, 0.03f), 0.27f, 0.022f, 0.038f, rotY = yaw, bevel = 0.005f, side = side)
        // 四支球杆
        val xs = floatArrayOf(-0.16f, -0.055f, 0.055f, 0.16f)
        for ((i, lx0) in xs.withIndex()) {
            val wx = lx(lx0, -0.01f); val wz = lz(lx0, -0.01f)
            val shaftMat = if (i % 2 == 0) maple else frame
            // 握把 + 前肢 + 先角/皮头
            b.cyl(dark, wx, FLOOR_Y + 0.19f, wz, 0.0125f, 0.30f, rTop = 0.0115f, seg = 10, side = side)
            b.cyl(shaftMat, wx, FLOOR_Y + 0.84f, wz, 0.0105f, 1.04f, rTop = 0.0050f, seg = 10, side = side)
            b.cyl(metal, wx, FLOOR_Y + 1.37f, wz, 0.0052f, 0.022f, seg = 8, side = side)
            b.cyl(tipMat, wx, FLOOR_Y + 1.39f, wz, 0.0045f, 0.018f, seg = 8, side = side)
        }
    }

    private fun addWallSconce(
        b: SceneBuilder, side: Int, lat: Float, y: Float, metal: SceneMat, glow: SceneMat,
    ) {
        b.wallEl(metal, side, lat, 0.055f, y, 0.10f, 0.024f, 0.006f)
        b.wallEl(metal, side, lat, 0.020f, y, 0.10f, 0.10f, 0.004f)
        b.wallEl(glow, side, lat, 0.075f, y + 0.13f, 0.055f, 0.115f, 0.012f)
    }

    private fun addPainting(
        b: SceneBuilder, side: Int, lat: Float, y: Float, w: Float, h: Float,
        frame: SceneMat, sky: SceneMat, hill: SceneMat, sun: SceneMat,
    ) {
        b.wallEl(frame, side, lat, w * 0.5f + 0.045f, y, h * 0.5f + 0.045f, 0.032f, 0.010f)
        b.wallEl(sky, side, lat, w * 0.5f, y, h * 0.5f, 0.038f, 0.001f)
        b.wallEl(hill, side, lat - w * 0.12f, w * 0.25f, y - h * 0.20f, h * 0.22f, 0.042f, 0.001f)
        b.wallEl(hill, side, lat + w * 0.18f, w * 0.22f, y - h * 0.26f, h * 0.16f, 0.043f, 0.001f)
        b.wallEl(sun, side, lat + w * 0.22f, y + h * 0.20f, w * 0.085f, h * 0.13f, 0.044f, 0.001f)
    }

    // ------------------------------------------------------------ 经典黑胡桃：私人球房

    private fun buildClassic(b: SceneBuilder) {
        val wall = SceneMat(r = 0.17f, g = 0.145f, b = 0.112f, spec = 0.03f, env = 0.04f, emR = 0.010f, emG = 0.008f, emB = 0.006f, fog = 0.22f)
        val wainscot = SceneMat(SceneTex.WOOD, 0.72f, 0.66f, 0.60f, spec = 0.22f, env = 0.18f, coat = 0.10f, bump = 0.36f, fog = 0.18f)
        val wood = SceneMat(SceneTex.WOOD, 0.86f, 0.78f, 0.70f, spec = 0.32f, env = 0.28f, coat = 0.18f, bump = 0.40f, fog = 0.15f)
        val darkWood = SceneMat(SceneTex.WOOD, 0.48f, 0.42f, 0.38f, spec = 0.30f, env = 0.22f, coat = 0.15f, bump = 0.40f, fog = 0.15f)
        val maple = SceneMat(SceneTex.MAPLE, 0.98f, 0.95f, 0.88f, spec = 0.32f, env = 0.22f, coat = 0.2f, bump = 0.22f, fog = 0.15f)
        val leather = SceneMat(r = 0.23f, g = 0.105f, b = 0.065f, spec = 0.34f, shininess = 28f, env = 0.24f, coat = 0.22f, fog = 0.15f)
        val leatherDark = SceneMat(r = 0.13f, g = 0.065f, b = 0.045f, spec = 0.28f, env = 0.18f, coat = 0.18f, fog = 0.15f)
        val green = SceneMat(r = 0.10f, g = 0.22f, b = 0.15f, spec = 0.25f, env = 0.15f, coat = 0.12f, fog = 0.15f)
        val brass = SceneMat(r = 0.58f, g = 0.46f, b = 0.24f, spec = 0.85f, shininess = 42f, env = 0.65f, metal = 0.85f, coat = 0.35f, fog = 0.10f)
        val glow = SceneMat(r = 0.70f, g = 0.52f, b = 0.30f, spec = 0.1f, env = 0.1f, emR = 0.95f, emG = 0.64f, emB = 0.30f, fog = 0.04f)
        val bottleAmber = SceneMat(r = 0.32f, g = 0.18f, b = 0.07f, spec = 0.55f, env = 0.45f, coat = 0.35f, emR = 0.05f, emG = 0.025f, emB = 0.008f, fog = 0.10f)
        val bottleGreen = SceneMat(r = 0.07f, g = 0.20f, b = 0.10f, spec = 0.55f, env = 0.45f, coat = 0.35f, emR = 0.012f, emG = 0.04f, emB = 0.02f, fog = 0.10f)
        val cap = SceneMat(r = 0.10f, g = 0.07f, b = 0.045f, spec = 0.3f, env = 0.2f, fog = 0.1f)
        val glass = SceneMat(r = 0.55f, g = 0.65f, b = 0.62f, spec = 0.7f, env = 0.6f, coat = 0.5f, fog = 0.1f)

        buildRoomShell(b, wall, wainscot, darkWood)

        // 背墙 +X：胡桃木边柜 + 风景油画 + 壁灯 + 酒瓶酒杯
        val side = SIDE_PX
        b.wallEl(darkWood, side, 0f, 0.95f, FLOOR_Y + 0.40f, 0.40f, 0.42f, 0.012f)
        b.wallEl(wood, side, 0f, 1.04f, FLOOR_Y + 0.82f, 0.035f, 0.50f, 0.010f)
        b.wallEl(wood, side, 0f, 1.00f, FLOOR_Y + 0.10f, 0.035f, 0.48f, 0.008f)
        // 柜门线与拉手
        for (lat in floatArrayOf(-0.62f, 0f, 0.62f)) {
            b.wallEl(wainscot, side, lat, 0.27f, FLOOR_Y + 0.45f, 0.28f, 0.445f, 0.006f)
            b.wallEl(brass, side, lat, 0.045f, FLOOR_Y + 0.48f, 0.012f, 0.47f, 0.004f)
        }
        // 边柜上酒瓶/酒杯
        val shelfTop = FLOOR_Y + 0.835f
        addBottle(b, bottleAmber, cap, 2.88f, shelfTop, 0.55f, side, 1.1f)
        addBottle(b, bottleGreen, cap, 2.88f, shelfTop, 0.41f, side, 1.0f)
        addGlass(b, glass, 2.88f, shelfTop, 0.16f, side)
        addGlass(b, glass, 2.88f, shelfTop, 0.05f, side)
        // 背墙油画（风景）
        val sky = SceneMat(r = 0.24f, g = 0.30f, b = 0.28f, spec = 0.05f, env = 0.05f, fog = 0.1f, emR = 0.02f, emG = 0.02f, emB = 0.015f)
        val hill = SceneMat(r = 0.14f, g = 0.16f, b = 0.085f, spec = 0.05f, env = 0.05f, fog = 0.1f)
        val sun = SceneMat(r = 0.60f, g = 0.44f, b = 0.22f, spec = 0.05f, env = 0.05f, fog = 0.08f, emR = 0.14f, emG = 0.09f, emB = 0.03f)
        addPainting(b, side, 0f, 1.46f, 0.85f, 0.50f, darkWood, sky, hill, sun)
        addWallSconce(b, side, -0.72f, 1.38f, brass, glow)
        addWallSconce(b, side, 0.72f, 1.38f, brass, glow)

        // 侧墙油画
        addPainting(b, SIDE_PZ, -1.15f, 1.42f, 0.72f, 0.46f, darkWood, sky, hill, sun)
        addPainting(b, SIDE_NZ, 1.15f, 1.42f, 0.72f, 0.46f, darkWood, sky, hill, sun)

        // 两对棕色皮革扶手椅 + 小圆桌
        addArmchair(b, darkWood, leather, brass, -0.70f, 1.82f, 0f)
        addArmchair(b, darkWood, leather, brass, 0.42f, 1.82f, 0f)
        addArmchair(b, darkWood, leather, brass, -0.70f, -1.82f, Math.PI.toFloat())
        addArmchair(b, darkWood, leather, brass, 0.42f, -1.82f, Math.PI.toFloat())
        addRoundTable(b, wood, 1.55f, 1.78f)
        addBottle(b, bottleAmber, cap, 1.55f, -0.235f, 1.78f, -1, 0.9f)
        addGlass(b, glass, 1.44f, -0.235f, 1.68f)
        // 地毯边小桌另一侧 + 球杆架
        addCueRack(b, wood, darkWood, maple, green, brass, 2.45f, -2.25f, 0.35f)
        // 角落落地灯/摆件：一只深色皮革矮凳
        addStool(b, darkWood, leatherDark, brass, -2.35f, 1.55f)
    }

    // ------------------------------------------------------------ 午夜蓝：蓝调酒廊

    private fun buildMidnight(b: SceneBuilder) {
        val wall = SceneMat(r = 0.070f, g = 0.095f, b = 0.155f, spec = 0.04f, env = 0.05f, emR = 0.006f, emG = 0.009f, emB = 0.018f, fog = 0.20f)
        val wainscot = SceneMat(SceneTex.WOOD, 0.42f, 0.42f, 0.46f, spec = 0.24f, env = 0.20f, coat = 0.12f, bump = 0.32f, fog = 0.18f)
        val darkWood = SceneMat(SceneTex.WOOD, 0.30f, 0.32f, 0.38f, spec = 0.28f, env = 0.22f, coat = 0.15f, bump = 0.34f, fog = 0.15f)
        val wood = SceneMat(SceneTex.WOOD, 0.58f, 0.58f, 0.62f, spec = 0.34f, env = 0.28f, coat = 0.22f, bump = 0.36f, fog = 0.15f)
        val maple = SceneMat(SceneTex.MAPLE, 0.80f, 0.84f, 0.92f, spec = 0.32f, env = 0.24f, coat = 0.2f, bump = 0.2f, fog = 0.15f)
        val leather = SceneMat(r = 0.075f, g = 0.105f, b = 0.16f, spec = 0.34f, shininess = 28f, env = 0.26f, coat = 0.24f, fog = 0.15f)
        val leatherDark = SceneMat(r = 0.045f, g = 0.065f, b = 0.105f, spec = 0.28f, env = 0.20f, coat = 0.20f, fog = 0.15f)
        val chrome = SceneMat(r = 0.62f, g = 0.68f, b = 0.76f, spec = 0.9f, shininess = 48f, env = 0.75f, metal = 0.85f, coat = 0.35f, fog = 0.10f)
        val neonBlue = SceneMat(r = 0.10f, g = 0.34f, b = 0.62f, spec = 0.1f, env = 0.1f, emR = 0.18f, emG = 0.55f, emB = 1.0f, fog = 0.02f)
        val neonCyan = SceneMat(r = 0.10f, g = 0.45f, b = 0.52f, spec = 0.1f, env = 0.1f, emR = 0.22f, emG = 0.78f, emB = 0.95f, fog = 0.02f)
        val glowWarm = SceneMat(r = 0.55f, g = 0.46f, b = 0.32f, spec = 0.1f, env = 0.1f, emR = 0.75f, emG = 0.52f, emB = 0.26f, fog = 0.04f)
        val bottleAmber = SceneMat(r = 0.32f, g = 0.19f, b = 0.07f, spec = 0.55f, env = 0.45f, coat = 0.35f, emR = 0.06f, emG = 0.03f, emB = 0.01f, fog = 0.10f)
        val bottleBlue = SceneMat(r = 0.06f, g = 0.14f, b = 0.28f, spec = 0.55f, env = 0.45f, coat = 0.35f, emR = 0.015f, emG = 0.04f, emB = 0.10f, fog = 0.10f)
        val bottleClear = SceneMat(r = 0.38f, g = 0.46f, b = 0.50f, spec = 0.65f, env = 0.55f, coat = 0.45f, emR = 0.05f, emG = 0.07f, emB = 0.09f, fog = 0.10f)
        val cap = SceneMat(r = 0.08f, g = 0.09f, b = 0.11f, spec = 0.4f, env = 0.3f, fog = 0.1f)
        val glass = SceneMat(r = 0.42f, g = 0.55f, b = 0.66f, spec = 0.7f, env = 0.6f, coat = 0.5f, fog = 0.1f)

        buildRoomShell(b, wall, wainscot, darkWood, coveMat = neonBlue)

        val side = SIDE_PX
        // 背墙：深色酒柜 + 两层搁板 + 下方/上方霓虹灯带 + 背光瓶阵
        b.wallEl(darkWood, side, 0f, 1.18f, FLOOR_Y + 0.42f, 0.42f, 0.44f, 0.014f)
        b.wallEl(wood, side, 0f, 1.24f, FLOOR_Y + 0.86f, 0.032f, 0.48f, 0.012f)
        // 背吧台立柱/镜面背板
        b.wallEl(wainscot, side, 0f, 1.12f, 0.98f, 0.52f, 0.06f, 0.008f)
        // 两层搁板
        val shelf1 = 0.62f
        val shelf2 = 1.12f
        b.wallEl(wood, side, 0f, 1.05f, shelf1, 0.025f, 0.27f, 0.008f)
        b.wallEl(wood, side, 0f, 1.05f, shelf2, 0.025f, 0.27f, 0.008f)
        // 搁板下沿灯带（蓝/青）
        b.wallEl(neonBlue, side, 0f, 1.02f, shelf1 - 0.035f, 0.014f, 0.275f, 0.003f)
        b.wallEl(neonCyan, side, 0f, 1.02f, shelf2 - 0.035f, 0.014f, 0.275f, 0.003f)
        // 柜台下方灯带
        b.wallEl(neonBlue, side, 0f, 1.10f, FLOOR_Y + 0.52f, 0.012f, 0.45f, 0.003f)
        // 壁面两侧竖直霓虹条 + 圆环灯牌
        for (lat in floatArrayOf(-1.32f, 1.32f)) {
            b.wallEl(neonBlue, side, lat, 0.018f, 0.95f, 1.15f, 0.045f, 0.004f)
        }
        b.torusYZ(neonCyan, HALF_X - 0.075f, 1.67f, 0f, 0.25f, 0.018f, side = side)
        b.torusYZ(neonBlue, HALF_X - 0.085f, 1.67f, 0f, 0.145f, 0.012f, side = side)

        // 背吧瓶阵
        val baseTop = FLOOR_Y + 0.892f
        val mats = arrayOf(bottleAmber, bottleBlue, bottleClear)
        for (i in 0 until 9) {
            val lat = -0.82f + i * 0.205f
            addBottle(b, mats[i % 3], cap, HALF_X - 0.20f, baseTop, lat, side, 1.05f)
            if (i % 2 == 0) addBottle(b, mats[(i + 1) % 3], cap, HALF_X - 0.20f, shelf1 + 0.025f, lat, side, 0.95f)
            if (i % 3 != 1) addBottle(b, mats[(i + 2) % 3], cap, HALF_X - 0.20f, shelf2 + 0.025f, lat, side, 0.92f)
        }
        // 前吧台（U 形台面 + 金属脚踏）
        val barX = 2.42f
        b.box(darkWood, barX, FLOOR_Y + 0.47f, 0f, 0.24f, 0.47f, 1.10f, bevel = 0.016f, side = side)
        b.box(wood, barX, FLOOR_Y + 0.965f, 0f, 0.30f, 0.038f, 1.17f, bevel = 0.016f, side = side)
        b.box(chrome, barX - 0.265f, FLOOR_Y + 0.22f, 0f, 0.018f, 0.018f, 1.02f, bevel = 0.010f, side = side)
        b.box(neonBlue, barX - 0.242f, FLOOR_Y + 0.70f, 0f, 0.010f, 0.012f, 0.96f, bevel = 0.003f, side = side)
        // 吧台酒杯
        for (lat in floatArrayOf(-0.55f, 0.35f)) addGlass(b, glass, barX + 0.02f, FLOOR_Y + 1.005f, lat, side)

        // 吧凳
        for (lat in floatArrayOf(-0.62f, 0f, 0.62f)) {
            addStool(b, chrome, leather, neonCyan, 1.86f, lat, side)
        }

        // 侧墙：深蓝皮扶手椅 + 小圆桌
        addArmchair(b, darkWood, leather, chrome, -0.70f, 1.82f, 0f)
        addArmchair(b, darkWood, leather, chrome, 0.42f, 1.82f, 0f)
        addRoundTable(b, wood, 1.55f, 1.78f)
        addGlass(b, glass, 1.55f, -0.235f, 1.78f)
        addBottle(b, bottleBlue, cap, 1.44f, -0.235f, 1.69f, -1, 0.9f)
        // 另一侧：两把皮椅 + 霓虹边
        addArmchair(b, darkWood, leatherDark, chrome, -0.70f, -1.82f, Math.PI.toFloat())
        addArmchair(b, darkWood, leatherDark, chrome, 0.42f, -1.82f, Math.PI.toFloat())
        addCueRack(b, darkWood, leatherDark, maple, neonCyan, chrome, 2.55f, 2.32f, -0.35f)
        addStool(b, chrome, leather, neonBlue, -2.35f, -1.55f)
    }

    // ------------------------------------------------------------ 霓虹夜：赛博霓虹酒吧

    private fun buildNeon(b: SceneBuilder) {
        val wall = SceneMat(r = 0.052f, g = 0.042f, b = 0.080f, spec = 0.05f, env = 0.06f, emR = 0.010f, emG = 0.008f, emB = 0.018f, fog = 0.16f)
        val wainscot = SceneMat(SceneTex.WOOD, 0.34f, 0.31f, 0.42f, spec = 0.30f, env = 0.26f, coat = 0.18f, bump = 0.32f, fog = 0.14f)
        val dark = SceneMat(r = 0.035f, g = 0.032f, b = 0.055f, spec = 0.32f, env = 0.22f, coat = 0.2f, fog = 0.14f)
        val darkWood = SceneMat(SceneTex.WOOD, 0.34f, 0.32f, 0.44f, spec = 0.34f, env = 0.28f, coat = 0.22f, bump = 0.32f, fog = 0.12f)
        val cyberWood = SceneMat(SceneTex.WOOD, 0.52f, 0.49f, 0.64f, spec = 0.38f, env = 0.30f, coat = 0.26f, bump = 0.32f, fog = 0.12f)
        val maple = SceneMat(SceneTex.MAPLE, 0.78f, 0.80f, 0.94f, spec = 0.36f, env = 0.26f, coat = 0.24f, bump = 0.2f, fog = 0.12f)
        val leather = SceneMat(r = 0.055f, g = 0.05f, b = 0.095f, spec = 0.38f, shininess = 30f, env = 0.28f, coat = 0.28f, fog = 0.12f)
        val leatherPurple = SceneMat(r = 0.12f, g = 0.06f, b = 0.16f, spec = 0.34f, env = 0.22f, coat = 0.22f, fog = 0.12f)
        val chrome = SceneMat(r = 0.55f, g = 0.60f, b = 0.74f, spec = 0.92f, shininess = 50f, env = 0.78f, metal = 0.88f, coat = 0.35f, fog = 0.08f)
        val pink = SceneMat(r = 0.60f, g = 0.08f, b = 0.46f, spec = 0.1f, env = 0.1f, emR = 1.0f, emG = 0.12f, emB = 0.72f, fog = 0.01f)
        val cyan = SceneMat(r = 0.08f, g = 0.42f, b = 0.48f, spec = 0.1f, env = 0.1f, emR = 0.10f, emG = 0.88f, emB = 1.0f, fog = 0.01f)
        val yellow = SceneMat(r = 0.55f, g = 0.42f, b = 0.08f, spec = 0.1f, env = 0.1f, emR = 0.95f, emG = 0.72f, emB = 0.12f, fog = 0.01f)
        val bottlePink = SceneMat(r = 0.35f, g = 0.10f, b = 0.24f, spec = 0.6f, env = 0.5f, coat = 0.4f, emR = 0.14f, emG = 0.03f, emB = 0.10f, fog = 0.08f)
        val bottleCyan = SceneMat(r = 0.07f, g = 0.28f, b = 0.34f, spec = 0.6f, env = 0.5f, coat = 0.4f, emR = 0.02f, emG = 0.12f, emB = 0.16f, fog = 0.08f)
        val bottleAmber = SceneMat(r = 0.32f, g = 0.20f, b = 0.08f, spec = 0.55f, env = 0.45f, coat = 0.35f, emR = 0.10f, emG = 0.055f, emB = 0.01f, fog = 0.08f)
        val cap = SceneMat(r = 0.06f, g = 0.06f, b = 0.08f, spec = 0.4f, env = 0.3f, fog = 0.08f)
        val glass = SceneMat(r = 0.35f, g = 0.60f, b = 0.68f, spec = 0.75f, env = 0.62f, coat = 0.5f, fog = 0.08f)

        buildRoomShell(b, wall, wainscot, darkWood, coveMat = cyan)
        // 在踢脚/腰线处补一条粉色霓虹，增强霓虹夜氛围
        for (side in 0..3) {
            val wallLen = if (side <= 1) HALF_Z else HALF_X
            b.wallEl(pink, side, 0f, wallLen - 0.14f, WALL_TOP - 0.135f, 0.012f, 0.070f, 0.003f)
        }

        val side = SIDE_PX
        // 背墙巨型霓虹 8 号灯牌（上粉下青）+ 两侧横向灯条
        b.torusYZ(pink, HALF_X - 0.075f, 1.58f, 0f, 0.165f, 0.022f, segU = 30, segV = 8, side = side)
        b.torusYZ(cyan, HALF_X - 0.075f, 1.13f, 0f, 0.255f, 0.024f, segU = 34, segV = 8, side = side)
        b.wallEl(pink, side, 0f, 0.92f, 0.72f, 0.018f, 0.052f, 0.004f)
        b.wallEl(cyan, side, 0f, 0.92f, 2.05f, 0.018f, 0.052f, 0.004f)
        for (lat in floatArrayOf(-1.18f, 1.18f)) {
            b.wallEl(cyan, side, lat, 0.018f, 1.40f, 0.85f, 0.050f, 0.004f)
        }
        // 背墙斜向霓虹菱形装饰
        for (lat in floatArrayOf(-1.65f, 1.65f)) {
            b.box(pink, HALF_X - 0.065f, 1.42f, lat, 0.018f, 0.42f, 0.018f, rotX = 0.785f, bevel = 0.008f, side = side)
            b.box(pink, HALF_X - 0.065f, 1.42f, lat, 0.018f, 0.42f, 0.018f, rotX = -0.785f, bevel = 0.008f, side = side)
        }

        // 霓虹吧台（暗色柜体 + 发光台沿/下沿）
        b.wallEl(darkWood, side, 0f, 1.15f, FLOOR_Y + 0.42f, 0.42f, 0.44f, 0.014f)
        b.wallEl(cyberWood, side, 0f, 1.22f, FLOOR_Y + 0.86f, 0.032f, 0.48f, 0.012f)
        b.wallEl(wainscot, side, 0f, 1.10f, 0.86f, 0.44f, 0.06f, 0.008f)
        val shelf = 0.78f
        b.wallEl(cyberWood, side, 0f, 1.02f, shelf, 0.022f, 0.27f, 0.008f)
        b.wallEl(cyan, side, 0f, 1.0f, shelf - 0.030f, 0.013f, 0.278f, 0.003f)
        b.wallEl(pink, side, 0f, 1.02f, FLOOR_Y + 0.54f, 0.012f, 0.455f, 0.003f)
        // 瓶阵
        val mats = arrayOf(bottleCyan, bottlePink, bottleAmber)
        for (i in 0 until 8) {
            val lat = -0.78f + i * 0.22f
            addBottle(b, mats[i % 3], cap, HALF_X - 0.19f, FLOOR_Y + 0.892f, lat, side, 1.05f)
            if (i % 2 == 1) addBottle(b, mats[(i + 1) % 3], cap, HALF_X - 0.19f, shelf + 0.022f, lat, side, 0.95f)
        }
        // 前吧台
        val barX = 2.42f
        b.box(dark, barX, FLOOR_Y + 0.47f, 0f, 0.24f, 0.47f, 1.08f, bevel = 0.018f, side = side)
        b.box(cyberWood, barX, FLOOR_Y + 0.96f, 0f, 0.30f, 0.038f, 1.15f, bevel = 0.016f, side = side)
        // 台沿发光条 + 下沿灯带
        b.box(pink, barX - 0.285f, FLOOR_Y + 0.925f, 0f, 0.012f, 0.014f, 1.06f, bevel = 0.004f, side = side)
        b.box(cyan, barX - 0.245f, FLOOR_Y + 0.58f, 0f, 0.010f, 0.012f, 1.00f, bevel = 0.003f, side = side)
        b.box(chrome, barX - 0.265f, FLOOR_Y + 0.20f, 0f, 0.016f, 0.016f, 1.02f, bevel = 0.008f, side = side)
        for (lat in floatArrayOf(-0.52f, 0.30f)) addGlass(b, glass, barX + 0.01f, FLOOR_Y + 1.0f, lat, side)
        // 吧凳（黑皮 + 青色光圈）
        for (lat in floatArrayOf(-0.62f, 0f, 0.62f)) addStool(b, chrome, leather, cyan, 1.86f, lat, side)

        // 侧墙暗色皮沙发椅 + 霓虹点缀
        addArmchair(b, dark, leatherPurple, chrome, -0.70f, 1.82f, 0f)
        addArmchair(b, dark, leatherPurple, chrome, 0.42f, 1.82f, 0f)
        addArmchair(b, dark, leather, chrome, -0.70f, -1.82f, Math.PI.toFloat())
        addArmchair(b, dark, leather, chrome, 0.42f, -1.82f, Math.PI.toFloat())
        addRoundTable(b, cyberWood, 1.55f, 1.78f)
        addBottle(b, bottlePink, cap, 1.55f, -0.235f, 1.78f, -1, 0.9f)
        addGlass(b, glass, 1.44f, -0.235f, 1.68f)
        addCueRack(b, darkWood, dark, maple, cyan, chrome, 2.55f, 2.32f, -0.35f)
        // 侧墙霓虹灯条
        b.wallEl(yellow, SIDE_PZ, 1.55f, 0.32f, 1.55f, 0.018f, 0.050f, 0.004f)
        b.wallEl(cyan, SIDE_PZ, -1.55f, 0.32f, 1.55f, 0.018f, 0.050f, 0.004f)
        b.wallEl(pink, SIDE_NZ, -1.55f, 0.32f, 1.55f, 0.018f, 0.050f, 0.004f)
    }

    // ------------------------------------------------------------ 樱桃红：复古红酒吧

    private fun buildCherry(b: SceneBuilder) {
        val wall = SceneMat(r = 0.185f, g = 0.062f, b = 0.068f, spec = 0.04f, env = 0.05f, emR = 0.018f, emG = 0.005f, emB = 0.006f, fog = 0.22f)
        val wainscot = SceneMat(SceneTex.WOOD, 0.72f, 0.56f, 0.48f, spec = 0.26f, env = 0.22f, coat = 0.14f, bump = 0.36f, fog = 0.18f)
        val wood = SceneMat(SceneTex.WOOD, 0.86f, 0.68f, 0.56f, spec = 0.34f, env = 0.28f, coat = 0.20f, bump = 0.38f, fog = 0.15f)
        val darkWood = SceneMat(SceneTex.WOOD, 0.48f, 0.34f, 0.27f, spec = 0.30f, env = 0.22f, coat = 0.15f, bump = 0.38f, fog = 0.15f)
        val maple = SceneMat(SceneTex.MAPLE, 0.96f, 0.88f, 0.72f, spec = 0.32f, env = 0.22f, coat = 0.2f, bump = 0.22f, fog = 0.15f)
        val leather = SceneMat(r = 0.22f, g = 0.055f, b = 0.055f, spec = 0.36f, shininess = 28f, env = 0.25f, coat = 0.24f, fog = 0.15f)
        val leatherDark = SceneMat(r = 0.12f, g = 0.045f, b = 0.04f, spec = 0.28f, env = 0.20f, coat = 0.18f, fog = 0.15f)
        val brass = SceneMat(r = 0.60f, g = 0.46f, b = 0.24f, spec = 0.86f, shininess = 44f, env = 0.65f, metal = 0.85f, coat = 0.35f, fog = 0.10f)
        val amberGlow = SceneMat(r = 0.65f, g = 0.44f, b = 0.20f, spec = 0.1f, env = 0.1f, emR = 0.95f, emG = 0.56f, emB = 0.20f, fog = 0.03f)
        val bottleRed = SceneMat(r = 0.30f, g = 0.06f, b = 0.07f, spec = 0.58f, env = 0.48f, coat = 0.38f, emR = 0.07f, emG = 0.01f, emB = 0.01f, fog = 0.10f)
        val bottleGreen = SceneMat(r = 0.08f, g = 0.20f, b = 0.10f, spec = 0.58f, env = 0.48f, coat = 0.38f, emR = 0.015f, emG = 0.045f, emB = 0.02f, fog = 0.10f)
        val bottleAmber = SceneMat(r = 0.34f, g = 0.20f, b = 0.07f, spec = 0.58f, env = 0.48f, coat = 0.38f, emR = 0.06f, emG = 0.03f, emB = 0.008f, fog = 0.10f)
        val cap = SceneMat(r = 0.12f, g = 0.05f, b = 0.04f, spec = 0.35f, env = 0.25f, fog = 0.1f)
        val glass = SceneMat(r = 0.52f, g = 0.56f, b = 0.52f, spec = 0.65f, env = 0.55f, coat = 0.5f, fog = 0.1f)

        buildRoomShell(b, wall, wainscot, darkWood)

        val side = SIDE_PX
        // 背墙：红酒柜 + 木桶 + 酒架搁板 + 琥珀壁灯
        b.wallEl(darkWood, side, 0f, 0.95f, FLOOR_Y + 0.42f, 0.42f, 0.44f, 0.014f)
        b.wallEl(wood, side, 0f, 1.04f, FLOOR_Y + 0.87f, 0.035f, 0.50f, 0.012f)
        b.wallEl(wainscot, side, 0f, 0.92f, 0.90f, 0.40f, 0.055f, 0.008f)
        val shelf = 0.88f
        b.wallEl(wood, side, 0f, 0.92f, shelf, 0.025f, 0.27f, 0.008f)
        b.wallEl(amberGlow, side, 0f, 0.86f, shelf - 0.036f, 0.012f, 0.278f, 0.003f)
        val baseTop = FLOOR_Y + 0.905f
        val mats = arrayOf(bottleRed, bottleGreen, bottleAmber)
        for (i in 0 until 7) {
            val lat = -0.78f + i * 0.26f
            addBottle(b, mats[i % 3], cap, HALF_X - 0.19f, baseTop, lat, side, 1.05f)
            if (i % 2 == 0) addBottle(b, mats[(i + 2) % 3], cap, HALF_X - 0.19f, shelf + 0.025f, lat, side, 0.95f)
        }
        // 油画 + 壁灯
        val sky = SceneMat(r = 0.30f, g = 0.22f, b = 0.17f, spec = 0.05f, env = 0.05f, fog = 0.1f, emR = 0.03f, emG = 0.018f, emB = 0.012f)
        val hill = SceneMat(r = 0.18f, g = 0.12f, b = 0.09f, spec = 0.05f, env = 0.05f, fog = 0.1f)
        val sun = SceneMat(r = 0.64f, g = 0.40f, b = 0.18f, spec = 0.05f, env = 0.05f, fog = 0.08f, emR = 0.18f, emG = 0.09f, emB = 0.02f)
        addPainting(b, side, 0f, 1.46f, 0.78f, 0.46f, darkWood, sky, hill, sun)
        addWallSconce(b, side, -0.68f, 1.38f, brass, amberGlow)
        addWallSconce(b, side, 0.68f, 1.38f, brass, amberGlow)

        // 两个葡萄酒木桶（背墙两侧）
        for ((lx, lz) in listOf(2.50f to 1.98f, 2.50f to -1.98f)) {
            b.cyl(wood, lx, FLOOR_Y + 0.31f, lz, 0.27f, 0.62f, rTop = 0.24f, seg = 24, side = -1)
            b.cyl(darkWood, lx, FLOOR_Y + 0.31f, lz, 0.275f, 0.05f, seg = 24, side = -1)
            for (by in floatArrayOf(FLOOR_Y + 0.08f, FLOOR_Y + 0.31f, FLOOR_Y + 0.54f)) {
                b.cyl(brass, lx, by, lz, 0.278f, 0.030f, seg = 24, side = -1)
            }
            b.cyl(darkWood, lx, FLOOR_Y + 0.625f, lz, 0.18f, 0.014f, seg = 20, side = -1)
            // 桶顶小酒瓶
            addBottle(b, bottleRed, cap, lx, FLOOR_Y + 0.635f, lz, -1, 0.85f)
        }

        // 红色皮革扶手椅 + 小圆桌 + 酒瓶酒杯
        addArmchair(b, darkWood, leather, brass, -0.70f, 1.82f, 0f)
        addArmchair(b, darkWood, leather, brass, 0.42f, 1.82f, 0f)
        addArmchair(b, darkWood, leather, brass, -0.70f, -1.82f, Math.PI.toFloat())
        addArmchair(b, darkWood, leather, brass, 0.42f, -1.82f, Math.PI.toFloat())
        addRoundTable(b, wood, 1.55f, 1.78f)
        addBottle(b, bottleRed, cap, 1.55f, -0.235f, 1.78f, -1, 0.9f)
        addGlass(b, glass, 1.44f, -0.235f, 1.68f)
        // 侧墙油画/壁灯
        addPainting(b, SIDE_PZ, -1.15f, 1.42f, 0.68f, 0.44f, darkWood, sky, hill, sun)
        addPainting(b, SIDE_NZ, 1.15f, 1.42f, 0.68f, 0.44f, darkWood, sky, hill, sun)
        addWallSconce(b, SIDE_PZ, 1.55f, 1.35f, brass, amberGlow)
        addWallSconce(b, SIDE_NZ, -1.55f, 1.35f, brass, amberGlow)
        // 球杆架 + 高脚凳
        addCueRack(b, wood, darkWood, maple, leatherDark, brass, 2.35f, -2.48f, 0.30f, -1)
        addStool(b, darkWood, leatherDark, brass, -2.35f, 1.55f)
    }
}
