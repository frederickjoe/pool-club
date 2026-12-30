package com.hfq.poolball.ui.gl

import android.graphics.Color
import com.hfq.poolball.data.TableTheme

/** 一套球桌/球杆主题的完整配色规格（只用于 GL 贴图生成与渲染着色，不影响物理与规则）。 */
data class TableThemeSpec(
    val id: String,
    // 台呢/库边绒布
    val feltBase: IntArray,
    val feltFiberLight: IntArray,
    val feltFiberDark: IntArray,
    val feltLine: IntArray,
    // 木框/桌腿、地板、枫木前肢
    val woodDark: IntArray,
    val woodMid: IntArray,
    val woodLight: IntArray,
    val floorDark: IntArray,
    val floorMid: IntArray,
    val floorLight: IntArray,
    val mapleDark: IntArray,
    val mapleMid: IntArray,
    val mapleLight: IntArray,
    // 地毯（ARGB）
    val rugWine: Int,
    val rugWineDark: Int,
    val rugNavy: Int,
    val rugTeal: Int,
    val rugGold: Int,
    val rugGoldLight: Int,
    val rugIvory: Int,
    val rugVine: Int,
    // 球面反射环境
    val envBg: IntArray,
    val envCeilingGlow: IntArray,
    val envLamp: IntArray,
    val envLampCore: IntArray,
    val envSconce: IntArray,
    val envFeltGlow: IntArray,
    // 光照与材质着色
    val lightColor: FloatArray,
    val ballLight: FloatArray,
    val clearColor: FloatArray,
    val feltTint: FloatArray,
    val feltSheen: FloatArray,
    val floorTint: FloatArray,
    val rugTint: FloatArray,
    // 球杆与巧粉
    val cueGrip: FloatArray,
    val cueJoint: FloatArray,
    val cueShaft: FloatArray,
    val cueFerrule: FloatArray,
    val cueTip: FloatArray,
    val chalkTint: FloatArray,
)

/** 四套内置主题：经典黑胡桃、午夜蓝、霓虹夜、樱桃红。 */
object TableThemes {
    private fun rgb(r: Int, g: Int, b: Int): Int = Color.rgb(r, g, b)
    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    private fun f(vararg v: Float): FloatArray = floatArrayOf(*v)
    private fun i(vararg v: Int): IntArray = intArrayOf(*v)

    val CLASSIC = TableThemeSpec(
        id = TableTheme.CLASSIC.id,
        feltBase = i(14, 88, 59),
        feltFiberLight = i(185, 232, 208),
        feltFiberDark = i(3, 28, 18),
        feltLine = i(218, 243, 228),
        woodDark = i(26, 18, 14), woodMid = i(46, 31, 24), woodLight = i(72, 49, 36),
        floorDark = i(24, 18, 14), floorMid = i(49, 35, 26), floorLight = i(78, 57, 40),
        mapleDark = i(178, 158, 130), mapleMid = i(210, 194, 166), mapleLight = i(232, 220, 198),
        rugWine = rgb(70, 22, 27), rugWineDark = rgb(44, 13, 17), rugNavy = rgb(18, 34, 48),
        rugTeal = rgb(30, 68, 70), rugGold = rgb(150, 112, 64), rugGoldLight = rgb(186, 150, 92),
        rugIvory = rgb(198, 178, 140), rugVine = rgb(170, 132, 78),
        envBg = i(
            argb(255, 8, 7, 8), argb(255, 19, 15, 13), argb(255, 38, 27, 21), argb(255, 56, 36, 24),
            argb(255, 28, 21, 18), argb(255, 14, 54, 36), argb(255, 20, 102, 68), argb(255, 17, 86, 58),
            argb(255, 8, 36, 25), argb(255, 4, 13, 10),
        ),
        envCeilingGlow = i(argb(60, 255, 190, 120), argb(26, 255, 180, 110), argb(0, 255, 170, 100)),
        envLamp = i(
            argb(255, 255, 250, 236), argb(252, 255, 236, 200), argb(232, 255, 208, 148),
            argb(90, 200, 128, 64), argb(0, 120, 70, 30),
        ),
        envLampCore = i(argb(220, 255, 246, 226), argb(160, 255, 226, 180), argb(0, 255, 200, 130)),
        envSconce = i(argb(190, 255, 206, 140), argb(96, 235, 160, 90), argb(0, 180, 110, 60)),
        envFeltGlow = i(argb(26, 180, 240, 200), argb(0, 120, 200, 160)),
        lightColor = f(0.86f, 0.79f, 0.67f),
        ballLight = f(1.0f, 0.86f, 0.68f),
        clearColor = f(0.006f, 0.014f, 0.012f),
        feltTint = f(0.94f, 0.97f, 0.95f),
        feltSheen = f(0.17f, 0.33f, 0.24f),
        floorTint = f(0.92f, 0.88f, 0.84f),
        rugTint = f(2.85f, 2.65f, 2.5f),
        cueGrip = f(0.085f, 0.070f, 0.060f),
        cueJoint = f(0.86f, 0.82f, 0.72f),
        cueShaft = f(1.0f, 0.99f, 0.97f),
        cueFerrule = f(0.96f, 0.93f, 0.86f),
        cueTip = f(0.20f, 0.43f, 0.80f),
        chalkTint = f(0.10f, 0.33f, 0.76f),
    )

    val MIDNIGHT = TableThemeSpec(
        id = TableTheme.MIDNIGHT.id,
        // 低饱和午夜蓝：接近经典黑胡桃的明度与对比，只保留克制的蓝调
        feltBase = i(22, 52, 90),
        feltFiberLight = i(140, 170, 205),
        feltFiberDark = i(6, 16, 34),
        feltLine = i(175, 200, 225),
        woodDark = i(24, 19, 17), woodMid = i(44, 33, 28), woodLight = i(68, 52, 42),
        floorDark = i(20, 17, 16), floorMid = i(40, 32, 28), floorLight = i(62, 51, 43),
        mapleDark = i(178, 158, 130), mapleMid = i(210, 194, 166), mapleLight = i(232, 220, 198),
        rugWine = rgb(30, 42, 66), rugWineDark = rgb(16, 24, 40), rugNavy = rgb(12, 20, 34),
        rugTeal = rgb(34, 64, 78), rugGold = rgb(142, 120, 82), rugGoldLight = rgb(176, 154, 112),
        rugIvory = rgb(190, 184, 168), rugVine = rgb(120, 126, 140),
        envBg = i(
            argb(255, 5, 7, 12), argb(255, 12, 16, 26), argb(255, 24, 32, 46), argb(255, 34, 44, 60),
            argb(255, 18, 24, 34), argb(255, 10, 30, 48), argb(255, 14, 48, 78), argb(255, 12, 42, 70),
            argb(255, 6, 20, 34), argb(255, 3, 8, 15),
        ),
        envCeilingGlow = i(argb(48, 170, 190, 230), argb(20, 140, 170, 220), argb(0, 120, 150, 210)),
        envLamp = i(
            argb(255, 244, 246, 250), argb(252, 224, 230, 238), argb(232, 186, 204, 226),
            argb(90, 86, 112, 150), argb(0, 40, 60, 96),
        ),
        envLampCore = i(argb(220, 240, 244, 250), argb(150, 200, 215, 232), argb(0, 150, 175, 210)),
        envSconce = i(argb(170, 170, 190, 225), argb(80, 105, 140, 190), argb(0, 70, 100, 150)),
        envFeltGlow = i(argb(22, 120, 160, 220), argb(0, 70, 110, 170)),
        lightColor = f(0.83f, 0.85f, 0.88f),
        ballLight = f(0.95f, 0.95f, 0.97f),
        clearColor = f(0.005f, 0.008f, 0.015f),
        feltTint = f(0.94f, 0.96f, 0.98f),
        feltSheen = f(0.13f, 0.19f, 0.28f),
        floorTint = f(0.90f, 0.89f, 0.88f),
        rugTint = f(2.50f, 2.45f, 2.40f),
        cueGrip = f(0.06f, 0.09f, 0.15f),
        cueJoint = f(0.74f, 0.80f, 0.86f),
        cueShaft = f(0.96f, 0.96f, 0.95f),
        cueFerrule = f(0.92f, 0.93f, 0.93f),
        cueTip = f(0.20f, 0.42f, 0.58f),
        chalkTint = f(0.12f, 0.30f, 0.56f),
    )

    val NEON = TableThemeSpec(
        id = TableTheme.NEON.id,
        // 降饱和的暗紫罗兰夜色：保留一点点霓虹氛围但不刺眼
        feltBase = i(34, 27, 54),
        feltFiberLight = i(145, 140, 185),
        feltFiberDark = i(12, 10, 24),
        feltLine = i(170, 165, 205),
        woodDark = i(20, 18, 24), woodMid = i(36, 31, 42), woodLight = i(56, 49, 64),
        floorDark = i(16, 15, 20), floorMid = i(30, 27, 35), floorLight = i(46, 42, 52),
        mapleDark = i(92, 92, 104), mapleMid = i(124, 124, 136), mapleLight = i(156, 156, 166),
        rugWine = rgb(40, 26, 58), rugWineDark = rgb(22, 15, 34), rugNavy = rgb(16, 22, 38),
        rugTeal = rgb(34, 86, 92), rugGold = rgb(156, 108, 138), rugGoldLight = rgb(110, 168, 174),
        rugIvory = rgb(196, 192, 200), rugVine = rgb(132, 104, 152),
        envBg = i(
            argb(255, 5, 5, 10), argb(255, 12, 10, 20), argb(255, 24, 18, 36), argb(255, 32, 24, 48),
            argb(255, 16, 14, 26), argb(255, 12, 26, 42), argb(255, 18, 48, 70), argb(255, 16, 42, 62),
            argb(255, 7, 20, 32), argb(255, 3, 8, 14),
        ),
        envCeilingGlow = i(argb(52, 186, 120, 196), argb(22, 100, 160, 200), argb(0, 70, 120, 180)),
        envLamp = i(
            argb(255, 244, 246, 250), argb(252, 214, 224, 236), argb(232, 184, 178, 224),
            argb(90, 92, 84, 140), argb(0, 48, 42, 82),
        ),
        envLampCore = i(argb(220, 240, 244, 250), argb(150, 196, 204, 228), argb(0, 140, 152, 206)),
        envSconce = i(argb(160, 190, 140, 208), argb(80, 96, 150, 185), argb(0, 60, 96, 140)),
        envFeltGlow = i(argb(24, 120, 110, 190), argb(0, 60, 100, 150)),
        lightColor = f(0.82f, 0.82f, 0.88f),
        ballLight = f(0.94f, 0.93f, 0.97f),
        clearColor = f(0.005f, 0.005f, 0.012f),
        feltTint = f(0.94f, 0.95f, 0.99f),
        feltSheen = f(0.17f, 0.16f, 0.28f),
        floorTint = f(0.88f, 0.87f, 0.92f),
        rugTint = f(2.45f, 2.40f, 2.50f),
        cueGrip = f(0.07f, 0.06f, 0.10f),
        cueJoint = f(0.72f, 0.75f, 0.82f),
        cueShaft = f(0.96f, 0.97f, 1.0f),
        cueFerrule = f(0.86f, 0.88f, 0.94f),
        cueTip = f(0.25f, 0.56f, 0.60f),
        chalkTint = f(0.20f, 0.56f, 0.60f),
    )

    val CHERRY = TableThemeSpec(
        id = TableTheme.CHERRY.id,
        // 收敛成深酒红台呢：保留暖红木质感，不再高饱和亮红
        feltBase = i(76, 28, 34),
        feltFiberLight = i(196, 154, 150),
        feltFiberDark = i(28, 8, 12),
        feltLine = i(212, 176, 164),
        woodDark = i(32, 14, 12), woodMid = i(60, 27, 22), woodLight = i(94, 46, 35),
        floorDark = i(24, 14, 12), floorMid = i(44, 27, 22), floorLight = i(68, 42, 33),
        mapleDark = i(170, 140, 102), mapleMid = i(204, 178, 138), mapleLight = i(228, 206, 172),
        rugWine = rgb(62, 24, 27), rugWineDark = rgb(36, 13, 16), rugNavy = rgb(22, 30, 40),
        rugTeal = rgb(38, 64, 62), rugGold = rgb(142, 110, 66), rugGoldLight = rgb(176, 144, 94),
        rugIvory = rgb(186, 168, 136), rugVine = rgb(146, 114, 76),
        envBg = i(
            argb(255, 8, 7, 8), argb(255, 18, 14, 13), argb(255, 34, 25, 21), argb(255, 50, 34, 25),
            argb(255, 26, 20, 18), argb(255, 20, 42, 30), argb(255, 32, 78, 52), argb(255, 26, 66, 46),
            argb(255, 11, 28, 20), argb(255, 5, 11, 9),
        ),
        envCeilingGlow = i(argb(56, 230, 180, 130), argb(24, 210, 160, 110), argb(0, 190, 140, 90)),
        envLamp = i(
            argb(255, 252, 246, 232), argb(252, 244, 226, 198), argb(232, 224, 190, 144),
            argb(90, 160, 116, 72), argb(0, 90, 60, 34),
        ),
        envLampCore = i(argb(220, 252, 240, 222), argb(150, 238, 212, 178), argb(0, 220, 180, 130)),
        envSconce = i(argb(170, 230, 190, 140), argb(80, 200, 150, 100), argb(0, 150, 100, 64)),
        envFeltGlow = i(argb(24, 210, 160, 130), argb(0, 130, 90, 80)),
        lightColor = f(0.88f, 0.82f, 0.74f),
        ballLight = f(0.98f, 0.91f, 0.82f),
        clearColor = f(0.012f, 0.009f, 0.008f),
        feltTint = f(0.96f, 0.94f, 0.93f),
        feltSheen = f(0.30f, 0.13f, 0.14f),
        floorTint = f(0.93f, 0.88f, 0.83f),
        rugTint = f(2.55f, 2.40f, 2.30f),
        cueGrip = f(0.16f, 0.07f, 0.06f),
        cueJoint = f(0.80f, 0.72f, 0.52f),
        cueShaft = f(1.0f, 0.97f, 0.90f),
        cueFerrule = f(0.96f, 0.90f, 0.80f),
        cueTip = f(0.22f, 0.40f, 0.64f),
        chalkTint = f(0.16f, 0.32f, 0.58f),
    )

    fun spec(id: String?): TableThemeSpec = when (TableTheme.fromId(id)) {
        TableTheme.CLASSIC -> CLASSIC
        TableTheme.MIDNIGHT -> MIDNIGHT
        TableTheme.NEON -> NEON
        TableTheme.CHERRY -> CHERRY
    }
}
