package com.wfsproject.wetubestream.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Media3 wrapper around [KaraokeDsp]: reduces center-panned vocals inside the vocal band only,
 * keeping bass, treble and stereo instruments. Modes: "off" (passthrough), "soft", "remove",
 * "classic" (max removal via L-R phase cancel, bass restored) and "vocals" (vocal band only).
 */
@OptIn(UnstableApi::class)
class KaraokeAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var mode: String = MODE_OFF

    @Volatile
    private var strength: Float = 1f

    @Volatile
    private var dsp: KaraokeDsp = KaraokeDsp(48_000)

    fun setMode(newMode: String?) {
        mode = normalizeMode(newMode)
        dsp.setParams(mode, strength)
    }

    fun setStrength(newStrength: Float) {
        strength = newStrength.coerceIn(0f, 1f)
        dsp.setParams(mode, strength)
    }

    fun currentMode(): String = mode

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (inputAudioFormat.channelCount != 2 ||
            (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT)
        ) {
            return AudioFormat.NOT_SET
        }
        dsp = KaraokeDsp(inputAudioFormat.sampleRate).also { it.setParams(mode, strength) }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val out = replaceOutputBuffer(remaining)
        val d = dsp
        when (outputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                while (inputBuffer.remaining() >= 4) {
                    val l = inputBuffer.getShort().toFloat() / 32768f
                    val r = inputBuffer.getShort().toFloat() / 32768f
                    d.process(l, r)
                    out.putShort(toShort(d.outL))
                    out.putShort(toShort(d.outR))
                }
            }

            C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.remaining() >= 8) {
                    val l = inputBuffer.getFloat()
                    val r = inputBuffer.getFloat()
                    d.process(l, r)
                    out.putFloat(d.outL)
                    out.putFloat(d.outR)
                }
            }
        }
        out.flip()
    }

    override fun onFlush() {
        dsp.reset()
    }

    override fun onReset() {
        dsp.reset()
    }

    private fun toShort(v: Float): Short =
        (v * 32768f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

    companion object {
        const val MODE_OFF = "off"
        const val MODE_SOFT = "soft"
        const val MODE_REMOVE = "remove"
        const val MODE_CLASSIC = "classic"
        const val MODE_VOCALS = "vocals"

        fun normalizeMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
            MODE_SOFT -> MODE_SOFT
            MODE_REMOVE -> MODE_REMOVE
            MODE_CLASSIC -> MODE_CLASSIC
            MODE_VOCALS -> MODE_VOCALS
            else -> MODE_OFF
        }
    }
}
