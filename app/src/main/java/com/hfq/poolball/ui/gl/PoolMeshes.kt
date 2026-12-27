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
    fun sphere(slices: Int = 48, stacks: Int = 32): MeshData {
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

    /** 四条库边（带坡度与端面），合并为一个网格。 */
    fun cushions(): MeshData {
        val mb = MeshBuilder()
        val dyT = PoolSpec.CUSHION_BACK_TOP - PoolSpec.CUSHION_NOSE_TOP
        val cw = PoolSpec.CUSHION_W
        val cornerCut = PoolSpec.POCKET_CORNER_X - PoolSpec.HOLE_R
        val sideGap = 0.062
        val endCut = PoolSpec.POCKET_SIDE_Z - PoolSpec.HOLE_R

        fun addSideCushion(sign: Double, x0: Double, x1: Double) {
            val inner = sign * PoolSpec.PLAY_W
            val outer = sign * PoolSpec.VIS_W
            val frontN = floatArrayOf(0f, 0f, (-sign).toFloat())
            val topN = floatArrayOf(0f, cw.toFloat(), (-sign * dyT).toFloat())
            fun vert(x: Double, y: Double, z: Double, n: FloatArray, u: Float, vv: Float): Int =
                mb.addVertex(x.toFloat(), y.toFloat(), z.toFloat(), n[0], n[1], n[2], u, vv)
            val len = (x1 - x0).toFloat()
            // 正面（朝向台内）
            val f0 = vert(x0, 0.0, inner, frontN, 0f, 0f)
            val f1 = vert(x0, PoolSpec.CUSHION_NOSE_TOP, inner, frontN, 0f, 0.42f)
            val f2 = vert(x1, PoolSpec.CUSHION_NOSE_TOP, inner, frontN, len * 2f, 0.42f)
            val f3 = vert(x1, 0.0, inner, frontN, len * 2f, 0f)
            mb.addQuad(f0, f1, f2, f3)
            // 顶面（斜坡）
            val t0 = vert(x0, PoolSpec.CUSHION_NOSE_TOP, inner, topN, 0f, 0.42f)
            val t1 = vert(x0, PoolSpec.CUSHION_BACK_TOP, outer, topN, 0f, 1f)
            val t2 = vert(x1, PoolSpec.CUSHION_BACK_TOP, outer, topN, len * 2f, 1f)
            val t3 = vert(x1, PoolSpec.CUSHION_NOSE_TOP, inner, topN, len * 2f, 0.42f)
            mb.addQuad(t0, t1, t2, t3)
            // 两端封口
            for ((x, nx) in listOf(x0 to -1f, x1 to 1f)) {
                val n = floatArrayOf(nx, 0f, 0f)
                val a = vert(x, 0.0, inner, n, inner.toFloat() * 2f, 0f)
                val b = vert(x, PoolSpec.CUSHION_NOSE_TOP, inner, n, inner.toFloat() * 2f, 0.42f)
                val c = vert(x, PoolSpec.CUSHION_BACK_TOP, outer, n, outer.toFloat() * 2f, 1f)
                val d = vert(x, 0.0, outer, n, outer.toFloat() * 2f, 0f)
                mb.addQuad(a, b, c, d)
            }
        }

        fun addEndCushion(sign: Double, z0: Double, z1: Double) {
            val inner = sign * PoolSpec.PLAY_L
            val outer = sign * PoolSpec.VIS_L
            val frontN = floatArrayOf((-sign).toFloat(), 0f, 0f)
            val topN = floatArrayOf((-sign * dyT).toFloat(), cw.toFloat(), 0f)
            fun vert(x: Double, y: Double, z: Double, n: FloatArray, u: Float, vv: Float): Int =
                mb.addVertex(x.toFloat(), y.toFloat(), z.toFloat(), n[0], n[1], n[2], u, vv)
            val len = (z1 - z0).toFloat()
            val f0 = vert(inner, 0.0, z0, frontN, 0f, 0f)
            val f1 = vert(inner, PoolSpec.CUSHION_NOSE_TOP, z0, frontN, 0f, 0.42f)
            val f2 = vert(inner, PoolSpec.CUSHION_NOSE_TOP, z1, frontN, len * 2f, 0.42f)
            val f3 = vert(inner, 0.0, z1, frontN, len * 2f, 0f)
            mb.addQuad(f0, f1, f2, f3)
            val t0 = vert(inner, PoolSpec.CUSHION_NOSE_TOP, z0, topN, 0f, 0.42f)
            val t1 = vert(outer, PoolSpec.CUSHION_BACK_TOP, z0, topN, 0f, 1f)
            val t2 = vert(outer, PoolSpec.CUSHION_BACK_TOP, z1, topN, len * 2f, 1f)
            val t3 = vert(inner, PoolSpec.CUSHION_NOSE_TOP, z1, topN, len * 2f, 0.42f)
            mb.addQuad(t0, t1, t2, t3)
            for ((z, nz) in listOf(z0 to -1f, z1 to 1f)) {
                val n = floatArrayOf(0f, 0f, nz)
                val a = vert(inner, 0.0, z, n, inner.toFloat() * 2f, 0f)
                val b = vert(inner, PoolSpec.CUSHION_NOSE_TOP, z, n, inner.toFloat() * 2f, 0.42f)
                val c = vert(outer, PoolSpec.CUSHION_BACK_TOP, z, n, outer.toFloat() * 2f, 1f)
                val d = vert(outer, 0.0, z, n, outer.toFloat() * 2f, 0f)
                mb.addQuad(a, b, c, d)
            }
        }

        for (sign in doubleArrayOf(1.0, -1.0)) {
            addSideCushion(sign, -cornerCut, -sideGap)
            addSideCushion(sign, sideGap, cornerCut)
            addEndCushion(sign, -endCut, endCut)
        }
        return mb.build()
    }
}
