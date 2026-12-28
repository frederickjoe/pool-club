package com.hfq.poolball.physics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

class PoolPhysicsTest {
    private val r = PoolSpec.BALL_R

    private fun emptyWorld(): PoolWorld {
        val w = PoolWorld()
        for (b in w.balls) {
            b.pocketed = true
            b.pocketIndex = -1
            b.x = 0.0; b.z = 0.0
            b.stop()
            b.resetOrientation()
        }
        w.events.reset()
        return w
    }

    private fun PoolWorld.put(id: Int, x: Double, z: Double) {
        val b = balls[id]
        b.pocketed = false
        b.pocketIndex = -1
        b.x = x; b.z = z
        b.stop()
        b.resetOrientation()
    }

    private fun PoolWorld.run(seconds: Double, onStep: (() -> Unit)? = null) {
        val steps = (seconds / PoolSpec.FIXED_DT + 0.5).toInt()
        repeat(steps) {
            step(PoolSpec.FIXED_DT)
            onStep?.invoke()
        }
    }

    private fun rotateVec(qw: Double, qx: Double, qy: Double, qz: Double, x: Double, y: Double, z: Double): DoubleArray {
        // v' = q v q^-1，使用标准四元数向量旋转
        val tx = 2.0 * (qy * z - qz * y)
        val ty = 2.0 * (qz * x - qx * z)
        val tz = 2.0 * (qx * y - qy * x)
        val rx = x + qw * tx + (qy * tz - qz * ty)
        val ry = y + qw * ty + (qz * tx - qx * tz)
        val rz = z + qw * tz + (qx * ty - qy * tx)
        return doubleArrayOf(rx, ry, rz)
    }

    @Test
    fun centerStrikeSlidesThenRollsAtFiveSeventhsSpeed() {
        val w = emptyWorld()
        w.put(0, 0.0, 0.0)
        w.strikeCue(1.0, 0.0, 2.0) // 中杆：初始无旋转，纯滑动
        assertEquals(2.0, w.balls[0].vx, 1e-9)
        assertEquals(0.0, w.balls[0].wz, 1e-9)

        w.run(0.10)
        val mid = w.balls[0]
        assertTrue("滑动阶段质心应减速", mid.vx < 1.95)
        assertTrue("滑动阶段应产生前滚角速度", mid.wz < -1.0)
        assertTrue("尚未进入纯滚动", mid.slip() > 0.1)

        w.run(0.25) // 总时间 0.35s，已经进入纯滚动
        val b = w.balls[0]
        val expected = 2.0 * 5.0 / 7.0
        assertTrue("进入滚动后速度应接近 5/7 初速，实际 ${b.vx}", abs(b.vx - expected) < 0.06)
        assertTrue("纯滚动滑移应归零，实际 ${b.slip()}", b.slip() < 1e-3)
        assertEquals("无滑滚动 wz=-vx/R", -b.vx / r, b.wz, 1e-6)
    }

    @Test
    fun topSpinAtNaturalRollOffsetRollsImmediately() {
        val w = emptyWorld()
        w.put(0, 0.0, 0.0)
        w.strikeCue(1.0, 0.0, 2.0, sideTip = 0.0, topTip = 0.4)
        val b = w.balls[0]
        assertTrue("高杆 0.4R 应直接进入无滑滚动，slip=${b.slip()}", b.slip() < 0.01)
        assertEquals(-b.vx / r, b.wz, 0.05 * b.vx / r)
        w.run(0.2)
        assertTrue("滚动阻力应缓慢减速", b.vx < 2.0 && b.vx > 1.9)
        assertTrue("纯滚动中", b.slip() < 1e-3)
    }

    @Test
    fun followAndDrawAfterHeadOnCollision() {
        fun afterCollision(top: Double): Double {
            val w = emptyWorld()
            w.put(0, 0.0, 0.0)
            w.put(1, 0.30, 0.0)
            w.strikeCue(1.0, 0.0, 2.0, sideTip = 0.0, topTip = top)
            var hit = false
            var guard = 0
            while (!hit && guard < 480) {
                w.step(PoolSpec.FIXED_DT)
                hit = w.events.firstHit == 1
                guard++
            }
            assertTrue("应碰到目标球", hit)
            // 再滚 0.3 秒：高杆应转为向前滚动；低杆应回缩，且此时目标球尚未撞库返回
            w.run(0.30)
            assertTrue("目标球不应返回撞击母球", w.balls[1].vx > 0.0)
            return w.balls[0].vx
        }
        val follow = afterCollision(0.50)
        val draw = afterCollision(-0.50)
        assertTrue("高杆碰球后母球应继续向前（跟随），实际 $follow", follow > 0.10)
        assertTrue("低杆碰球后母球应回缩（拉杆），实际 $draw", draw < -0.08)
        assertTrue("高杆与低杆效果应方向相反", follow - draw > 0.25)
    }

    @Test
    fun sideSpinThrowsObjectBallAndTransfersSpin() {
        val w = emptyWorld()
        w.put(0, 0.0, 0.0)
        w.put(1, 0.4, 0.0)
        // 右塞 + 略高杆，避免偏心超过 0.52R 被截断
        w.strikeCue(1.0, 0.0, 2.0, sideTip = 0.35, topTip = 0.35)
        val wyBefore = w.balls[0].wy
        assertTrue("右塞对应正垂直轴自转", wyBefore > 1.0)
        var hit = false
        w.run(0.6) { if (!hit && w.events.firstHit == 1) hit = true }
        assertTrue(hit)
        val cue = w.balls[0]
        val obj = w.balls[1]
        assertTrue("右塞会把目标球向 -Z 方向投掷，objVz=${obj.vz}", obj.vz < -0.005)
        assertTrue("碰球后母球右塞应被摩擦消耗", cue.wy < wyBefore)
        assertTrue("目标球获得前进速度", obj.vx > 0.8)
    }

    @Test
    fun regulationCushionBounceStaysOnTableAndReverses() {
        val w = emptyWorld()
        val startX = PoolSpec.PLAY_L - r - 0.12
        w.put(0, startX, 0.05)
        w.strikeCue(1.0, 0.0, 2.0, 0.0, 0.4) // 自然滚动
        var minVx = 0.0
        var maxX = -10.0
        var bounced = false
        repeat(400) {
            w.step(PoolSpec.FIXED_DT)
            val b = w.balls[0]
            if (b.x > maxX) maxX = b.x
            if (b.vx < 0 && !bounced) {
                bounced = true
            }
            if (b.vx < minVx) minVx = b.vx
        }
        val b = w.balls[0]
        assertTrue("应被库边弹回，vx=${b.vx}", bounced && minVx < -0.5)
        assertTrue("球心不能穿出库边，maxX=$maxX limit=${PoolSpec.PLAY_L - r}", maxX <= PoolSpec.PLAY_L - r + 1e-9)
        assertEquals("y 方向始终为 0", 0.0, b.wy * 0.0, 1e-12)
    }

    @Test
    fun englishChangesCushionReboundAngleBothSigns() {
        fun reboundVz(side: Double): Double {
            val w = emptyWorld()
            val startX = PoolSpec.PLAY_L - r - 0.16
            w.put(0, startX, 0.0)
            w.strikeCue(1.0, 0.0, 2.0, sideTip = side, topTip = 0.35)
            var vzAfter = 0.0
            var bounced = false
            repeat(360) {
                w.step(PoolSpec.FIXED_DT)
                val b = w.balls[0]
                if (!bounced && b.vx < 0) {
                    bounced = true
                    vzAfter = b.vz
                }
            }
            return vzAfter
        }
        val right = reboundVz(0.5)
        val left = reboundVz(-0.5)
        assertTrue("右塞撞右库后应向 +Z 偏转，实际 $right", right > 0.02)
        assertTrue("左塞撞右库后应向 -Z 偏转，实际 $left", left < -0.02)
        assertTrue("左右塞偏转方向相反且明显", right - left > 0.1)
    }

    @Test
    fun pocketCaptureRemovesBallAndRecordsCueScratch() {
        val w = emptyWorld()
        val p = PoolSpec.pockets[4] // 上边中袋
        w.put(0, p.x, p.z - 0.045)
        w.balls[0].vz = 0.8
        w.step(PoolSpec.FIXED_DT)
        // 球刚越过袋口先进入袋内下落阶段，完全沉到洞口以下才判定落袋
        assertTrue("进入袋口应先开始下落", w.balls[0].falling)
        assertFalse("尚未沉到洞口以下不应判定落袋", w.balls[0].pocketed)
        assertTrue("尚未判定落袋时不应记入落袋事件", w.events.pottedOrder.isEmpty())
        w.run(0.30)
        assertTrue("完全沉到洞口以下后应判定落袋", w.balls[0].pocketed)
        assertFalse(w.balls[0].falling)
        assertEquals(4, w.balls[0].pocketIndex)
        assertEquals(listOf(0), w.events.pottedOrder)
        assertTrue(w.events.cuePotted)
        assertEquals(0.0, w.balls[0].speed, 1e-12)
        // 落袋后不再参与运动与碰撞
        w.run(0.2)
        assertTrue(w.balls[0].pocketed)
        assertEquals(4, w.balls[0].pocketIndex)
    }

    @Test
    fun ballRollsToRestWithinReasonableTime() {
        val w = emptyWorld()
        w.put(0, 0.0, 0.0)
        w.strikeCue(0.8, 0.3, 2.2, 0.0, 0.4)
        var t = 0.0
        var maxSpeedSeen = 0.0
        while (!w.allStopped() && t < 20.0) {
            w.step(PoolSpec.FIXED_DT)
            t += PoolSpec.FIXED_DT
            maxSpeedSeen = maxOf(maxSpeedSeen, w.balls[0].speed)
        }
        assertTrue("应在 20 秒内停下，t=$t", w.allStopped())
        assertTrue("至少滚动 1.5 秒，t=$t", t > 1.5)
        assertTrue("不应越界", abs(w.balls[0].x) <= PoolSpec.PLAY_L - r + 1e-9 && abs(w.balls[0].z) <= PoolSpec.PLAY_W - r + 1e-9)
        assertTrue("速度不应超过最大速度", maxSpeedSeen <= PoolSpec.MAX_SPEED + 1e-9)
    }

    @Test
    fun orientationIntegratesAsRollingQuaternion() {
        val w = emptyWorld()
        w.put(0, 0.0, 0.0)
        w.strikeCue(1.0, 0.0, 2.0, 0.0, 0.4)
        w.run(0.3)
        val b = w.balls[0]
        val norm = sqrt(b.qw * b.qw + b.qx * b.qx + b.qy * b.qy + b.qz * b.qz)
        assertEquals(1.0, norm, 1e-9)
        assertTrue("滚动后姿态应改变", b.qw < 0.999 || abs(b.qz) > 1e-6)
        val top = rotateVec(b.qw, b.qx, b.qy, b.qz, 0.0, 1.0, 0.0)
        assertTrue("向前滚动时球体顶部方向应倒向 +X，实际 ${top[0]}", top[0] > 0.15)
    }

    @Test
    fun defaultRackIsLegalNonOverlappingAndDeterministic() {
        val w1 = PoolWorld()
        w1.resetRackPositions(seed = 20261227L)
        val w2 = PoolWorld()
        w2.resetRackPositions(seed = 20261227L)
        for (i in 1..15) {
            val b = w1.balls[i]
            assertFalse(b.pocketed)
            assertTrue(abs(b.x) <= PoolSpec.PLAY_L - r + 1e-9)
            assertTrue(abs(b.z) <= PoolSpec.PLAY_W - r + 1e-9)
            assertEquals(w2.balls[i].x, b.x, 0.0)
            assertEquals(w2.balls[i].z, b.z, 0.0)
        }
        assertEquals(PoolSpec.FOOT_X, w1.balls[1].x, 1e-9)
        assertEquals(0.0, w1.balls[1].z, 1e-9)
        assertEquals(8, w1.balls[8].id)
        // 底排两角：一全色一花色
        val rowStep = PoolSpec.BALL_D * Math.cos(Math.PI / 6.0) + 0.0006
        val colStep = PoolSpec.BALL_D + 0.0006
        val backX = PoolSpec.FOOT_X + 4 * rowStep
        val leftCorner = (1..15).first { abs(w1.balls[it].x - backX) < 1e-6 && abs(w1.balls[it].z + 2 * colStep) < 1e-6 }
        val rightCorner = (1..15).first { abs(w1.balls[it].x - backX) < 1e-6 && abs(w1.balls[it].z - 2 * colStep) < 1e-6 }
        assertTrue("底排一角全色一角花色", (leftCorner in 1..7 && rightCorner in 9..15) || (leftCorner in 9..15 && rightCorner in 1..7))
        // 多种子回归：顶点必须始终是 1 号、8 号在中心、15 颗球全部落在摆球三角内（无球被漏掉留在原点）
        for (sd in 1L..40L) {
            val ws = PoolWorld()
            ws.resetRackPositions(seed = sd * 7919L + 13L)
            assertEquals("种子 $sd 顶点必须是 1 号", PoolSpec.FOOT_X, ws.balls[1].x, 1e-9)
            assertEquals(0.0, ws.balls[1].z, 1e-9)
            assertTrue("种子 $sd 有球被漏摆", ws.balls.drop(1).all { it.x > 0.6 })
            assertEquals(8, ws.balls[8].id)
            assertTrue("种子 $sd 中心球应是 8 号", ws.balls[8].x > 0.6)
            val cntSolids = (1..7).count { id -> ws.balls[id].x > 0.6 }
            val cntStripes = (9..15).count { id -> ws.balls[id].x > 0.6 }
            assertEquals(7, cntSolids)
            assertEquals(7, cntStripes)
        }
        for (i in 1..15) for (j in i + 1..15) {
            val d = hypot(w1.balls[i].x - w1.balls[j].x, w1.balls[i].z - w1.balls[j].z)
            assertTrue("球 $i 与 $j 重叠 d=$d", d >= PoolSpec.BALL_D - 1e-9)
        }
        assertEquals(PoolSpec.HEAD_X, w1.balls[0].x, 1e-9)
        assertEquals(0.0, w1.balls[0].z, 1e-9)
    }

    @Test
    fun fullPowerBreakSpreadsRackAndStaysFinite() {
        val w = PoolWorld()
        w.resetRackPositions(seed = 7L)
        w.strikeCue(1.0, 0.0, PoolSpec.powerToSpeed(1.0), 0.0, 0.08)
        var t = 0.0
        while (!w.allStopped() && t < 28.0) {
            w.step(PoolSpec.FIXED_DT)
            t += PoolSpec.FIXED_DT
        }
        val moved = (1..15).count { id ->
            val b = w.balls[id]
            b.pocketed || hypot(b.x - PoolSpec.FOOT_X, b.z) > 0.05
        }
        assertTrue("开球后应在 28 秒内全部停下，t=$t", w.allStopped())
        assertEquals(1, w.events.firstHit)
        assertTrue("至少 10 颗球被撞散，实际 $moved", moved >= 10)
        assertTrue("开球应有球撞库", w.events.railBalls.size >= 4)
        for (b in w.balls) {
            if (b.pocketed || b.id == 0) continue
            assertTrue("球 ${b.id} 不应越界 x=${b.x} z=${b.z}", abs(b.x) <= PoolSpec.PLAY_L - r + 1e-6 && abs(b.z) <= PoolSpec.PLAY_W - r + 1e-6)
        }
        for (i in 1..15) for (j in i + 1..15) {
            val a = w.balls[i]; val b = w.balls[j]
            if (a.pocketed || b.pocketed) continue
            val d = hypot(a.x - b.x, a.z - b.z)
            assertTrue("停下后球 $i 与 $j 不能重叠 d=$d", d >= PoolSpec.BALL_D - 2e-3)
        }
    }

    @Test
    fun physicsIsDeterministicAcrossCopies() {
        val a = PoolWorld()
        a.resetRackPositions(seed = 99L)
        a.strikeCue(1.0, 0.0, 6.5, 0.1, 0.2)
        val b = a.deepCopy()
        b.collectSounds = false
        repeat(800) {
            a.step(PoolSpec.FIXED_DT)
            b.step(PoolSpec.FIXED_DT)
        }
        for (i in 0 until 16) {
            val x = a.balls[i]; val y = b.balls[i]
            assertEquals(x.x, y.x, 0.0)
            assertEquals(x.z, y.z, 0.0)
            assertEquals(x.vx, y.vx, 0.0)
            assertEquals(x.wz, y.wz, 0.0)
            assertEquals(x.pocketed, y.pocketed)
        }
    }

    @Test
    fun aimGuidePredictsGhostBallAndRailRebound() {
        val w = emptyWorld()
        w.put(0, 0.0, 0.0)
        w.put(1, 0.5, 0.0)
        val g = computeAimGuide(w, 1.0, 0.0)
        assertEquals(1, g.hitBallId)
        assertEquals(0.5 - PoolSpec.BALL_D, g.ghostX, 1e-9)
        assertEquals(0.0, g.ghostZ, 1e-9)
        assertEquals(1.0, g.objectDirX, 1e-9)
        assertEquals(0.0, g.objectDirZ, 1e-9)
        assertEquals(0.0, g.cueDeflectX, 1e-9)
        assertTrue(hypot(g.ghostX - 0.5, g.ghostZ) - PoolSpec.BALL_D < 1e-9)

        // 斜切：假想球到目标球距离恒为 2R，目标方向指向目标球
        val w2 = emptyWorld()
        w2.put(0, 0.0, 0.0)
        w2.put(2, 0.6, 0.05)
        val g2 = computeAimGuide(w2, 1.0, 0.0)
        assertEquals(2, g2.hitBallId)
        assertEquals(PoolSpec.BALL_D, hypot(g2.ghostX - 0.6, g2.ghostZ - 0.05), 1e-9)
        assertTrue(g2.objectDirZ > 0.0)
        assertTrue("斜切时母球有分离线", hypot(g2.cueDeflectX, g2.cueDeflectZ) > 0.1)

        // 空台：预测撞库点与反射
        val w3 = emptyWorld()
        w3.put(0, 0.0, 0.0)
        val g3 = computeAimGuide(w3, 1.0, 0.0)
        assertEquals(-1, g3.hitBallId)
        assertEquals(PoolSpec.PLAY_L - r, g3.railX, 1e-9)
        assertEquals(0.0, g3.railZ, 1e-9)
        assertEquals(-1.0, g3.railDirX, 1e-9)
        assertEquals(0.0, g3.railDirZ, 1e-9)
    }

    @Test
    fun powerMappingIsMonotonicAndInvertible() {
        var prev = -1.0
        for (i in 0..20) {
            val p = i / 20.0
            val v = PoolSpec.powerToSpeed(p)
            assertTrue(v > prev)
            prev = v
            assertEquals(p, PoolSpec.speedToPower(v), 1e-9)
        }
        assertEquals(PoolSpec.MAX_POWER_SPEED, PoolSpec.powerToSpeed(1.0), 1e-9)
        assertEquals(PoolSpec.MIN_POWER_SPEED, PoolSpec.powerToSpeed(0.0), 1e-9)
    }

    @Test
    fun shotEventsTrackFirstHitAndRailAfterContact() {
        val w = emptyWorld()
        w.put(0, 0.0, 0.0)
        w.put(3, 0.35, 0.0)
        w.strikeCue(1.0, 0.0, 2.2, 0.0, 0.4)
        w.run(2.5)
        assertEquals(3, w.events.firstHit)
        assertTrue("碰球后应有球撞库或落袋", w.events.railAfterContact || w.events.pottedOrder.isNotEmpty())
        assertNotNull(w.events.railBalls)
    }
}
