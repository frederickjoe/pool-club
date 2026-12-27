package com.hfq.poolball.ui.gl

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class Vec3(val x: Float, val y: Float, val z: Float)

/** 列主序 4x4 矩阵与向量工具（与 OpenGL 一致）。 */
object GlMath {
    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f,
    )

    fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val r = FloatArray(16)
        for (c in 0 until 4) {
            for (row in 0 until 4) {
                var s = 0f
                for (k in 0 until 4) s += a[k * 4 + row] * b[c * 4 + k]
                r[c * 4 + row] = s
            }
        }
        return r
    }

    fun translation(x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        x, y, z, 1f,
    )

    fun scaling(sx: Float, sy: Float, sz: Float): FloatArray = floatArrayOf(
        sx, 0f, 0f, 0f,
        0f, sy, 0f, 0f,
        0f, 0f, sz, 0f,
        0f, 0f, 0f, 1f,
    )

    fun rotationX(rad: Float): FloatArray {
        val c = cos(rad); val s = sin(rad)
        return floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, c, s, 0f,
            0f, -s, c, 0f,
            0f, 0f, 0f, 1f,
        )
    }

    fun rotationY(rad: Float): FloatArray {
        val c = cos(rad); val s = sin(rad)
        return floatArrayOf(
            c, 0f, -s, 0f,
            0f, 1f, 0f, 0f,
            s, 0f, c, 0f,
            0f, 0f, 0f, 1f,
        )
    }

    fun rotationZ(rad: Float): FloatArray {
        val c = cos(rad); val s = sin(rad)
        return floatArrayOf(
            c, s, 0f, 0f,
            -s, c, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f,
        )
    }

    /** 单位四元数 (w,x,y,z) → 旋转矩阵。 */
    fun rotationQuat(w: Float, x: Float, y: Float, z: Float): FloatArray {
        val len = sqrt(w * w + x * x + y * y + z * z)
        if (len < 1e-6f) return identity()
        val nw = w / len; val nx = x / len; val ny = y / len; val nz = z / len
        val xx = nx * nx; val yy = ny * ny; val zz = nz * nz
        val xy = nx * ny; val xz = nx * nz; val yz = ny * nz
        val wx = nw * nx; val wy = nw * ny; val wz = nw * nz
        return floatArrayOf(
            1f - 2f * (yy + zz), 2f * (xy + wz), 2f * (xz - wy), 0f,
            2f * (xy - wz), 1f - 2f * (xx + zz), 2f * (yz + wx), 0f,
            2f * (xz + wy), 2f * (yz - wx), 1f - 2f * (xx + yy), 0f,
            0f, 0f, 0f, 1f,
        )
    }

    /** 以列向量 right/up/forward 与原点 origin 组成的基变换矩阵。 */
    fun basis(right: Vec3, up: Vec3, forward: Vec3, origin: Vec3): FloatArray = floatArrayOf(
        right.x, right.y, right.z, 0f,
        up.x, up.y, up.z, 0f,
        forward.x, forward.y, forward.z, 0f,
        origin.x, origin.y, origin.z, 1f,
    )

    fun lookAt(eye: Vec3, center: Vec3, up: Vec3): FloatArray {
        val fx = center.x - eye.x
        val fy = center.y - eye.y
        val fz = center.z - eye.z
        val fl = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-6f)
        val f = Vec3(fx / fl, fy / fl, fz / fl)
        // s = f × up
        var sx = f.y * up.z - f.z * up.y
        var sy = f.z * up.x - f.x * up.z
        var sz = f.x * up.y - f.y * up.x
        val sl = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-6f)
        sx /= sl; sy /= sl; sz /= sl
        // u = s × f
        val ux = sy * f.z - sz * f.y
        val uy = sz * f.x - sx * f.z
        val uz = sx * f.y - sy * f.x
        return floatArrayOf(
            sx, ux, -f.x, 0f,
            sy, uy, -f.y, 0f,
            sz, uz, -f.z, 0f,
            -(sx * eye.x + sy * eye.y + sz * eye.z),
            -(ux * eye.x + uy * eye.y + uz * eye.z),
            f.x * eye.x + f.y * eye.y + f.z * eye.z,
            1f,
        )
    }

    fun perspective(fovYDeg: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = 1f / tan(fovYDeg * PI.toFloat() / 360f)
        val m = FloatArray(16)
        m[0] = f / aspect.coerceAtLeast(0.05f)
        m[5] = f
        m[10] = (far + near) / (near - far)
        m[11] = -1f
        m[14] = 2f * far * near / (near - far)
        return m
    }

    fun cross(a: Vec3, b: Vec3): Vec3 = Vec3(
        a.y * b.z - a.z * b.y,
        a.z * b.x - a.x * b.z,
        a.x * b.y - a.y * b.x,
    )

    fun normalize(v: Vec3): Vec3 {
        val l = sqrt(v.x * v.x + v.y * v.y + v.z * v.z).coerceAtLeast(1e-6f)
        return Vec3(v.x / l, v.y / l, v.z / l)
    }

    fun dot(a: Vec3, b: Vec3): Float = a.x * b.x + a.y * b.y + a.z * b.z

    fun add(a: Vec3, b: Vec3): Vec3 = Vec3(a.x + b.x, a.y + b.y, a.z + b.z)

    fun sub(a: Vec3, b: Vec3): Vec3 = Vec3(a.x - b.x, a.y - b.y, a.z - b.z)

    fun scale(a: Vec3, s: Float): Vec3 = Vec3(a.x * s, a.y * s, a.z * s)
}
