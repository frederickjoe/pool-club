package com.hfq.poolball.ui.gl

import com.hfq.poolball.physics.PoolSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** 顶点格式：pos(3) + normal(3) + uv(2)，共 8 个 float。 */
data class MeshData(val vertices: FloatArray, val indices: IntArray)

class MeshBuilder {
    private val v = ArrayList<Float>(1024)
    private val idx = ArrayList<Int>(1024)

    val vertexCount: Int get() = v.size / 8

    fun addVertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, vv: Float): Int {
        val index = v.size / 8
        v.add(x); v.add(y); v.add(z)
        val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-8f)
        v.add(nx / nl); v.add(ny / nl); v.add(nz / nl)
        v.add(u); v.add(vv)
        return index
    }

    fun addTri(a: Int, b: Int, c: Int) {
        idx.add(a); idx.add(b); idx.add(c)
    }

    fun addQuad(a: Int, b: Int, c: Int, d: Int) {
        idx.add(a); idx.add(b); idx.add(c)
        idx.add(a); idx.add(c); idx.add(d)
    }

    fun build(): MeshData = MeshData(v.toFloatArray(), idx.toIntArray())
}

object PoolMeshes {
    private const val WOOD_UV_SCALE = 0.9f

    const val POCKET_CUT_MIN_X = -1.46f
    const val POCKET_CUT_MAX_X = 1.46f
    const val POCKET_CUT_MIN_Z = -0.83f
    const val POCKET_CUT_MAX_Z = 0.83f


    /** 经纬球，半径 1，极轴沿 Y。uv.y=0 在北极、1 在南极。 */
    fun sphere(slices: Int = 64, stacks: Int = 44): MeshData {
        val mb = MeshBuilder()
        for (i in 0..stacks) {
            val vFrac = i.toFloat() / stacks
            val lat = PI * vFrac
            val sinLat = sin(lat).toFloat()
            val cosLat = cos(lat).toFloat()
            for (j in 0..slices) {
                val uFrac = j.toFloat() / slices
                val lon = 2.0 * PI * uFrac
                val x = (sinLat * cos(lon)).toFloat()
                val y = cosLat
                val z = (sinLat * sin(lon)).toFloat()
                mb.addVertex(x, y, z, x, y, z, uFrac, vFrac)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = i * stride + j
                val b = (i + 1) * stride + j
                val c = (i + 1) * stride + j + 1
                val d = i * stride + j + 1
                // 法线朝外：从球外看为逆时针
                if (i == 0) {
                    mb.addTri(a, b, c)
                } else if (i == stacks - 1) {
                    mb.addTri(a, b, d)
                } else {
                    mb.addQuad(a, b, c, d)
                }
            }
        }
        return mb.build()
    }

    /** 带倒角的立方体（实际尺寸，中心在原点）。倒角边能接住高光，木框更立体。 */
    fun beveledBox(hx: Float, hy: Float, hz: Float, bevel: Float, uAlongZ: Boolean = false): MeshData {
        val h = floatArrayOf(hx, hy, hz)
        val b = min(bevel, min(hx, min(hy, hz)) * 0.45f)
        val mb = MeshBuilder()

        fun uvFor(axis: Int, x: Float, y: Float, z: Float): Pair<Float, Float> {
            return when (axis) {
                0 -> (z * WOOD_UV_SCALE) to (y * WOOD_UV_SCALE)
                1 -> if (uAlongZ) (z * WOOD_UV_SCALE) to (x * WOOD_UV_SCALE)
                else (x * WOOD_UV_SCALE) to (z * WOOD_UV_SCALE)
                else -> (x * WOOD_UV_SCALE) to (y * WOOD_UV_SCALE)
            }
        }

        fun addFaceVertex(axis: Int, sign: Int, x: Float, y: Float, z: Float): Int {
            val nx = if (axis == 0) sign.toFloat() else 0f
            val ny = if (axis == 1) sign.toFloat() else 0f
            val nz = if (axis == 2) sign.toFloat() else 0f
            val uv = uvFor(axis, x, y, z)
            return mb.addVertex(x, y, z, nx, ny, nz, uv.first, uv.second)
        }

        // 6 个主面
        for (axis in 0..2) {
            val ua: Int
            val va: Int
            when (axis) {
                0 -> { ua = 2; va = 1 }
                1 -> { if (uAlongZ) { ua = 2; va = 0 } else { ua = 0; va = 2 } }
                else -> { ua = 0; va = 1 }
            }
            for (sign in intArrayOf(-1, 1)) {
                val ids = ArrayList<Int>(4)
                for (us in intArrayOf(-1, 1)) {
                    for (vs in intArrayOf(-1, 1)) {
                        val p = floatArrayOf(0f, 0f, 0f)
                        p[axis] = sign * h[axis]
                        p[ua] = us * (h[ua] - b)
                        p[va] = vs * (h[va] - b)
                        ids.add(addFaceVertex(axis, sign, p[0], p[1], p[2]))
                    }
                }
                // ids 顺序: (-,-), (-,+), (+,-), (+,+)
                mb.addQuad(ids[0], ids[1], ids[3], ids[2])
            }
        }

        fun edgeUv(x: Float, y: Float, z: Float): Pair<Float, Float> =
            ((x + z) * WOOD_UV_SCALE) to ((y + 0.35f * x) * WOOD_UV_SCALE)

        // 12 条倒角边
        val axisPairs = arrayOf(intArrayOf(0, 1, 2), intArrayOf(1, 2, 0), intArrayOf(2, 0, 1))
        for (pair in axisPairs) {
            val a = pair[0]; val bb = pair[1]; val c = pair[2]
            for (sa in intArrayOf(-1, 1)) {
                for (sb in intArrayOf(-1, 1)) {
                    val p1 = FloatArray(3); val p2 = FloatArray(3); val p3 = FloatArray(3); val p4 = FloatArray(3)
                    // p1: A 面, c=-; p2: A 面, c=+; p3: B 面, c=+; p4: B 面, c=-
                    p1[a] = sa * h[a]; p1[bb] = sb * (h[bb] - b); p1[c] = -(h[c] - b)
                    p2[a] = sa * h[a]; p2[bb] = sb * (h[bb] - b); p2[c] = +(h[c] - b)
                    p3[a] = sa * (h[a] - b); p3[bb] = sb * h[bb]; p3[c] = +(h[c] - b)
                    p4[a] = sa * (h[a] - b); p4[bb] = sb * h[bb]; p4[c] = -(h[c] - b)
                    val n = FloatArray(3); n[a] = sa.toFloat(); n[bb] = sb.toFloat()
                    val uv1 = edgeUv(p1[0], p1[1], p1[2]); val uv2 = edgeUv(p2[0], p2[1], p2[2])
                    val uv3 = edgeUv(p3[0], p3[1], p3[2]); val uv4 = edgeUv(p4[0], p4[1], p4[2])
                    val i1 = mb.addVertex(p1[0], p1[1], p1[2], n[0], n[1], n[2], uv1.first, uv1.second)
                    val i2 = mb.addVertex(p2[0], p2[1], p2[2], n[0], n[1], n[2], uv2.first, uv2.second)
                    val i3 = mb.addVertex(p3[0], p3[1], p3[2], n[0], n[1], n[2], uv3.first, uv3.second)
                    val i4 = mb.addVertex(p4[0], p4[1], p4[2], n[0], n[1], n[2], uv4.first, uv4.second)
                    mb.addQuad(i1, i2, i3, i4)
                }
            }
        }

        // 8 个倒角角
        for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) for (sz in intArrayOf(-1, 1)) {
            val px = floatArrayOf(sx * h[0], sy * (h[1] - b), sz * (h[2] - b))
            val py = floatArrayOf(sx * (h[0] - b), sy * h[1], sz * (h[2] - b))
            val pz = floatArrayOf(sx * (h[0] - b), sy * (h[1] - b), sz * h[2])
            val nx = sx.toFloat(); val ny = sy.toFloat(); val nz = sz.toFloat()
            val uvx = edgeUv(px[0], px[1], px[2]); val uvy = edgeUv(py[0], py[1], py[2]); val uvz = edgeUv(pz[0], pz[1], pz[2])
            val ix = mb.addVertex(px[0], px[1], px[2], nx, ny, nz, uvx.first, uvx.second)
            val iy = mb.addVertex(py[0], py[1], py[2], nx, ny, nz, uvy.first, uvy.second)
            val iz = mb.addVertex(pz[0], pz[1], pz[2], nx, ny, nz, uvz.first, uvz.second)
            mb.addTri(ix, iy, iz)
        }
        return mb.build()
    }

    /** 圆环（袋口金属圈），位于 XZ 平面，绕 Y 轴。 */
    fun torus(majorR: Float, tubeR: Float, segMajor: Int = 40, segTube: Int = 14): MeshData {
        val mb = MeshBuilder()
        for (i in 0..segMajor) {
            val theta = 2.0 * PI * i / segMajor
            val ct = cos(theta).toFloat(); val st = sin(theta).toFloat()
            for (j in 0..segTube) {
                val phi = 2.0 * PI * j / segTube
                val cp = cos(phi).toFloat(); val sp = sin(phi).toFloat()
                val rr = majorR + tubeR * cp
                val x = rr * ct
                val y = tubeR * sp
                val z = rr * st
                mb.addVertex(x, y, z, cp * ct, sp, cp * st, i.toFloat() / segMajor * 4f, j.toFloat() / segTube * 2f)
            }
        }
        val stride = segTube + 1
        for (i in 0 until segMajor) {
            for (j in 0 until segTube) {
                val a = i * stride + j
                val b = (i + 1) * stride + j
                val c = (i + 1) * stride + j + 1
                val d = i * stride + j + 1
                mb.addQuad(a, b, c, d)
            }
        }
        return mb.build()
    }

    /** XZ 平面上的矩形，法线 +Y，uv 0..1。 */
    fun plane(halfX: Float = 1f, halfZ: Float = 1f): MeshData {
        val mb = MeshBuilder()
        val a = mb.addVertex(-halfX, 0f, -halfZ, 0f, 1f, 0f, 0f, 0f)
        val b = mb.addVertex(halfX, 0f, -halfZ, 0f, 1f, 0f, 1f, 0f)
        val c = mb.addVertex(halfX, 0f, halfZ, 0f, 1f, 0f, 1f, 1f)
        val d = mb.addVertex(-halfX, 0f, halfZ, 0f, 1f, 0f, 0f, 1f)
        mb.addQuad(a, b, c, d)
        return mb.build()
    }

    /** 单位圆盘（半径 1），XZ 平面，法线 +Y。 */
    fun disc(segments: Int = 32): MeshData {
        val mb = MeshBuilder()
        val center = mb.addVertex(0f, 0f, 0f, 0f, 1f, 0f, 0.5f, 0.5f)
        for (i in 0..segments) {
            val a = 2.0 * PI * i / segments
            val x = cos(a).toFloat(); val z = sin(a).toFloat()
            mb.addVertex(x, 0f, z, 0f, 1f, 0f, 0.5f + x * 0.5f, 0.5f + z * 0.5f)
        }
        for (i in 0 until segments) {
            mb.addTri(center, center + 1 + i, center + 2 + i)
        }
        // 补一个中心顶点后索引从 1 开始，上面 center+1+i = 1+i 正确
        return mb.build()
    }

    /** 沿 +Z 的圆台/圆柱，从 z=0 到 z=length；可指定两端半径。 */
    fun taperedCylinder(r0: Float, r1: Float, length: Float, segments: Int = 16, capStart: Boolean = true, capEnd: Boolean = true): MeshData {
        val mb = MeshBuilder()
        for (i in 0..segments) {
            val a = 2.0 * PI * i / segments
            val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
            val nx = ca * length
            val ny = sa * length
            val nz = r0 - r1
            // z=0 端
            mb.addVertex(ca * r0, sa * r0, 0f, nx, ny, nz, i.toFloat() / segments, 0f)
            // z=length 端
            mb.addVertex(ca * r1, sa * r1, length, nx, ny, nz, i.toFloat() / segments, 1f)
        }
        for (i in 0 until segments) {
            val a = i * 2
            val b = (i + 1) * 2
            mb.addQuad(a, a + 1, b + 1, b)
        }
        if (capStart && r0 > 1e-6f) {
            val c = mb.addVertex(0f, 0f, 0f, 0f, 0f, -1f, 0.5f, 0.5f)
            val first = mb.vertexCount
            for (i in 0..segments) {
                val a = 2.0 * PI * i / segments
                mb.addVertex((cos(a) * r0).toFloat(), (sin(a) * r0).toFloat(), 0f, 0f, 0f, -1f, 0.5f + (cos(a) * 0.5).toFloat(), 0.5f + (sin(a) * 0.5).toFloat())
            }
            for (i in 0 until segments) mb.addTri(c, first + i, first + i + 1)
        }
        if (capEnd && r1 > 1e-6f) {
            val c = mb.addVertex(0f, 0f, length, 0f, 0f, 1f, 0.5f, 0.5f)
            val first = mb.vertexCount
            for (i in 0..segments) {
                val a = 2.0 * PI * i / segments
                mb.addVertex((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat(), length, 0f, 0f, 1f, 0.5f + (cos(a) * 0.5).toFloat(), 0.5f + (sin(a) * 0.5).toFloat())
            }
            // 与杆身一致的背面可见绕序（绘制时 glCullFace(GL_FRONT)），否则端盖会被剔除而露空
            for (i in 0 until segments) mb.addTri(c, first + i + 1, first + i)
        }
        return mb.build()
    }

    /**
     * 四条木框顶轨（带外侧圆角牛鼻线脚 + 内侧小倒角 + 底部凹线），替代方盒，
     * 让清漆高光沿圆弧边缘流动，轮廓更接近真实球台木工。
     * 侧轨沿 X 从 -XOUT 到 +XOUT；端轨沿 Z 从 -VIS_W 到 +VIS_W，与侧轨在角部无缝相接。
     */
    fun rails(): MeshData {
        val railW = PoolSpec.RAIL_W.toFloat()
        val visL = PoolSpec.VIS_L.toFloat()
        val visW = PoolSpec.VIS_W.toFloat()
        val xOut = visL + railW
        val r = 0.022f
        val topY = PoolSpec.RAIL_TOP.toFloat()
        val botY = -0.020f

        data class P(val s: Float, val y: Float, var ns: Float = 0f, var ny: Float = 0f, var vArc: Float = 0f)
        val pts = ArrayList<P>()
        pts.add(P(0f, botY))
        pts.add(P(0f, topY - 0.006f))
        pts.add(P(0.005f, topY))
        pts.add(P(railW - r - 0.004f, topY))
        val cx = railW - r
        val cy = topY - r
        // 从 82° 到 0° 的 1/4 圆弧（已与平顶衔接）
        for (deg in intArrayOf(82, 72, 60, 48, 36, 24, 12, 0)) {
            val a = Math.toRadians(deg.toDouble())
            pts.add(P(cx + (cos(a) * r).toFloat(), cy + (sin(a) * r).toFloat()))
        }
        pts.add(P(railW, 0.012f))
        pts.add(P(railW - 0.002f, 0.002f))
        pts.add(P(railW - 0.007f, -0.010f))
        pts.add(P(railW - 0.014f, botY))
        // 计算闭合轮廓顶点法线与弧长 UV
        val n = pts.size
        var arc = 0f
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val cur = pts[i]
            val next = pts[(i + 1) % n]
            val e1s = cur.s - prev.s; val e1y = cur.y - prev.y
            val e2s = next.s - cur.s; val e2y = next.y - cur.y
            val l1 = kotlin.math.hypot(e1s.toDouble(), e1y.toDouble()).toFloat().coerceAtLeast(1e-6f)
            val l2 = kotlin.math.hypot(e2s.toDouble(), e2y.toDouble()).toFloat().coerceAtLeast(1e-6f)
            // 顺时针闭合轮廓的外法线：(-dy, dx)
            val n1s = -e1y / l1; val n1y = e1s / l1
            val n2s = -e2y / l2; val n2y = e2s / l2
            var ns = n1s + n2s; var ny = n1y + n2y
            val nl = kotlin.math.hypot(ns.toDouble(), ny.toDouble()).toFloat().coerceAtLeast(1e-6f)
            cur.ns = ns / nl; cur.ny = ny / nl
            cur.vArc = arc
            arc += l2
        }

        val mb = MeshBuilder()
        val uvScale = 0.9f

        fun buildExtrusion(alongX: Boolean, sign: Float) {
            val count = pts.size
            val base = mb.vertexCount
            // 两端剖面顶点（按挤出方向）
            for (p in pts) {
                // 端 A（负方向：x0 或 z0）
                if (alongX) {
                    val z = sign * (visW + p.s)
                    mb.addVertex(-xOut, p.y, z, 0f, p.ny, sign * p.ns, -xOut * uvScale, p.vArc * uvScale)
                } else {
                    val x = sign * (visL + p.s)
                    mb.addVertex(x, p.y, -visW, sign * p.ns, p.ny, 0f, -visW * uvScale, p.vArc * uvScale)
                }
            }
            // 端 B（正方向）
            for (p in pts) {
                if (alongX) {
                    val z = sign * (visW + p.s)
                    mb.addVertex(xOut, p.y, z, 0f, p.ny, sign * p.ns, xOut * uvScale, p.vArc * uvScale)
                } else {
                    val x = sign * (visL + p.s)
                    mb.addVertex(x, p.y, visW, sign * p.ns, p.ny, 0f, visW * uvScale, p.vArc * uvScale)
                }
            }
            for (i in 0 until count) {
                val j = (i + 1) % count
                val a0 = base + i
                val b0 = base + j
                val a1 = base + count + i
                val b1 = base + count + j
                mb.addQuad(a0, a1, b1, b0)
            }
            // 两端封口（扇形）
            for (end in 0..1) {
                val endSign = if (end == 0) -1f else 1f
                var cs = 0f; var cyS = 0f
                for (p in pts) { cs += p.s; cyS += p.y }
                cs /= count; cyS /= count
                val centerIdx: Int
                if (alongX) {
                    val x = endSign * xOut
                    val zc = sign * (visW + cs)
                    centerIdx = mb.addVertex(x, cyS, zc, endSign, 0f, 0f, zc * uvScale, 0.15f * uvScale)
                    for (p in pts) {
                        val z = sign * (visW + p.s)
                        mb.addVertex(x, p.y, z, endSign, 0f, 0f, z * uvScale, p.vArc * uvScale)
                    }
                } else {
                    val xc = sign * (visL + cs)
                    val z = endSign * visW
                    centerIdx = mb.addVertex(xc, cyS, z, 0f, 0f, endSign, xc * uvScale, 0.15f * uvScale)
                    for (p in pts) {
                        val x = sign * (visL + p.s)
                        mb.addVertex(x, p.y, z, 0f, 0f, endSign, x * uvScale, p.vArc * uvScale)
                    }
                }
                val ring = centerIdx + 1
                for (i in 0 until count) {
                    val j = (i + 1) % count
                    mb.addTri(centerIdx, ring + i, ring + j)
                }
            }
        }

        // 两条长边侧轨（跨满全长，包含角部）+ 两条端轨
        buildExtrusion(alongX = true, sign = 1f)
        buildExtrusion(alongX = true, sign = -1f)
        buildExtrusion(alongX = false, sign = 1f)
        buildExtrusion(alongX = false, sign = -1f)
        return mb.build()
    }

    /**
     * 四条库边：圆角截面（鼻端/后沿圆角）+ 靠袋口斜切端再做圆角过渡（端面与侧面间为四分之一圆弧倒角），
     * UV 按世界米与台呢同绒布密度，避免纹理拉伸。
     */
    fun cushions(): MeshData {
        val mb = MeshBuilder()
        val cw = PoolSpec.CUSHION_W.toFloat()
        val noseTop = PoolSpec.CUSHION_NOSE_TOP.toFloat()
        val backTop = PoolSpec.CUSHION_BACK_TOP.toFloat()
        val cornerCut = PoolSpec.POCKET_CORNER_X - PoolSpec.CORNER_MOUTH_R
        val sideGap = PoolSpec.SIDE_MOUTH_R
        val endCut = PoolSpec.POCKET_SIDE_Z - PoolSpec.CORNER_MOUTH_R
        val cornerJawBevel = PoolSpec.CUSHION_JAW_CORNER
        val sideJawBevel = PoolSpec.CUSHION_JAW_SIDE
        val K = (1.0 / 1.27).toFloat()
        val endFillet = 0.0048f

        // 圆角截面：鼻线 q=0 取在球心高度 y=BALL_R（与物理碰撞边界一致）；
        // 库边正面不严格垂直台面，而是向台内/上方倾斜收拢形成锐角，上下棱仍保持圆弧过渡。
        val slope = (backTop - noseTop) / cw
        val inv = 1f / kotlin.math.sqrt(1f + slope * slope)
        val rN = 0.0075f
        val rB = 0.0045f
        val tilt = Math.toRadians(14.0).toFloat()
        val cosT = kotlin.math.cos(tilt)
        val sinT = kotlin.math.sin(tilt)
        val tanT = kotlin.math.tan(tilt)
        val ballR = PoolSpec.BALL_R.toFloat()
        // 前斜面 L1 过 (0,BALL_R)，指向台内的外法线 n1=(-cosT,-sinT)；顶面 L2 外法线 n2=(-slope,1)/|.|；
        // 鼻端圆弧与两条直线相切，求圆心（noseCq, noseCy）
        val n1q = -cosT; val n1y = -sinT
        val n2q = -slope * inv; val n2y = inv
        val b1 = n1y * ballR - rN
        val b2 = n2y * noseTop - rN
        val det = n1q * n2y - n1y * n2q
        val noseCq = (b1 * n2y - n1y * b2) / det
        val noseCy = (n1q * b2 - b1 * n2q) / det
        val angleTop = kotlin.math.atan2(n2y, n2q)
        val angleNose = Math.PI.toFloat() + tilt
        val arcSteps = 5
        val profQ = ArrayList<Float>()
        val profY = ArrayList<Float>()
        val profV = ArrayList<Float>()
        var vAcc = 0f
        fun push(qq: Float, yy: Float) {
            if (profQ.isNotEmpty()) {
                val dq = qq - profQ.last(); val dy = yy - profY.last()
                vAcc += kotlin.math.sqrt(dq * dq + dy * dy)
            }
            profQ.add(qq); profY.add(yy); profV.add(vAcc)
        }
        // 底部起点（斜面前缘与台面交点）→ 球心高度 q=0 → 圆弧切点
        push(tanT * ballR, 0f)
        push(0f, ballR)
        push(noseCq + rN * n1q, noseCy + rN * n1y)
        for (i in 1..arcSteps) {
            val t = i.toFloat() / arcSteps
            val ang = angleNose + (angleTop - angleNose) * t
            push(noseCq + rN * kotlin.math.cos(ang), noseCy + rN * kotlin.math.sin(ang))
        }
        val topStartQ = profQ.last(); val topStartY = profY.last()
        val backCenterQ = cw - rB
        val backCenterY = noseTop + slope * backCenterQ - rB / inv
        val topEndQ = backCenterQ - rB * slope * inv
        val topEndY = backCenterY + rB * inv
        // 若顶面中段过短则直接连接；保留直线段上的采样点保证 UV/圆角平顺
        if (topEndQ - topStartQ > 1e-4f) {
            val steps = 2
            for (k in 1 until steps) {
                val t = k.toFloat() / steps
                push(topStartQ + (topEndQ - topStartQ) * t, topStartY + (topEndY - topStartY) * t)
            }
        }
        push(topEndQ, topEndY)
        for (i in 1..arcSteps) {
            val t = i.toFloat() / arcSteps
            val ang = angleTop * (1f - t)
            push(backCenterQ + rB * kotlin.math.cos(ang), backCenterY + rB * kotlin.math.sin(ang))
        }
        push(cw, 0f)
        val pn = profQ.size

        // 每段外法线（2D：q,y），轮廓走向 front-bottom -> up -> top -> outer down -> bottom
        val segNq = FloatArray(pn - 1)
        val segNy = FloatArray(pn - 1)
        for (i in 0 until pn - 1) {
            val dq = profQ[i + 1] - profQ[i]; val dy = profY[i + 1] - profY[i]
            val l = kotlin.math.sqrt(dq * dq + dy * dy).coerceAtLeast(1e-6f)
            segNq[i] = -dy / l
            segNy[i] = dq / l
        }
        // 每个顶点的平均外法线（用于倒角与截面圆滑法线）
        val vNq = FloatArray(pn)
        val vNy = FloatArray(pn)
        for (i in 0 until pn) {
            val prev = if (i == 0) pn - 2 else i - 1
            val cur = if (i == pn - 1) pn - 2 else i
            var nq = segNq[prev] + segNq[cur]
            var ny = segNy[prev] + segNy[cur]
            val l = kotlin.math.sqrt(nq * nq + ny * ny).coerceAtLeast(1e-6f)
            vNq[i] = nq / l; vNy[i] = ny / l
        }

        // 斜切端面方向的内缩倒角轮廓：向内偏移 e 后的截面点（朝截面内部收缩）
        fun eroded(q0: Float, y0: Float, e: Float): Pair<Float, Float> =
            (q0 - vNq[0] * 0f - 0f) to 0f // placeholder overwritten below; actual per-vertex in addCushion

        fun addCushion(alongX: Boolean, sign: Float, innerPos: Float,
                       a0Inner: Float, a0Outer: Float, a1Inner: Float, a1Outer: Float) {
            fun axialAt(qq: Float, endInner: Float, endOuter: Float): Float =
                endInner + (endOuter - endInner) * (qq / cw)

            fun axisOut(end: Int): FloatArray =
                if (alongX) floatArrayOf(if (end == 0) -1f else 1f, 0f, 0f)
                else floatArrayOf(0f, 0f, if (end == 0) -1f else 1f)

            fun addVert(qq: Float, yy: Float, axial: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float): Int {
                val across = innerPos + sign * qq
                val (x, z) = if (alongX) axial to across else across to axial
                return mb.addVertex(x, yy, z, nx, ny, nz, u, v)
            }
            // 构造一圈倒角/截面顶点：e = 截面内缩，d = 从端面沿轴向向内的距离
            fun buildRing(end: Int, e: Float, d: Float, phi: Float, axialIsEnd0: Boolean): IntArray {
                val endInner = if (end == 0) a0Inner else a1Inner
                val endOuter = if (end == 0) a0Outer else a1Outer
                val ids = IntArray(pn)
                val aOut = axisOut(end)
                for (i in 0 until pn) {
                    // 靠木框的外沿不参与端部内缩倒角，保持与木框内壁贴紧，避免切角封边与木头间露缝
                    val keepOuter = profQ[i] >= cw - 0.0048f
                    val q = if (keepOuter) profQ[i] else profQ[i] - vNq[i] * e
                    val yy = if (keepOuter) profY[i] else profY[i] - vNy[i] * e
                    val cut = axialAt(q, endInner, endOuter)
                    val axial = if (end == 0) cut + d else cut - d
                    // 倒角法线 = 截面外法线 * cos(phi) + 端面轴向法线 * sin(phi)
                    val cp = kotlin.math.cos(phi); val sp = kotlin.math.sin(phi)
                    val nq = vNq[i]
                    val ny = vNy[i]
                    val nx: Float; val nz: Float
                    if (alongX) {
                        nx = aOut[0] * sp
                        nz = nq * sign * cp
                    } else {
                        nx = nq * sign * cp
                        nz = aOut[2] * sp
                    }
                    val u = (if (alongX) axial else axial) * K
                    val v = profV[i] * K
                    ids[i] = addVert(q, yy, axial, nx, ny, nz, u, v)
                }
                return ids
            }
            fun addBand(a: IntArray, b: IntArray) {
                for (i in 0 until pn - 1) {
                    // 外侧竖边也绘制，袋口切角处靠木框一侧被封边，不再漏缝
                    mb.addQuad(a[i], a[i + 1], b[i + 1], b[i])
                }
            }
            fun addCap(ring: IntArray, end: Int) {
                val aOut = axisOut(end)
                var cq = 0f; var cy = 0f
                for (i in 0 until pn) { cq += profQ[i]; cy += profY[i] }
                cq /= pn; cy /= pn
                val endInner = if (end == 0) a0Inner else a1Inner
                val endOuter = if (end == 0) a0Outer else a1Outer
                // 使用倒角后截面中心
                val e = endFillet
                val cq2 = cq - 0f
                val cutC = axialAt(cq, endInner, endOuter)
                val acrossC = innerPos + sign * cq2
                val (cx, cz) = if (alongX) cutC to acrossC else acrossC to cutC
                val center = addVert(cq2, cy, cutC, aOut[0], 0f, aOut[2], cutC * K, cy * K)
                for (i in 0 until pn - 1) {
                    mb.addTri(center, ring[i], ring[i + 1])
                }
                mb.addTri(center, ring[pn - 1], ring[0])
            }

            // 中段侧面：全截面（无内缩）
            val side0 = buildRing(0, 0f, endFillet, 0f, true)
            val side1 = buildRing(1, 0f, endFillet, 0f, false)
            addBand(side0, side1)

            // 两端圆角倒角带（4 段四分之一圆弧）
            val filletSteps = 4
            for (end in 0..1) {
                val prev = if (end == 0) side0 else side1
                var last = prev
                for (k in 1..filletSteps) {
                    val phi = (Math.PI / 2.0 * k / filletSteps).toFloat()
                    val e = endFillet * (1f - kotlin.math.cos(phi))
                    val d = endFillet * (1f - kotlin.math.sin(phi))
                    val ring = buildRing(end, e, d, phi, end == 0)
                    addBand(last, ring)
                    last = ring
                }
                addCap(last, end)
            }
        }

        for (sign in floatArrayOf(1f, -1f)) {
            val innerPosW = sign * PoolSpec.PLAY_W.toFloat()
            // 负半段 x: -cornerCut -> -sideGap
            addCushion(true, sign, innerPosW,
                (-cornerCut).toFloat(), (-cornerCut - cornerJawBevel).toFloat(),
                (-sideGap).toFloat(), (-sideGap + sideJawBevel).toFloat())
            // 正半段 x: sideGap -> cornerCut
            addCushion(true, sign, innerPosW,
                sideGap.toFloat(), (sideGap - sideJawBevel).toFloat(),
                cornerCut.toFloat(), (cornerCut + cornerJawBevel).toFloat())
        }
        for (sign in floatArrayOf(1f, -1f)) {
            val innerPosL = sign * PoolSpec.PLAY_L.toFloat()
            addCushion(false, sign, innerPosL,
                (-endCut).toFloat(), (-endCut - cornerJawBevel).toFloat(),
                endCut.toFloat(), (endCut + cornerJawBevel).toFloat())
        }
        return mb.build()
    }

    // ------------------------------------------------------------ 真实袋口开孔（真实切口 + 木纹/袋兜内壁）

    data class PocketShapeWorld(val centerX: Float, val centerZ: Float, val corner: Boolean, val points: List<Pair<Float, Float>>)
    data class PocketCavity(val woodBevel: MeshData, val woodWalls: MeshData, val darkWalls: MeshData, val floor: MeshData)

    private fun catmullRomClosed(ctrl: List<Pair<Float, Float>>, sub: Int): List<Pair<Float, Float>> {
        val n = ctrl.size
        val out = ArrayList<Pair<Float, Float>>(n * sub)
        for (i in 0 until n) {
            val p0 = ctrl[(i - 1 + n) % n]; val p1 = ctrl[i]
            val p2 = ctrl[(i + 1) % n]; val p3 = ctrl[(i + 2) % n]
            for (j in 0 until sub) {
                val t = j.toFloat() / sub; val t2 = t * t; val t3 = t2 * t
                val x = 0.5f * ((2f * p1.first) + (-p0.first + p2.first) * t +
                    (2f * p0.first - 5f * p1.first + 4f * p2.first - p3.first) * t2 +
                    (-p0.first + 3f * p1.first - 3f * p2.first + p3.first) * t3)
                val y = 0.5f * ((2f * p1.second) + (-p0.second + p2.second) * t +
                    (2f * p0.second - 5f * p1.second + 4f * p2.second - p3.second) * t2 +
                    (-p0.second + 3f * p1.second - 3f * p2.second + p3.second) * t3)
                out.add(x to y)
            }
        }
        return out
    }

    /** 与库边斜切面贴合的袋口俯视轮廓：角袋水滴/三角，中袋圆角椭圆槽。 */
    private fun pocketLocalShapes(): Pair<List<Pair<Float, Float>>, List<Pair<Float, Float>>> {
        // 开口主体落在木框/库边侧，向台呢内侧只延伸到球被捕获时的边缘（约 0.04m），
        // 避免半圆缺口居中把台呢/木框切成两块。
        // 角袋遮罩轮廓随角袋半开口成比例缩放，与库边切口/捕获圆保持贴合
        val cornerScale = (PoolSpec.CORNER_MOUTH_R / 0.066 * 1.08).toFloat()
        val corner = catmullRomClosed(listOf(
            -0.044f to 0.000f, -0.038f to 0.022f, -0.030f to 0.038f, -0.012f to 0.041f,
            0.008f to 0.042f, 0.044f to 0.052f, 0.084f to 0.052f, 0.112f to 0.034f,
            0.126f to 0.000f, 0.112f to -0.034f, 0.084f to -0.052f, 0.044f to -0.052f,
            0.008f to -0.042f, -0.012f to -0.041f, -0.030f to -0.038f, -0.038f to -0.022f,
        ), 8).map { (x, y) -> x * cornerScale to y * cornerScale }
        val side = catmullRomClosed(listOf(
            -0.040f to 0.000f, -0.036f to 0.026f, -0.024f to 0.046f, -0.006f to 0.056f,
            0.012f to 0.059f, 0.032f to 0.056f, 0.056f to 0.052f, 0.080f to 0.030f,
            0.090f to 0.000f, 0.080f to -0.030f, 0.056f to -0.052f, 0.032f to -0.056f,
            0.012f to -0.059f, -0.006f to -0.056f, -0.024f to -0.046f, -0.036f to -0.026f,
        ), 8)
        return corner to side
    }

    fun pocketShapesWorld(): List<PocketShapeWorld> {
        val (cornerLocal, sideLocal) = pocketLocalShapes()
        val invSqrt2 = 0.70710678f
        return PoolSpec.pockets.map { p ->
            val cx = p.x.toFloat(); val cz = p.z.toFloat()
            val dx: Float; val dz: Float; val local: List<Pair<Float, Float>>
            if (p.corner) {
                val sx = if (cx >= 0f) 1f else -1f
                val sz = if (cz >= 0f) 1f else -1f
                dx = sx * invSqrt2; dz = sz * invSqrt2; local = cornerLocal
            } else {
                dx = 0f; dz = if (cz >= 0f) 1f else -1f; local = sideLocal
            }
            val lx = -dz; val lz = dx
            val pts = local.map { (s, t) -> (cx + s * dx + t * lx) to (cz + s * dz + t * lz) }
            PocketShapeWorld(cx, cz, p.corner, pts)
        }
    }

    private fun pocketIsWood(x: Float, z: Float): Boolean {
        val out = maxOf(kotlin.math.abs(x) - PoolSpec.VIS_L.toFloat(), kotlin.math.abs(z) - PoolSpec.VIS_W.toFloat())
        return out >= -0.001f
    }

    private fun faceNormal(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float): FloatArray {
        val ux = bx - ax; val uy = by - ay; val uz = bz - az
        val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
        val l = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-8f)
        return floatArrayOf(nx / l, ny / l, nz / l)
    }

    /**
     * 真实开孔的袋兜内壁与袋底：
     * - 木框侧顶面到切口纵面之间加一圈木纹圆弧倒角（木面/纵面不锐利）；
     * - 铁路侧内壁用木纹贴图，台呢/袋口侧内壁与袋底用较亮的深色网篮纹理（不发黑）。
     */
    fun pocketCavityMeshes(): PocketCavity {
        val bevelMb = MeshBuilder()
        val woodMb = MeshBuilder()
        val darkMb = MeshBuilder()
        val floorMb = MeshBuilder()
        val bottomY = -0.056f
        val bevelR = 0.0058f
        val ringT = floatArrayOf(0f, 0.28f, 0.65f, 1f)
        val ringScale = floatArrayOf(1.012f, 0.975f, 0.82f, 0.58f)
        for (shape in pocketShapesWorld()) {
            val n = shape.points.size
            val cx = shape.centerX; val cz = shape.centerZ
            val pts = shape.points

            // 轮廓外法线（XZ 平面）
            var area = 0f
            for (i in 0 until n) {
                val a = pts[i]; val b = pts[(i + 1) % n]
                area += a.first * b.second - b.first * a.second
            }
            val ccw = area > 0f
            val outN = Array(n) { i ->
                val prev = pts[(i - 1 + n) % n]; val next = pts[(i + 1) % n]
                var tx = next.first - prev.first; var tz = next.second - prev.second
                val l = kotlin.math.sqrt(tx * tx + tz * tz).coerceAtLeast(1e-6f)
                tx /= l; tz /= l
                if (ccw) (tz to -tx) else (-tz to tx)
            }
            val isWoodPt = BooleanArray(n) { i -> pocketIsWood(pts[i].first, pts[i].second) }
            fun depthAt(i: Int): Float = if (isWoodPt[i]) bevelR else 0.0008f

            fun wp(i: Int, ring: Int): FloatArray {
                val (ox, oz) = pts[i]
                if (ring == 0) {
                    val s0 = ringScale[0]
                    val sx = cx + (ox - cx) * s0
                    val sz = cz + (oz - cz) * s0
                    return floatArrayOf(sx, (if (isWoodPt[i]) PoolSpec.RAIL_TOP.toFloat() else 0f) - depthAt(i), sz)
                }
                val s = ringScale[ring]
                val x = cx + (ox - cx) * s
                val z = cz + (oz - cz) * s
                val topY = if (isWoodPt[i]) PoolSpec.RAIL_TOP.toFloat() else 0f
                val y = topY + (bottomY - topY) * ringT[ring]
                return floatArrayOf(x, y, z)
            }
            val arc = FloatArray(n + 1)
            for (i in 0 until n) {
                val a = pts[i]; val b = pts[(i + 1) % n]
                arc[i + 1] = arc[i] + kotlin.math.hypot((b.first - a.first).toDouble(), (b.second - a.second).toDouble()).toFloat()
            }
            val totalArc = arc[n].coerceAtLeast(1e-4f)
            val woodU = kotlin.math.max(1f, Math.round(totalArc * 0.9f).toFloat())
            val darkU = kotlin.math.max(1f, Math.round(totalArc * 3.2f).toFloat())

            fun addWallQuad(mb: MeshBuilder, i: Int, ring: Int, isWood: Boolean) {
                val i2 = (i + 1) % n
                val p00 = wp(i, ring); val p10 = wp(i2, ring)
                val p11 = wp(i2, ring + 1); val p01 = wp(i, ring + 1)
                val nrm = faceNormal(p00[0], p00[1], p00[2], p10[0], p10[1], p10[2], p11[0], p11[1], p11[2])
                val mx = (p00[0] + p10[0] + p11[0] + p01[0]) * 0.25f
                val my = (p00[1] + p10[1] + p11[1] + p01[1]) * 0.25f
                val mz = (p00[2] + p10[2] + p11[2] + p01[2]) * 0.25f
                val tx = cx - mx; val ty = 0.10f - my; val tz = cz - mz
                if (nrm[0] * tx + nrm[1] * ty + nrm[2] * tz < 0f) { nrm[0] = -nrm[0]; nrm[1] = -nrm[1]; nrm[2] = -nrm[2] }
                val u0 = arc[i] / totalArc * (if (isWood) woodU else darkU)
                val u1 = arc[i + 1] / totalArc * (if (isWood) woodU else darkU)
                val v0 = if (isWood) ringT[ring] * 0.32f else ringT[ring] * 1.6f
                val v1 = if (isWood) ringT[ring + 1] * 0.32f else ringT[ring + 1] * 1.6f
                val verts = arrayOf(p00, p10, p11, p01)
                val uv = arrayOf(u0 to v0, u1 to v0, u1 to v1, u0 to v1)
                val ids = IntArray(4)
                for (k in 0 until 4) {
                    ids[k] = mb.addVertex(verts[k][0], verts[k][1], verts[k][2], nrm[0], nrm[1], nrm[2], uv[k].first, uv[k].second)
                }
                mb.addQuad(ids[0], ids[1], ids[2], ids[3])
            }

            for (i in 0 until n) {
                val i2 = (i + 1) % n
                val wood = isWoodPt[i] && isWoodPt[i2]
                for (r in 0 until ringT.size - 1) addWallQuad(if (wood) woodMb else darkMb, i, r, wood)
            }

            // 木框侧顶面与纵面之间的四分之一圆弧倒角（木纹）
            val bevelSteps = 4
            for (i in 0 until n) {
                val i2 = (i + 1) % n
                if (!(isWoodPt[i] && isWoodPt[i2])) continue
                val ptsRing = Array(bevelSteps + 1) { k -> FloatArray(n) { 0f } }
                // build vertices per segment i->i2 (independent quads for clean normals)
                val left = Array(bevelSteps + 1) { k -> FloatArray(3) }
                val right = Array(bevelSteps + 1) { k -> FloatArray(3) }
                for (k in 0..bevelSteps) {
                    val phi = (Math.PI / 2.0 * k / bevelSteps).toFloat()
                    val off = bevelR * kotlin.math.cos(phi)
                    val drop = bevelR * (1f - kotlin.math.sin(phi))
                    left[k] = floatArrayOf(pts[i].first + outN[i].first * off, PoolSpec.RAIL_TOP.toFloat() + 0.0003f - drop, pts[i].second + outN[i].second * off)
                    right[k] = floatArrayOf(pts[i2].first + outN[i2].first * off, PoolSpec.RAIL_TOP.toFloat() + 0.0003f - drop, pts[i2].second + outN[i2].second * off)
                }
                for (k in 0 until bevelSteps) {
                    val a = left[k]; val b = right[k]; val c = right[k + 1]; val d = left[k + 1]
                    val nrm = faceNormal(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2])
                    if (nrm[1] < 0f) { nrm[0] = -nrm[0]; nrm[1] = -nrm[1]; nrm[2] = -nrm[2] }
                    val u0 = arc[i] / totalArc * woodU; val u1 = arc[i + 1] / totalArc * woodU
                    val v0 = (k.toFloat() / bevelSteps) * 0.28f; val v1 = ((k + 1).toFloat() / bevelSteps) * 0.28f
                    val ids = IntArray(4)
                    val verts = arrayOf(a, b, c, d)
                    val uvs = arrayOf(u0 to v0, u1 to v0, u1 to v1, u0 to v1)
                    for (q in 0 until 4) ids[q] = bevelMb.addVertex(verts[q][0], verts[q][1], verts[q][2], nrm[0], nrm[1], nrm[2], uvs[q].first, uvs[q].second)
                    bevelMb.addQuad(ids[0], ids[1], ids[2], ids[3])
                }
            }

            val fc = floorMb.addVertex(cx, bottomY, cz, 0f, 1f, 0f, 0.5f, 0.5f)
            val rim = IntArray(n)
            for (i in 0 until n) {
                val p = wp(i, ringT.size - 1)
                rim[i] = floorMb.addVertex(p[0], bottomY, p[2], 0f, 1f, 0f,
                    0.5f + (p[0] - cx) * 4.2f, 0.5f + (p[2] - cz) * 4.2f)
            }
            for (i in 0 until n) floorMb.addTri(fc, rim[i], rim[(i + 1) % n])
        }
        return PocketCavity(bevelMb.build(), woodMb.build(), darkMb.build(), floorMb.build())
    }

}
