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
        feltBase = i(18, 62, 126),
        feltFiberLight = i(170, 205, 245),
        feltFiberDark = i(4, 16, 42),
        feltLine = i(205, 228, 250),
        woodDark = i(22, 17, 15), woodMid = i(42, 31, 27), woodLight = i(68, 50, 41),
        floorDark = i(19, 17, 17), floorMid = i(40, 32, 28), floorLight = i(64, 52, 43),
        mapleDark = i(178, 158, 130), mapleMid = i(210, 194, 166), mapleLight = i(232, 220, 198),
        rugWine = rgb(24, 38, 72), rugWineDark = rgb(12, 22, 44), rugNavy = rgb(10, 22, 38),
        rugTeal = rgb(30, 82, 100), rugGold = rgb(170, 138, 82), rugGoldLight = rgb(205, 178, 120),
        rugIvory = rgb(205, 205, 196), rugVine = rgb(140, 150, 170),
        envBg = i(
            argb(255, 6, 8, 14), argb(255, 14, 18, 30), argb(255, 28, 36, 58), argb(255, 40, 50, 74),
            argb(255, 22, 28, 42), argb(255, 10, 38, 68), argb(255, 16, 66, 120), argb(255, 14, 58, 108),
            argb(255, 6, 26, 48), argb(255, 3, 10, 20),
        ),
        envCeilingGlow = i(argb(56, 180, 205, 255), argb(24, 150, 185, 250), argb(0, 130, 165, 240)),
        envLamp = i(
            argb(255, 246, 250, 255), argb(252, 225, 238, 255), argb(232, 180, 215, 255),
            argb(90, 90, 140, 200), argb(0, 40, 70, 120),
        ),
        envLampCore = i(argb(220, 244, 248, 255), argb(160, 210, 230, 255), argb(0, 150, 180, 240)),
        envSconce = i(argb(190, 170, 205, 255), argb(96, 110, 160, 235), argb(0, 70, 100, 180)),
        envFeltGlow = i(argb(26, 130, 180, 250), argb(0, 80, 130, 200)),
        lightColor = f(0.83f, 0.86f, 0.92f),
        ballLight = f(0.96f, 0.96f, 1.0f),
        clearColor = f(0.005f, 0.010f, 0.020f),
        feltTint = f(0.95f, 0.97f, 1.0f),
        feltSheen = f(0.14f, 0.24f, 0.44f),
        floorTint = f(0.90f, 0.88f, 0.86f),
        rugTint = f(2.65f, 2.55f, 2.5f),
        cueGrip = f(0.05f, 0.075f, 0.14f),
        cueJoint = f(0.76f, 0.83f, 0.92f),
        cueShaft = f(0.95f, 0.97f, 1.0f),
        cueFerrule = f(0.92f, 0.95f, 0.98f),
        cueTip = f(0.14f, 0.58f, 0.86f),
        chalkTint = f(0.10f, 0.30f, 0.66f),
    )

    val NEON = TableThemeSpec(
        id = TableTheme.NEON.id,
        feltBase = i(32, 18, 72),
        feltFiberLight = i(130, 230, 255),
        feltFiberDark = i(10, 5, 28),
        feltLine = i(120, 245, 255),
        woodDark = i(14, 13, 20), woodMid = i(26, 22, 36), woodLight = i(46, 38, 62),
        floorDark = i(12, 12, 18), floorMid = i(24, 22, 32), floorLight = i(38, 34, 48),
        mapleDark = i(66, 74, 98), mapleMid = i(92, 102, 130), mapleLight = i(120, 132, 162),
        rugWine = rgb(34, 16, 64), rugWineDark = rgb(16, 8, 30), rugNavy = rgb(10, 16, 40),
        rugTeal = rgb(20, 140, 150), rugGold = rgb(235, 95, 185), rugGoldLight = rgb(110, 235, 245),
        rugIvory = rgb(225, 225, 240), rugVine = rgb(180, 90, 220),
        envBg = i(
            argb(255, 5, 5, 12), argb(255, 14, 10, 26), argb(255, 28, 18, 48), argb(255, 40, 24, 66),
            argb(255, 18, 14, 32), argb(255, 12, 30, 58), argb(255, 20, 68, 108), argb(255, 18, 58, 96),
            argb(255, 7, 24, 44), argb(255, 3, 8, 18),
        ),
        envCeilingGlow = i(argb(64, 235, 100, 220), argb(26, 110, 220, 255), argb(0, 80, 160, 255)),
        envLamp = i(
            argb(255, 245, 250, 255), argb(252, 200, 240, 255), argb(232, 170, 140, 255),
            argb(90, 110, 60, 180), argb(0, 60, 30, 100),
        ),
        envLampCore = i(argb(220, 250, 248, 255), argb(160, 220, 225, 255), argb(0, 150, 160, 255)),
        envSconce = i(argb(190, 255, 120, 220), argb(96, 100, 230, 255), argb(0, 60, 120, 200)),
        envFeltGlow = i(argb(30, 160, 100, 255), argb(0, 60, 180, 220)),
        lightColor = f(0.80f, 0.80f, 0.95f),
        ballLight = f(0.92f, 0.90f, 1.0f),
        clearColor = f(0.004f, 0.004f, 0.014f),
        feltTint = f(0.95f, 0.96f, 1.0f),
        feltSheen = f(0.20f, 0.15f, 0.44f),
        floorTint = f(0.88f, 0.86f, 0.94f),
        rugTint = f(2.65f, 2.55f, 2.7f),
        cueGrip = f(0.05f, 0.04f, 0.09f),
        cueJoint = f(0.72f, 0.78f, 0.92f),
        cueShaft = f(1.0f, 1.0f, 1.0f),
        cueFerrule = f(0.82f, 0.88f, 0.98f),
        cueTip = f(0.18f, 0.90f, 0.88f),
        chalkTint = f(0.22f, 0.85f, 0.86f),
    )

    val CHERRY = TableThemeSpec(
        id = TableTheme.CHERRY.id,
        feltBase = i(98, 26, 34),
        feltFiberLight = i(240, 180, 175),
        feltFiberDark = i(32, 6, 10),
        feltLine = i(248, 205, 190),
        woodDark = i(32, 13, 11), woodMid = i(62, 26, 20), woodLight = i(100, 46, 32),
        floorDark = i(24, 13, 11), floorMid = i(46, 26, 21), floorLight = i(72, 42, 32),
        mapleDark = i(168, 132, 86), mapleMid = i(208, 174, 120), mapleLight = i(236, 208, 160),
        rugWine = rgb(72, 20, 24), rugWineDark = rgb(40, 10, 14), rugNavy = rgb(20, 30, 44),
        rugTeal = rgb(34, 70, 66), rugGold = rgb(160, 120, 64), rugGoldLight = rgb(198, 162, 96),
        rugIvory = rgb(206, 184, 146), rugVine = rgb(165, 125, 76),
        envBg = i(
            argb(255, 8, 6, 7), argb(255, 20, 14, 12), argb(255, 42, 26, 20), argb(255, 62, 36, 24),
            argb(255, 30, 20, 17), argb(255, 22, 46, 30), argb(255, 34, 84, 52), argb(255, 28, 72, 46),
            argb(255, 12, 30, 20), argb(255, 5, 11, 8),
        ),
        envCeilingGlow = i(argb(64, 255, 190, 130), argb(28, 255, 170, 100), argb(0, 255, 160, 90)),
        envLamp = i(
            argb(255, 255, 248, 230), argb(252, 255, 230, 190), argb(232, 255, 196, 130),
            argb(90, 200, 118, 62), argb(0, 120, 64, 30),
        ),
        envLampCore = i(argb(220, 255, 244, 220), argb(160, 255, 220, 170), argb(0, 255, 190, 120)),
        envSconce = i(argb(190, 255, 196, 130), argb(96, 235, 150, 80), argb(0, 180, 100, 55)),
        envFeltGlow = i(argb(28, 250, 180, 140), argb(0, 160, 100, 90)),
        lightColor = f(0.90f, 0.80f, 0.66f),
        ballLight = f(1.0f, 0.88f, 0.72f),
        clearColor = f(0.014f, 0.010f, 0.008f),
        feltTint = f(0.97f, 0.94f, 0.93f),
        feltSheen = f(0.42f, 0.15f, 0.16f),
        floorTint = f(0.95f, 0.88f, 0.82f),
        rugTint = f(2.75f, 2.55f, 2.4f),
        cueGrip = f(0.17f, 0.055f, 0.05f),
        cueJoint = f(0.88f, 0.76f, 0.48f),
        cueShaft = f(1.0f, 0.98f, 0.92f),
        cueFerrule = f(0.98f, 0.92f, 0.82f),
        cueTip = f(0.20f, 0.40f, 0.78f),
        chalkTint = f(0.12f, 0.32f, 0.70f),
    )

    fun spec(id: String?): TableThemeSpec = when (TableTheme.fromId(id)) {
        TableTheme.CLASSIC -> CLASSIC
        TableTheme.MIDNIGHT -> MIDNIGHT
        TableTheme.NEON -> NEON
        TableTheme.CHERRY -> CHERRY
    }
}
