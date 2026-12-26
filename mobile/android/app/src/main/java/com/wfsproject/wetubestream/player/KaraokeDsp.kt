package com.wfsproject.wetubestream.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Karaoke / vocal processing.
 *
 * soft / remove / vocals are SPECTRAL centre gating (STFT, sqrt-Hann, 75% overlap):
 * per bin, `phi = (|M|^2 - |S|^2) / (|M|^2 + |S|^2)` says how centre-panned (phase-coherent) the
 * bin is; `gate = clip((phi - 0.8) / 0.15)`. Only bins that are both centred AND inside the vocal
 * band (BAND_LO_HZ..BAND_HI_HZ, soft edges) lose mid energy, so bass/kick, off-centre guitars,
 * wide strings and cymbals survive and the result sounds like the original minus the singer.
 * - soft: depth [SOFT_AMOUNT] x strength; remove: depth = strength.
 * - vocals isolates the centre vocal band (gain on mid `(1-s) + s*band*gate`, side `1-s`).
 * - Mono safeguard: a mono-ish source (side energy tiny) would lose all in-band music, so the
 *   depth is capped at [MONO_CAP] (-12 dB) until side energy shows up. Not applied to vocals.
 * - Latency is FFT size - 1 samples (about 21 ms at 48 kHz). mode off / strength 0 bypasses the
 *   FFT completely (exact passthrough, no latency); wet/dry is crossfaded when toggling.
 *
 * "classic" stays a time-domain phase cancel (L-R): strongest removal; the low-passed mono sum
 * (<= [CLASSIC_BASS_HZ], LR4) is added back so kick/bass survive. Mono-ish sources are limited.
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

    // ---- STFT state (no allocation after construction) ----
    private val n = if (sr <= 24_000) 512 else 1_024
    private val mask = n - 1
    private val hop = n / 4
    private val half = n / 2
    private val win = FloatArray(n) { sin(PI * it / n).toFloat() } // sqrt of periodic Hann
    private val rev = IntArray(n).also { r ->
        val bits = Integer.numberOfTrailingZeros(n)
        for (i in 0 until n) r[i] = Integer.reverse(i) ushr (32 - bits)
    }
    private val cosT = FloatArray(half) { cos(2.0 * PI * it / n).toFloat() }
    private val sinT = FloatArray(half) { sin(2.0 * PI * it / n).toFloat() }
    private val band = FloatArray(half + 1) { k ->
        val f = k.toDouble() * sr / n
        (clip01((f - BAND_LO_HZ) / BAND_LO_SOFT_HZ) * clip01((BAND_HI_HZ - f) / BAND_HI_SOFT_HZ)).toFloat()
    }
    private val gSm = FloatArray(half + 1)
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val inL = FloatArray(n)
    private val inR = FloatArray(n)
    private val accL = FloatArray(n)
    private val accR = FloatArray(n)
    private var pos = 0
    private var hopCnt = 0
    private var accDirty = false
    private var wet = 0f
    private var capSm = MONO_CAP
    private var specMode = KaraokeAudioProcessor.MODE_REMOVE
    private var specK = 0f

    // ---- classic (time domain) state ----
    private val bassLp1 = Biquad.lowpass(sr, CLASSIC_BASS_HZ)
    private val bassLp2 = Biquad.lowpass(sr, CLASSIC_BASS_HZ)
    private var k1 = 0f
    private var stereoFactor = 1f
    private var energyMid = 0f
    private var energySide = 0f

    private val gainCoef = onePole(GAIN_SMOOTH_MS)
    private val stereoCoef = onePole(STEREO_SMOOTH_MS)
    private val energyCoef = onePole(ENERGY_SMOOTH_MS)
    private val wetCoef = onePole(WET_SMOOTH_MS)

    fun setParams(newMode: String?, newStrength: Float) {
        mode = KaraokeAudioProcessor.normalizeMode(newMode)
        strength = if (newStrength.isFinite()) newStrength.coerceIn(0f, 1f) else 1f
    }

    fun reset() {
        bassLp1.reset()
        bassLp2.reset()
        k1 = 0f
        stereoFactor = 1f
        energyMid = 0f
        energySide = 0f
        inL.fill(0f); inR.fill(0f); accL.fill(0f); accR.fill(0f); gSm.fill(0f)
        pos = 0
        hopCnt = 0
        accDirty = false
        wet = 0f
        capSm = MONO_CAP
        outL = 0f
        outR = 0f
    }

    fun process(l: Float, r: Float) {
        inL[pos] = l
        inR[pos] = r
        pos = (pos + 1) and mask

        val m = mode
        val s = strength
        val kTarget = when (m) {
            KaraokeAudioProcessor.MODE_SOFT -> SOFT_AMOUNT * s
            KaraokeAudioProcessor.MODE_REMOVE, KaraokeAudioProcessor.MODE_VOCALS -> s
            else -> 0f
        }
        val wetTarget = if (kTarget > 0f) 1f else 0f
        val classicTarget = if (m == KaraokeAudioProcessor.MODE_CLASSIC) s else 0f
        if (wetTarget > 0f) {
            specMode = m
            specK = kTarget
        }

        var bl = l
        var br = r
        if (classicTarget > 0f || k1 > EPS) {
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
            k1 += gainCoef * (classicTarget * limit - k1)
            val bass = bassLp2.run(bassLp1.run(mid.toDouble())).toFloat()
            val proc = 2f * side + bass
            bl = softClip((1f - k1) * l + k1 * proc)
            br = softClip((1f - k1) * r + k1 * proc)
        } else {
            k1 = 0f
        }

        wet += wetCoef * (wetTarget - wet)
        if (wetTarget <= 0f && wet < EPS) {
            wet = 0f
            if (accDirty) {
                accL.fill(0f)
                accR.fill(0f)
                accDirty = false
            }
            outL = bl
            outR = br
            return
        }

        if (++hopCnt >= hop) {
            hopCnt = 0
            frame(specMode, specK)
            accDirty = true
        }
        val yl = accL[pos]
        val yr = accR[pos]
        accL[pos] = 0f
        accR[pos] = 0f
        outL = softClip(bl + wet * (yl - bl))
        outR = softClip(br + wet * (yr - br))
    }

    /** Process the newest [n] input samples and overlap-add the result into the accumulators. */
    private fun frame(m: String, k: Float) {
        for (j in 0 until n) {
            val idx = (pos + j) and mask // pos = oldest sample of the ring
            val w = win[j]
            re[j] = inL[idx] * w
            im[j] = inR[idx] * w
        }
        fft(re, im)

        val vocals = m == KaraokeAudioProcessor.MODE_VOCALS
        val kk = if (vocals) k else min(k, capSm)
        var midE = 0f
        var sideE = 0f
        for (b in 1 until half) {
            val bw = band[b]
            if (!vocals && bw <= 0f) continue
            val zr = re[b]
            val zi = im[b]
            val yr = re[n - b]
            val yi = im[n - b]
            val lr = 0.5f * (zr + yr)
            val li = 0.5f * (zi - yi)
            val rr = 0.5f * (zi + yi)
            val ri = 0.5f * (yr - zr)
            val mr = 0.5f * (lr + rr)
            val mi = 0.5f * (li + ri)
            val sr2 = 0.5f * (lr - rr)
            val si = 0.5f * (li - ri)
            val me = mr * mr + mi * mi
            val se = sr2 * sr2 + si * si
            var g = 0f
            if (bw > 0f) {
                midE += me
                sideE += se
                val phi = (me - se) / (me + se + 1e-12f)
                val gate = ((phi - GATE_LO) / GATE_RANGE).coerceIn(0f, 1f)
                g = gSm[b] + GATE_SMOOTH * (gate - gSm[b])
                gSm[b] = g
            }
            val a: Float
            val c: Float
            if (vocals) {
                a = (1f - kk) + kk * bw * g
                c = 1f - kk
            } else {
                a = 1f - kk * bw * g
                c = 1f
            }
            val ol = a * mr + c * sr2
            val oli = a * mi + c * si
            val or2 = a * mr - c * sr2
            val ori = a * mi - c * si
            re[b] = ol - ori
            im[b] = oli + or2
            re[n - b] = ol + ori
            im[n - b] = or2 - oli
        }
        if (vocals) {
            val c = 1f - kk
            re[0] *= c; im[0] *= c; re[half] *= c; im[half] *= c
        }
        if (midE > SILENCE_ENERGY) {
            val t = ((sideE / midE - MONO_RATIO) / (STEREO_RATIO - MONO_RATIO)).coerceIn(0f, 1f)
            capSm += CAP_SMOOTH * ((MONO_CAP + (1f - MONO_CAP) * t) - capSm)
        }

        fft(im, re) // inverse via swapped arguments: l' = re/n, r' = im/n
        val scale = 0.5f / n
        for (j in 0 until n) {
            val idx = (pos + j) and mask
            val w = win[j] * scale
            accL[idx] += re[j] * w
            accR[idx] += im[j] * w
        }
    }

    /** In-place forward radix-2 FFT of (a + i b). */
    private fun fft(a: FloatArray, b: FloatArray) {
        for (i in 0 until n) {
            val j = rev[i]
            if (j > i) {
                val ta = a[i]; a[i] = a[j]; a[j] = ta
                val tb = b[i]; b[i] = b[j]; b[j] = tb
            }
        }
        var len = 2
        while (len <= n) {
            val h = len shr 1
            val step = n / len
            var i = 0
            while (i < n) {
                var t = 0
                for (j in i until i + h) {
                    val wr = cosT[t]
                    val wi = -sinT[t]
                    val xr = a[j + h] * wr - b[j + h] * wi
                    val xi = a[j + h] * wi + b[j + h] * wr
                    a[j + h] = a[j] - xr
                    b[j + h] = b[j] - xi
                    a[j] += xr
                    b[j] += xi
                    t += step
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun onePole(ms: Float): Float =
        (1.0 - exp(-1.0 / (ms * 0.001 * sr))).toFloat()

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

            fun lowpass(sr: Int, hz: Float): Biquad {
                val f = hz.toDouble().coerceAtMost(sr * 0.4)
                val w0 = 2.0 * PI * f / sr
                val c = cos(w0)
                val alpha = sin(w0) / (2.0 * Q)
                val a0 = 1.0 + alpha
                val b0 = (1.0 - c) / 2.0
                return Biquad(b0 / a0, (1.0 - c) / a0, b0 / a0, -2.0 * c / a0, (1.0 - alpha) / a0)
            }
        }
    }

    companion object {
        const val BAND_LO_HZ = 200.0
        const val BAND_HI_HZ = 4_800.0
        private const val BAND_LO_SOFT_HZ = 60.0
        private const val BAND_HI_SOFT_HZ = 600.0
        const val SOFT_AMOUNT = 0.65f
        const val CLASSIC_BASS_HZ = 140f
        const val MONO_FLOOR = 0.4f
        const val MONO_CAP = 0.75f
        private const val GATE_LO = 0.8f
        private const val GATE_RANGE = 0.15f
        private const val GATE_SMOOTH = 0.5f
        private const val CAP_SMOOTH = 0.1f
        private const val MONO_RATIO = 0.001f
        private const val STEREO_RATIO = 0.02f
        private const val SILENCE_ENERGY = 1e-8f
        private const val GAIN_SMOOTH_MS = 25f
        private const val STEREO_SMOOTH_MS = 250f
        private const val ENERGY_SMOOTH_MS = 60f
        private const val WET_SMOOTH_MS = 30f
        private const val EPS = 1e-4f
        private const val KNEE = 0.9f

        private fun clip01(x: Double) = if (x < 0.0) 0.0 else if (x > 1.0) 1.0 else x

        internal fun softClip(x: Float): Float {
            val a = abs(x)
            if (a <= KNEE) return x
            val over = KNEE + (1f - KNEE) * tanh((a - KNEE) / (1f - KNEE))
            return if (x < 0f) -over else over
        }
    }
}
