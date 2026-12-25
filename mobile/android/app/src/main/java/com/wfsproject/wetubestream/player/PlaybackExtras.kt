package com.wfsproject.wetubestream.player

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Pure math for fading between tracks (equal-power curve). */
object FadeMath {
    const val MIN_FADE_SECS = 2
    const val MAX_FADE_SECS = 12
    const val DEFAULT_FADE_SECS = 6

    fun clampSecs(secs: Int): Int = secs.coerceIn(MIN_FADE_SECS, MAX_FADE_SECS)

    /** 0 at t=0, 1 at t=1, constant total power when paired with [out]. */
    fun inCurve(t: Float): Float = sin(t.coerceIn(0f, 1f) * (PI.toFloat() / 2f))

    fun outCurve(t: Float): Float = inCurve(1f - t.coerceIn(0f, 1f))

    /**
     * Gain for the current position. Fades in over the first [fadeMs] and, when [fadeOut], out over the last
     * [fadeMs]. Tracks shorter than 3 fades and unknown durations (live) are left untouched.
     */
    fun gain(positionMs: Long, durationMs: Long, fadeMs: Long, fadeOut: Boolean): Float {
        if (fadeMs <= 0L || durationMs <= 0L || durationMs < fadeMs * 3) return 1f
        val pos = positionMs.coerceIn(0L, durationMs)
        var g = 1f
        if (pos < fadeMs) g = minOf(g, inCurve(pos.toFloat() / fadeMs))
        val remaining = durationMs - pos
        if (fadeOut && remaining < fadeMs) g = minOf(g, outCurve(1f - remaining.toFloat() / fadeMs))
        return g
    }
}

/** Pure helpers for the A-B repeat range. */
object AbLoopMath {
    const val MIN_SPAN_SECS = 0.5

    /** Orders two marks and returns null when they are too close to form a loop. */
    fun range(markA: Double, markB: Double): Pair<Double, Double>? {
        val lo = minOf(markA, markB).coerceAtLeast(0.0)
        val hi = maxOf(markA, markB)
        return if (hi - lo < MIN_SPAN_SECS) null else lo to hi
    }

    /** Position (ms) to seek back to, or null when playback has not reached B yet. */
    fun wrapTargetMs(positionMs: Long, startSecs: Double?, endSecs: Double?): Long? {
        if (startSecs == null || endSecs == null) return null
        return if (positionMs >= (endSecs * 1000.0).toLong()) (startSecs * 1000.0).toLong() else null
    }
}

/**
 * Sample-level gain with a short slew, so a target that changes every ~200 ms never produces zipper noise.
 * Works on any channel count; leaves unsupported encodings untouched (processor inactive).
 */
@OptIn(UnstableApi::class)
class FadeAudioProcessor : BaseAudioProcessor() {
    @Volatile
    var targetGain: Float = 1f

    private var gain: Float = 1f
    private var step: Float = 0.001f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        if ((enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) || inputAudioFormat.channelCount !in 1..8) {
            return AudioFormat.NOT_SET
        }
        step = 1f / (inputAudioFormat.sampleRate * SLEW_SECS)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val n = inputBuffer.remaining()
        if (n <= 0) return
        val out = replaceOutputBuffer(n)
        val target = targetGain
        if (gain == 1f && target == 1f) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val ch = inputAudioFormat.channelCount
        val is16 = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT
        val frameBytes = ch * if (is16) 2 else 4
        while (inputBuffer.remaining() >= frameBytes) {
            gain += (target - gain).coerceIn(-step, step)
            for (c in 0 until ch) {
                if (is16) {
                    val s = (inputBuffer.getShort() * gain).roundToInt()
                    out.putShort(s.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                } else {
                    out.putFloat(inputBuffer.getFloat() * gain)
                }
            }
        }
        if (inputBuffer.hasRemaining()) {
            out.put(inputBuffer)
        }
        out.flip()
    }

    override fun onFlush() {
        gain = targetGain
    }

    override fun onReset() {
        gain = 1f
        targetGain = 1f
    }

    private companion object {
        const val SLEW_SECS = 0.12f
    }
}

/** Process-wide playback extras: skip silence + fade between tracks. Persisted, observable from Compose. */
object PlaybackExtras {
    private const val FILE = "wetube_playback_extras"

    val fadeProcessor = FadeAudioProcessor()

    var skipSilence by mutableStateOf(false)
        private set
    var fadeEnabled by mutableStateOf(false)
        private set
    var fadeSecs by mutableIntStateOf(FadeMath.DEFAULT_FADE_SECS)
        private set

    private var prefs: SharedPreferences? = null

    @Synchronized
    fun ensureInit(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        skipSilence = p.getBoolean("skip_silence", false)
        fadeEnabled = p.getBoolean("fade_enabled", false)
        fadeSecs = FadeMath.clampSecs(p.getInt("fade_secs", FadeMath.DEFAULT_FADE_SECS))
    }

    fun updateSkipSilence(on: Boolean) {
        skipSilence = on
        prefs?.edit()?.putBoolean("skip_silence", on)?.apply()
        PlaybackService.sharedPlayer?.let(::applyTo)
    }

    fun updateFadeEnabled(on: Boolean) {
        fadeEnabled = on
        prefs?.edit()?.putBoolean("fade_enabled", on)?.apply()
        if (!on) fadeProcessor.targetGain = 1f
    }

    fun updateFadeSecs(secs: Int) {
        fadeSecs = FadeMath.clampSecs(secs)
        prefs?.edit()?.putInt("fade_secs", fadeSecs)?.apply()
    }

    @OptIn(UnstableApi::class)
    fun applyTo(exo: ExoPlayer) {
        if (exo.skipSilenceEnabled != skipSilence) exo.skipSilenceEnabled = skipSilence
    }

    /** Called from the playback monitor tick. [suppress] disables fades (A-B loop, repeat-one, live, Shorts). */
    fun updateFade(positionMs: Long, durationMs: Long, hasNext: Boolean, suppress: Boolean) {
        fadeProcessor.targetGain = if (!fadeEnabled || suppress) {
            1f
        } else {
            FadeMath.gain(positionMs, durationMs, fadeSecs * 1000L, hasNext)
        }
    }
}
