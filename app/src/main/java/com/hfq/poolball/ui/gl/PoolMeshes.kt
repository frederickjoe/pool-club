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
            for (i in 0 until segments) mb.addTri(c, first + i, first + i + 1)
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

    /** 四条库边（带坡度与端面，靠袋口端按真实球台做斜切角），UV 按世界米换算，与台呢绒布纹理同密度。 */
    fun cushions(): MeshData {
        val mb = MeshBuilder()
        val dyT = PoolSpec.CUSHION_BACK_TOP - PoolSpec.CUSHION_NOSE_TOP
        val cw = PoolSpec.CUSHION_W
        val cornerCut = PoolSpec.POCKET_CORNER_X - PoolSpec.HOLE_R
        val sideGap = 0.062
        val endCut = PoolSpec.POCKET_SIDE_Z - PoolSpec.HOLE_R
        val cornerJawBevel = 0.034 // 角袋斜切角：外沿朝台角方向收，切口从桌边向桌内张开
        val sideJawBevel = 0.012   // 中袋斜切角：保持袋口宽度仍大于球径
        val K = (1.0 / 1.27).toFloat()
        val frontArc = PoolSpec.CUSHION_NOSE_TOP.toFloat()
        val slopeArc = kotlin.math.sqrt(cw * cw + dyT * dyT).toFloat()
        val vNose = frontArc * K
        val vBack = (frontArc + slopeArc) * K

        fun addSideCushion(sign: Double, x0: Double, x1: Double, bevel0: Double, bevel1: Double) {
            val inner = sign * PoolSpec.PLAY_W
            val outer = sign * PoolSpec.VIS_W
            val frontN = floatArrayOf(0f, 0f, (-sign).toFloat())
            val topN = floatArrayOf(0f, cw.toFloat(), (-sign * dyT).toFloat())
            val dir = if (x1 >= x0) 1.0 else -1.0
            // 朝袋口方向：x0 端（靠近负向袋口）外沿 x 减小，x1 端外沿 x 增大
            val x0Inner = x0
            val x0Outer = x0 - dir * bevel0
            val x1Inner = x1
            val x1Outer = x1 + dir * bevel1
            fun vert(x: Double, y: Double, z: Double, n: FloatArray, u: Float, vv: Float): Int =
                mb.addVertex(x.toFloat(), y.toFloat(), z.toFloat(), n[0], n[1], n[2], u, vv)
            val len = kotlin.math.abs(x1 - x0).toFloat()
            val u1 = len * K
            val f0 = vert(x0Inner, 0.0, inner, frontN, 0f, 0f)
            val f1 = vert(x0Inner, PoolSpec.CUSHION_NOSE_TOP, inner, frontN, 0f, vNose)
            val f2 = vert(x1Inner, PoolSpec.CUSHION_NOSE_TOP, inner, frontN, u1, vNose)
            val f3 = vert(x1Inner, 0.0, inner, frontN, u1, 0f)
            mb.addQuad(f0, f1, f2, f3)
            val t0 = vert(x0Inner, PoolSpec.CUSHION_NOSE_TOP, inner, topN, 0f, vNose)
            val t1 = vert(x0Outer, PoolSpec.CUSHION_BACK_TOP, outer, topN, 0f, vBack)
            val t2 = vert(x1Outer, PoolSpec.CUSHION_BACK_TOP, outer, topN, u1, vBack)
            val t3 = vert(x1Inner, PoolSpec.CUSHION_NOSE_TOP, inner, topN, u1, vNose)
            mb.addQuad(t0, t1, t2, t3)
            val capU = cw.toFloat() * K
            for ((endInner, endOuter, nx) in listOf(
                Triple(x0Inner, x0Outer, -dir.toFloat()),
                Triple(x1Inner, x1Outer, dir.toFloat()),
            )) {
                val n = floatArrayOf(nx, 0f, 0f)
                val a = vert(endInner, 0.0, inner, n, 0f, 0f)
                val b = vert(endInner, PoolSpec.CUSHION_NOSE_TOP, inner, n, 0f, vNose)
                val c = vert(endOuter, PoolSpec.CUSHION_BACK_TOP, outer, n, capU, vBack)
                val d = vert(endOuter, 0.0, outer, n, capU, 0f)
                mb.addQuad(a, b, c, d)
            }
        }

        fun addEndCushion(sign: Double, z0: Double, z1: Double) {
            val inner = sign * PoolSpec.PLAY_L
            val outer = sign * PoolSpec.VIS_L
            val frontN = floatArrayOf((-sign).toFloat(), 0f, 0f)
            val topN = floatArrayOf((-sign * dyT).toFloat(), cw.toFloat(), 0f)
            val dir = if (z1 >= z0) 1.0 else -1.0
            val z0Inner = z0
            val z0Outer = z0 - dir * cornerJawBevel
            val z1Inner = z1
            val z1Outer = z1 + dir * cornerJawBevel
            fun vert(x: Double, y: Double, z: Double, n: FloatArray, u: Float, vv: Float): Int =
                mb.addVertex(x.toFloat(), y.toFloat(), z.toFloat(), n[0], n[1], n[2], u, vv)
            val len = kotlin.math.abs(z1 - z0).toFloat()
            val u1 = len * K
            val f0 = vert(inner, 0.0, z0Inner, frontN, 0f, 0f)
            val f1 = vert(inner, PoolSpec.CUSHION_NOSE_TOP, z0Inner, frontN, 0f, vNose)
            val f2 = vert(inner, PoolSpec.CUSHION_NOSE_TOP, z1Inner, frontN, u1, vNose)
            val f3 = vert(inner, 0.0, z1Inner, frontN, u1, 0f)
            mb.addQuad(f0, f1, f2, f3)
            val t0 = vert(inner, PoolSpec.CUSHION_NOSE_TOP, z0Inner, topN, 0f, vNose)
            val t1 = vert(outer, PoolSpec.CUSHION_BACK_TOP, z0Outer, topN, 0f, vBack)
            val t2 = vert(outer, PoolSpec.CUSHION_BACK_TOP, z1Outer, topN, u1, vBack)
            val t3 = vert(inner, PoolSpec.CUSHION_NOSE_TOP, z1Inner, topN, u1, vNose)
            mb.addQuad(t0, t1, t2, t3)
            val capU = cw.toFloat() * K
            for ((endInner, endOuter, nz) in listOf(
                Triple(z0Inner, z0Outer, -dir.toFloat()),
                Triple(z1Inner, z1Outer, dir.toFloat()),
            )) {
                val n = floatArrayOf(0f, 0f, nz)
                val a = vert(inner, 0.0, endInner, n, 0f, 0f)
                val b = vert(inner, PoolSpec.CUSHION_NOSE_TOP, endInner, n, 0f, vNose)
                val c = vert(outer, PoolSpec.CUSHION_BACK_TOP, endOuter, n, capU, vBack)
                val d = vert(outer, 0.0, endOuter, n, capU, 0f)
                mb.addQuad(a, b, c, d)
            }
        }

        for (sign in doubleArrayOf(1.0, -1.0)) {
            addSideCushion(sign, -cornerCut, -sideGap, cornerJawBevel, sideJawBevel)
            addSideCushion(sign, sideGap, cornerCut, sideJawBevel, cornerJawBevel)
            addEndCushion(sign, -endCut, endCut)
        }
        return mb.build()
    }

    /**
     * 库边靠袋口端的内鼻圆角包布（12 个圆头软包），柔化库边与袋口斜切面的锐利转角，
     * 模拟真实球台库边在袋口处的圆润包布收口。
     */
    fun cushionNosesMesh(): MeshData {
        val mb = MeshBuilder()
        val r = 0.0068f
        val top = PoolSpec.CUSHION_NOSE_TOP.toFloat()
        val K = (1.0 / 1.27).toFloat()
        val cornerCut = (PoolSpec.POCKET_CORNER_X - PoolSpec.HOLE_R).toFloat()
        val sideGap = 0.062f
        val endCut = (PoolSpec.POCKET_SIDE_Z - PoolSpec.HOLE_R).toFloat()
        val playW = PoolSpec.PLAY_W.toFloat()
        val playL = PoolSpec.PLAY_L.toFloat()
        val points = ArrayList<Pair<Float, Float>>()
        for (sz in intArrayOf(-1, 1)) {
            val z = playW * sz
            for (sx in intArrayOf(-1, 1)) {
                points.add((cornerCut * sx) to z)
                points.add((sideGap * sx) to z)
            }
        }
        for (sx in intArrayOf(-1, 1)) {
            val x = playL * sx
            for (sz in intArrayOf(-1, 1)) points.add(x to (endCut * sz))
        }
        val segs = 12
        // 圆头剖面： (径向比例, 高度)
        val profile = listOf(
            1.00f to 0.0f,
            1.00f to (top - 0.0045f),
            0.86f to (top - 0.0015f),
            0.55f to (top + 0.0002f),
            0.00f to (top + 0.0005f),
        )
        for ((cx, cz) in points) {
            val ringVerts = Array(profile.size) { IntArray(segs) }
            for (j in profile.indices) {
                val rr = r * profile[j].first
                val yy = profile[j].second
                for (i in 0 until segs) {
                    val a = 2.0 * PI * i / segs
                    val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                    val x = cx + rr * ca; val z = cz + rr * sa
                    // 顶部收口时法线偏上
                    val ny = if (j >= 3) 0.85f else 0.0f
                    val nr = kotlin.math.sqrt((1f - ny * ny).coerceAtLeast(0f))
                    ringVerts[j][i] = mb.addVertex(x, yy, z, nr * ca, ny, nr * sa,
                        (x + z) * K, yy * K)
                }
            }
            for (j in 0 until profile.size - 1) {
                for (i in 0 until segs) {
                    val i2 = (i + 1) % segs
                    mb.addQuad(ringVerts[j][i], ringVerts[j][i2], ringVerts[j + 1][i2], ringVerts[j + 1][i])
                }
            }
        }
        return mb.build()
    }

    // ------------------------------------------------------------ 真实袋口造型（异形开口覆盖层）

    private fun catmullRomClosed(ctrl: List<Pair<Float, Float>>, sub: Int): List<Pair<Float, Float>> {
        val n = ctrl.size
        val out = ArrayList<Pair<Float, Float>>(n * sub)
        for (i in 0 until n) {
            val p0 = ctrl[(i - 1 + n) % n]
            val p1 = ctrl[i]
            val p2 = ctrl[(i + 1) % n]
            val p3 = ctrl[(i + 2) % n]
            for (j in 0 until sub) {
                val t = j.toFloat() / sub
                val t2 = t * t
                val t3 = t2 * t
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

    private fun cornerLocalShape(): List<Pair<Float, Float>> = catmullRomClosed(listOf(
        -0.048f to 0.000f, -0.040f to 0.026f, -0.018f to 0.042f, 0.020f to 0.052f,
        0.058f to 0.050f, 0.088f to 0.032f, 0.102f to 0.000f,
        0.088f to -0.032f, 0.058f to -0.050f, 0.020f to -0.052f,
        -0.018f to -0.042f, -0.040f to -0.026f,
    ), 8)

    private fun sideLocalShape(): List<Pair<Float, Float>> = catmullRomClosed(listOf(
        -0.050f to 0.000f, -0.044f to 0.030f, -0.022f to 0.050f, 0.015f to 0.058f,
        0.048f to 0.054f, 0.072f to 0.038f, 0.084f to 0.000f,
        0.072f to -0.038f, 0.048f to -0.054f, 0.015f to -0.058f,
        -0.022f to -0.050f, -0.044f to -0.030f,
    ), 8)

    private fun outwardNormals(pts: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val n = pts.size
        var area = 0f
        for (i in 0 until n) {
            val a = pts[i]; val b = pts[(i + 1) % n]
            area += a.first * b.second - b.first * a.second
        }
        val ccw = area > 0f
        return List(n) { i ->
            val prev = pts[(i - 1 + n) % n]; val next = pts[(i + 1) % n]
            var tx = next.first - prev.first; var ty = next.second - prev.second
            val l = kotlin.math.sqrt(tx * tx + ty * ty).coerceAtLeast(1e-6f)
            tx /= l; ty /= l
            if (ccw) (ty to -tx) else (-ty to tx)
        }
    }

    private data class PocketFrame(
        val cx: Float, val cz: Float, val dx: Float, val dz: Float,
        val local: List<Pair<Float, Float>>, val world: List<Pair<Float, Float>>,
    )

    private fun pocketFrames(): List<PocketFrame> {
        val corner = cornerLocalShape()
        val side = sideLocalShape()
        val invSqrt2 = 0.70710678f
        return PoolSpec.pockets.map { p ->
            val cx = p.x.toFloat(); val cz = p.z.toFloat()
            val dx: Float; val dz: Float; val local: List<Pair<Float, Float>>
            if (p.corner) {
                val sx = if (cx >= 0f) 1f else -1f
                val sz = if (cz >= 0f) 1f else -1f
                dx = sx * invSqrt2; dz = sz * invSqrt2
                local = corner
            } else {
                dx = 0f; dz = if (cz >= 0f) 1f else -1f
                local = side
            }
            val lx = -dz; val lz = dx
            val world = local.map { (s, t) -> (cx + s * dx + t * lx) to (cz + s * dz + t * lz) }
            PocketFrame(cx, cz, dx, dz, local, world)
        }
    }

    /** 六个袋口的异形黑色开口覆盖网格（世界坐标，略高于木框顶面），内部使用袋兜纹理。 */
    fun pocketHolesMesh(y: Float = 0.0610f): MeshData {
        val mb = MeshBuilder()
        for (f in pocketFrames()) {
            val center = mb.addVertex(f.cx, y, f.cz, 0f, 1f, 0f, 0.5f, 0.5f)
            val ring = IntArray(f.local.size)
            for (i in f.local.indices) {
                val (s, t) = f.local[i]
                val (x, z) = f.world[i]
                ring[i] = mb.addVertex(x, y, z, 0f, 1f, 0f, 0.5f + s * 4.2f, 0.5f + t * 4.2f)
            }
            for (i in ring.indices) mb.addTri(center, ring[i], ring[(i + 1) % ring.size])
        }
        return mb.build()
    }

    /** 六个袋口的顺滑皮革圆唇/包边（沿异形开口整圈扫掠的圆角截面），修饰洞口边缘，替代生硬黑贴片。 */
    fun pocketLipsMesh(): MeshData {
        val mb = MeshBuilder()
        val profile = listOf(
            -0.0035f to 0.0008f,
            -0.0015f to 0.0045f,
            0.0038f to 0.0064f,
            0.0088f to 0.0046f,
            0.0125f to 0.0008f,
        )
        val yBase = 0.0611f
        for (f in pocketFrames()) {
            val n = f.local.size
            val localNormals = outwardNormals(f.local)
            val lx = -f.dz; val lz = f.dx
            val arc = FloatArray(n + 1)
            for (i in 0 until n) {
                val a = f.local[i]; val b = f.local[(i + 1) % n]
                arc[i + 1] = arc[i] + kotlin.math.hypot((b.first - a.first).toDouble(), (b.second - a.second).toDouble()).toFloat()
            }
            val totalArc = arc[n].coerceAtLeast(1e-4f)
            val uTiles = kotlin.math.max(1f, Math.round(totalArc * 5f).toFloat())
            val profArc = FloatArray(profile.size)
            for (j in 1 until profile.size) {
                val dr = profile[j].first - profile[j - 1].first
                val dh = profile[j].second - profile[j - 1].second
                profArc[j] = profArc[j - 1] + kotlin.math.hypot(dr.toDouble(), dh.toDouble()).toFloat()
            }
            val ringVerts = Array(profile.size) { IntArray(n) }
            for (j in profile.indices) {
                val dhdr = when {
                    j == 0 -> (profile[1].second - profile[0].second) / (profile[1].first - profile[0].first)
                    j == profile.lastIndex -> (profile[j].second - profile[j - 1].second) / (profile[j].first - profile[j - 1].first)
                    else -> (profile[j + 1].second - profile[j - 1].second) / (profile[j + 1].first - profile[j - 1].first)
                }
                for (i in 0 until n) {
                    val base = f.local[i]; val nrm = localNormals[i]
                    val r = profile[j].first
                    val s = base.first + nrm.first * r
                    val t = base.second + nrm.second * r
                    val x = f.cx + s * f.dx + t * lx
                    val z = f.cz + s * f.dz + t * lz
                    val y = yBase + profile[j].second
                    val rwx = nrm.first * f.dx + nrm.second * lx
                    val rwz = nrm.first * f.dz + nrm.second * lz
                    var nx = -dhdr * rwx; var nz = -dhdr * rwz
                    val inv = 1f / kotlin.math.sqrt(nx * nx + 1f + nz * nz)
                    nx *= inv; nz *= inv; val ny = inv
                    val u = arc[i] / totalArc * uTiles
                    val v = profArc[j] * 5f
                    ringVerts[j][i] = mb.addVertex(x, y, z, nx, ny, nz, u, v)
                }
            }
            for (j in 0 until profile.size - 1) {
                for (i in 0 until n) {
                    val i2 = (i + 1) % n
                    mb.addQuad(ringVerts[j][i], ringVerts[j][i2], ringVerts[j + 1][i2], ringVerts[j + 1][i])
                }
            }
        }
        return mb.build()
    }

}
