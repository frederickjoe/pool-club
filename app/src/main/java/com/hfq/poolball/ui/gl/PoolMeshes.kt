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

    /** 四条库边：圆角截面（鼻端/后沿全部做圆角）+ 靠袋口端斜切，UV 按世界米与台呢同绒布密度。 */
    fun cushions(): MeshData {
        val mb = MeshBuilder()
        val cw = PoolSpec.CUSHION_W.toFloat()
        val noseTop = PoolSpec.CUSHION_NOSE_TOP.toFloat()
        val backTop = PoolSpec.CUSHION_BACK_TOP.toFloat()
        val cornerCut = PoolSpec.POCKET_CORNER_X - PoolSpec.HOLE_R
        val sideGap = 0.062
        val endCut = PoolSpec.POCKET_SIDE_Z - PoolSpec.HOLE_R
        val cornerJawBevel = 0.034
        val sideJawBevel = 0.012
        val K = (1.0 / 1.27).toFloat()

        // —— 圆角截面（q 沿库宽从内鼻 0 到后沿 cw，y 向上）——
        val slope = (backTop - noseTop) / cw
        val inv = 1f / kotlin.math.sqrt(1f + slope * slope)
        val rN = 0.0075f
        val rB = 0.0045f
        val noseCenterY = noseTop + slope * rN - rN / inv
        val backCenterQ = cw - rB
        val backCenterY = noseTop + slope * backCenterQ - rB / inv
        val q = ArrayList<Float>()
        val y = ArrayList<Float>()
        val drawSeg = ArrayList<Boolean>()
        fun addPt(qq: Float, yy: Float) { q.add(qq); y.add(yy) }
        addPt(0f, 0f)
        addPt(0f, noseCenterY)
        val angleTop = kotlin.math.atan2(inv, -slope * inv)
        val arcSteps = 5
        for (i in 1..arcSteps) {
            val t = i.toFloat() / arcSteps
            val ang = Math.PI.toFloat() + (angleTop - Math.PI.toFloat()) * t
            addPt(rN + rN * kotlin.math.cos(ang), noseCenterY + rN * kotlin.math.sin(ang))
        }
        val topStartQ = q.last(); val topStartY = y.last()
        val topEndQ = backCenterQ - rB * slope * inv
        val topEndY = backCenterY + rB * inv
        if (topEndQ - topStartQ > 0.001f) {
            // 中段保持直线，稍后自动衔接
        }
        for (i in 1..arcSteps) {
            val t = i.toFloat() / arcSteps
            val ang = angleTop * (1f - t)
            addPt(backCenterQ + rB * kotlin.math.cos(ang), backCenterY + rB * kotlin.math.sin(ang))
        }
        addPt(cw, 0f)
        val segCount = q.size - 1 // 最后一段是底面，不绘制
        val arcV = FloatArray(q.size)
        for (i in 1 until q.size) {
            val dq = q[i] - q[i - 1]; val dy = y[i] - y[i - 1]
            arcV[i] = arcV[i - 1] + kotlin.math.sqrt(dq * dq + dy * dy)
        }
        // 顶面中间缺一段直线，补插顶点以便 UV/圆角连续
        // 实际检查：上一步弧末端即 topStart，接着背弧起点在 topEnd；若两者之间有空隙则插入两个直线点。
        val fixedQ = ArrayList<Float>(); val fixedY = ArrayList<Float>(); val fixedV = ArrayList<Float>()
        val cutIdx = arcSteps + 1
        // 重建 profile：在顶面直线处插入起点/终点
        val profQ = ArrayList<Float>(); val profY = ArrayList<Float>(); val profV = ArrayList<Float>()
        var vAcc = 0f
        fun push(qq: Float, yy: Float) {
            if (profQ.isNotEmpty()) {
                val dq = qq - profQ.last(); val dy = yy - profY.last()
                vAcc += kotlin.math.sqrt(dq * dq + dy * dy)
            }
            profQ.add(qq); profY.add(yy); profV.add(vAcc)
        }
        push(0f, 0f)
        push(0f, noseCenterY)
        for (i in 1..arcSteps) {
            val t = i.toFloat() / arcSteps
            val ang = Math.PI.toFloat() + (angleTop - Math.PI.toFloat()) * t
            push(rN + rN * kotlin.math.cos(ang), noseCenterY + rN * kotlin.math.sin(ang))
        }
        push(topEndQ, topEndY)
        for (i in 1..arcSteps) {
            val t = i.toFloat() / arcSteps
            val ang = angleTop * (1f - t)
            push(backCenterQ + rB * kotlin.math.cos(ang), backCenterY + rB * kotlin.math.sin(ang))
        }
        push(cw, 0f)
        val pn = profQ.size
        val segOutNq = FloatArray(pn - 1)
        val segOutNy = FloatArray(pn - 1)
        for (i in 0 until pn - 1) {
            val dq = profQ[i + 1] - profQ[i]; val dy = profY[i + 1] - profY[i]
            val l = kotlin.math.sqrt(dq * dq + dy * dy).coerceAtLeast(1e-6f)
            // 轮廓沿 front-bottom -> up -> top -> outer down：外法线 = (-dy, dq)
            segOutNq[i] = -dy / l
            segOutNy[i] = dq / l
        }

        fun addCushion(alongX: Boolean, sign: Float, innerPos: Float, outerPos: Float,
                       a0Inner: Float, a0Outer: Float, a1Inner: Float, a1Outer: Float) {
            // 端面切角：q=0 处轴向坐标 inner，q=cw 处 outer
            fun axialAt(qq: Float, inner: Float, outer: Float): Float =
                inner + (outer - inner) * (qq / cw)

            fun toPos(qq: Float, yy: Float, axial: Float): Triple<Float, Float, Float> {
                val across = innerPos + sign * qq
                return if (alongX) Triple(axial, yy, across) else Triple(across, yy, axial)
            }
            fun addVert(qq: Float, yy: Float, axial: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float): Int =
                mb.addVertex(toPos(qq, yy, axial).first, toPos(qq, yy, axial).second, toPos(qq, yy, axial).third, nx, ny, nz, u, v)

            // 侧面条带
            for (i in 0 until pn - 1) {
                if (i == pn - 2) continue // 外/底最后一段隐藏
                val q0 = profQ[i]; val y0 = profY[i]; val q1 = profQ[i + 1]; val y1 = profY[i + 1]
                val a00 = axialAt(q0, a0Inner, a0Outer)
                val a10 = axialAt(q1, a0Inner, a0Outer)
                val a01 = axialAt(q0, a1Inner, a1Outer)
                val a11 = axialAt(q1, a1Inner, a1Outer)
                val nq = segOutNq[i]; val ny = segOutNy[i]
                val nx: Float; val nz: Float
                if (alongX) { nx = 0f; nz = nq * sign } else { nx = nq * sign; nz = 0f }
                // 底边段（后沿向下到 y=0）也跳过
                if (profY[i] <= 0.0001f && profY[i + 1] <= 0.0001f) continue
                if (i == pn - 2) continue
                // 若该段是外侧竖边（q≈cw 且 y 由 backCenter 到0），跳过
                if (profQ[i] >= cw - 1e-4f && profQ[i + 1] >= cw - 1e-4f) continue
                // u 用沿轴向世界坐标；v 用截面弧长
                val u00 = (if (alongX) a00 else (innerPos + sign * q0)) * K
                val u10 = (if (alongX) a10 else (innerPos + sign * q1)) * K
                val u01 = (if (alongX) a01 else (innerPos + sign * q0)) * K
                val u11 = (if (alongX) a11 else (innerPos + sign * q1)) * K
                val v0 = profV[i] * K; val v1 = profV[i + 1] * K
                val i00 = addVert(q0, y0, a00, nx, ny, nz, u00, v0)
                val i10 = addVert(q1, y1, a10, nx, ny, nz, u10, v1)
                val i11 = addVert(q1, y1, a11, nx, ny, nz, u11, v1)
                val i01 = addVert(q0, y0, a01, nx, ny, nz, u01, v0)
                mb.addQuad(i00, i10, i11, i01)
            }

            // 两端封口（扇形填充完整截面轮廓）
            for (end in 0..1) {
                val aInner = if (end == 0) a0Inner else a1Inner
                val aOuter = if (end == 0) a0Outer else a1Outer
                val dir = if (end == 0) -1f else 1f
                val nx: Float; val nz: Float
                if (alongX) { nx = dir; nz = 0f } else { nx = 0f; nz = dir }
                val cq = cw * 0.5f; val cy = 0.018f
                val ca = axialAt(cq, aInner, aOuter)
                val centerIdx = addVert(cq, cy, ca, nx, 0f, nz, cq * K, cy * K)
                val ringIds = IntArray(pn)
                for (i in 0 until pn) {
                    val ai = axialAt(profQ[i], aInner, aOuter)
                    ringIds[i] = addVert(profQ[i], profY[i], ai, nx, 0f, nz, profQ[i] * K, profY[i] * K)
                }
                for (i in 0 until pn - 1) mb.addTri(centerIdx, ringIds[i], ringIds[i + 1])
                mb.addTri(centerIdx, ringIds[pn - 1], ringIds[0])
            }
        }

        // 长边库边（沿 X）：端面斜切
        for (sign in floatArrayOf(1f, -1f)) {
            val innerPos = sign * PoolSpec.PLAY_W.toFloat()
            // 负半段：x0=-cornerCut, x1=-sideGap
            val dirA = 1.0
            addCushion(
                alongX = true, sign = sign, innerPos = innerPos, outerPos = sign * PoolSpec.VIS_W.toFloat(),
                a0Inner = (-cornerCut).toFloat(), a0Outer = (-cornerCut - dirA * cornerJawBevel).toFloat(),
                a1Inner = (-sideGap).toFloat(), a1Outer = (-sideGap + dirA * sideJawBevel).toFloat(),
            )
            // 正半段：x0=sideGap, x1=cornerCut
            addCushion(
                alongX = true, sign = sign, innerPos = innerPos, outerPos = sign * PoolSpec.VIS_W.toFloat(),
                a0Inner = sideGap.toFloat(), a0Outer = (sideGap - dirA * sideJawBevel).toFloat(),
                a1Inner = cornerCut.toFloat(), a1Outer = (cornerCut + dirA * cornerJawBevel).toFloat(),
            )
        }
        // 短边库边（沿 Z）
        for (sign in floatArrayOf(1f, -1f)) {
            val innerPos = sign * PoolSpec.PLAY_L.toFloat()
            val dirA = 1.0
            addCushion(
                alongX = false, sign = sign, innerPos = innerPos, outerPos = sign * PoolSpec.VIS_L.toFloat(),
                a0Inner = (-endCut).toFloat(), a0Outer = (-endCut - dirA * cornerJawBevel).toFloat(),
                a1Inner = endCut.toFloat(), a1Outer = (endCut + dirA * cornerJawBevel).toFloat(),
            )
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
