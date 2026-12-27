package com.hfq.poolball.ai

import com.hfq.poolball.game.BallGroup
import com.hfq.poolball.game.Difficulty
import com.hfq.poolball.game.GameMode
import com.hfq.poolball.game.Phase
import com.hfq.poolball.game.Players
import com.hfq.poolball.game.PoolMatch
import com.hfq.poolball.physics.PoolSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.hypot

class PoolAiTest {

    /**
     * 构造一个只剩 AI 花色 9 号球与 8 号球的简单局面：母球、9 号、右上角袋三点一线，AI 可以直接打进 9 号。
     * [ballInHand] 为 true 时母球不在台面，由 AI 自由球摆放。
     */
    private fun simplePotSetup(difficulty: Difficulty, seed: Long = 42L, ballInHand: Boolean = false): PoolMatch {
        val m = PoolMatch(GameMode.MATCH, difficulty, seed)
        m.breakDone = true
        m.currentPlayer = Players.AI
        m.phase = Phase.AI_THINKING
        m.setGroupOfPlayer(Players.AI, BallGroup.STRIPES)
        for (b in m.world.balls) {
            b.pocketed = true
            b.pocketIndex = -1
            b.stop()
            b.x = 0.0; b.z = 0.0
        }
        val pocket = PoolSpec.pockets[0]
        val tx = 0.35; val tz = 0.18
        var ox = pocket.x - tx
        var oz = pocket.z - tz
        val len = hypot(ox, oz)
        ox /= len; oz /= len
        val gx = tx - ox * PoolSpec.BALL_D
        val gz = tz - oz * PoolSpec.BALL_D
        val cx = gx - ox * 0.52
        val cz = gz - oz * 0.52
        if (ballInHand) {
            m.world.takeCueOffTable()
            m.ballInHand = true
            m.phase = Phase.AI_THINKING
            m.placeX = 0.0; m.placeZ = 0.0
        } else {
            m.world.placeBall(0, cx, cz)
            m.ballInHand = false
        }
        m.world.placeBall(9, tx, tz)
        m.world.placeBall(8, -0.8, -0.25)
        return m
    }

    private fun isLegalPot(sim: PoolMatch, target: Int = 9): Boolean {
        return sim.winner == null && !sim.lastShotFoul && target in sim.lastPotted &&
            sim.phase != Phase.GAME_OVER && sim.currentPlayer == Players.AI
    }

    @Test
    fun hardAndNormalAiPotSimpleStraightShot() {
        for (d in listOf(Difficulty.NORMAL, Difficulty.HARD)) {
            val m = simplePotSetup(d)
            val before = m.toJson().toString()
            val plan = PoolAi.plan(m, Random(7L))
            assertEquals("规划不应修改实时对局", before, m.toJson().toString())
            assertEquals(9, plan.targetBall)
            val sim = PoolAi.applyPlan(m, plan)
            assertNotNull(sim)
            assertTrue("$d 应能打进 9 号球：potted=${sim!!.lastPotted} foul=${sim.lastShotFoul} next=${sim.currentPlayer}/${sim.phase}",
                isLegalPot(sim))
            assertEquals(9, sim.world.events.firstHit)
        }
    }

    @Test
    fun aiWithBallInHandFindsValidPlacementAndPots() {
        for (d in listOf(Difficulty.NORMAL, Difficulty.HARD)) {
            val m = simplePotSetup(d, ballInHand = true)
            assertTrue(m.ballInHand)
            assertTrue(m.world.cue().pocketed)
            val plan = PoolAi.plan(m, Random(11L))
            assertNotNull("自由球方案必须包含放球位置", plan.placeX)
            assertNotNull(plan.placeZ)
            val px = plan.placeX!!; val pz = plan.placeZ!!
            assertTrue("放球点必须在台内", kotlin.math.abs(px) <= PoolSpec.PLAY_L && kotlin.math.abs(pz) <= PoolSpec.PLAY_W)
            val sim = PoolAi.applyPlan(m, plan)
            assertNotNull(sim)
            assertTrue("$d 自由球应能放置并进球：place=($px,$pz) potted=${sim!!.lastPotted} foul=${sim.lastShotFoul}",
                isLegalPot(sim))
        }
    }

    @Test
    fun easyAiStillProducesLegalRunnablePlan() {
        for (seed in 1L..8L) {
            val m = simplePotSetup(Difficulty.EASY, seed = seed)
            val plan = PoolAi.plan(m, Random(seed * 31))
            assertTrue("力度必须在 0..1", plan.power in 0.0..1.0)
            val sim = PoolAi.applyPlan(m, plan)
            assertNotNull("轻松难度方案也必须可执行", sim)
            assertTrue(sim!!.phase != Phase.MOVING)
        }
    }

    @Test
    fun difficultyGradientShowsUpAcrossRepeatedSimplePots() {
        val seeds = (1L..16L).toList()
        fun successCount(d: Difficulty): Int {
            var ok = 0
            for (seed in seeds) {
                val m = simplePotSetup(d, seed = seed)
                val plan = PoolAi.plan(m, Random(seed * 977L + 3))
                val sim = PoolAi.applyPlan(m, plan) ?: continue
                if (isLegalPot(sim)) ok++
            }
            return ok
        }
        val easy = successCount(Difficulty.EASY)
        val normal = successCount(Difficulty.NORMAL)
        val hard = successCount(Difficulty.HARD)
        assertTrue("高手应几乎全进：$hard/${seeds.size}", hard >= 14)
        assertTrue("标准应明显稳定：$normal/${seeds.size}", normal >= 11)
        assertTrue("难度应有梯度：easy=$easy normal=$normal hard=$hard", easy <= normal && normal <= hard && easy < hard)
    }

    @Test
    fun aiRespectsItsOwnGroupAndDoesNotHitOpponentBallFirst() {
        val m = simplePotSetup(Difficulty.HARD, seed = 42L)
        // 在母球与 9 号之间放一颗对手的全色 2 号球（偏到不挡线）
        m.world.placeBall(2, -0.1, 0.35)
        m.world.placeBall(3, -0.2, -0.35)
        val plan = PoolAi.plan(m, Random(5L))
        assertEquals("目标应仍是己方花色 9 号", 9, plan.targetBall)
        val sim = PoolAi.applyPlan(m, plan)
        assertNotNull(sim)
        assertEquals(9, sim!!.world.events.firstHit)
        assertFalse(sim.lastShotFoul)
        assertTrue(9 in sim.lastPotted)
    }

    @Test
    fun aiCanFindLegalHitWhenDirectLineIsBlocked() {
        // 母球 → 9 号直线被 8 号挡住；AI 仍需通过解球/翻袋/安全球合法碰到 9 号且不摔袋
        val m = simplePotSetup(Difficulty.HARD, seed = 77L)
        for (b in m.world.balls) { b.pocketed = true; b.pocketIndex = -1; b.stop(); b.x = 0.0; b.z = 0.0 }
        m.placeX = 0.0
        m.world.placeBall(0, -0.95, 0.0)
        m.world.placeBall(9, 0.05, 0.0)
        m.world.placeBall(8, -0.45, 0.02) // 正好挡在中间
        val plan = PoolAi.plan(m, Random(1234L))
        val sim = PoolAi.applyPlan(m, plan)
        assertNotNull(sim)
        val res = sim!!
        assertEquals("必须先合法碰到己方 9 号球", 9, res.world.events.firstHit)
        assertFalse("解球不能犯规", res.lastShotFoul)
        assertFalse("不应误进 8 号输掉", res.winner == Players.HUMAN && res.winReason != com.hfq.poolball.game.WinReason.LEGAL_EIGHT)
    }

    private data class GameResult(val match: PoolMatch, val shots: Int, val totalMs: Long)

    private fun playAutoGame(seed: Long, difficulty: Difficulty, maxShots: Int = 100): GameResult {
        var m = PoolMatch(GameMode.MATCH, difficulty, seed)
        var shots = 0
        val start = System.currentTimeMillis()
        while (m.winner == null && shots < maxShots) {
            val plan = PoolAi.plan(m, Random(seed * 1_000_003L + shots * 7919L + 17))
            val next = PoolAi.applyPlan(m, plan)
            assertNotNull("自动对弈第 $shots 杆方案无法执行：phase=${m.phase} player=${m.currentPlayer} hand=${m.ballInHand}", next)
            m = next!!
            shots++
        }
        return GameResult(m, shots, System.currentTimeMillis() - start)
    }

    @Test
    fun quickAiSelfPlayGamesCompleteWithLegalOutcomes() {
        val results = ArrayList<GameResult>()
        results.add(playAutoGame(seed = 11L, difficulty = Difficulty.EASY, maxShots = 80))
        results.add(playAutoGame(seed = 22L, difficulty = Difficulty.NORMAL, maxShots = 80))
        results.add(playAutoGame(seed = 33L, difficulty = Difficulty.NORMAL, maxShots = 80))
        results.add(playAutoGame(seed = 44L, difficulty = Difficulty.HARD, maxShots = 80))
        for ((i, r) in results.withIndex()) {
            assertNotNull("自动对弈应在限定杆数内分出胜负（$i）", r.match.winner)
            assertTrue("胜者合法", r.match.winner == Players.HUMAN || r.match.winner == Players.AI)
            assertEquals(Phase.GAME_OVER, r.match.phase)
            assertTrue("杆数合理", r.shots in 4..80)
            assertTrue("耗时合理", r.totalMs < 30_000)
        }
    }

    private fun playGameSeed(seed: Long, difficulty: Difficulty, maxShots: Int): GameResult = playAutoGame(seed, difficulty, maxShots)

    @Test
    fun fullSelfPlayRegressionWithSeveralSeeds() {
        // 默认只跑 2 局高手 + 2 局标准；时间可控，覆盖多种随机摆球
        val configs = listOf(
            Triple(101L, Difficulty.HARD, 80),
            Triple(202L, Difficulty.HARD, 80),
            Triple(303L, Difficulty.NORMAL, 80),
            Triple(404L, Difficulty.NORMAL, 80),
        )
        for ((seed, d, maxShots) in configs) {
            val r = playGameSeed(seed, d, maxShots)
            assertNotNull(r.match.winner)
            assertEquals(Phase.GAME_OVER, r.match.phase)
        }
    }
}
