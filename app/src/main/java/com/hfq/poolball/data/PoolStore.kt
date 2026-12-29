package com.hfq.poolball.data

import android.content.Context
import com.hfq.poolball.game.Difficulty
import com.hfq.poolball.game.PoolMatch
import org.json.JSONObject

/** SharedPreferences 持久化：设置、生涯战绩、自动存档。 */
class PoolStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings {
        val diff = runCatching { Difficulty.valueOf(prefs.getString(KEY_DIFFICULTY, Difficulty.NORMAL.name)!!) }
            .getOrDefault(Difficulty.NORMAL)
        val lang = prefs.getString(KEY_LANGUAGE, AppLocaleTags.SYSTEM) ?: AppLocaleTags.SYSTEM
        return AppSettings(
            language = if (lang == AppLocaleTags.EN || lang == AppLocaleTags.ZH) lang else AppLocaleTags.SYSTEM,
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
            guideEnabled = prefs.getBoolean(KEY_GUIDE, true),
            difficulty = diff,
            practiceMode = prefs.getBoolean(KEY_PRACTICE, false),
            humanBreaks = prefs.getBoolean(KEY_HUMAN_BREAKS, true),
            theme = TableTheme.fromId(prefs.getString(KEY_THEME, TableTheme.CLASSIC.id)).id,
        )
    }

    fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putString(KEY_LANGUAGE, s.language)
            .putBoolean(KEY_SOUND, s.soundEnabled)
            .putBoolean(KEY_GUIDE, s.guideEnabled)
            .putString(KEY_DIFFICULTY, s.difficulty.name)
            .putBoolean(KEY_PRACTICE, s.practiceMode)
            .putBoolean(KEY_HUMAN_BREAKS, s.humanBreaks)
            .putString(KEY_THEME, TableTheme.fromId(s.theme).id)
            .apply()
    }

    fun loadCareer(): CareerStats = CareerStats.fromJsonString(prefs.getString(KEY_CAREER, null))

    fun saveCareer(stats: CareerStats) {
        prefs.edit().putString(KEY_CAREER, stats.toJson().toString()).apply()
    }

    /** 读取自动存档；损坏或版本不兼容时返回 null 并清除。 */
    fun loadSavedMatch(): PoolMatch? {
        val text = prefs.getString(KEY_SAVED_GAME, null) ?: return null
        val match = try {
            PoolMatch.fromJson(JSONObject(text))
        } catch (e: Exception) {
            null
        }
        if (match == null) clearSavedMatch()
        return match
    }

    fun saveMatch(match: PoolMatch) {
        try {
            prefs.edit().putString(KEY_SAVED_GAME, match.toJson().toString()).apply()
        } catch (_: Exception) {
        }
    }

    fun clearSavedMatch() {
        prefs.edit().remove(KEY_SAVED_GAME).apply()
    }

    fun hasSavedMatch(): Boolean = prefs.contains(KEY_SAVED_GAME)

    companion object {
        const val PREFS = "poolball_prefs"
        const val KEY_LANGUAGE = "app_language"
        const val KEY_SOUND = "sound_enabled"
        const val KEY_GUIDE = "aim_guide_enabled"
        const val KEY_DIFFICULTY = "selected_difficulty"
        const val KEY_PRACTICE = "selected_practice"
        const val KEY_HUMAN_BREAKS = "human_breaks"
        const val KEY_THEME = "table_theme"
        const val KEY_CAREER = "career_stats_v1"
        const val KEY_SAVED_GAME = "saved_game_v1"
    }
}
