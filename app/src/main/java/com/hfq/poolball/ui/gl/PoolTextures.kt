package com.hfq.poolball.ui.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLUtils
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 程序化贴图生成与上传（球面号码、台呢、胡桃木、地板、阴影等，不依赖外部图片素材）。 */
object PoolTextures {
    const val BALL_TEX_W = 768
    const val BALL_TEX_H = 384

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    fun upload(bitmap: Bitmap, repeatU: Boolean, repeatV: Boolean, mipmaps: Boolean = true): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val tex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        if (mipmaps) GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER,
            if (mipmaps) GLES30.GL_LINEAR_MIPMAP_LINEAR else GLES30.GL_LINEAR,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S,
            if (repeatU) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE,
        )
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T,
            if (repeatV) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE,
        )
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        bitmap.recycle()
        return tex
    }

    /**
     * 可无缝平铺的 1D 木纹剖面（沿 V 方向有整数倍频率，周期 H）。
     * 返回 -1..1 的灰度纹理，之后按 U 方向做周期弯曲即可得到长条木纹。
     */
    private fun grainProfile(h: Int, seed: Long, warpBias: Float = 0f): FloatArray {
        val rnd = java.util.Random(seed)
        val freqs = intArrayOf(3, 5, 8, 13, 21, 34, 55, 89)
        val amps = floatArrayOf(0.20f, 0.18f, 0.15f, 0.12f, 0.09f, 0.06f, 0.04f, 0.022f)
        val phases = FloatArray(freqs.size) { rnd.nextFloat() * 6.2831855f }
        val out = FloatArray(h)
        var norm = 0f
        for (a in amps) norm += a
        for (y in 0 until h) {
            var s = 0f
            for (k in freqs.indices) {
                s += amps[k] * sin(2.0 * PI * freqs[k] * y / h + phases[k]).toFloat()
            }
            out[y] = (s / norm) + warpBias
        }
        return out
    }

    private fun sampleWrappedWarp(
        profile: FloatArray,
        y: Float,
        warpPx: Float,
    ): Float {
        val h = profile.size
        var yy = (y + warpPx) % h
        if (yy < 0f) yy += h
        // 浮点舍入可能把 -ε 加到恰好 1024，回绕到 0 避免越界
        if (yy >= h) yy -= h
        var i0 = yy.toInt()
        if (i0 < 0) i0 = 0
        if (i0 >= h) i0 = 0
        val i1 = if (i0 + 1 >= h) 0 else i0 + 1
        val f = yy - i0
        return profile[i0] * (1f - f) + profile[i1] * f
    }

    private fun mix3(a: IntArray, b: IntArray, k: Float): Int {
        val c = k.coerceIn(0f, 1f)
        return argb(
            255,
            (a[0] + (b[0] - a[0]) * c + 0.5f).toInt(),
            (a[1] + (b[1] - a[1]) * c + 0.5f).toInt(),
            (a[2] + (b[2] - a[2]) * c + 0.5f).toInt(),
        )
    }

    /**
     * 台呢：深祖母绿锦标赛台呢，细密织纹 + 四周库边环境光遮蔽 + 袋口阴影 + 开球线/置球点。
     * 中央 Logo 旋转 90°，使默认母球端（竖屏）视角下横向可读。u 沿 X（长边），v 沿 Z（短边）。
     */
    fun feltBitmap(displayTypeface: Typeface): Bitmap {
        val w = 1024
        val h = 512
        val rnd = java.util.Random(20261227L)
        val pixels = IntArray(w * h)
        val twoPi = 2.0 * PI
        val halfL = com.hfq.poolball.physics.PoolSpec.VIS_L
        val halfW = com.hfq.poolball.physics.PoolSpec.VIS_W
        val pockets = com.hfq.poolball.physics.PoolSpec.pockets

        for (y in 0 until h) {
            val vNorm = (y + 0.5f) / h
            val zMeters = (vNorm * 2f - 1f) * halfW.toFloat()
            val dvEdge = minOf(vNorm, 1f - vNorm) * (2f * halfW.toFloat())
            for (x in 0 until w) {
                val uNorm = (x + 0.5f) / w
                val xMeters = (uNorm * 2f - 1f) * halfL.toFloat()
                val duEdge = minOf(uNorm, 1f - uNorm) * (2f * halfL.toFloat())
                // 织纹：细密经纬交错 + 非常轻的纤维噪声（高频不刺眼）
                val weave = (sin(twoPi * x / 4.0) * sin(twoPi * y / 4.0) * 2.1 +
                    sin(twoPi * (x + y) / 11.7) * 1.3 +
                    sin(twoPi * (x - y) / 17.3) * 1.0).toFloat()
                val fiber = (rnd.nextFloat() - 0.5f) * 7.5f
                val broad = (sin(twoPi * uNorm * 3.0 + 0.4) * sin(twoPi * vNorm * 2.0) * 3.2f +
                    sin(twoPi * (uNorm * 1.0 - vNorm * 1.5) + 1.1) * 2.0f)
                // 库边下方阴影（边缘压暗）
                val edgeNear = minOf(duEdge, dvEdge)
                val edgeAO = smoothstep(0.004f, 0.090f, edgeNear)
                var shade = 0.62f + 0.38f * edgeAO
                // 紧贴库边的一圈接触阴影
                shade *= 0.82f + 0.18f * smoothstep(0.0f, 0.030f, edgeNear)
                // 袋口周围柔和暗晕
                var pocketAO = 1f
                for (p in pockets) {
                    val d = sqrt((xMeters - p.x).toFloat().pow(2) + (zMeters - p.z).toFloat().pow(2))
                    // 很轻的袋口环境暗角，避免洞口外出现一圈发黑的大晕环
                    val f = smoothstep(0.040f, 0.120f, d)
                    pocketAO = minOf(pocketAO, 0.88f + 0.12f * f)
                }
                shade *= pocketAO
                val r = (13.5f * shade + broad * 0.5f + fiber * 0.35f + weave * 0.55f + 1f).toInt()
                val g = (88f * shade + broad + fiber + weave * 0.7f + 2f).toInt()
                val b = (59f * shade + broad * 0.8f + fiber * 0.8f + weave * 0.5f + 1.5f).toInt()
                pixels[y * w + x] = argb(255, r, g, b)
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        val c = Canvas(bmp)
        val S = w / 1024f // 相对原 1024 宽的画布缩放

        // 轻微巧粉痕迹（低透明度径向斑），让台呢有真实使用感
        val smudges = listOf(
            Triple(headFractionX(), 0.53f, 0.080f),
            Triple(0.56f, 0.42f, 0.055f),
            Triple(0.47f, 0.60f, 0.060f),
            Triple(0.79f, 0.52f, 0.050f),
            Triple(0.34f, 0.46f, 0.045f),
        )
        for ((su, sv, sr) in smudges) {
            val rPx = sr * w
            val smudge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    su * w, sv * h, rPx,
                    intArrayOf(argb(11, 210, 240, 230), argb(5, 200, 235, 225), argb(0, 200, 235, 225)),
                    floatArrayOf(0f, 0.55f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            c.drawCircle(su * w, sv * h, rPx, smudge)
        }

        // 细短绒毛纤维：随机方向短绒线，让台呢近看有布面纤维与方向感
        val fiberRnd = java.util.Random(9917L)
        val fiberLight = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.15f * S; strokeCap = Paint.Cap.ROUND }
        val fiberDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.0f * S; strokeCap = Paint.Cap.ROUND }
        fiberLight.strokeWidth = 0.9f * S
        fiberDark.strokeWidth = 0.9f * S
        for (i in 0 until 3200) {
            val fx = fiberRnd.nextFloat() * w
            val fy = fiberRnd.nextFloat() * h
            val ang = fiberRnd.nextFloat() * 6.2831855f
            val len = (2.5f + fiberRnd.nextFloat() * 5.0f) * S
            val dx = kotlin.math.cos(ang) * len
            val dy = kotlin.math.sin(ang) * len
            val light = fiberRnd.nextBoolean()
            val paint = if (light) fiberLight else fiberDark
            paint.color = if (light) argb(4 + fiberRnd.nextInt(8), 185, 232, 208)
            else argb(4 + fiberRnd.nextInt(8), 3, 28, 18)
            c.drawLine(fx, fy, fx + dx, fy + dy, paint)
        }

        // 开球线
        val headU = ((com.hfq.poolball.physics.PoolSpec.HEAD_X + halfL) / (2.0 * halfL)).toFloat()
        val headX = headU * w
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = argb(30, 220, 244, 230)
            strokeWidth = 2.4f * S
        }
        c.drawLine(headX, 14f * S, headX, h - 14f * S, linePaint)

        // 置球点
        val footU = ((com.hfq.poolball.physics.PoolSpec.FOOT_X + halfL) / (2.0 * halfL)).toFloat()
        val spotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(52, 232, 246, 234) }
        c.drawCircle(footU * w, h * 0.5f, 6.0f * S, spotPaint)
        val headSpot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(40, 232, 246, 234) }
        c.drawCircle(headX, h * 0.5f, 4.5f * S, headSpot)

        // 中央暗纹（旋转 90°，竖屏母球端视角横向可读）
        val cx = w * 0.5f
        val cy = h * 0.5f
        c.save()
        c.translate(cx, cy)
        c.rotate(90f)
        c.translate(-cx, -cy)
        val crest = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * S
            color = argb(34, 198, 238, 214)
        }
        val crestY = cy - 46f * S
        val d = 11.5f * S
        val crestPath = Path().apply {
            moveTo(cx, crestY - d)
            lineTo(cx + d, crestY)
            lineTo(cx, crestY + d)
            lineTo(cx - d, crestY)
            close()
        }
        c.drawPath(crestPath, crest)
        val crestFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = argb(28, 198, 238, 214)
        }
        val d2 = 5f * S
        val crestPath2 = Path().apply {
            moveTo(cx, crestY - d2)
            lineTo(cx + d2, crestY)
            lineTo(cx, crestY + d2)
            lineTo(cx - d2, crestY)
            close()
        }
        c.drawPath(crestPath2, crestFill)
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = displayTypeface
            textSize = 37f * S
            textAlign = Paint.Align.CENTER
            color = argb(33, 190, 236, 210)
            letterSpacing = 0.17f
        }
        c.drawText("POOL CLUB", cx, cy + 13f * S, title)
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 11f * S
            textAlign = Paint.Align.CENTER
            color = argb(30, 190, 236, 210)
            letterSpacing = 0.62f
        }
        c.drawText("BILLIARDS", cx, cy + 34f * S, sub)
        c.restore()
        return bmp
    }

    private fun headFractionX(): Float =
        ((com.hfq.poolball.physics.PoolSpec.HEAD_X + com.hfq.poolball.physics.PoolSpec.VIS_L) /
            (2.0 * com.hfq.poolball.physics.PoolSpec.VIS_L)).toFloat()

    /**
     * 台球厅复古东方地毯（1120×768，与地毯平面对齐）：
     * 深酒红底色 + 藏青/暗金多重边框 + 中央菱形团花 + 四角纹章 + 织物噪点与磨旧色调。
     * 用于球台下方，使画面有真实场地环境而不是黑色虚空。
     */
    fun rugBitmap(): Bitmap {
        val w = 1120
        val h = 768
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val wine = Color.rgb(70, 22, 27)
        val wineDark = Color.rgb(44, 13, 17)
        val navy = Color.rgb(18, 34, 48)
        val teal = Color.rgb(30, 68, 70)
        val gold = Color.rgb(150, 112, 64)
        val goldLight = Color.rgb(186, 150, 92)
        val ivory = Color.rgb(198, 178, 140)
        c.drawColor(wineDark)

        fun fillRect(l: Float, t: Float, r: Float, b: Float, col: Int) {
            c.drawRect(l, t, r, b, Paint().apply { color = col })
        }
        fun frame(l: Float, t: Float, r: Float, b: Float, col: Int, stroke: Float) {
            c.drawRect(l, t, r, b, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; color = col; strokeWidth = stroke
            })
        }
        // 外层与边框带
        fillRect(0f, 0f, w.toFloat(), h.toFloat(), wineDark)
        fillRect(18f, 18f, w - 18f, h - 18f, navy)
        fillRect(30f, 30f, w - 30f, h - 30f, wine)
        // 主边框带（暗金花纹）
        val borderOuter = 44f
        val borderInner = 126f
        c.drawRect(borderOuter, borderOuter, w - borderOuter, h - borderOuter, Paint().apply {
            style = Paint.Style.STROKE; color = gold; strokeWidth = 4f
        })
        c.drawRect(borderInner, borderInner, w - borderInner, h - borderInner, Paint().apply {
            style = Paint.Style.STROKE; color = gold; strokeWidth = 5f
        })
        c.drawRect(borderOuter + 9f, borderOuter + 9f, w - borderOuter - 9f, h - borderOuter - 9f, Paint().apply {
            style = Paint.Style.STROKE; color = ivory; strokeWidth = 1.6f
        })
        c.drawRect(borderInner - 9f, borderInner - 9f, w - borderInner + 9f, h - borderInner + 9f, Paint().apply {
            style = Paint.Style.STROKE; color = ivory; strokeWidth = 1.6f
        })

        // 边框上的重复菱形团花
        fun motif(cx: Float, cy: Float, size: Float, body: Int, accent: Int, center: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = body }
            val d = size
            val path = Path().apply {
                moveTo(cx, cy - d); lineTo(cx + d, cy); lineTo(cx, cy + d); lineTo(cx - d, cy); close()
            }
            c.drawPath(path, p)
            val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            val d2 = d * 0.62f
            val path2 = Path().apply {
                moveTo(cx, cy - d2); lineTo(cx + d2, cy); lineTo(cx, cy + d2); lineTo(cx - d2, cy); close()
            }
            c.drawPath(path2, inner)
            val p3 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = center }
            c.drawCircle(cx, cy, d * 0.20f, p3)
            // 小角花
            val p4 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            for (k in 0 until 4) {
                val a = Math.PI * 0.5 * k + Math.PI * 0.25
                c.drawCircle(cx + (Math.cos(a) * d * 1.18).toFloat(), cy + (Math.sin(a) * d * 1.18).toFloat(), d * 0.13f, p4)
            }
        }
        val bandMidL = (borderOuter + borderInner) * 0.5f
        val bandMidR = w - bandMidL
        val bandMidT = bandMidL
        val bandMidB = h - bandMidL
        val stepX = 88f
        var x = borderInner + 40f
        var idx = 0
        while (x < w - borderInner - 20f) {
            val col1 = if (idx % 2 == 0) teal else wine
            val col2 = if (idx % 2 == 0) gold else goldLight
            motif(x, bandMidT, 21f, col1, col2, navy)
            motif(x, bandMidB, 21f, col1, col2, navy)
            x += stepX; idx++
        }
        val stepY = 86f
        var y = borderInner + 36f
        idx = 0
        while (y < h - borderInner - 16f) {
            val col1 = if (idx % 2 == 0) wine else teal
            val col2 = if (idx % 2 == 0) goldLight else gold
            motif(bandMidL, y, 21f, col1, col2, navy)
            motif(bandMidR, y, 21f, col1, col2, navy)
            y += stepY; idx++
        }
        // 四角方形团花
        for (sx in intArrayOf(0, 1)) for (sy in intArrayOf(0, 1)) {
            val cx = if (sx == 0) bandMidL else bandMidR
            val cy = if (sy == 0) bandMidT else bandMidB
            motif(cx, cy, 34f, navy, goldLight, teal)
            motif(cx, cy, 18f, wineDark, gold, ivory)
        }

        // 中央场地
        val fL = borderInner + 4f
        val fT = borderInner + 4f
        val fR = w - borderInner - 4f
        val fB = h - borderInner - 4f
        fillRect(fL, fT, fR, fB, wine)
        frame(fL + 10f, fT + 10f, fR - 10f, fB - 10f, navy, 12f)
        frame(fL + 20f, fT + 20f, fR - 20f, fB - 20f, gold, 2.5f)
        // 中央大团花
        val ccx = w * 0.5f
        val ccy = h * 0.5f
        fun lozenge(cx: Float, cy: Float, rx: Float, ry: Float, col: Int, fill: Boolean) {
            val path = Path().apply {
                moveTo(cx, cy - ry); lineTo(cx + rx, cy); lineTo(cx, cy + ry); lineTo(cx - rx, cy); close()
            }
            c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = col
                style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
                strokeWidth = 3f
            })
        }
        lozenge(ccx, ccy, 300f, 200f, wineDark, true)
        lozenge(ccx, ccy, 286f, 190f, gold, false)
        lozenge(ccx, ccy, 256f, 170f, navy, true)
        lozenge(ccx, ccy, 240f, 158f, teal, false)
        lozenge(ccx, ccy, 204f, 134f, wine, true)
        lozenge(ccx, ccy, 186f, 122f, goldLight, false)
        lozenge(ccx, ccy, 140f, 92f, navy, true)
        lozenge(ccx, ccy, 96f, 63f, wineDark, true)
        lozenge(ccx, ccy, 70f, 46f, gold, false)
        c.drawCircle(ccx, ccy, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold })
        c.drawCircle(ccx, ccy, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = wineDark })
        // 团花四角的小菱形
        for (k in 0 until 4) {
            val sx = if (k == 0 || k == 3) -1f else 1f
            val sy = if (k < 2) -1f else 1f
            motif(ccx + sx * 138f, ccy + sy * 84f, 18f, teal, goldLight, wineDark)
        }
        // 四角四分之一团花
        for (sx in intArrayOf(0, 1)) for (sy in intArrayOf(0, 1)) {
            val cx = if (sx == 0) fL + 78f else fR - 78f
            val cy = if (sy == 0) fT + 58f else fB - 58f
            val colA = if ((sx + sy) % 2 == 0) navy else teal
            lozenge(cx, cy, 78f, 56f, colA, true)
            lozenge(cx, cy, 62f, 44f, gold, false)
            lozenge(cx, cy, 34f, 24f, wineDark, true)
            c.drawCircle(cx, cy, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = goldLight })
        }
        // 场地中重复的小菱花
        val motifXs = floatArrayOf(0.20f, 0.80f)
        val motifYs = floatArrayOf(0.26f, 0.50f, 0.74f)
        for (mx in motifXs) for (my in motifYs) {
            if (Math.abs(mx - 0.5f) < 0.2f && Math.abs(my - 0.5f) < 0.2f) continue
            motif(fL + (fR - fL) * mx, fT + (fB - fT) * my, 16f, navy, gold, teal)
        }
        for (my in floatArrayOf(0.28f, 0.72f)) {
            motif(ccx, fT + (fB - fT) * my, 15f, teal, goldLight, wineDark)
        }
        // 连接藤蔓细线（低透明度）
        val vine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = argb(70, 170, 132, 78); strokeWidth = 2f
        }
        c.drawOval(ccx - 250f, ccy - 152f, ccx + 250f, ccy + 152f, vine)

        // 织物噪点 + 光色不匀（abrash）+ 四周压暗
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val rnd = java.util.Random(333L)
        val twoPi = 2.0 * PI
        val sinX = FloatArray(w) { sin(it * 2.1).toFloat() }
        val cosX = FloatArray(w) { sin(it * 2.1 + 0.8).toFloat() }
        val sinY = FloatArray(h) { sin(it * 2.3).toFloat() }
        val rowAbr = FloatArray(h) { yy ->
            val yn = yy.toFloat() / h
            (1f + 0.06f * sin(twoPi * yn * 1.6).toFloat())
        }
        val edgeX = FloatArray(w) { smoothstep(0.0f, 0.16f, minOf(it.toFloat() / w, 1f - it.toFloat() / w)) }
        val edgeY = FloatArray(h) { smoothstep(0.0f, 0.115f, minOf(it.toFloat() / h, 1f - it.toFloat() / h)) }
        for (yy in 0 until h) {
            val abr = rowAbr[yy]
            val sy = sinY[yy]
            val ey = edgeY[yy]
            for (xx in 0 until w) {
                val px = pixels[yy * w + xx]
                val weave = (sinX[xx] * sy * 3.0f).toInt()
                val n = (rnd.nextFloat() - 0.5f) * 10f + weave
                // 横向轻微光色不匀（abrash）+ 四周压暗
                val k = abr * (0.78f + 0.22f * minOf(edgeX[xx], ey))
                val r = (((px shr 16) and 0xFF) * k + n).toInt().coerceIn(0, 255)
                val g = (((px shr 8) and 0xFF) * k + n * 0.85f).toInt().coerceIn(0, 255)
                val b = ((px and 0xFF) * k + n * 0.75f).toInt().coerceIn(0, 255)
                pixels[yy * w + xx] = argb(255, r, g, b)
            }
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    /**
     * 库边用可平铺绒布：与台呢采用同一套深祖母绿底色（13.5/88/59）、细密经纬织纹、
     * 低频绒面起伏和随机短绒纤维，使库边与台呢在近看/光照下呈现同一种绒布材质。
     */
    fun clothBitmap(): Bitmap {
        val w = 512
        val h = 512
        val rnd = java.util.Random(41L)
        val pixels = IntArray(w * h)
        val twoPi = 2.0 * PI
        for (y in 0 until h) {
            val yf = y.toDouble() / h
            for (x in 0 until w) {
                val xf = x.toDouble() / w
                // 可平铺周期织纹：密度与台呢贴图一致（4px 经纬 + 斜向绒线）
                val weave = (sin(twoPi * x / 4.0) * sin(twoPi * y / 4.0) * 2.1 +
                    sin(twoPi * 44.0 * (xf + yf)) * 1.3 +
                    sin(twoPi * 30.0 * (xf - yf)) * 1.0).toFloat()
                val broad = (sin(twoPi * 2.0 * xf + 0.4) * sin(twoPi * 2.0 * yf) * 3.0 +
                    sin(twoPi * (1.0 * xf - 2.0 * yf) + 1.1) * 1.8).toFloat()
                val fiber = (rnd.nextFloat() - 0.5f) * 7.5f
                pixels[y * w + x] = argb(
                    255,
                    (13.5f + broad * 0.5f + fiber * 0.35f + weave * 0.55f + 1f).toInt(),
                    (88f + broad + fiber + weave * 0.7f + 2f).toInt(),
                    (59f + broad * 0.8f + fiber * 0.8f + weave * 0.5f + 1.5f).toInt(),
                )
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        val c = Canvas(bmp)
        // 与台呢一致的细短绒毛纤维（四方向绘制保证平铺无缝）
        val fiberRnd = java.util.Random(9917L)
        val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 0.85f; strokeCap = Paint.Cap.ROUND }
        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 0.85f; strokeCap = Paint.Cap.ROUND }
        for (i in 0 until 1800) {
            val fx = fiberRnd.nextFloat() * w
            val fy = fiberRnd.nextFloat() * h
            val ang = fiberRnd.nextFloat() * 6.2831855f
            val len = 2.2f + fiberRnd.nextFloat() * 4.2f
            val dx = kotlin.math.cos(ang) * len
            val dy = kotlin.math.sin(ang) * len
            val light = fiberRnd.nextBoolean()
            val paint = if (light) lightPaint else darkPaint
            paint.color = if (light) argb(4 + fiberRnd.nextInt(8), 185, 232, 208)
            else argb(4 + fiberRnd.nextInt(8), 3, 28, 18)
            for (ox in intArrayOf(-w, 0, w)) {
                for (oy in intArrayOf(-h, 0, h)) {
                    val x0 = fx + ox; val y0 = fy + oy
                    if (x0 + len < 0 || x0 - len > w || y0 + len < 0 || y0 - len > h) continue
                    c.drawLine(x0, y0, x0 + dx, y0 + dy, paint)
                }
            }
        }
        return bmp
    }

    /**
     * 黑胡桃木（可平铺）：深巧克力/咖啡色底、低对比细直纹 + 轻微山形纹 + 细棕眼；
     * 避免夸张的大波浪与亮色带，呈现沉稳的黑胡桃木质。纹理方向沿 U；用于木框、裙板、桌腿。
     */
    fun woodBitmap(): Bitmap {
        val w = 1024
        val h = 1024
        val rnd = java.util.Random(77L)
        val pixels = IntArray(w * h)
        val twoPi = 2.0 * PI
        val profile = grainProfile(h, 9001L)
        val fineProfile = grainProfile(h, 9002L)
        // 黑胡桃色板：深咖啡底、暗褐中调、克制的暖棕高光
        val dark = intArrayOf(26, 18, 14)
        val mid = intArrayOf(46, 31, 24)
        val light = intArrayOf(72, 49, 36)

        // 温和的纹理弯曲：保留黑胡桃细长丝理与轻微山形，但不是夸张大波浪
        val warpCols = FloatArray(w) { x ->
            val u = x.toDouble() / w
            (12.0 * sin(twoPi * (u + 0.13 * sin(twoPi * 2.0 * u + 0.4)) + 0.2) +
                5.0 * sin(twoPi * (2.0 * u) + 1.1) +
                2.4 * sin(twoPi * (3.0 * u) + 0.3) +
                1.3 * sin(twoPi * (5.0 * u) + 2.0)).toFloat()
        }
        for (y in 0 until h) {
            for (x in 0 until w) {
                val warp = warpCols[x]
                val g = sampleWrappedWarp(profile, y.toFloat(), warp)
                val t = ((g + 1f) * 0.5f).coerceIn(0f, 1f)
                // 保留黑胡桃深沉底色，同时让木纹清晰可见（避免光滑塑料感）
                val tt = (0.5f + (t - 0.5f) * 0.84f).coerceIn(0f, 1f)
                val base = if (tt < 0.52f) mix3(dark, mid, tt / 0.52f) else mix3(mid, light, (tt - 0.52f) / 0.48f)

                // 细直丝理
                val fine = sampleWrappedWarp(fineProfile, y.toFloat() * 3.0f + 17f, warp * 2.2f + 5f)
                val fineK = 0.925f + 0.075f * fine
                // 深色棕眼/矿物线：可见但不刺眼
                val line = sampleWrappedWarp(profile, y.toFloat(), warp * 1.15f + 7f)
                val poreK = (if (line < -0.58f) 0.78f else 1.0f) * fineK
                val noise = (rnd.nextFloat() - 0.5f) * 3.2f
                val r = ((base shr 16 and 0xFF) * poreK + noise).toInt()
                val gg = ((base shr 8 and 0xFF) * poreK + noise * 0.72f).toInt()
                val b = ((base and 0xFF) * poreK + noise * 0.5f).toInt()
                pixels[y * w + x] = argb(255, r, gg, b)
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    /** 深色胡桃木地板（可平铺）：宽板实木、长条木纹、板缝与错缝，低饱和暖色。 */
    fun floorBitmap(): Bitmap {
        val w = 1024
        val h = 1024
        val rnd = java.util.Random(109L)
        val pixels = IntArray(w * h)
        val twoPi = 2.0 * PI
        val planks = 8
        val plankH = h / planks
        // 每块板略有不同的纹理相位与色调
        val profiles = Array(planks) { i -> grainProfile(h, 500L + i * 37L) }
        val rowShifts = IntArray(planks) { i -> (i * 173 + 61) % w }
        val dark = intArrayOf(24, 18, 14)
        val mid = intArrayOf(49, 35, 26)
        val light = intArrayOf(78, 57, 40)
        val jointPos = Array(planks) { i -> intArrayOf((i * 257 + 96) % w, (i * 257 + 96 + 512) % w) }

        val warps = Array(planks) { row ->
            FloatArray(w) { x ->
                val u = x.toDouble() / w
                (36.0 * sin(twoPi * (u + 0.22 * sin(twoPi * 2.0 * u + row * 1.3)) + row * 0.9) +
                    12.0 * sin(twoPi * (3.0 * u) + row * 2.1) +
                    4.0 * sin(twoPi * (7.0 * u) + 0.4)).toFloat()
            }
        }
        for (y in 0 until h) {
            val row = y / plankH
            val localY = y - row * plankH
            val profile = profiles[row]
            val rowTint = 0.92f + 0.10f * sin(row * 1.7f + 0.5f)
            val rowWarp = warps[row]
            for (x in 0 until w) {
                val warp = rowWarp[x]
                val g = sampleWrappedWarp(profile, localY.toFloat() + row * 37f, warp)
                val t = ((g + 1f) * 0.5f).coerceIn(0f, 1f)
                val tt = t * t * (3f - 2f * t)
                val base = if (tt < 0.5f) mix3(dark, mid, tt * 2f) else mix3(mid, light, (tt - 0.5f) * 2f)
                val fine = sampleWrappedWarp(profile, localY.toFloat() * 3.5f + row * 53f, warp * 3.5f + 11f)
                val fineK = 0.93f + 0.07f * fine
                val noise = (rnd.nextFloat() - 0.5f) * 4.0f
                var r = (base shr 16 and 0xFF) * rowTint * fineK + noise
                var gg = (base shr 8 and 0xFF) * rowTint * fineK + noise * 0.8f
                var b = (base and 0xFF) * rowTint * fineK + noise * 0.65f
                // 沿 U 方向的板缝（横向缝）
                val seam = minOf(localY, plankH - 1 - localY)
                if (seam < 2) {
                    val k = if (seam == 0) 0.35f else 0.70f
                    r *= k; gg *= k; b *= k
                }
                // 板端接缝（竖向短缝）
                val j1 = jointPos[row][0]
                val j2 = jointPos[row][1]
                val dx1 = minOf(Math.abs(x - j1), w - Math.abs(x - j1))
                val dx2 = minOf(Math.abs(x - j2), w - Math.abs(x - j2))
                val dJoint = minOf(dx1, dx2)
                if (dJoint < 2) {
                    val k = if (dJoint == 0) 0.42f else 0.72f
                    r *= k; gg *= k; b *= k
                }
                pixels[y * w + x] = argb(255, r.toInt(), gg.toInt(), b.toInt())
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    private fun solidColor(id: Int): Int = when (id) {
        1, 9 -> Color.rgb(236, 182, 14)       // 黄
        2, 10 -> Color.rgb(20, 78, 188)       // 蓝
        3, 11 -> Color.rgb(198, 30, 26)       // 红
        4, 12 -> Color.rgb(92, 28, 138)       // 紫
        5, 13 -> Color.rgb(232, 108, 10)      // 橙
        6, 14 -> Color.rgb(16, 122, 58)       // 绿
        7, 15 -> Color.rgb(122, 16, 30)       // 栗
        else -> Color.rgb(15, 17, 20)         // 8 号黑
    }

    /**
     * 球面等距柱状贴图（768×384）：实色球全色底；花色球上下白帽 + 赤道色带；
     * 数字白圆位于赤道两侧（u=0.25 与 0.75 正反面）；母球带 6 个红点便于观察旋转。
     */
    fun ballBitmap(id: Int, displayTypeface: Typeface): Bitmap {
        val w = BALL_TEX_W
        val h = BALL_TEX_H
        val S = h / 256f
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val white = Color.rgb(248, 244, 234)

        if (id == 0) {
            c.drawColor(Color.rgb(247, 243, 233))
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(198, 46, 42) }
            val dotHi = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(80, 255, 255, 255) }
            val dots = listOf(
                0.125 to 0.5, 0.375 to 0.5, 0.625 to 0.5, 0.875 to 0.5,
                0.25 to 0.35, 0.75 to 0.65,
            )
            for ((u, v) in dots) {
                val cx = (u * w).toFloat()
                val cy = (v * h).toFloat()
                c.drawCircle(cx, cy, 10.5f * S, dot)
                c.drawCircle(cx - 2.8f * S, cy - 2.8f * S, 3.4f * S, dotHi)
            }
            return bmp
        }

        val base = solidColor(id)
        val striped = id in 9..15
        if (striped) {
            c.drawColor(white)
            val band = Paint().apply { color = base }
            // 纬度约 ±34° 的色带（v ∈ [0.31, 0.69]）
            c.drawRect(0f, h * 0.31f, w.toFloat(), h * 0.69f, band)
            val edge = Paint().apply { color = argb(45, 0, 0, 0) }
            c.drawRect(0f, h * 0.31f, w.toFloat(), h * 0.31f + 2f * S, edge)
            c.drawRect(0f, h * 0.69f - 2f * S, w.toFloat(), h * 0.69f, edge)
        } else {
            c.drawColor(base)
        }

        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f * S
            color = argb(70, 0, 0, 0)
        }
        val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = displayTypeface
            color = Color.rgb(17, 18, 20)
            textAlign = Paint.Align.CENTER
            textSize = (if (id >= 10) 43f else 48f) * S
        }
        val fm = numberPaint.fontMetrics
        val text = id.toString()
        val radius = 36.5f * S
        val cy = h * 0.5f
        for (cx in floatArrayOf(w * 0.25f, w * 0.75f)) {
            c.drawCircle(cx, cy, radius, circlePaint)
            c.drawCircle(cx, cy, radius - 0.9f * S, rimPaint)
            val baseline = cy - (fm.ascent + fm.descent) * 0.5f
            c.drawText(text, cx, baseline, numberPaint)
        }
        return bmp
    }

    /**
     * 球面反射环境（等距柱状投影 1024×512）：
     * 上方：暗色天花板 + 三盏暖色长条灯罩 + 天花梁剪影 + 两侧暖色壁灯；
     * 下方：大面积绿色台呢倒影（越靠下越暗），模拟真实球厅里球面反射出的环境。
     * 水平方向按“-X（母球端/相机侧）”为中心对齐，u=0.5 对应正对镜头的反射方向。
     */
    fun envBitmap(): Bitmap {
        val w = 1024
        val h = 512
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // 垂直渐变：天花板暗 → 暖墙 → 台呢绿 → 地板暗
        val bg = Paint().apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    argb(255, 8, 7, 8),
                    argb(255, 19, 15, 13),
                    argb(255, 38, 27, 21),
                    argb(255, 56, 36, 24),
                    argb(255, 28, 21, 18),
                    argb(255, 14, 54, 36),
                    argb(255, 20, 102, 68),
                    argb(255, 17, 86, 58),
                    argb(255, 8, 36, 25),
                    argb(255, 4, 13, 10),
                ),
                floatArrayOf(0.0f, 0.17f, 0.32f, 0.46f, 0.50f, 0.525f, 0.56f, 0.72f, 0.88f, 1.0f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)

        fun glowOval(cx: Float, cy: Float, rx: Float, ry: Float, colors: IntArray, stops: FloatArray) {
            c.save()
            c.translate(cx, cy)
            c.scale(1f, ry / rx)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(0f, 0f, rx, colors, stops, android.graphics.Shader.TileMode.CLAMP)
            }
            c.drawCircle(0f, 0f, rx, p)
            c.restore()
        }

        // 暖色环境雾光（灯罩周围的天花板被柔光照亮）
        glowOval(512f, 82f, 310f, 66f, intArrayOf(argb(60, 255, 190, 120), argb(26, 255, 180, 110), argb(0, 255, 170, 100)), floatArrayOf(0f, 0.55f, 1f))

        // 天花梁/吊架剪影，增加反射层次
        val beamDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(140, 8, 7, 7); strokeWidth = 16f }
        c.drawLine(300f, 0f, 300f, 150f, beamDark)
        c.drawLine(724f, 0f, 724f, 150f, beamDark)
        c.drawLine(0f, 112f, w.toFloat(), 112f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(95, 8, 7, 7); strokeWidth = 9f })

        // 单个大的暖色矩形面光源灯罩（宽约 1.32m × 深 0.48m），与场景单一大平面顶灯一致
        val lampColors = intArrayOf(argb(255, 255, 250, 236), argb(252, 255, 236, 200), argb(232, 255, 208, 148), argb(90, 200, 128, 64), argb(0, 120, 70, 30))
        val lampStops = floatArrayOf(0f, 0.42f, 0.72f, 0.90f, 1f)
        glowOval(512f, 74f, 185f, 48f, lampColors, lampStops)
        glowOval(512f, 74f, 120f, 24f, intArrayOf(argb(220, 255, 246, 226), argb(160, 255, 226, 180), argb(0, 255, 200, 130)), floatArrayOf(0f, 0.55f, 1f))

        // 两侧墙面暖色壁灯
        val sconceColors = intArrayOf(argb(190, 255, 206, 140), argb(96, 235, 160, 90), argb(0, 180, 110, 60))
        glowOval(128f, 212f, 80f, 30f, sconceColors, floatArrayOf(0f, 0.5f, 1f))
        glowOval(896f, 212f, 80f, 30f, sconceColors, floatArrayOf(0f, 0.5f, 1f))

        // 台呢倒影中的淡淡顶灯光斑
        glowOval(512f, 330f, 220f, 60f, intArrayOf(argb(26, 180, 240, 200), argb(0, 120, 200, 160)), floatArrayOf(0f, 1f))
        return bmp
    }

    /**
     * 浅色枫木（用于球杆前肢，可平铺）：纹理沿 V（球杆长度方向）延伸，
     * 在圆周方向 U 上变化，贴合 taper 圆柱的 UV 排布。
     */
    fun mapleBitmap(): Bitmap {
        val w = 256
        val h = 512
        val rnd = java.util.Random(808L)
        val pixels = IntArray(w * h)
        val twoPi = 2.0 * PI
        // 预先按列计算木纹灰度（沿长度方向只有缓慢弯曲）
        // 枫木前肢：淡奶油色、细直顺纹、低对比（避免橙黄大波浪像塑料/蛇皮）
        val dark = intArrayOf(178, 158, 130)
        val mid = intArrayOf(210, 194, 166)
        val light = intArrayOf(232, 220, 198)
        for (y in 0 until h) {
            val v = y.toDouble() / h
            for (x in 0 until w) {
                val u = x.toDouble() / w
                val warp = 0.018 * sin(twoPi * v * 2.0 + 0.4) + 0.008 * sin(twoPi * v * 5.0 + 1.3)
                val g = (0.5 + 0.20 * sin(twoPi * ((u + warp) * 6.0)) +
                    0.11 * sin(twoPi * ((u + warp * 1.3) * 13.0) + 0.8) +
                    0.06 * sin(twoPi * ((u + warp * 1.7) * 27.0) + 2.1)).coerceIn(0.0, 1.0)
                val t = g * g * (3.0 - 2.0 * g)
                val tt = 0.5f + (t - 0.5f) * 0.72f
                val base = if (tt < 0.55) mix3(dark, mid, (tt / 0.55).toFloat()) else mix3(mid, light, ((tt - 0.55) / 0.45).toFloat())
                val noise = (rnd.nextFloat() - 0.5f) * 3.2f
                pixels[y * w + x] = argb(
                    255,
                    ((base shr 16 and 0xFF) + noise).toInt(),
                    ((base shr 8 and 0xFF) + noise * 0.75f).toInt(),
                    ((base and 0xFF) + noise * 0.5f).toInt(),
                )
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    /**
     * 深棕皮革袋口圈（可平铺）：细皮纹 + 顶部明线缝线。
     * 映射到 torus 网格时 u 绕袋口 4 圈、v 绕管截面 2 圈，缝线位于管顶（v=0.5）。
     */
    fun leatherBitmap(): Bitmap {
        val w = 256
        val h = 128
        val rnd = java.util.Random(515L)
        val pixels = IntArray(w * h)
        val twoPi = 2.0 * PI
        for (y in 0 until h) {
            for (x in 0 until w) {
                // 皮纹：低频起伏 + 细颗粒
                val grain = (sin(twoPi * x / 16.0 + 0.7 * sin(twoPi * y / 32.0)) * 3.0 +
                    sin(twoPi * (x + y * 2) / 23.0) * 2.0).toFloat()
                val noise = (rnd.nextFloat() - 0.5f) * 14f
                val base = 33f + grain * 0.8f + noise * 0.55f
                val r = (base * 1.08f + 3f).toInt()
                val g = (base * 0.74f + 2f).toInt()
                val b = (base * 0.56f + 2f).toInt()
                pixels[y * w + x] = argb(255, r, g, b)
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        val c = Canvas(bmp)
        // 缝线槽（暗）与明线（米白短针脚）
        val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = argb(130, 12, 7, 5)
            strokeWidth = 5.5f
            style = Paint.Style.STROKE
        }
        val stitch = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = argb(228, 204, 174, 128)
            strokeWidth = 2.6f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        for (row in intArrayOf(h / 2, (h * 0.03).toInt())) {
            c.drawLine(0f, row.toFloat() + 2.2f, w.toFloat(), row.toFloat() + 2.2f, groove)
            var sx = 3f
            while (sx < w) {
                c.drawLine(sx, row.toFloat(), minOf(sx + 9f, w.toFloat()), row.toFloat(), stitch)
                sx += 16f
            }
        }
        return bmp
    }

    /**
     * 胡桃木法线/光泽贴图（512×512，可平铺，与 [woodBitmap] 共用同一木纹场）：
     * RGB 为切线空间法线，A 通道为清漆光泽度（棕眼/凹槽处更粗糙）。
     * 用高度场差分生成，供 shader 以 TBN + dFdx/dFdy 做真实凹凸高光。
     */
    fun woodNormalBitmap(): Bitmap {
        val n = 512
        val twoPi = 2.0 * PI
        val profile = grainProfile(n, 9001L)
        val fineProfile = grainProfile(n, 9002L)
        val warpCols = FloatArray(n) { x ->
            val u = x.toDouble() / n
            (12.0 * sin(twoPi * (u + 0.13 * sin(twoPi * 2.0 * u + 0.4)) + 0.2) +
                5.0 * sin(twoPi * (2.0 * u) + 1.1) +
                2.4 * sin(twoPi * (3.0 * u) + 0.3) +
                1.3 * sin(twoPi * (5.0 * u) + 2.0)).toFloat()
        }
        val height = FloatArray(n * n)
        val gloss = FloatArray(n * n)
        for (y in 0 until n) {
            val yf = y.toFloat()
            for (x in 0 until n) {
                val warp = warpCols[x]
                val g = sampleWrappedWarp(profile, yf, warp)
                val fine = sampleWrappedWarp(fineProfile, yf * 2f + 17f, warp * 1.25f + 5f)
                val line = sampleWrappedWarp(profile, yf, warp * 1.2f + 7f)
                // 连续浅槽代替硬阈值，黑胡桃只保留很轻的细丝/棕眼微浮雕
                val pore = maxOf(0f, -(line + 0.48f)) * 0.26f
                val h = 0.095f * g + 0.38f * fine - pore
                height[y * n + x] = h
                val gl = 0.76f + 0.16f * ((g + 1f) * 0.5f) + 0.08f * ((fine + 1f) * 0.5f)
                gloss[y * n + x] = gl.coerceIn(0.64f, 1.0f)
            }
        }
        val pixels = IntArray(n * n)
        val k = 1.18f
        for (y in 0 until n) {
            val up = ((y - 1 + n) % n) * n
            val dn = ((y + 1) % n) * n
            val row = y * n
            for (x in 0 until n) {
                val lf = (x - 1 + n) % n
                val rt = (x + 1) % n
                val dhx = height[row + rt] - height[row + lf]
                val dhy = height[dn + x] - height[up + x]
                // 细棕眼高频颗粒
                val grain = ((x * 73856093) xor (y * 19349663)).let { v ->
                    val hsh = ((v ushr 8) and 0xFF) / 255f
                    (hsh - 0.5f) * 0.03f
                }
                var nx = -dhx * k + grain
                var ny = -dhy * k + grain * 0.5f
                val inv = 1f / kotlin.math.sqrt(nx * nx + ny * ny + 1f)
                nx *= inv; ny *= inv
                val nz = inv
                val r = ((nx * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
                val gg = ((ny * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
                val b = ((nz * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
                // 法线贴图必须保持不透明（Android Bitmap 默认预乘 alpha，若 A<255 会污染 RGB 法线）
                pixels[row + x] = argb(255, r, gg, b)
            }
        }
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, n, 0, 0, n, n)
        return bmp
    }

    /** 枫木球杆前肢法线/光泽贴图（128×256，沿 V 顺纹，与 [mapleBitmap] 同一木纹函数）。 */
    fun mapleNormalBitmap(): Bitmap {
        val w = 128
        val h = 256
        val twoPi = 2.0 * PI
        val height = FloatArray(w * h)
        val gloss = FloatArray(w * h)
        for (y in 0 until h) {
            val v = y.toDouble() / h
            for (x in 0 until w) {
                val u = x.toDouble() / w
                val warp = 0.06 * sin(twoPi * v * 2.0 + 0.4) + 0.025 * sin(twoPi * v * 5.0 + 1.3)
                val g = (0.30 * sin(twoPi * ((u + warp) * 5.0)) +
                    0.17 * sin(twoPi * ((u + warp * 1.4) * 11.0) + 0.8) +
                    0.08 * sin(twoPi * ((u + warp * 2.0) * 23.0) + 2.1)).toFloat()
                height[y * w + x] = g * 0.55f
                val t = (0.5f + g).coerceIn(0f, 1f)
                gloss[y * w + x] = (0.78f + 0.20f * t).coerceIn(0.6f, 1f)
            }
        }
        val pixels = IntArray(w * h)
        val k = 1.15f
        for (y in 0 until h) {
            val up = ((y - 1 + h) % h) * w
            val dn = ((y + 1) % h) * w
            val row = y * w
            for (x in 0 until w) {
                val lf = (x - 1 + w) % w
                val rt = (x + 1) % w
                val dhx = (height[row + rt] - height[row + lf]) * k
                val dhy = (height[dn + x] - height[up + x]) * k
                var nx = -dhx
                var ny = -dhy
                val inv = 1f / kotlin.math.sqrt(nx * nx + ny * ny + 1f)
                nx *= inv; ny *= inv
                val r = ((nx * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
                val gg = ((ny * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
                val b = ((inv * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
                // 法线贴图必须保持不透明（Android Bitmap 默认预乘 alpha，若 A<255 会污染 RGB 法线）
                pixels[row + x] = argb(255, r, gg, b)
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    /**
     * 台呢/绒布微织纹法线贴图（256×256，可平铺）：
     * 经纬交叉起伏 + 斜向绒毛 + 低频绒面起伏 + 细纤维噪声。A 通道为微光泽系数。
     */
    fun feltNormalBitmap(): Bitmap {
        val n = 256
        val rnd = java.util.Random(4242L)
        val height = FloatArray(n * n)
        val twoPi = 2.0 * PI
        for (y in 0 until n) {
            val yf = y.toDouble() / n
            for (x in 0 until n) {
                val xf = x.toDouble() / n
                // 64 周期经纬交织（每周期 4px），32 周期斜向绒线，5/4 周期低频绒面起伏
                val warp = sin(twoPi * 64.0 * xf) * sin(twoPi * 64.0 * yf)
                val weave = sin(twoPi * 32.0 * (xf + yf)) * sin(twoPi * 32.0 * (xf - yf))
                val nap = sin(twoPi * 5.0 * xf + 0.7) * sin(twoPi * 4.0 * yf + 1.3) +
                    sin(twoPi * 9.0 * xf - 3.0 * yf + 0.4) * 0.5
                val fiber = (rnd.nextFloat() - 0.5f) * 0.18f
                height[y * n + x] = (0.55 * warp + 0.30 * weave + 0.08 * nap + 0.14 * fiber).toFloat()
            }
        }
        val pixels = IntArray(n * n)
        val k = 0.85f
        for (y in 0 until n) {
            val up = ((y - 1 + n) % n) * n
            val dn = ((y + 1) % n) * n
            val row = y * n
            for (x in 0 until n) {
                val lf = (x - 1 + n) % n
                val rt = (x + 1) % n
                val dhx = (height[row + rt] - height[row + lf]) * k
                val dhy = (height[dn + x] - height[up + x]) * k
                var nx = -dhx
                var ny = -dhy
                val inv = 1f / kotlin.math.sqrt(nx * nx + ny * ny + 1f)
                nx *= inv; ny *= inv
                val r = ((nx * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
                val gg = ((ny * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
                val b = ((inv * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255)
                pixels[row + x] = argb(255, r, gg, b)
            }
        }
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, n, 0, 0, n, n)
        return bmp
    }

    /**
     * 整张球台投在地面/地毯上的大阴影（512×384）：
     * 按圆角矩形有符号距离场生成——台身轮廓内深、向外经柔和半影渐隐，
     * 映射到世界 3.90m × 2.60m 的平面，配合极淡的径向环境遮蔽层使用。
     */
    fun tableShadowBitmap(): Bitmap {
        val w = 512
        val h = 384
        val halfW = 0.733f
        val halfH = 0.612f
        val corner = 0.030f
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val ny = ((y + 0.5f) / h) * 2f - 1f
            for (x in 0 until w) {
                val nx = ((x + 0.5f) / w) * 2f - 1f
                val qx = kotlin.math.abs(nx) - halfW + corner
                val qy = kotlin.math.abs(ny) - halfH + corner
                val ax = maxOf(qx, 0f)
                val ay = maxOf(qy, 0f)
                val d = kotlin.math.sqrt(ax * ax + ay * ay) + minOf(maxOf(qx, qy), 0f) - corner
                // 从台身外沿开始的柔和半影；内部为深阴影
                val penumbra = 1f - smoothstep(-0.035f, 0.175f, d)
                val coreBoost = 0.86f + 0.14f * (1f - smoothstep(-0.75f, -0.10f, d))
                val a = (penumbra * coreBoost * 0.94f * 255f).toInt().coerceIn(0, 255)
                pixels[y * w + x] = argb(a, 0, 0, 0)
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    /** 袋兜内部纹理：深色皮革/金属网篮的菱形编织暗纹，给黑色袋口一点深度与细节。 */
    fun pocketInteriorBitmap(): Bitmap {
        val w = 256
        val h = 256
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(argb(255, 70, 57, 46))
        // 深色皮革/金属网篮的菱形编织纹理（保持暗色但清晰可辨，不再是一片纯黑）
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 1.8f
            color = argb(205, 175, 145, 112)
        }
        val gap = 18
        for (k in -h until w + h step gap) {
            c.drawLine(k.toFloat(), 0f, k + h.toFloat(), h.toFloat(), linePaint)
            c.drawLine(k.toFloat(), 0f, k - h.toFloat(), h.toFloat(), linePaint)
        }
        // 交点小亮点
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(225, 205, 175, 140) }
        for (y in 0 until h step gap) {
            for (x in 0 until w step gap) {
                c.drawCircle(x + gap * 0.5f, y.toFloat(), 1.3f, dotPaint)
            }
        }
        // 四周压暗，形成袋内阴影
        val rnd = java.util.Random(7731L)
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val cx = w * 0.5f; val cy = h * 0.5f
        for (y in 0 until h) for (x in 0 until w) {
            val dx = (x - cx) / cx; val dy = (y - cy) / cy
            val d = sqrt((dx * dx + dy * dy).toDouble()).toFloat().coerceIn(0f, 1f)
            val k = (0.68f + 0.32f * (1f - d * d)) * (0.88f + rnd.nextFloat() * 0.24f)
            val px = pixels[y * w + x]
            val r = (((px shr 16 and 0xFF) * k).toInt()).coerceIn(0, 255)
            val g = (((px shr 8 and 0xFF) * k).toInt()).coerceIn(0, 255)
            val b = (((px and 0xFF) * k).toInt()).coerceIn(0, 255)
            pixels[y * w + x] = argb(255, r, g, b)
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    /**
     * 袋口开孔遮罩（白色=开孔）：世界矩形映射到 1024×584，
     * 供 lit 片元着色器对台呢/木框/底板做 discard，切出真实半圆形袋口缺口。
     */
    fun pocketCutMaskBitmap(): Bitmap {
        val w = 1024
        val h = 584
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val minX = PoolMeshes.POCKET_CUT_MIN_X
        val maxX = PoolMeshes.POCKET_CUT_MAX_X
        val minZ = PoolMeshes.POCKET_CUT_MIN_Z
        val maxZ = PoolMeshes.POCKET_CUT_MAX_Z
        val sx = w / (maxX - minX)
        val sy = h / (maxZ - minZ)
        for (shape in PoolMeshes.pocketShapesWorld()) {
            val path = Path()
            shape.points.forEachIndexed { i, (x, z) ->
                val px = (x - minX) * sx
                val py = (z - minZ) * sy
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            c.drawPath(path, paint)
        }
        return bmp
    }

    /** 径向柔边阴影（RGBA 黑色），用于球体接触阴影/球台投影。 */
    fun shadowBitmap(size: Int = 128, maxAlpha: Float = 0.62f, power: Float = 1.7f): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val half = (size - 1) / 2f
        for (y in 0 until size) {
            for (x in 0 until size) {
                val dx = (x - half) / half
                val dy = (y - half) / half
                val r = sqrt(dx * dx + dy * dy).coerceIn(0f, 1f)
                val a = ((1f - r).pow(power) * maxAlpha * 255f).toInt().coerceIn(0, 255)
                pixels[y * size + x] = argb(a, 0, 0, 0)
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return bmp
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x < edge0) 0f else 1f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
