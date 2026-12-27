package com.hfq.poolball.data

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.hfq.poolball.R

/** 轻量音效池：程序化 WAV（击球、球碰球、撞库、落袋、胜负）。 */
class SoundFx(context: Context) {
    private val appContext: Context = context.applicationContext
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(12)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val soundIds = HashMap<Int, Int>()
    private val loaded = HashSet<Int>()

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) loaded.add(sampleId)
        }
        load(R.raw.sfx_ball_hit)
        load(R.raw.sfx_cue_strike)
        load(R.raw.sfx_cushion)
        load(R.raw.sfx_pocket)
        load(R.raw.sfx_win)
        load(R.raw.sfx_lose)
        load(R.raw.sfx_ui_click)
    }

    private fun load(resId: Int) {
        try {
            val id = pool.load(appContext, resId, 1)
            if (id != 0) soundIds[resId] = id
        } catch (_: Exception) {
        }
    }

    fun play(resId: Int, volume: Float = 1f, rate: Float = 1f) {
        val id = soundIds[resId] ?: return
        if (id !in loaded) return
        val v = volume.coerceIn(0f, 1f)
        val r = rate.coerceIn(0.5f, 2f)
        try {
            pool.play(id, v, v, 1, 0, r)
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            pool.release()
        } catch (_: Exception) {
        }
    }
}
