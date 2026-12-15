package com.wfsproject.wetubestream.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Real-time mid-side + 2-pole bass-preserving vocal reduction processor for Media3.
 * Supports "off" (passthrough), "soft" (reduce center vocals while preserving bass),
 * and "remove" (strong center-vocal cancellation with bass compensation).
 */
@OptIn(UnstableApi::class)
class KaraokeAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var mode: String = MODE_OFF

    private var lpAlpha: Float = 0.016f
    private val frameState = StereoFrameState()

    fun setMode(newMode: String?) {
        mode = normalizeMode(newMode)
    }

    fun currentMode(): String = mode

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (inputAudioFormat.channelCount != 2 ||
            (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT)
        ) {
            return AudioFormat.NOT_SET
        }
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8_000)
        lpAlpha = computeLowPassAlpha(sr, BASS_CUTOFF_HZ)
        frameState.reset()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val activeMode = mode
        if (activeMode == MODE_OFF) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val alpha = lpAlpha
        val out = replaceOutputBuffer(remaining)

        when (outputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                while (inputBuffer.remaining() >= 4) {
                    val l = inputBuffer.getShort().toFloat() / 32768f
                    val r = inputBuffer.getShort().toFloat() / 32768f
                    processFrameInPlace(l, r, activeMode, alpha, frameState)
                    out.putShort((frameState.outL * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                    out.putShort((frameState.outR * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                }
            }

            C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.remaining() >= 8) {
                    val l = inputBuffer.getFloat()
                    val r = inputBuffer.getFloat()
                    processFrameInPlace(l, r, activeMode, alpha, frameState)
                    out.putFloat(frameState.outL)
                    out.putFloat(frameState.outR)
                }
            }
        }

        out.flip()
    }

    override fun onFlush() {
        frameState.reset()
    }

    override fun onReset() {
        frameState.reset()
    }

    internal class StereoFrameState(
        var lp1: Float = 0f,
        var lp2: Float = 0f,
        var outL: Float = 0f,
        var outR: Float = 0f
    ) {
        fun reset() {
            lp1 = 0f
            lp2 = 0f
            outL = 0f
            outR = 0f
        }
    }

    companion object {
        const val MODE_OFF = "off"
        const val MODE_SOFT = "soft"
        const val MODE_REMOVE = "remove"
        const val BASS_CUTOFF_HZ = 135f

        fun normalizeMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
            MODE_SOFT -> MODE_SOFT
            MODE_REMOVE -> MODE_REMOVE
            else -> MODE_OFF
        }

        internal fun computeLowPassAlpha(sampleRateHz: Int, cutoffHz: Float = BASS_CUTOFF_HZ): Float {
            val sr = sampleRateHz.coerceAtLeast(8_000).toDouble()
            return (1.0 - exp(-2.0 * PI * cutoffHz.toDouble() / sr)).toFloat().coerceIn(0.001f, 0.99f)
        }

        internal fun processFrameInPlace(
            l: Float,
            r: Float,
            mode: String,
            alpha: Float,
            state: StereoFrameState
        ) {
            if (mode == MODE_OFF) {
                state.outL = l
                state.outR = r
                return
            }
            val mid = 0.5f * (l + r)
            val side = 0.5f * (l - r)
            state.lp1 += alpha * (mid - state.lp1)
            state.lp2 += alpha * (state.lp1 - state.lp2)
            val midBass = state.lp2
            val midVocal = mid - midBass

            val midOut: Float
            val sideOut: Float
            when (mode) {
                MODE_SOFT -> {
                    midOut = midBass + 0.26f * midVocal
                    sideOut = 1.12f * side
                }

                MODE_REMOVE -> {
                    midOut = 1.15f * midBass + 0.004f * midVocal
                    sideOut = 1.25f * side
                }

                else -> {
                    state.outL = l
                    state.outR = r
                    return
                }
            }

            state.outL = (midOut + sideOut).coerceIn(-1f, 1f)
            state.outR = (midOut - sideOut).coerceIn(-1f, 1f)
        }
    }
}
