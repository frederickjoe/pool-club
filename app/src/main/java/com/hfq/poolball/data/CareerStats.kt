package com.hfq.poolball.data

import com.hfq.poolball.game.Difficulty
import com.hfq.poolball.game.Players
import org.json.JSONObject

/** 生涯战绩（跨对局累计，仅统计人机对战，自由练习不计入）。 */
data class CareerStats(
    val gamesPlayed: Int = 0,
    val gamesWon: Int = 0,
    val totalShots: Int = 0,
    val ballsPotted: Int = 0,
    val fouls: Int = 0,
    val currentWinStreak: Int = 0,
    val bestWinStreak: Int = 0,
    val eightBallWins: Int = 0,
) {
    val gamesLost: Int get() = (gamesPlayed - gamesWon).coerceAtLeast(0)

    /** 整数百分比（四舍五入）。 */
    val winRatePercent: Int
        get() = if (gamesPlayed <= 0) 0 else ((gamesWon * 100.0) / gamesPlayed + 0.5).toInt()

    /** 仅记录人类玩家的出杆；对手（AI）的击球、进球与犯规不计入生涯战绩。 */
    fun withShot(pottedObjectBalls: Int, committedFoul: Boolean, shooter: Int = Players.HUMAN): CareerStats {
        if (shooter != Players.HUMAN) return this
        return copy(
            totalShots = totalShots + 1,
            ballsPotted = ballsPotted + pottedObjectBalls.coerceAtLeast(0),
            fouls = fouls + if (committedFoul) 1 else 0,
        )
    }

    fun withMatchResult(humanWon: Boolean, wonWithLegalEight: Boolean = false): CareerStats {
        val newStreak = if (humanWon) currentWinStreak + 1 else 0
        return copy(
            gamesPlayed = gamesPlayed + 1,
            gamesWon = gamesWon + if (humanWon) 1 else 0,
            currentWinStreak = newStreak,
            bestWinStreak = maxOf(bestWinStreak, newStreak),
            eightBallWins = eightBallWins + if (humanWon && wonWithLegalEight) 1 else 0,
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("gamesPlayed", gamesPlayed)
        put("gamesWon", gamesWon)
        put("totalShots", totalShots)
        put("ballsPotted", ballsPotted)
        put("fouls", fouls)
        put("currentWinStreak", currentWinStreak)
        put("bestWinStreak", bestWinStreak)
        put("eightBallWins", eightBallWins)
    }

    companion object {
        fun fromJson(root: JSONObject?): CareerStats {
            if (root == null) return CareerStats()
            return CareerStats(
                gamesPlayed = root.optInt("gamesPlayed", 0).coerceAtLeast(0),
                gamesWon = root.optInt("gamesWon", 0).coerceAtLeast(0),
                totalShots = root.optInt("totalShots", 0).coerceAtLeast(0),
                ballsPotted = root.optInt("ballsPotted", 0).coerceAtLeast(0),
                fouls = root.optInt("fouls", 0).coerceAtLeast(0),
                currentWinStreak = root.optInt("currentWinStreak", 0).coerceAtLeast(0),
                bestWinStreak = root.optInt("bestWinStreak", 0).coerceAtLeast(0),
                eightBallWins = root.optInt("eightBallWins", 0).coerceAtLeast(0),
            )
        }

        fun fromJsonString(text: String?): CareerStats {
            if (text.isNullOrBlank()) return CareerStats()
            return try {
                fromJson(JSONObject(text))
            } catch (e: Exception) {
                CareerStats()
            }
        }
    }
}

/** 本地设置（语言、音效、瞄准辅助线、上次选择的模式与难度）。 */
data class AppSettings(
    val language: String = AppLocaleTags.SYSTEM,
    val soundEnabled: Boolean = true,
    val guideEnabled: Boolean = true,
    val difficulty: Difficulty = Difficulty.NORMAL,
    val practiceMode: Boolean = false,
    /** 人机对战由谁先开球：true=玩家先开球，false=对手先开球（自由练习固定玩家开球）。 */
    val humanBreaks: Boolean = true,
    /** 球桌与球杆视觉主题 id（[TableTheme.id]）。 */
    val theme: String = TableTheme.CLASSIC.id,
)

object AppLocaleTags {
    const val SYSTEM = "system"
    const val EN = "en"
    const val ZH = "zh"
}
