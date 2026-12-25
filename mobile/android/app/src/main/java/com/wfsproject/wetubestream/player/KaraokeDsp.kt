package com.wfsproject.wetubestream.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Band-limited center-channel (vocal) reduction.
 *
 * Only the MID channel inside the vocal band (VOCAL_LOW_HZ..VOCAL_HIGH_HZ) is attenuated:
 * `mid' = mid - k * bandpass(mid)`. Side (stereo) content, bass/kick below the band and
 * cymbals/air above it are untouched; k = 0 is an exact identity.
 * - Band edges are 4th-order Linkwitz-Riley (two cascaded Butterworth biquads) so out-of-band
 *   leakage is negligible.
 * - "remove" runs two subtraction passes (about 2x the depth in dB).
 * - "classic" is a phase cancel (L-R): the strongest vocal removal; the low-passed mono sum
 *   (<= [CLASSIC_BASS_HZ], LR4) is added back so kick/bass survive. [strength] crossfades
 *   original -> processed; mono-ish sources are limited like the other modes.
 * - "vocals" isolates the centre vocal band (for practice): crossfade original -> band-passed mid.
 * - A mono-ish source (side energy tiny vs mid) would lose all in-band music if cancelled
 *   fully, so the depth is limited to [MONO_FLOOR] of the requested amount in that case.
 * - All amounts are smoothed per-sample (no zipper noise) and the output is soft-clipped.
 */
class KaraokeDsp(sampleRateHz: Int) {

    var outL: Float = 0f
        private set
    var outR: Float = 0f
        private set

    @Volatile
    private var mode: String = KaraokeAudioProcessor.MODE_OFF

    @Volatile
    private var strength: Float = 1f

    private val sr = sampleRateHz.coerceAtLeast(8_000)
    private val passes = Array(2) { Pass(sr) }

    private val bassLp1 = Biquad.lowpass(sr, CLASSIC_BASS_HZ)
    private val bassLp2 = Biquad.lowpass(sr, CLASSIC_BASS_HZ)
    private var lastMode: String = KaraokeAudioProcessor.MODE_OFF

    private var k1 = 0f
    private var k2 = 0f
    private var stereoFactor = 1f
    private var energyMid = 0f
    private var energySide = 0f

    private val gainCoef = onePole(GAIN_SMOOTH_MS)
    private val stereoCoef = onePole(STEREO_SMOOTH_MS)
    private val energyCoef = onePole(ENERGY_SMOOTH_MS)

    fun setParams(newMode: String?, newStrength: Float) {
        mode = KaraokeAudioProcessor.normalizeMode(newMode)
        strength = if (newStrength.isFinite()) newStrength.coerceIn(0f, 1f) else 1f
    }

    fun reset() {
        passes.forEach { it.reset() }
        bassLp1.reset()
        bassLp2.reset()
        k1 = 0f
        k2 = 0f
        stereoFactor = 1f
        energyMid = 0f
        energySide = 0f
        outL = 0f
        outR = 0f
    }

    fun process(l: Float, r: Float) {
        val m = mode
        val s = strength
        val amount = when (m) {
            KaraokeAudioProcessor.MODE_SOFT -> SOFT_AMOUNT * s
            KaraokeAudioProcessor.MODE_REMOVE,
            KaraokeAudioProcessor.MODE_CLASSIC,
            KaraokeAudioProcessor.MODE_VOCALS -> s
            else -> 0f
        }
        if (m != lastMode) {
            // Different processing families must not inherit each other's smoothed depth.
            if (m != KaraokeAudioProcessor.MODE_OFF && lastMode != KaraokeAudioProcessor.MODE_OFF) {
                k1 = 0f
                k2 = 0f
            }
            lastMode = m
        }
        val target1 = amount
        val target2 = if (m == KaraokeAudioProcessor.MODE_REMOVE) amount else 0f

        if (target1 <= 0f && k1 < EPS && k2 < EPS) {
            k1 = 0f
            k2 = 0f
            outL = l
            outR = r
            return
        }

        val mid = 0.5f * (l + r)
        val side = 0.5f * (l - r)

        energyMid += energyCoef * (mid * mid - energyMid)
        energySide += energyCoef * (side * side - energySide)
        if (energyMid > SILENCE_ENERGY) {
            val ratio = energySide / energyMid
            val t = ((ratio - MONO_RATIO) / (STEREO_RATIO - MONO_RATIO)).coerceIn(0f, 1f)
            stereoFactor += stereoCoef * (t - stereoFactor)
        }
        val limit = MONO_FLOOR + (1f - MONO_FLOOR) * stereoFactor

        val limit1 = if (m == KaraokeAudioProcessor.MODE_VOCALS) 1f else limit
        k1 += gainCoef * (target1 * limit1 - k1)
        k2 += gainCoef * (target2 * limit - k2)

        if (m == KaraokeAudioProcessor.MODE_CLASSIC) {
            val bass = bassLp2.run(bassLp1.run(mid.toDouble())).toFloat()
            val proc = 2f * side + bass
            outL = softClip((1f - k1) * l + k1 * proc)
            outR = softClip((1f - k1) * r + k1 * proc)
            return
        }
        if (m == KaraokeAudioProcessor.MODE_VOCALS) {
            val v = passes[0].band(mid)
            outL = softClip((1f - k1) * l + k1 * v)
            outR = softClip((1f - k1) * r + k1 * v)
            return
        }

        var midOut = mid
        midOut -= k1 * passes[0].band(midOut)
        midOut -= k2 * passes[1].band(midOut)

        outL = softClip(midOut + side)
        outR = softClip(midOut - side)
    }

    private fun onePole(ms: Float): Float =
        (1.0 - exp(-1.0 / (ms * 0.001 * sr))).toFloat()

    private class Pass(sr: Int) {
        private val hp1 = Biquad.highpass(sr, VOCAL_LOW_HZ)
        private val hp2 = Biquad.highpass(sr, VOCAL_LOW_HZ)
        private val lp1 = Biquad.lowpass(sr, VOCAL_HIGH_HZ)
        private val lp2 = Biquad.lowpass(sr, VOCAL_HIGH_HZ)

        fun band(x: Float): Float =
            lp2.run(lp1.run(hp2.run(hp1.run(x.toDouble())))).toFloat()

        fun reset() {
            hp1.reset(); hp2.reset(); lp1.reset(); lp2.reset()
        }
    }

    private class Biquad(
        private val b0: Double,
        private val b1: Double,
        private val b2: Double,
        private val a1: Double,
        private val a2: Double
    ) {
        private var z1 = 0.0
        private var z2 = 0.0

        fun run(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }

        fun reset() {
            z1 = 0.0
            z2 = 0.0
        }

        companion object {
            private const val Q = 0.70710678

            private fun design(sr: Int, hz: Float, high: Boolean): Biquad {
                val f = hz.toDouble().coerceAtMost(sr * 0.4)
                val w0 = 2.0 * PI * f / sr
                val c = cos(w0)
                val alpha = sin(w0) / (2.0 * Q)
                val a0 = 1.0 + alpha
                val (b0, b1) = if (high) ((1.0 + c) / 2.0 to -(1.0 + c)) else ((1.0 - c) / 2.0 to (1.0 - c))
                return Biquad(b0 / a0, b1 / a0, b0 / a0, -2.0 * c / a0, (1.0 - alpha) / a0)
            }

            fun lowpass(sr: Int, hz: Float) = design(sr, hz, false)
            fun highpass(sr: Int, hz: Float) = design(sr, hz, true)
        }
    }

    companion object {
        const val VOCAL_LOW_HZ = 220f
        const val VOCAL_HIGH_HZ = 4_500f
        const val SOFT_AMOUNT = 0.65f
        const val CLASSIC_BASS_HZ = 140f
        const val MONO_FLOOR = 0.4f
        private const val MONO_RATIO = 0.001f
        private const val STEREO_RATIO = 0.02f
        private const val SILENCE_ENERGY = 1e-8f
        private const val GAIN_SMOOTH_MS = 25f
        private const val STEREO_SMOOTH_MS = 250f
        private const val ENERGY_SMOOTH_MS = 60f
        private const val EPS = 1e-4f
        private const val KNEE = 0.9f

        internal fun softClip(x: Float): Float {
            val a = abs(x)
            if (a <= KNEE) return x
            val over = KNEE + (1f - KNEE) * tanh((a - KNEE) / (1f - KNEE))
            return if (x < 0f) -over else over
        }
    }
}
