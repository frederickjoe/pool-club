package com.hfq.poolball.physics

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 球台与球的真实尺寸（单位：米）。物理与 3D 渲染共用同一套坐标：
 * X 为球台长边（-PLAY_L 母球端 → +PLAY_L 摆球端），Z 为短边，Y 向上。
 * 台呢平面 y=0，球心静止高度 y=R。
 *
 * 木框内沿：±VIS_L × ±VIS_W；库边从木框内沿向台面内伸出 CUSHION_W，
 * 库边鼻线 ±PLAY_L × ±PLAY_W 就是物理反弹边界。
 */
object PoolSpec {
    const val BALL_R = 0.028575
    const val BALL_D = BALL_R * 2.0

    const val VIS_L = 1.27
    const val VIS_W = 0.635
    const val CUSHION_W = 0.034
    const val PLAY_L = VIS_L - CUSHION_W
    const val PLAY_W = VIS_W - CUSHION_W
    const val RAIL_W = 0.16
    const val RAIL_TOP = 0.060
    const val CUSHION_NOSE_TOP = 0.038
    const val CUSHION_BACK_TOP = 0.050
    const val APRON_BOTTOM = -0.17
    const val FLOOR_Y = -0.80

    /**
     * 袋口中心位于库边鼻线交点；角袋入口/斜切面适当加大，袋口捕获圆心向洞内偏移，
     * 使球先按可见的库边斜切面碰撞，再在真正进入洞口时下落。
     */
    const val POCKET_CORNER_X = PLAY_L
    const val POCKET_SIDE_Z = PLAY_W
    const val HOLE_R = 0.060
    /** 角袋入口沿库边的半开口（从 0.066 再放宽到 0.076，接近真实 4.2" 角袋口径）。 */
    const val CORNER_MOUTH_R = 0.076
    /** 中袋入口沿库边的半开口（略收窄，原 0.062）。 */
    const val SIDE_MOUTH_R = 0.056
    /** 库边靠角袋/中袋斜切面从鼻线向后沿（CUSHION_W 方向）的轴向退让量。 */
    const val CUSHION_JAW_CORNER = 0.048
    const val CUSHION_JAW_SIDE = 0.012
    /** 落袋捕获半径（球心进入捕获圆即开始下落，最终沉到台面以下才判定落袋）。 */
    const val POCKET_CORNER_CAPTURE = 0.076
    const val POCKET_SIDE_CAPTURE = 0.046
    /** 捕获圆心从鼻线交点向洞内（台外）偏移，避免覆盖斜切面导致球未碰切面就被吸走。 */
    const val POCKET_CORNER_CAPTURE_OUTSET = 0.022
    const val POCKET_SIDE_CAPTURE_OUTSET = 0.0

    const val HEAD_X = -VIS_L * 0.5
    const val FOOT_X = VIS_L * 0.5

    const val G = 9.81
    const val FIXED_DT = 1.0 / 480.0

    // 真实物理量（经调校以兼顾真实手感与手机对局节奏）
    const val MU_SLIDE = 0.20
    const val MU_ROLL = 0.026
    const val MU_SPIN_PATCH = 0.075
    const val SLIP_EPS = 0.006
    const val STOP_SPEED = 0.010
    const val E_BALL = 0.94
    const val MU_BALL = 0.06
    const val E_CUSHION = 0.86
    const val MU_CUSHION = 0.16
    /** 库边鼻尖高于球心的比例：产生高/低杆撞库后的旋转力矩。 */
    const val CUSHION_CONTACT_H = 0.22 * BALL_R
    const val MAX_SPEED = 9.5
    const val MAX_POWER_SPEED = 7.8
    const val MIN_POWER_SPEED = 0.35
    /** 球杆击球点允许的最大偏心距（占半径比例），超出会滑杆。 */
    const val MAX_TIP_OFFSET = 0.52

    val mass = 1.0
    val inertia = 0.4 * mass * BALL_R * BALL_R

    data class Pocket(
        val index: Int,
        val x: Double,
        val z: Double,
        val captureRadius: Double,
        val corner: Boolean,
        val captureOutset: Double = 0.0,
    ) {
        private val ox: Double get() = if (corner) (if (x >= 0) 1.0 else -1.0) * java.lang.Math.sqrt(0.5) else 0.0
        private val oz: Double get() = if (corner) (if (z >= 0) 1.0 else -1.0) * java.lang.Math.sqrt(0.5) else (if (z >= 0) 1.0 else -1.0)
        /** 实际落袋捕获圆心（向洞内偏移后的位置）。 */
        val captureX: Double get() = x + ox * captureOutset
        val captureZ: Double get() = z + oz * captureOutset
    }

    val pockets: List<Pocket> = listOf(
        Pocket(0, POCKET_CORNER_X, POCKET_SIDE_Z, POCKET_CORNER_CAPTURE, true, POCKET_CORNER_CAPTURE_OUTSET),
        Pocket(1, -POCKET_CORNER_X, POCKET_SIDE_Z, POCKET_CORNER_CAPTURE, true, POCKET_CORNER_CAPTURE_OUTSET),
        Pocket(2, -POCKET_CORNER_X, -POCKET_SIDE_Z, POCKET_CORNER_CAPTURE, true, POCKET_CORNER_CAPTURE_OUTSET),
        Pocket(3, POCKET_CORNER_X, -POCKET_SIDE_Z, POCKET_CORNER_CAPTURE, true, POCKET_CORNER_CAPTURE_OUTSET),
        Pocket(4, 0.0, POCKET_SIDE_Z, POCKET_SIDE_CAPTURE, false, POCKET_SIDE_CAPTURE_OUTSET),
        Pocket(5, 0.0, -POCKET_SIDE_Z, POCKET_SIDE_CAPTURE, false, POCKET_SIDE_CAPTURE_OUTSET),
    )

    fun powerToSpeed(power: Double): Double {
        val p = power.coerceIn(0.0, 1.0)
        return MIN_POWER_SPEED + (MAX_POWER_SPEED - MIN_POWER_SPEED) * Math.pow(p, 1.2)
    }

    fun speedToPower(speed: Double): Double {
        val v = speed.coerceIn(MIN_POWER_SPEED, MAX_POWER_SPEED)
        return Math.pow((v - MIN_POWER_SPEED) / (MAX_POWER_SPEED - MIN_POWER_SPEED), 1.0 / 1.2)
    }

    fun isObjectBall(id: Int): Boolean = id in 1..15

    /** 0 = 全色，1 = 花色，-1 = 8 号/母球。 */
    fun groupOf(id: Int): Int = when (id) {
        in 1..7 -> 0
        in 9..15 -> 1
        else -> -1
    }
}

/** 一颗球的可变物理状态。位置单位米、速度 m/s、角速度 rad/s，四元数 (qw,qx,qy,qz)。 */
data class BallState(
    val id: Int,
    var x: Double = 0.0,
    var z: Double = 0.0,
    var vx: Double = 0.0,
    var vz: Double = 0.0,
    var wx: Double = 0.0,
    var wy: Double = 0.0,
    var wz: Double = 0.0,
    var qw: Double = 1.0,
    var qx: Double = 0.0,
    var qy: Double = 0.0,
    var qz: Double = 0.0,
    var pocketed: Boolean = false,
    var pocketIndex: Int = -1,
    /** 落袋瞬间的入袋水平速度（供渲染的袋内下落物理动画使用）。 */
    var pocketVx: Double = 0.0,
    var pocketVz: Double = 0.0,
    /** 球已越过袋口、正在袋内下落但尚未完全低于台面（尚未判定落袋）。 */
    var falling: Boolean = false,
    var y: Double = PoolSpec.BALL_R,
    var vy: Double = 0.0,
) {
    val speed: Double get() = hypot(vx, vz)

    /** 球心处接触点相对台面的滑动速度 (u_x, u_z)，滚动时为零。 */
    fun slipX(): Double = vx + PoolSpec.BALL_R * wz
    fun slipZ(): Double = vz - PoolSpec.BALL_R * wx
    fun slip(): Double = hypot(slipX(), slipZ())

    fun isActive(): Boolean = !pocketed

    fun isMoving(): Boolean =
        falling || (!pocketed && (vx != 0.0 || vz != 0.0 || wx != 0.0 || wy != 0.0 || wz != 0.0))

    fun stop() {
        vx = 0.0; vz = 0.0; wx = 0.0; wy = 0.0; wz = 0.0
    }

    fun resetOrientation() {
        qw = 1.0; qx = 0.0; qy = 0.0; qz = 0.0
    }

    fun copyBall(): BallState = copy()
}

enum class SoundKind { CUE_STRIKE, BALL_HIT, CUSHION, POCKET }

data class PhysicsSound(val kind: SoundKind, val intensity: Double)

/** 一杆内的物理事件，用于判定规则。 */
class ShotEvents {
    /** 母球第一颗碰到的球号（1..15），未碰到为 -1。 */
    var firstHit: Int = -1
    /** 落袋顺序（含母球 0）。 */
    val pottedOrder: MutableList<Int> = ArrayList(4)
    /** 首次碰球之后是否有任意球撞库。 */
    var railAfterContact: Boolean = false
    /** 首次碰球之后撞过库的目标球（不含母球与 8 号处理由规则层决定）。 */
    val railBalls: java.util.TreeSet<Int> = java.util.TreeSet()
    val cuePotted: Boolean get() = 0 in pottedOrder

    fun reset() {
        firstHit = -1
        pottedOrder.clear()
        railAfterContact = false
        railBalls.clear()
    }
}

/**
 * 16 颗球的物理世界。这里只负责真实的刚体运动、碰撞、摩擦、旋转与落袋，
 * 不包含任何规则；规则在 [com.hfq.poolball.game.PoolMatch] 中判定。
 */
/** 球台库边碰撞面（XZ 平面线段 + 指向台内/自由侧的单位法线），与 PoolMeshes.cushions() 的可见切面严格一致。 */
private data class CushionFace(
    val ax: Double, val az: Double,
    val bx: Double, val bz: Double,
    val nx: Double, val nz: Double,
    val capA: Boolean,
    val capB: Boolean,
)

private object CushionFaces {
    private fun face(
        ax: Double, az: Double, bx: Double, bz: Double,
        nx0: Double, nz0: Double,
        capA: Boolean = true, capB: Boolean = true,
    ): CushionFace {
        val l = sqrt(nx0 * nx0 + nz0 * nz0).coerceAtLeast(1e-9)
        return CushionFace(ax, az, bx, bz, nx0 / l, nz0 / l, capA, capB)
    }

    val ALL: List<CushionFace> = buildList {
        val visL = PoolSpec.VIS_L
        val visW = PoolSpec.VIS_W
        val playL = PoolSpec.PLAY_L
        val playW = PoolSpec.PLAY_W
        val cw = PoolSpec.CUSHION_W
        val cornerCut = PoolSpec.POCKET_CORNER_X - PoolSpec.CORNER_MOUTH_R
        val endCut = PoolSpec.POCKET_SIDE_Z - PoolSpec.CORNER_MOUTH_R
        val sideGap = PoolSpec.SIDE_MOUTH_R
        val kCorner = PoolSpec.CUSHION_JAW_CORNER / cw
        val kSide = PoolSpec.CUSHION_JAW_SIDE / cw

        // 四条直库边（避开袋口开口）
        for (sz in intArrayOf(-1, 1)) {
            val s = sz.toDouble()
            val z = s * playW
            add(face(-cornerCut, z, -sideGap, z, 0.0, -s, capA = false, capB = false))
            add(face(sideGap, z, cornerCut, z, 0.0, -s, capA = false, capB = false))
        }
        for (sx in intArrayOf(-1, 1)) {
            val s = sx.toDouble()
            val x = s * playL
            add(face(x, -endCut, x, endCut, -s, 0.0, capA = false, capB = false))
        }

        // 角袋四条斜切面（每条库边各一条），从鼻线切口延伸到木框内沿
        for (sx in intArrayOf(-1, 1)) {
            val x = sx.toDouble()
            for (sz in intArrayOf(-1, 1)) {
                val z = sz.toDouble()
                add(face(
                    x * cornerCut, z * playW,
                    x * (cornerCut + PoolSpec.CUSHION_JAW_CORNER), z * visW,
                    x, -z * kCorner,
                ))
                add(face(
                    x * playL, z * endCut,
                    x * visL, z * (endCut + PoolSpec.CUSHION_JAW_CORNER),
                    -x * kCorner, z,
                ))
            }
        }

        // 两个中袋的斜切面
        for (sz in intArrayOf(-1, 1)) {
            val z = sz.toDouble()
            for (sx in intArrayOf(-1, 1)) {
                val x = sx.toDouble()
                add(face(
                    x * sideGap, z * playW,
                    x * (sideGap - PoolSpec.CUSHION_JAW_SIDE), z * visW,
                    -x, -z * kSide,
                ))
            }
        }
    }
}

class PoolWorld {
    val balls: Array<BallState> = Array(16) { BallState(it) }
    val events = ShotEvents()

    /** 物理侧产生、等待 UI 消费的音效事件（AI 模拟副本不采集）。 */
    val sounds: MutableList<PhysicsSound> = ArrayList(8)
    var collectSounds: Boolean = false

    init {
        resetRackPositions()
    }

    fun resetEvents() {
        events.reset()
        sounds.clear()
    }

    fun cue(): BallState = balls[0]

    /** 标准三角摆球：1 号顶点、8 号中心、底排两角一全色一花色、其余随机。 */
    fun resetRackPositions(rng: java.util.Random? = null, seed: Long = 0L) {
        for (b in balls) {
            b.x = 0.0; b.z = 0.0; b.stop(); b.qw = 1.0; b.qx = 0.0; b.qy = 0.0; b.qz = 0.0
            b.pocketed = false; b.pocketIndex = -1
            b.falling = false; b.y = PoolSpec.BALL_R; b.vy = 0.0
            b.pocketVx = 0.0; b.pocketVz = 0.0
        }
        balls[0].x = PoolSpec.HEAD_X
        balls[0].z = 0.0

        val r = rng ?: java.util.Random(seed)
        val gap = 0.0006
        val rowStepX = (PoolSpec.BALL_D * cos(Math.PI / 6.0)) + gap
        val colStepZ = PoolSpec.BALL_D + gap

        val solids = mutableListOf(1, 2, 3, 4, 5, 6, 7)
        val stripes = mutableListOf(9, 10, 11, 12, 13, 14, 15)
        // 底排右角必须是一颗全色球，但不能是固定在顶点的 1 号
        val solidCornerPool = solids.filter { it != 1 }.toMutableList()
        val backSolid = solidCornerPool.removeAt(r.nextInt(solidCornerPool.size))
        val backStripe = stripes.removeAt(r.nextInt(stripes.size))
        solids.remove(backSolid)
        solids.remove(1) // 1 号固定在顶点，不再参与随机分配
        // 剩余 11 颗球恰好填满 11 个空位
        val rest = (solids + stripes).shuffled(r)
        val arrangement = IntArray(15) { -1 }
        fun cellIndex(row: Int, k: Int): Int = row * (row + 1) / 2 + k
        arrangement[cellIndex(0, 0)] = 1
        arrangement[cellIndex(2, 1)] = 8
        arrangement[cellIndex(4, 0)] = backStripe
        arrangement[cellIndex(4, 4)] = backSolid
        var p = 0
        for (row in 0..4) {
            for (k in 0..row) {
                val idx = cellIndex(row, k)
                if (arrangement[idx] == -1) arrangement[idx] = rest[p++]
            }
        }
        for (row in 0..4) {
            for (k in 0..row) {
                val b = balls[arrangement[cellIndex(row, k)]]
                b.x = PoolSpec.FOOT_X + row * rowStepX
                b.z = (k - row / 2.0) * colStepZ
                // 初始朝向：绕 Y 轴翻到 ±90° 附近并带少量随机偏转/俯仰，让号码圆面大致朝向母球端相机，
                // 同时保持每颗球角度略有差异（真实摆球时号码朝向各异）
                val yawSign = if (r.nextBoolean()) 1.0 else -1.0
                val yaw = yawSign * Math.PI / 2 + (r.nextDouble() - 0.5) * 0.85
                // 向相机方向仰起约 28°±10°，让号码圆面大致正对竖屏母球端视角（贴图旋转后依然真实）
                val tilt = yawSign * (0.48 + (r.nextDouble() - 0.5) * 0.34)
                val wy = cos(yaw * 0.5); val vy = sin(yaw * 0.5)
                val wx = cos(tilt * 0.5); val vx = sin(tilt * 0.5)
                b.qw = wy * wx
                b.qx = wy * vx
                b.qy = vy * wx
                b.qz = -vy * vx
            }
        }
    }

    /**
     * 击球：给母球施加初速度与偏心击球产生的角速度。
     * @param dirX,dirZ 单位方向（水平面）
     * @param speed 母球质心初速度 m/s
     * @param sideTip 右塞偏心量（-0.5..0.5，单位 R）
     * @param topTip 高/低杆偏心量（-0.5..0.5，单位 R，正为高杆）
     */
    fun strikeCue(dirX: Double, dirZ: Double, speed: Double, sideTip: Double = 0.0, topTip: Double = 0.0) {
        val len = hypot(dirX, dirZ)
        if (len < 1e-9) return
        val dx = dirX / len
        val dz = dirZ / len
        val v = speed.coerceIn(0.05, PoolSpec.MAX_SPEED)
        val cue = balls[0]
        cue.stop()
        cue.vx = dx * v
        cue.vz = dz * v
        // 限制滑杆：最大偏心距 MAX_TIP_OFFSET * R
        var a = sideTip
        var b = topTip
        val off = hypot(a, b)
        if (off > PoolSpec.MAX_TIP_OFFSET) {
            val s = PoolSpec.MAX_TIP_OFFSET / off
            a *= s; b *= s
        }
        val aM = a * PoolSpec.BALL_R
        val bM = b * PoolSpec.BALL_R
        // 杆尖偏心 r=(a*right + b*up)，冲量沿 f，ω=(5/(2R²))·(r×f)·v
        // right = (-dz, 0, dx)，right×f = up，up×f = -right
        val factor = 5.0 * v / (2.0 * PoolSpec.BALL_R * PoolSpec.BALL_R)
        // 展开：ω = factor * (bM*(up×f) + aM*(right×f)) = factor * (-bM*right + aM*up)
        // right=(-dz,0,dx) => -bM*right = (bM*dz, 0, -bM*dx)，right×f = up，up×f = -right
        cue.wx = factor * bM * dz
        cue.wy = factor * aM
        cue.wz = -factor * bM * dx
    }

    fun allStopped(): Boolean = balls.none { it.isMoving() }

    fun stopAll() {
        for (b in balls) {
            if (b.falling && !b.pocketed) {
                b.falling = false
                b.pocketed = true
                b.pocketIndex = b.pocketIndex.coerceAtLeast(0)
                b.y = -PoolSpec.BALL_R
            }
            b.stop()
        }
    }

    /** 把一个子步 dt 的物理积分推进到底。 */
    fun step(dt: Double) {
        // 袋口上方/袋兜内正在下落的球：按重力自由下落，完全沉到台面以下才判定落袋
        for (b in balls) {
            if (b.falling && !b.pocketed) advanceFalling(b, dt)
        }

        val active = ArrayList<BallState>(16)
        for (b in balls) if (!b.pocketed && !b.falling) active.add(b)

        // 1) 单球台面接触：滑动摩擦 / 滚动阻力 / 自转衰减 / 姿态积分
        for (b in active) integrateOnCloth(b, dt)

        // 2) 进入袋口：开始袋内下落（不立即判定落袋，等球体沉到洞口以下再记账）
        capturePockets(active)

        // 3) 球-球碰撞
        resolveBallCollisions(active)

        // 4) 库边碰撞
        for (b in active) {
            if (b.pocketed || b.falling) continue
            resolveCushions(b)
        }

        // 5) 姿态积分（角速度在本步被碰撞改变后一起积分，保证滚动可见且无漂移）
        for (b in active) {
            if (!b.pocketed && !b.falling) integrateOrientation(b, dt)
        }
    }

    /**
     * 球在袋兜内下落：重力 + 水平速度 + 袋壁收缩约束；
     * 当球整体沉到台面（y <= -BALL_R）以下时才真正标记 pocketed 并记入 pottedOrder。
     */
    private fun advanceFalling(b: BallState, dt: Double) {
        if (b.pocketIndex !in PoolSpec.pockets.indices) {
            b.falling = false
            return
        }
        val p = PoolSpec.pockets[b.pocketIndex]
        val r = PoolSpec.BALL_R
        b.vy -= PoolSpec.G * dt
        val drag = 1.0 - 0.35 * dt
        b.vx *= drag; b.vz *= drag
        b.x += b.vx * dt
        b.z += b.vz * dt
        b.y += b.vy * dt

        // 袋壁近似为随深度收窄的圆杯，防止球从洞口横飞出去
        val dropDepth = r - b.y
        val fallT = (dropDepth / (r + r)).coerceIn(0.0, 1.0)
        val wallR = p.captureRadius * (1.0 - 0.38 * fallT)
        val dx = b.x - p.captureX; val dz = b.z - p.captureZ
        val dist = hypot(dx, dz)
        if (dist > wallR && dist > 1e-6) {
            val nx = dx / dist; val nz = dz / dist
            b.x = p.captureX + nx * wallR; b.z = p.captureZ + nz * wallR
            val vn = b.vx * nx + b.vz * nz
            if (vn > 0.0) {
                b.vx -= (1.0 + 0.36) * vn * nx
                b.vz -= (1.0 + 0.36) * vn * nz
            }
            b.vx *= 0.84; b.vz *= 0.84
        }

        if (b.y <= -r) {
            // 球已完全沉到洞口/台面以下，正式判定落袋
            b.pocketVx = b.vx
            b.pocketVz = b.vz
            b.falling = false
            b.pocketed = true
            b.vy = 0.0
            b.stop()
            b.y = -r
            events.pottedOrder.add(b.id)
            if (collectSounds) sounds.add(PhysicsSound(SoundKind.POCKET, 0.85))
        }
    }

    private fun integrateOnCloth(b: BallState, dt: Double) {
        val r = PoolSpec.BALL_R
        val muS = PoolSpec.MU_SLIDE
        val slipX = b.vx + r * b.wz
        val slipZ = b.vz - r * b.wx
        val slipMag = hypot(slipX, slipZ)

        if (slipMag > PoolSpec.SLIP_EPS) {
            // 滑动阶段：库仑摩擦减速质心，同时产生力矩把滑动转为滚动
            val inv = 1.0 / slipMag
            val ux = slipX * inv
            val uz = slipZ * inv
            val a = PoolSpec.MU_SLIDE * PoolSpec.G
            b.vx -= a * ux * dt
            b.vz -= a * uz * dt
            val alpha = 5.0 * a / (2.0 * r)
            b.wx += alpha * uz * dt
            b.wz -= alpha * ux * dt
            // 垂直轴自转（左右塞）在台呢上衰减
            val spinDecel = 5.0 * PoolSpec.MU_SPIN_PATCH * PoolSpec.G / (3.0 * r)
            b.wy = moveToward(b.wy, 0.0, spinDecel * dt)

            // 滑动即将归零：直接吸附到纯滚动，避免抖动/反向滑动
            val newSlipX = b.vx + r * b.wz
            val newSlipZ = b.vz - r * b.wx
            val newSlipMag = hypot(newSlipX, newSlipZ)
            if (newSlipMag <= PoolSpec.SLIP_EPS || newSlipX * slipX + newSlipZ * slipZ <= 0.0) {
                val sp = hypot(b.vx, b.vz)
                if (sp <= PoolSpec.STOP_SPEED) {
                    b.stop()
                } else {
                    b.wx = b.vz / r
                    b.wz = -b.vx / r
                }
            }
        } else {
            // 纯滚动阶段：线性减速，角速度严格满足无滑滚动
            b.wx = b.vz / r
            b.wz = -b.vx / r
            val sp = hypot(b.vx, b.vz)
            val decel = PoolSpec.MU_ROLL * PoolSpec.G
            val newSp = max(0.0, sp - decel * dt)
            if (newSp <= PoolSpec.STOP_SPEED) {
                b.stop()
            } else {
                val k = newSp / sp
                b.vx *= k
                b.vz *= k
                b.wx = b.vz / r
                b.wz = -b.vx / r
                val spinDecel = 5.0 * PoolSpec.MU_SPIN_PATCH * PoolSpec.G / (3.0 * r)
                b.wy = moveToward(b.wy, 0.0, spinDecel * dt)
            }
        }
        // 位置积分（半隐式欧拉：先用更新后的速度推进位置）
        b.x += b.vx * dt
        b.z += b.vz * dt

        // 安全限速
        val sp2 = hypot(b.vx, b.vz)
        if (sp2 > PoolSpec.MAX_SPEED) {
            val k = PoolSpec.MAX_SPEED / sp2
            b.vx *= k; b.vz *= k
        }
    }

    private fun capturePockets(active: List<BallState>) {
        for (p in PoolSpec.pockets) {
            val rr = p.captureRadius * p.captureRadius
            for (b in active) {
                if (b.pocketed || b.falling) continue
                val dx = b.x - p.captureX
                val dz = b.z - p.captureZ
                if (dx * dx + dz * dz <= rr) {
                    // 球刚越过袋口：进入袋内物理下落阶段，此时尚不判定落袋
                    b.falling = true
                    b.pocketIndex = p.index
                    b.pocketVx = b.vx
                    b.pocketVz = b.vz
                    b.y = PoolSpec.BALL_R
                    b.vy = -0.05
                    // 保留水平速度继续滚入袋兜；停止台面旋转积分
                    b.wx = 0.0; b.wy = 0.0; b.wz = 0.0
                }
            }
        }
    }

    private fun resolveBallCollisions(active: List<BallState>) {
        val d = PoolSpec.BALL_D
        val d2 = d * d
        for (i in 0 until active.size) {
            val a = active[i]
            if (a.pocketed || a.falling) continue
            for (j in i + 1 until active.size) {
                val b = active[j]
                if (b.pocketed || b.falling) continue
                var nx = b.x - a.x
                var nz = b.z - a.z
                var dist2 = nx * nx + nz * nz
                if (dist2 >= d2) continue
                var dist = sqrt(dist2)
                if (dist < 1e-9) {
                    // 完全重合的退化情形：按球号给一个确定方向
                    val ang = (a.id * 1.7 + b.id * 0.9)
                    nx = cos(ang); nz = sin(ang); dist = 0.0
                } else {
                    nx /= dist; nz /= dist
                }
                // 位置修正：各推一半
                val overlap = d - dist
                if (overlap > 0.0) {
                    val half = overlap * 0.5
                    a.x -= nx * half; a.z -= nz * half
                    b.x += nx * half; b.z += nz * half
                }
                // 接触点相对速度 w = (vB + ωB×rB) - (vA + ωA×rA)，rA=R n，rB=-R n。
                // 接触点都在赤道平面内，只有垂直轴自转 ωy 会产生水平切向速度：
                // ω×r 的 x 分量为 ωy*r_z，z 分量为 -ωy*r_x。
                val r = PoolSpec.BALL_R
                val rAx = r * nx; val rAz = r * nz
                val rBx = -rAx; val rBz = -rAz
                val wrelX = (b.vx + b.wy * rBz) - (a.vx + a.wy * rAz)
                val wrelZ = (b.vz - b.wy * rBx) - (a.vz - a.wy * rAx)
                val vn = wrelX * nx + wrelZ * nz
                if (vn >= 0.0) continue

                // 法向冲量（等质量 m=1）
                val invMassSum = 1.0 / PoolSpec.mass + 1.0 / PoolSpec.mass
                val jn = -(1.0 + PoolSpec.E_BALL) * vn / invMassSum
                // 切向冲量：先去掉法向分量
                var tvx = wrelX - vn * nx
                var tvz = wrelZ - vn * nz
                val tvMag = hypot(tvx, tvz)
                var jtx = 0.0
                var jtz = 0.0
                val invMassT = 2.0 / PoolSpec.mass + 2.0 * r * r / PoolSpec.inertia
                if (tvMag > 1e-9) {
                    val jtMag = min(PoolSpec.MU_BALL * jn, tvMag / invMassT)
                    val invTv = 1.0 / tvMag
                    jtx = -tvx * invTv * jtMag
                    jtz = -tvz * invTv * jtMag
                }
                val px = jn * nx + jtx
                val pz = jn * nz + jtz
                // B 受力 +P，A 受力 -P
                b.vx += px / PoolSpec.mass
                b.vz += pz / PoolSpec.mass
                a.vx -= px / PoolSpec.mass
                a.vz -= pz / PoolSpec.mass
                // 角冲量：τ_A = rA × (-P)，τ_B = rB × P。
                // 水平冲量 P=(px,0,pz)、接触点 r=(rx,0,rz) 只产生绕 Y 轴的力矩：
                // τ_y = r_z*px - r_x*pz。代入 rA=Rn、rB=-Rn 与 -P、+P，两颗球得到相同力矩。
                val dWy = -r * (nz * px - nx * pz) / PoolSpec.inertia
                a.wy += dWy
                b.wy += dWy

                // 记录首次碰球与音效
                if (events.firstHit == -1) {
                    if (a.id == 0 && b.id != 0) events.firstHit = b.id
                    else if (b.id == 0 && a.id != 0) events.firstHit = a.id
                }
                if (collectSounds) {
                    // 球碰球保留极低速事件（下限 0.02），音量曲线再按幂次拉开快慢对比
                    val intensity = (min(1.0, -vn / 5.0)).coerceAtLeast(0.02)
                    sounds.add(PhysicsSound(SoundKind.BALL_HIT, intensity))
                }
            }
        }
    }

    private fun resolveCushions(b: BallState) {
        val r = PoolSpec.BALL_R
        for (f in CushionFaces.ALL) {
            val abx = f.bx - f.ax
            val abz = f.bz - f.az
            val len2 = abx * abx + abz * abz
            val t = if (len2 > 1e-12) {
                (((b.x - f.ax) * abx + (b.z - f.az) * abz) / len2).coerceIn(0.0, 1.0)
            } else 0.0
            val px = f.ax + abx * t
            val pz = f.az + abz * t
            val dx = b.x - px
            val dz = b.z - pz
            if (t > 1e-6 && t < 1.0 - 1e-6) {
                // 面内部：严格按切面法线做平面碰撞（直库边或斜切面）
                val d = dx * f.nx + dz * f.nz
                if (d < r) {
                    val pen = r - d
                    b.x += f.nx * pen
                    b.z += f.nz * pen
                    cushionImpulse(b, f.nx, f.nz)
                }
            } else {
                // 圆润棱边/切面端点：按端点胶囊半径碰撞，避免尖锐角（直库端点与斜切面共享，只在斜切面上做圆角）
                val capEnabled = if (t <= 0.0) f.capA else f.capB
                if (!capEnabled) continue
                val dist2 = dx * dx + dz * dz
                if (dist2 < r * r) {
                    val dist = sqrt(dist2)
                    if (dist > 1e-9) {
                        val nx = dx / dist
                        val nz = dz / dist
                        val pen = r - dist
                        b.x += nx * pen
                        b.z += nz * pen
                        cushionImpulse(b, nx, nz)
                    }
                }
            }
        }
    }

    /**
     * 库边冲量。nIn 指向台内；接触点位于赤道外沿加抬高 h。
     * 法向冲量产生使球恢复的力，同时因接触点高于球心产生改变高低杆的力矩；
     * 切向摩擦冲量消耗/转换侧旋，使塞球改变反弹角。
     */
    private fun cushionImpulse(b: BallState, nInX: Double, nInZ: Double) {
        val r = PoolSpec.BALL_R
        val h = PoolSpec.CUSHION_CONTACT_H
        val outX = -nInX
        val outZ = -nInZ
        val tx = nInZ
        val tz = -nInX
        val rx = r * outX
        val ry = h
        val rz = r * outZ

        // 接触点速度 u = v + ω×r
        val ux = b.vx + (b.wy * rz - b.wz * ry)
        val uz = b.vz + (b.wx * ry - b.wy * rx)
        val un = ux * nInX + uz * nInZ
        if (un >= 0.0) return

        // 法向有效质量（考虑接触点抬高的转动惯量）
        val invMassN = 1.0 / PoolSpec.mass + (h * h) / PoolSpec.inertia
        val jn = -(1.0 + PoolSpec.E_CUSHION) * un / invMassN

        // 切向（水平、垂直于法向）
        val ut = ux * tx + uz * tz
        val invMassT = 1.0 / PoolSpec.mass + (r * r + h * h) / PoolSpec.inertia
        val jtLimit = PoolSpec.MU_CUSHION * jn
        val jt = if (abs(ut) < 1e-9) 0.0 else -sign(ut) * min(jtLimit, abs(ut) / invMassT)

        val jx = jn * nInX + jt * tx
        val jz = jn * nInZ + jt * tz
        b.vx += jx / PoolSpec.mass
        b.vz += jz / PoolSpec.mass
        // τ = r × J, J=(jx,0,jz)
        val tauX = ry * jz
        val tauY = rz * jx - rx * jz
        val tauZ = -ry * jx
        b.wx += tauX / PoolSpec.inertia
        b.wy += tauY / PoolSpec.inertia
        b.wz += tauZ / PoolSpec.inertia

        // 限速
        val sp = hypot(b.vx, b.vz)
        if (sp > PoolSpec.MAX_SPEED) {
            val k = PoolSpec.MAX_SPEED / sp
            b.vx *= k; b.vz *= k
        }
        if (events.firstHit != -1) {
            events.railAfterContact = true
            if (b.id != 0) events.railBalls.add(b.id)
        }
        if (collectSounds) {
            val intensity = (min(1.0, -un / 4.0)).coerceAtLeast(0.08)
            sounds.add(PhysicsSound(SoundKind.CUSHION, intensity))
        }
    }

    private fun integrateOrientation(b: BallState, dt: Double) {
        val wx = b.wx; val wy = b.wy; val wz = b.wz
        if (wx == 0.0 && wy == 0.0 && wz == 0.0) return
        val qw = b.qw; val qx = b.qx; val qy = b.qy; val qz = b.qz
        // dq/dt = 0.5 * (0, ω) ⊗ q
        val dw = 0.5 * (-wx * qx - wy * qy - wz * qz)
        val dx = 0.5 * (wx * qw + wy * qz - wz * qy)
        val dy = 0.5 * (-wx * qz + wy * qw + wz * qx)
        val dz = 0.5 * (wx * qy - wy * qx + wz * qw)
        var nw = qw + dw * dt
        var nx = qx + dx * dt
        var ny = qy + dy * dt
        var nz = qz + dz * dt
        val len = sqrt(nw * nw + nx * nx + ny * ny + nz * nz)
        if (len > 1e-12) {
            val inv = 1.0 / len
            nw *= inv; nx *= inv; ny *= inv; nz *= inv
        } else {
            nw = 1.0; nx = 0.0; ny = 0.0; nz = 0.0
        }
        b.qw = nw; b.qx = nx; b.qy = ny; b.qz = nz
    }

    private fun moveToward(v: Double, target: Double, maxDelta: Double): Double {
        if (abs(target - v) <= maxDelta) return target
        return v + sign(target - v) * maxDelta
    }

    /** 深拷贝，用于 AI 推演与单测；不会共享可变对象。 */
    fun deepCopy(): PoolWorld {
        val w = PoolWorld()
        for (i in 0 until 16) {
            val s = balls[i]
            val d = w.balls[i]
            d.x = s.x; d.z = s.z; d.vx = s.vx; d.vz = s.vz
            d.wx = s.wx; d.wy = s.wy; d.wz = s.wz
            d.qw = s.qw; d.qx = s.qx; d.qy = s.qy; d.qz = s.qz
            d.pocketed = s.pocketed; d.pocketIndex = s.pocketIndex
            d.pocketVx = s.pocketVx; d.pocketVz = s.pocketVz
            d.falling = s.falling; d.y = s.y; d.vy = s.vy
        }
        w.drainSounds()
        return w
    }

    fun drainSounds(): List<PhysicsSound> {
        if (sounds.isEmpty()) return emptyList()
        val copy = ArrayList(sounds)
        sounds.clear()
        return copy
    }

    /** 移除母球（球在手中 / 犯规后拿回母球）：不在台面上、不触发落袋事件。 */
    fun takeCueOffTable() {
        val c = balls[0]
        c.stop()
        c.pocketed = true
        c.pocketIndex = -1
        c.falling = false; c.y = PoolSpec.BALL_R; c.vy = 0.0
    }

    /** 把母球放回台面指定位置。 */
    fun placeCue(x: Double, z: Double) {
        val c = balls[0]
        c.stop()
        c.x = x; c.z = z
        c.pocketed = false
        c.pocketIndex = -1
        c.falling = false; c.y = PoolSpec.BALL_R; c.vy = 0.0
    }

    /** 将某颗球放回台面（如开球时 8 号落袋后重摆）。 */
    fun placeBall(id: Int, x: Double, z: Double) {
        val b = balls[id]
        b.stop()
        b.x = x; b.z = z
        b.pocketed = false
        b.pocketIndex = -1
        b.falling = false; b.y = PoolSpec.BALL_R; b.vy = 0.0
    }

    /**
     * 找一处不与其他球重叠、且不在袋口捕获区的空位，沿长轴从首选 x 向两侧搜索。
     * 用于 8 号重摆。
     */
    fun findFreeSpot(preferX: Double, preferZ: Double): Pair<Double, Double> {
        val maxX = PoolSpec.PLAY_L - PoolSpec.BALL_R - 0.004
        val maxZ = PoolSpec.PLAY_W - PoolSpec.BALL_R - 0.004
        fun free(x: Double, z: Double): Boolean {
            if (abs(x) > maxX || abs(z) > maxZ) return false
            for (p in PoolSpec.pockets) {
                if (hypot(x - p.captureX, z - p.captureZ) <= p.captureRadius + 0.012) return false
            }
            for (b in balls) {
                if (b.pocketed) continue
                if (hypot(x - b.x, z - b.z) < PoolSpec.BALL_D + 0.001) return false
            }
            return true
        }
        if (free(preferX, preferZ)) return preferX to preferZ
        val step = PoolSpec.BALL_D + 0.003
        var k = 1
        while (k < 80) {
            var s = 0
            while (s <= k) {
                val x1 = preferX + s * step
                if (free(x1, preferZ)) return x1 to preferZ
                val x2 = preferX - s * step
                if (free(x2, preferZ)) return x2 to preferZ
                s++
            }
            k++
        }
        return preferX.coerceIn(-maxX, maxX) to preferZ.coerceIn(-maxZ, maxZ)
    }
}

/** 瞄准辅助线预览（纯几何，不改变物理状态）。 */
data class AimGuide(
    val dirX: Double,
    val dirZ: Double,
    val cueX: Double,
    val cueZ: Double,
    /** 第一段：母球到假想球位置。 */
    val endX: Double,
    val endZ: Double,
    /** 命中的目标球号，-1 表示未命中、撞库。 */
    val hitBallId: Int,
    /** 假想球球心（母球接触时的球心位置）。 */
    val ghostX: Double,
    val ghostZ: Double,
    /** 目标球受力后的运动方向。 */
    val objectDirX: Double,
    val objectDirZ: Double,
    /** 母球碰撞后的切线方向（未截断，长度为 1）。 */
    val cueDeflectX: Double,
    val cueDeflectZ: Double,
    /** 目标球预计可到达的袋口（若在该方向附近），否则为 -1。 */
    val predictedPocket: Int,
    /** 未命中时：撞库点与一次反弹方向，供库边预览。 */
    val railX: Double,
    val railZ: Double,
    val railDirX: Double,
    val railDirZ: Double,
)

/**
 * 计算第一颗被母球击中的球（几何直线 + 2R 圆相交），给出假想球、目标球方向与母球分离线。
 * 瞄准线不越过第一个碰撞点去预测更多碰撞。
 */
fun computeAimGuide(world: PoolWorld, dirX: Double, dirZ: Double): AimGuide {
    val len = hypot(dirX, dirZ)
    val dx = if (len > 1e-9) dirX / len else 1.0
    val dz = if (len > 1e-9) dirZ / len else 0.0
    val cue = world.cue()
    val startX = cue.x
    val startZ = cue.z
    val d = PoolSpec.BALL_D
    var bestT = Double.MAX_VALUE
    var hitId = -1
    for (i in 1 until 16) {
        val b = world.balls[i]
        if (b.pocketed) continue
        // 解 |cue + t*d - b| = d
        val ox = startX - b.x
        val oz = startZ - b.z
        val bq = ox * dx + oz * dz
        val cq = ox * ox + oz * oz - d * d
        val disc = bq * bq - cq
        if (disc < 0.0) continue
        val sq = sqrt(disc)
        val t1 = -bq - sq
        val t2 = -bq + sq
        val t = when {
            t1 > 1e-7 -> t1
            t2 > 1e-7 -> t2
            else -> continue
        }
        if (t < bestT) {
            bestT = t
            hitId = i
        }
    }

    if (hitId != -1) {
        val target = world.balls[hitId]
        val ghostX = startX + dx * bestT
        val ghostZ = startZ + dz * bestT
        var nx = target.x - ghostX
        var nz = target.z - ghostZ
        val nl = hypot(nx, nz).coerceAtLeast(1e-9)
        nx /= nl; nz /= nl
        // 母球分离方向：d 在切向上的分量
        val dn = dx * nx + dz * nz
        var tx = dx - dn * nx
        var tz = dz - dn * nz
        val tl = hypot(tx, tz)
        if (tl > 1e-6) { tx /= tl; tz /= tl } else { tx = 0.0; tz = 0.0 }
        // 目标球射线与袋口捕获圆的交点预测（仅提示用）
        var pocketIdx = -1
        var bestPocketT = Double.MAX_VALUE
        for (p in PoolSpec.pockets) {
            val px = p.captureX - target.x
            val pz = p.captureZ - target.z
            val proj = px * nx + pz * nz
            if (proj <= 0.0) continue
            val perp = abs(px * nz - pz * nx)
            if (perp <= p.captureRadius * 0.92 && proj < bestPocketT) {
                bestPocketT = proj; pocketIdx = p.index
            }
        }
        return AimGuide(
            dirX = dx, dirZ = dz,
            cueX = startX, cueZ = startZ,
            endX = ghostX, endZ = ghostZ,
            hitBallId = hitId,
            ghostX = ghostX, ghostZ = ghostZ,
            objectDirX = nx, objectDirZ = nz,
            cueDeflectX = tx, cueDeflectZ = tz,
            predictedPocket = pocketIdx,
            railX = ghostX, railZ = ghostZ, railDirX = 0.0, railDirZ = 0.0,
        )
    }

    // 未命中：找最近的库边（按球心可到达范围）
    val maxX = PoolSpec.PLAY_L - PoolSpec.BALL_R
    val maxZ = PoolSpec.PLAY_W - PoolSpec.BALL_R
    var railT = Double.MAX_VALUE
    var nx = 0.0; var nz = 0.0
    var rx = startX; var rz = startZ
    if (dx > 1e-9) {
        val t = (maxX - startX) / dx
        if (t > 0 && t < railT) { railT = t; nx = -1.0; nz = 0.0; rx = maxX; rz = startZ + dz * t }
    } else if (dx < -1e-9) {
        val t = (-maxX - startX) / dx
        if (t > 0 && t < railT) { railT = t; nx = 1.0; nz = 0.0; rx = -maxX; rz = startZ + dz * t }
    }
    if (dz > 1e-9) {
        val t = (maxZ - startZ) / dz
        if (t > 0 && t < railT) { railT = t; nx = 0.0; nz = -1.0; rx = startX + dx * t; rz = maxZ }
    } else if (dz < -1e-9) {
        val t = (-maxZ - startZ) / dz
        if (t > 0 && t < railT) { railT = t; nx = 0.0; nz = 1.0; rx = startX + dx * t; rz = -maxZ }
    }
    if (railT == Double.MAX_VALUE) { rx = startX; rz = startZ; nx = -dx; nz = -dz }
    val dot = dx * nx + dz * nz
    val rdx = dx - 2.0 * dot * nx
    val rdz = dz - 2.0 * dot * nz
    return AimGuide(
        dirX = dx, dirZ = dz,
        cueX = startX, cueZ = startZ,
        endX = rx, endZ = rz,
        hitBallId = -1,
        ghostX = rx, ghostZ = rz,
        objectDirX = 0.0, objectDirZ = 0.0,
        cueDeflectX = 0.0, cueDeflectZ = 0.0,
        predictedPocket = -1,
        railX = rx, railZ = rz,
        railDirX = rdx, railDirZ = rdz,
    )
}
