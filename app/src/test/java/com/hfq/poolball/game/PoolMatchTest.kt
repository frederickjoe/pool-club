package com.hfq.poolball.game

import com.hfq.poolball.physics.PoolSpec
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PoolMatchTest {

    private fun match(mode: GameMode = GameMode.MATCH, difficulty: Difficulty = Difficulty.NORMAL, seed: Long = 1L) =
        PoolMatch(mode, difficulty, seed)

    private fun PoolMatch.clearTable() {
        for (b in world.balls) {
            b.pocketed = true
            b.pocketIndex = -1
            b.x = 0.0; b.z = 0.0
            b.stop(); b.resetOrientation()
        }
    }

    private fun PoolMatch.place(id: Int, x: Double, z: Double) {
        world.placeBall(id, x, z)
    }

    private fun PoolMatch.pot(id: Int) {
        val b = world.balls[id]
        b.stop()
        b.pocketed = true
        b.pocketIndex = 0
    }

    @Test
    fun newMatchStartsAtBreakPlacementAndConfirmEntersAim() {
        val m = match(seed = 1L)
        assertEquals(Phase.PLACE_CUE, m.phase)
        assertEquals(Players.HUMAN, m.currentPlayer)
        assertTrue(m.ballInHand)
        assertTrue(m.kitchenOnly)
        assertTrue(m.world.cue().pocketed)
        assertEquals(15, m.activeObjectBalls().size)
        assertEquals(14, m.legalTargets(Players.HUMAN).size) // 开台：任意非 8 号球
        assertFalse(8 in m.legalTargets(Players.HUMAN))

        assertTrue(m.isPlacementValid(m.placeX, m.placeZ))
        // 开球线前限制：x > HEAD_X 会被夹回 HEAD_X
        assertTrue(m.movePlacement(0.3, 0.2))
        assertEquals(PoolSpec.HEAD_X, m.placeX, 1e-9)
        assertTrue(m.isPlacementValid())

        // 非开球自由球：不能与球重叠、不能放进袋口
        m.kitchenOnly = false
        m.world.takeCueOffTable()
        assertFalse(m.movePlacement(PoolSpec.FOOT_X, 0.0)) // 与顶点球重叠
        val p = PoolSpec.pockets[0]
        assertFalse(m.movePlacement(p.x, p.z)) // 袋口
        assertTrue(m.movePlacement(-0.45, 0.3)) // 合法空位
        assertTrue(m.confirmPlacement())
        assertEquals(Phase.AIM, m.phase)
        assertFalse(m.ballInHand)
        assertFalse(m.kitchenOnly)
        assertFalse(m.world.cue().pocketed)
        assertEquals(-0.45, m.world.cue().x, 1e-9)
        assertEquals(0.3, m.world.cue().z, 1e-9)
    }

    @Test
    fun breakWithFourRailBallsAndNoPotIsLegalAndPassesTurn() {
        val m = match()
        m.breakDone = true
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = true, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 1, pottedOrder = emptyList(), railAfterContact = true, railBallsCount = 4,
        )
        assertTrue(m.breakDone)
        assertNull(m.winner)
        assertNull(m.humanGroup)
        assertEquals(Players.AI, m.currentPlayer)
        assertEquals(Phase.AI_THINKING, m.phase)
        assertFalse(m.ballInHand)
        assertFalse(m.lastShotFoul)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.TURN_PASSES && it.actor == Players.AI })
        assertEquals(1L, m.resultSeq)
    }

    @Test
    fun illegalBreakGivesOpponentBallInHand() {
        val m = match()
        m.place(0, -0.7, 0.0)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = true, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 1, pottedOrder = emptyList(), railAfterContact = true, railBallsCount = 3,
        )
        assertTrue(m.breakDone)
        assertEquals(Players.AI, m.currentPlayer)
        assertEquals(Phase.AI_THINKING, m.phase)
        assertTrue(m.ballInHand)
        assertTrue(m.world.cue().pocketed)
        assertTrue(m.lastShotFoul)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.FOUL_ILLEGAL_BREAK && it.actor == Players.HUMAN })
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.BALL_IN_HAND && it.actor == Players.AI })
        assertNull(m.winner)
    }

    @Test
    fun breakEightBallIsResPottedAndNeverWinsOrLoses() {
        val m = match()
        m.place(0, -0.7, 0.0)
        m.pot(8)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = true, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 1, pottedOrder = listOf(8), railAfterContact = true, railBallsCount = 5,
        )
        assertTrue(m.breakDone)
        assertNull(m.winner)
        assertFalse("开球 8 号落袋必须重摆", m.world.balls[8].pocketed)
        assertTrue(kotlin.math.abs(m.world.balls[8].x) <= PoolSpec.PLAY_L - PoolSpec.BALL_R)
        assertTrue(kotlin.math.abs(m.world.balls[8].z) <= PoolSpec.PLAY_W - PoolSpec.BALL_R)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.BREAK_EIGHT_RESPOT })
        assertFalse(m.lastShotNotices.any { it.type == NoticeType.WIN_EIGHT || it.type == NoticeType.LOSE_EARLY_EIGHT })
        // 8 号重摆后不改变球权：没有其他进球则换对手
        assertEquals(Players.AI, m.currentPlayer)
        assertFalse(m.ballInHand)
    }

    @Test
    fun breakWithEightAndOtherPotKeepsTurnAndResPotsEight() {
        val m = match()
        m.place(0, -0.7, 0.0)
        m.pot(3); m.pot(8)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = true, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 1, pottedOrder = listOf(3, 8), railAfterContact = true, railBallsCount = 2,
        )
        assertNull(m.winner)
        assertFalse(m.world.balls[8].pocketed)
        assertTrue(m.world.balls[3].pocketed)
        assertNull("开球后仍为开放球台", m.humanGroup)
        assertEquals(Players.HUMAN, m.currentPlayer)
        assertEquals(Phase.AIM, m.phase)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.POT && it.a == 3 && it.actor == Players.HUMAN })
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.CONTINUE_TURN })
    }

    @Test
    fun breakScratchWithPotStillFoulsAndLeavesTableOpen() {
        val m = match()
        m.world.takeCueOffTable()
        m.pot(2)
        m.place(0, PoolSpec.HEAD_X, 0.0); m.pot(0)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = true, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 1, pottedOrder = listOf(0, 2), railAfterContact = true, railBallsCount = 0,
        )
        assertNull(m.winner)
        assertNull(m.humanGroup)
        assertEquals(Players.AI, m.currentPlayer)
        assertEquals(Phase.AI_THINKING, m.phase)
        assertTrue(m.ballInHand)
        assertTrue(m.world.cue().pocketed)
        assertTrue(m.world.balls[2].pocketed)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.FOUL_SCRATCH && it.actor == Players.HUMAN })
        assertTrue(m.lastShotFoul)
    }

    @Test
    fun openTableFirstLegalPotAssignsGroupAndContinues() {
        val m = match()
        m.breakDone = true
        m.place(0, -0.3, 0.0)
        m.pot(3)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 3, pottedOrder = listOf(3), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(BallGroup.SOLIDS, m.humanGroup)
        assertEquals(BallGroup.STRIPES, m.aiGroup)
        assertEquals(Players.HUMAN, m.currentPlayer)
        assertEquals(Phase.AIM, m.phase)
        assertFalse(m.ballInHand)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.GROUP_ASSIGNED && it.a == BallGroup.SOLIDS.index && it.actor == Players.HUMAN })
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.CONTINUE_TURN && it.actor == Players.HUMAN })
        assertNull(m.winner)

        // 先打进花色球则选花色
        val m2 = match(seed = 2L)
        m2.breakDone = true
        m2.place(0, -0.3, 0.0)
        m2.pot(10)
        m2.applyShotRules(
            shooter = Players.AI, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 10, pottedOrder = listOf(10), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(BallGroup.STRIPES, m2.aiGroup)
        assertEquals(BallGroup.SOLIDS, m2.humanGroup)
        assertEquals(Players.AI, m2.currentPlayer)
        assertEquals(Phase.AI_THINKING, m2.phase)
    }

    @Test
    fun openTableMultiplePotsChooseGroupOfFirstPottedBall() {
        val m = match()
        m.breakDone = true
        m.place(0, -0.3, 0.0)
        m.pot(10); m.pot(3)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 10, pottedOrder = listOf(10, 3), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(BallGroup.STRIPES, m.humanGroup)
        assertEquals(BallGroup.SOLIDS, m.aiGroup)
        assertEquals(Players.HUMAN, m.currentPlayer)
        assertTrue(m.world.balls[10].pocketed && m.world.balls[3].pocketed)
        assertEquals(Phase.AIM, m.phase)
    }

    @Test
    fun openTableNoPotPassesTurnAndNoRailIsFoul() {
        val m = match()
        m.breakDone = true
        m.place(0, -0.3, 0.0)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 4, pottedOrder = emptyList(), railAfterContact = true, railBallsCount = 1,
        )
        assertNull(m.humanGroup)
        assertEquals(Players.AI, m.currentPlayer)
        assertEquals(Phase.AI_THINKING, m.phase)
        assertFalse(m.ballInHand)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.TURN_PASSES && it.actor == Players.AI })

        val m2 = match(seed = 2L)
        m2.breakDone = true
        m2.place(0, -0.3, 0.0)
        m2.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 4, pottedOrder = emptyList(), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.AI, m2.currentPlayer)
        assertTrue(m2.ballInHand)
        assertTrue(m2.lastShotFoul)
        assertTrue(m2.lastShotNotices.any { it.type == NoticeType.FOUL_NO_RAIL })
        assertTrue(m2.world.cue().pocketed)
    }

    @Test
    fun openTableNoHitWrongFirstAndEarlyEight() {
        // 空杆
        val m = match()
        m.breakDone = true
        m.place(0, -0.3, 0.0)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = -1, pottedOrder = emptyList(), railAfterContact = false, railBallsCount = 0,
        )
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.FOUL_NO_BALL_HIT })
        assertTrue(m.ballInHand)
        assertEquals(Players.AI, m.currentPlayer)

        // 开台先碰 8 号
        val m2 = match(seed = 2L)
        m2.breakDone = true
        m2.place(0, -0.3, 0.0)
        m2.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 8, pottedOrder = emptyList(), railAfterContact = true, railBallsCount = 1,
        )
        assertTrue(m2.lastShotNotices.any { it.type == NoticeType.FOUL_WRONG_FIRST })
        assertTrue(m2.ballInHand)
        assertNull(m2.humanGroup)

        // 开台无犯规打进 8 号：提前 8 号判负
        val m3 = match(seed = 3L)
        m3.breakDone = true
        m3.place(0, -0.3, 0.0)
        m3.pot(8)
        m3.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 3, pottedOrder = listOf(8), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.AI, m3.winner)
        assertEquals(WinReason.EARLY_EIGHT, m3.winReason)
        assertEquals(Phase.GAME_OVER, m3.phase)
        assertTrue(m3.lastShotNotices.any { it.type == NoticeType.LOSE_EARLY_EIGHT && it.actor == Players.HUMAN })
    }

    @Test
    fun assignedGroupWrongFirstContactIsFoulEvenIfOwnBallPotted() {
        val m = match()
        m.breakDone = true
        m.setGroupOfPlayer(Players.HUMAN, BallGroup.SOLIDS)
        m.place(0, -0.3, 0.0)
        m.pot(10); m.pot(2)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = false, groupRemainingAtStart = 5,
            firstHit = 10, pottedOrder = listOf(10, 2), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.AI, m.currentPlayer)
        assertEquals(Phase.AI_THINKING, m.phase)
        assertTrue(m.ballInHand)
        assertTrue(m.world.cue().pocketed)
        assertTrue(m.lastShotFoul)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.FOUL_WRONG_FIRST })
        assertNull(m.winner)
    }

    @Test
    fun assignedGroupContinuesOnOwnPotAndPassesOnOpponentBallOnly() {
        val m = match()
        m.breakDone = true
        m.setGroupOfPlayer(Players.HUMAN, BallGroup.SOLIDS)
        m.place(0, -0.3, 0.0)
        m.pot(2); m.pot(11)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = false, groupRemainingAtStart = 5,
            firstHit = 2, pottedOrder = listOf(2, 11), railAfterContact = false, railBallsCount = 0,
        )
        assertFalse(m.lastShotFoul)
        assertEquals(Players.HUMAN, m.currentPlayer)
        assertEquals(Phase.AIM, m.phase)
        assertFalse(m.ballInHand)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.CONTINUE_TURN })
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.POT && it.a == 11 && it.actor == Players.HUMAN })

        val m2 = match(seed = 2L)
        m2.breakDone = true
        m2.setGroupOfPlayer(Players.HUMAN, BallGroup.SOLIDS)
        m2.place(0, -0.3, 0.0)
        m2.pot(11)
        m2.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = false, groupRemainingAtStart = 6,
            firstHit = 2, pottedOrder = listOf(11), railAfterContact = false, railBallsCount = 0,
        )
        assertFalse(m2.lastShotFoul)
        assertEquals(Players.AI, m2.currentPlayer)
        assertTrue(m2.lastShotNotices.any { it.type == NoticeType.TURN_PASSES })
    }

    @Test
    fun earlyEightAssignedGroupLosesImmediately() {
        val m = match()
        m.breakDone = true
        m.setGroupOfPlayer(Players.HUMAN, BallGroup.SOLIDS)
        m.place(0, -0.3, 0.0)
        m.pot(2); m.pot(8)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = false, groupRemainingAtStart = 5,
            firstHit = 2, pottedOrder = listOf(2, 8), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.AI, m.winner)
        assertEquals(WinReason.EARLY_EIGHT, m.winReason)
        assertEquals(Phase.GAME_OVER, m.phase)
        assertFalse(m.ballInHand)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.LOSE_EARLY_EIGHT && it.actor == Players.HUMAN })
    }

    @Test
    fun eightWithLastGroupBallOnSameShotLoses() {
        val m = match()
        m.breakDone = true
        m.setGroupOfPlayer(Players.AI, BallGroup.STRIPES)
        // AI 只剩 12 号（花色），同杆打进 12 与 8
        m.clearTable()
        m.place(0, 0.0, 0.0)
        m.place(12, 0.3, 0.1)
        m.place(8, 0.4, -0.1)
        m.pot(12); m.pot(8)
        m.applyShotRules(
            shooter = Players.AI, wasBreak = false, openBefore = false, groupRemainingAtStart = 1,
            firstHit = 12, pottedOrder = listOf(12, 8), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.HUMAN, m.winner)
        assertEquals(WinReason.EIGHT_WITH_LAST_BALL, m.winReason)
        assertEquals(Phase.GAME_OVER, m.phase)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.LOSE_EIGHT_WITH_LAST && it.actor == Players.AI })

        // 同杆只剩 1 颗己方球但没打进它、只进 8：属于提前 8 号
        val m2 = match(seed = 2L)
        m2.breakDone = true
        m2.setGroupOfPlayer(Players.HUMAN, BallGroup.SOLIDS)
        m2.clearTable()
        m2.place(0, 0.0, 0.0); m2.place(7, 0.3, 0.1); m2.place(8, 0.4, -0.1)
        m2.pot(8)
        m2.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = false, groupRemainingAtStart = 1,
            firstHit = 7, pottedOrder = listOf(8), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.AI, m2.winner)
        assertEquals(WinReason.EARLY_EIGHT, m2.winReason)
    }

    @Test
    fun legalEightWinAfterGroupCleared() {
        val m = match()
        m.breakDone = true
        m.setGroupOfPlayer(Players.HUMAN, BallGroup.SOLIDS)
        m.clearTable()
        m.place(0, 0.0, 0.0); m.place(8, 0.4, 0.1)
        m.pot(8)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = false, groupRemainingAtStart = 0,
            firstHit = 8, pottedOrder = listOf(8), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.HUMAN, m.winner)
        assertEquals(WinReason.LEGAL_EIGHT, m.winReason)
        assertEquals(Phase.GAME_OVER, m.phase)
        assertFalse(m.ballInHand)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.WIN_EIGHT && it.actor == Players.HUMAN })
    }

    @Test
    fun eightPottedOnFoulLosesEvenAfterGroupCleared() {
        val m = match()
        m.breakDone = true
        m.setGroupOfPlayer(Players.HUMAN, BallGroup.SOLIDS)
        m.clearTable()
        m.place(8, 0.4, 0.1); m.place(0, 0.0, 0.0)
        m.pot(8); m.pot(0)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = false, groupRemainingAtStart = 0,
            firstHit = 8, pottedOrder = listOf(0, 8), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.AI, m.winner)
        assertEquals(WinReason.EIGHT_ON_FOUL, m.winReason)
        assertEquals(Phase.GAME_OVER, m.phase)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.FOUL_SCRATCH })
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.LOSE_EIGHT_ON_FOUL && it.actor == Players.HUMAN })
    }

    @Test
    fun missingEightAfterGroupClearedPassesTurn() {
        val m = match()
        m.breakDone = true
        m.setGroupOfPlayer(Players.HUMAN, BallGroup.SOLIDS)
        m.clearTable()
        m.place(0, 0.0, 0.0); m.place(8, 0.4, 0.1)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = false, groupRemainingAtStart = 0,
            firstHit = 8, pottedOrder = emptyList(), railAfterContact = true, railBallsCount = 1,
        )
        assertNull(m.winner)
        assertFalse(m.lastShotFoul)
        assertEquals(Players.AI, m.currentPlayer)
        assertEquals(Phase.AI_THINKING, m.phase)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.TURN_PASSES && it.actor == Players.AI })
    }

    @Test
    fun aiGetsBallInHandCanPlaceAndShoot() {
        val m = match()
        m.breakDone = true
        m.clearTable()
        m.place(2, 0.5, 0.1); m.place(8, 0.4, -0.2)
        // 人类空杆犯规 -> AI 自由球
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = -1, pottedOrder = emptyList(), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.AI, m.currentPlayer)
        assertEquals(Phase.AI_THINKING, m.phase)
        assertTrue(m.ballInHand)
        assertTrue(m.world.cue().pocketed)
        assertTrue(m.movePlacement(-0.4, 0.3))
        assertTrue(m.confirmPlacement())
        assertEquals(Phase.AI_THINKING, m.phase)
        assertFalse(m.world.cue().pocketed)
        assertFalse(m.ballInHand)
        // AI 在 AI_THINKING 阶段可以合法出杆
        assertTrue(m.strike(1.0, 0.0, 0.6))
        assertEquals(Phase.MOVING, m.phase)
        m.runToRest(15.0)
        assertTrue(m.phase != Phase.MOVING)
    }

    @Test
    fun practiceModeNeverSwitchesToAiAndResolvesScratch() {
        val m = match(mode = GameMode.PRACTICE)
        m.breakDone = true
        m.place(0, -0.3, 0.0)
        m.pot(8); m.pot(3)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 3, pottedOrder = listOf(3, 8), railAfterContact = false, railBallsCount = 0,
        )
        assertNull(m.winner)
        assertEquals(Players.HUMAN, m.currentPlayer)
        assertEquals(Phase.AIM, m.phase)
        assertTrue(m.world.balls[8].pocketed)
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.PRACTICE_CONTINUE })

        // 清台提示
        for (id in 1..15) if (!m.world.balls[id].pocketed) m.pot(id)
        m.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 15, pottedOrder = listOf(15), railAfterContact = false, railBallsCount = 0,
        )
        assertTrue(m.lastShotNotices.any { it.type == NoticeType.PRACTICE_ALL_CLEARED })

        // 母球落袋：自由球重新放置，不换人
        val m2 = match(mode = GameMode.PRACTICE, seed = 2L)
        m2.breakDone = true
        m2.place(0, -0.3, 0.0); m2.pot(0); m2.pot(2)
        m2.applyShotRules(
            shooter = Players.HUMAN, wasBreak = false, openBefore = true, groupRemainingAtStart = 0,
            firstHit = 2, pottedOrder = listOf(0, 2), railAfterContact = false, railBallsCount = 0,
        )
        assertEquals(Players.HUMAN, m2.currentPlayer)
        assertEquals(Phase.PLACE_CUE, m2.phase)
        assertTrue(m2.ballInHand)
        assertTrue(m2.world.cue().pocketed)
        assertNull(m2.winner)
        assertTrue(m2.lastShotNotices.any { it.type == NoticeType.PRACTICE_CUE_SCRATCH })
        assertTrue(m2.isPlacementValid())
    }

    @Test
    fun fullBreakShotThroughPhysicsProducesStableNextState() {
        val m = match(seed = 7L)
        assertTrue(m.confirmPlacement())
        assertEquals(Phase.AIM, m.phase)
        assertTrue(m.strike(1.0, 0.0, 1.0, 0.0, 0.08))
        assertEquals(Phase.MOVING, m.phase)
        m.runToRest(30.0)
        assertTrue(m.phase != Phase.MOVING)
        assertEquals(1, m.shotCount)
        assertEquals(1L, m.resultSeq)
        assertTrue(m.breakDone)
        assertTrue(m.world.allStopped())
        assertTrue(m.log.isNotEmpty())
        assertTrue(m.lastShotNotices.isNotEmpty())
        assertTrue("真实开球应触发碰撞音效事件", m.world.sounds.isNotEmpty())
        if (m.lastShotFoul) {
            assertEquals(Players.AI, m.currentPlayer)
            assertTrue(m.ballInHand)
            assertEquals(Phase.AI_THINKING, m.phase)
        } else if (m.lastPotted.any { it != 8 }) {
            assertEquals(Players.HUMAN, m.currentPlayer)
            assertEquals(Phase.AIM, m.phase)
            assertNull(m.humanGroup) // 开球不分组
        } else {
            assertEquals(Players.AI, m.currentPlayer)
            assertEquals(Phase.AI_THINKING, m.phase)
            assertFalse(m.ballInHand)
        }
        // 所有活动球不重叠不出界
        val r = PoolSpec.BALL_R
        for (a in 0..15) for (b in a + 1..15) {
            val ba = m.world.balls[a]; val bb = m.world.balls[b]
            if (ba.pocketed || bb.pocketed) continue
            val d = hypot(ba.x - bb.x, ba.z - bb.z)
            assertTrue("球 $a/$b 重叠 d=$d", d >= PoolSpec.BALL_D - 3e-3)
        }
        for (b in m.world.balls) {
            if (b.pocketed) continue
            assertTrue("球 ${b.id} 出界", kotlin.math.abs(b.x) <= PoolSpec.PLAY_L - r + 1e-6 && kotlin.math.abs(b.z) <= PoolSpec.PLAY_W - r + 1e-6)
        }
    }

    @Test
    fun restartClearsStateBackToFreshRack() {
        val m = match(seed = 7L)
        m.confirmPlacement()
        m.strike(1.0, 0.0, 0.9, 0.0, 0.1)
        m.runToRest(30.0)
        m.restart()
        assertEquals(Phase.PLACE_CUE, m.phase)
        assertEquals(Players.HUMAN, m.currentPlayer)
        assertTrue(m.ballInHand)
        assertTrue(m.kitchenOnly)
        assertTrue(m.world.cue().pocketed)
        assertEquals(0, m.shotCount)
        assertEquals(0L, m.resultSeq)
        assertTrue(m.log.isEmpty())
        assertNull(m.humanGroup)
        assertNull(m.aiGroup)
        assertFalse(m.breakDone)
        assertNull(m.winner)
        assertEquals(15, m.activeObjectBalls().size)
    }

    @Test
    fun jsonRoundTripPreservesStableMatchState() {
        val m = match(difficulty = Difficulty.HARD, seed = 123456789L)
        m.clearTable()
        m.place(0, -0.42, 0.17)
        m.place(3, 0.31, -0.12)
        m.place(8, 0.55, 0.2)
        m.place(10, -0.5, -0.3)
        m.world.balls[3].pocketed = true
        m.world.balls[3].pocketIndex = 0
        m.world.balls[8].qw = 0.8; m.world.balls[8].qx = 0.3; m.world.balls[8].qy = 0.4; m.world.balls[8].qz = 0.331662
        m.setGroupOfPlayer(Players.HUMAN, BallGroup.SOLIDS)
        m.breakDone = true
        m.phase = Phase.AIM
        m.ballInHand = false
        m.kitchenOnly = false
        m.currentPlayer = Players.HUMAN
        m.shotCount = 3
        m.placeX = -0.42; m.placeZ = 0.17
        m.log.add(Notice(NoticeType.POT, 3, 0, Players.HUMAN))
        m.log.add(Notice(NoticeType.CONTINUE_TURN, 0, 0, Players.HUMAN))

        val json = m.toJson()
        val r = PoolMatch.fromJson(JSONObject(json.toString()))
        assertNotNull(r)
        r!!
        assertEquals(GameMode.MATCH, r.mode)
        assertEquals(Difficulty.HARD, r.difficulty)
        assertEquals(123456789L, r.seed)
        assertEquals(Players.HUMAN, r.currentPlayer)
        assertEquals(BallGroup.SOLIDS, r.humanGroup)
        assertEquals(BallGroup.STRIPES, r.aiGroup)
        assertTrue(r.breakDone)
        assertEquals(Phase.AIM, r.phase)
        assertFalse(r.ballInHand)
        assertEquals(3, r.shotCount)
        assertEquals(-0.42, r.world.cue().x, 1e-9)
        assertEquals(0.17, r.world.cue().z, 1e-9)
        assertEquals(-0.42, r.placeX, 1e-9)
        assertTrue(r.world.balls[3].pocketed)
        assertFalse(r.world.balls[10].pocketed)
        assertTrue(r.world.balls[9].pocketed)
        assertEquals(-0.5, r.world.balls[10].x, 1e-9)
        assertEquals(0.8, r.world.balls[8].qw, 1e-6)
        assertEquals(2, r.log.size)
        assertEquals(Notice(NoticeType.POT, 3, 0, Players.HUMAN), r.log[0])
        // 恢复后继续出杆不会卡住
        assertTrue(r.strike(1.0, 0.0, 0.5))
        r.runToRest(20.0)
        assertTrue(r.phase != Phase.MOVING)
    }

    @Test
    fun jsonFromMovingOrMalformedStateRecoversSafely() {
        val m = match(seed = 9L)
        m.confirmPlacement()
        assertTrue(m.strike(1.0, 0.0, 0.8, 0.0, 0.1))
        assertEquals(Phase.MOVING, m.phase)
        val restored = PoolMatch.fromJson(JSONObject(m.toJson().toString()))
        assertNotNull(restored)
        restored!!
        assertEquals(Phase.AIM, restored.phase)
        assertEquals(Players.HUMAN, restored.currentPlayer)
        assertFalse(restored.ballInHand)
        assertTrue(restored.world.allStopped())
        assertTrue(restored.world.cue().isActive())

        // 缺字段/乱字段的旧存档：使用默认值并归一化为可继续状态
        val legacy = PoolMatch.fromJson(JSONObject("""{"mode":"???","difficulty":"???","currentPlayer":9,"balls":"oops","log":[{"type":"POT"}],"phase":"MOVING"}"""))
        assertNotNull(legacy)
        legacy!!
        assertEquals(GameMode.MATCH, legacy.mode)
        assertEquals(Difficulty.NORMAL, legacy.difficulty)
        assertEquals(Players.HUMAN, legacy.currentPlayer)
        assertTrue(legacy.ballInHand)
        assertEquals(Phase.PLACE_CUE, legacy.phase)
        assertTrue(legacy.world.cue().pocketed)
        assertTrue(legacy.isPlacementValid())
        assertEquals(0, legacy.shotCount)

        val empty = PoolMatch.fromJson(JSONObject("{}"))
        assertNotNull(empty)
        assertTrue(empty!!.isPlacementValid())
        assertEquals(Phase.PLACE_CUE, empty.phase)
    }
}
