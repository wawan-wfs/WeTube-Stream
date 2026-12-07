package com.wfsproject.wetubestream.player

import android.media.AudioManager
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer

/**
 * Safely manages Android LoudnessEnhancer (Stable Volume + Audio Boost)
 * and Equalizer presets on the active ExoPlayer audio session.
 */
class AudioFxController {
    private var currentSessionId: Int = 0
    private var failedLoudnessSessionId: Int = 0
    private var failedEqSessionId: Int = 0
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null

    private var lastPreset: String = "flat"
    private var lastBoostMb: Int = 0
    private var lastStableVolume: Boolean = false

    fun attach(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == AudioManager.AUDIO_SESSION_ID_GENERATE) return
        if (audioSessionId != currentSessionId) {
            release()
            currentSessionId = audioSessionId
        }
        apply(lastPreset, lastBoostMb, lastStableVolume)
    }

    fun apply(preset: String, boostMb: Int, stableVolume: Boolean) {
        lastPreset = preset
        lastBoostMb = boostMb.coerceIn(0, 1000)
        lastStableVolume = stableVolume

        val session = currentSessionId
        if (session <= 0) return

        val effectiveGain = ((if (stableVolume) 350 else 0) + lastBoostMb).coerceIn(0, 1200)
        if (effectiveGain > 0 && loudnessEnhancer == null && session != failedLoudnessSessionId) {
            runCatching { loudnessEnhancer = LoudnessEnhancer(session) }
                .onFailure { failedLoudnessSessionId = session }
        }
        runCatching {
            loudnessEnhancer?.let { le ->
                le.setTargetGain(effectiveGain)
                le.enabled = effectiveGain > 0
            }
        }

        if (preset != "flat" && equalizer == null && session != failedEqSessionId) {
            runCatching { equalizer = Equalizer(0, session) }
                .onFailure { failedEqSessionId = session }
        }
        runCatching {
            equalizer?.let { eq ->
                val bands = eq.numberOfBands.toInt()
                if (bands <= 0) return@let
                val range = eq.bandLevelRange
                val minLvl = range[0].toInt()
                val maxLvl = range[1].toInt()
                val span = ((maxLvl - minLvl) / 2).coerceAtLeast(300)

                val gains = when (preset) {
                    "bass" -> floatArrayOf(0.55f, 0.35f, 0.05f, -0.05f, 0.0f)
                    "voice" -> floatArrayOf(-0.25f, 0.05f, 0.45f, 0.40f, 0.15f)
                    "cinema" -> floatArrayOf(0.35f, 0.15f, -0.10f, 0.20f, 0.40f)
                    "night" -> floatArrayOf(-0.35f, -0.10f, 0.35f, 0.25f, -0.25f)
                    else -> floatArrayOf(0f, 0f, 0f, 0f, 0f)
                }

                eq.enabled = preset != "flat"
                for (b in 0 until bands) {
                    val idx = if (bands == 1) 2 else ((b.toFloat() / (bands - 1)) * 4f).toInt().coerceIn(0, 4)
                    val target = (gains[idx] * span).toInt().coerceIn(minLvl, maxLvl).toShort()
                    eq.setBandLevel(b.toShort(), target)
                }
            }
        }
    }

    fun release() {
        runCatching { loudnessEnhancer?.release() }
        runCatching { equalizer?.release() }
        loudnessEnhancer = null
        equalizer = null
        currentSessionId = 0
        failedLoudnessSessionId = 0
        failedEqSessionId = 0
    }
}
