package com.hfq.poolball.data

import com.hfq.poolball.game.Players
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CareerStatsTest {

    @Test
    fun initialStatsAreEmpty() {
        val s = CareerStats()
        assertEquals(0, s.gamesPlayed)
        assertEquals(0, s.gamesWon)
        assertEquals(0, s.gamesLost)
        assertEquals(0, s.winRatePercent)
        assertEquals(0, s.bestWinStreak)
        assertEquals(0, s.ballsPotted)
    }

    @Test
    fun shotStatsAccumulatePotsAndFouls() {
        var s = CareerStats()
        s = s.withShot(pottedObjectBalls = 0, committedFoul = true)
        s = s.withShot(pottedObjectBalls = 3, committedFoul = false)
        s = s.withShot(pottedObjectBalls = -2, committedFoul = false)
        assertEquals(3, s.totalShots)
        assertEquals(3, s.ballsPotted)
        assertEquals(1, s.fouls)
        assertEquals(0, s.gamesPlayed)
        // 对手（AI）的进球/犯规/出杆不得计入生涯战绩
        val afterAi = s.withShot(pottedObjectBalls = 5, committedFoul = true, shooter = Players.AI)
        assertEquals(s, afterAi)
    }

    @Test
    fun matchResultsTrackWinsLossesAndStreaks() {
        var s = CareerStats()
        s = s.withMatchResult(humanWon = true, wonWithLegalEight = true)
        s = s.withMatchResult(humanWon = true, wonWithLegalEight = true)
        s = s.withMatchResult(humanWon = true, wonWithLegalEight = false)
        assertEquals(3, s.gamesPlayed)
        assertEquals(3, s.gamesWon)
        assertEquals(0, s.gamesLost)
        assertEquals(3, s.currentWinStreak)
        assertEquals(3, s.bestWinStreak)
        assertEquals(2, s.eightBallWins)
        assertEquals(100, s.winRatePercent)

        s = s.withMatchResult(humanWon = false)
        assertEquals(4, s.gamesPlayed)
        assertEquals(3, s.gamesWon)
        assertEquals(1, s.gamesLost)
        assertEquals(0, s.currentWinStreak)
        assertEquals(3, s.bestWinStreak)
        assertEquals(75, s.winRatePercent)

        s = s.withMatchResult(humanWon = true, wonWithLegalEight = true)
        assertEquals(1, s.currentWinStreak)
        assertEquals(3, s.bestWinStreak)
        assertEquals(80, s.winRatePercent)
        assertEquals(3, s.eightBallWins)
    }

    @Test
    fun winRateUsesRounding() {
        val two = CareerStats(gamesPlayed = 3, gamesWon = 2)
        assertEquals(67, two.winRatePercent)
        val one = CareerStats(gamesPlayed = 3, gamesWon = 1)
        assertEquals(33, one.winRatePercent)
        val five = CareerStats(gamesPlayed = 6, gamesWon = 5)
        assertEquals(83, five.winRatePercent)
        assertEquals(0, CareerStats(gamesPlayed = 0, gamesWon = 0).winRatePercent)
        // 异常存档：胜场多于对局时不出现负场或超过 100%
        val weird = CareerStats(gamesPlayed = 1, gamesWon = 3)
        assertEquals(0, weird.gamesLost)
    }

    @Test
    fun jsonRoundTripAndMissingFieldsUseDefaults() {
        val s = CareerStats(
            gamesPlayed = 12, gamesWon = 7, totalShots = 88, ballsPotted = 45,
            fouls = 9, currentWinStreak = 2, bestWinStreak = 5, eightBallWins = 6,
        )
        val back = CareerStats.fromJson(JSONObject(s.toJson().toString()))
        assertEquals(s, back)
        assertEquals(CareerStats(), CareerStats.fromJson(null))
        assertEquals(CareerStats(), CareerStats.fromJson(JSONObject("{}")))
        // 损坏 JSON 字符串回退为空战绩
        assertEquals(CareerStats(), CareerStats.fromJsonString("{not json"))
        assertEquals(CareerStats(), CareerStats.fromJsonString(""))
        assertEquals(CareerStats(), CareerStats.fromJsonString(null))
        // 负数脏数据被修正为 0
        val dirty = CareerStats.fromJson(JSONObject("""{"gamesPlayed":-3,"gamesWon":-5,"bestWinStreak":-1}"""))
        assertEquals(0, dirty.gamesPlayed)
        assertEquals(0, dirty.gamesWon)
        assertEquals(0, dirty.bestWinStreak)
    }
}
