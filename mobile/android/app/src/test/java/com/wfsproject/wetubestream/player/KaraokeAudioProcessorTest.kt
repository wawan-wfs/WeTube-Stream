package com.wfsproject.wetubestream.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class KaraokeAudioProcessorTest {

    private val sr = 48_000

    private class Tone(val hz: Int, val left: Double, val right: Double)

    /** Runs 2 s of the tone mix through the DSP; returns (inputL, outputL) of the last second. */
    private fun run(
        tones: List<Tone>,
        mode: String,
        strength: Float = 1f
    ): Pair<DoubleArray, DoubleArray> {
        val dsp = KaraokeDsp(sr)
        dsp.setParams(mode, strength)
        val total = sr * 2
        val inL = DoubleArray(sr)
        val outL = DoubleArray(sr)
        for (i in 0 until total) {
            var l = 0.0
            var r = 0.0
            for (t in tones) {
                val s = sin(2.0 * PI * t.hz * i / sr)
                l += s * t.left
                r += s * t.right
            }
            dsp.process(l.toFloat(), r.toFloat())
            if (i >= sr) {
                inL[i - sr] = l
                outL[i - sr] = dsp.outL.toDouble()
            }
        }
        return inL to outL
    }

    /** Amplitude of an integer-Hz component over a window holding whole cycles. */
    private fun amp(x: DoubleArray, hz: Int): Double {
        var re = 0.0
        var im = 0.0
        for (n in x.indices) {
            val w = 2.0 * PI * hz * n / sr
            re += x[n] * cos(w)
            im -= x[n] * sin(w)
        }
        return 2.0 * sqrt(re * re + im * im) / x.size
    }

    private fun deltaDb(inp: DoubleArray, out: DoubleArray, hz: Int): Double =
        20.0 * log10(amp(out, hz) / amp(inp, hz))

    private val stereoMix = listOf(
        Tone(1000, 0.20, 0.20), // centered vocal
        Tone(2500, 0.15, -0.15), // hard side-panned instrument inside the vocal band
        Tone(60, 0.20, 0.20), // centered bass / kick
        Tone(8000, 0.10, 0.10) // centered cymbals / air
    )

    @Test
    fun removeModeCutsCenterVocalBandButKeepsMusic() {
        val (inp, out) = run(stereoMix, KaraokeAudioProcessor.MODE_REMOVE)
        val vocal = deltaDb(inp, out, 1000)
        assertTrue("vocal tone must drop >= 12 dB, got $vocal", vocal <= -12.0)
        assertEquals("side instrument", 0.0, deltaDb(inp, out, 2500), 0.5)
        assertEquals("60 Hz bass", 0.0, deltaDb(inp, out, 60), 1.0)
        assertEquals("8 kHz", 0.0, deltaDb(inp, out, 8000), 1.5)
    }

    @Test
    fun removeCutsBothVocalHarmonicsDeeply() {
        val mix = listOf(
            Tone(1000, 0.15, 0.15), Tone(2000, 0.10, 0.10), // centred vocal + harmonic
            Tone(80, 0.20, 0.20), Tone(3000, 0.15, -0.15) // bass, wide instrument
        )
        val (inp, out) = run(mix, KaraokeAudioProcessor.MODE_REMOVE)
        assertTrue("1k must drop >= 20 dB, got ${deltaDb(inp, out, 1000)}", deltaDb(inp, out, 1000) <= -20.0)
        assertTrue("2k must drop >= 20 dB, got ${deltaDb(inp, out, 2000)}", deltaDb(inp, out, 2000) <= -20.0)
        assertEquals("80 Hz bass", 0.0, deltaDb(inp, out, 80), 1.0)
        assertEquals("wide instrument", 0.0, deltaDb(inp, out, 3000), 0.5)
    }

    @Test
    fun slightlyOffCenterVocalIsStillReduced() {
        val mix = listOf(Tone(1000, 0.17, 0.20), Tone(2500, 0.15, -0.15))
        val (inp, out) = run(mix, KaraokeAudioProcessor.MODE_REMOVE)
        assertTrue("off-centre vocal must drop >= 8 dB, got ${deltaDb(inp, out, 1000)}", deltaDb(inp, out, 1000) <= -8.0)
        assertEquals("wide instrument", 0.0, deltaDb(inp, out, 2500), 0.5)
    }

    @Test
    fun togglingOffReturnsToBypassAndNoLatency() {
        val dsp = KaraokeDsp(sr)
        dsp.setParams(KaraokeAudioProcessor.MODE_REMOVE, 1f)
        repeat(sr / 2) { dsp.process(sin(it * 0.05).toFloat() * 0.5f, 0.3f) }
        dsp.setParams(KaraokeAudioProcessor.MODE_OFF, 1f)
        repeat(sr) { dsp.process(0.1f, 0.2f) }
        dsp.process(0.7f, -0.4f)
        assertEquals(0.7f, dsp.outL, 0f)
        assertEquals(-0.4f, dsp.outR, 0f)
    }

    @Test
    fun softModeIsGentlerThanRemoveAndStrengthScales() {
        fun vocalDb(mode: String, strength: Float): Double {
            val (inp, out) = run(stereoMix, mode, strength)
            return deltaDb(inp, out, 1000)
        }
        val soft = vocalDb(KaraokeAudioProcessor.MODE_SOFT, 1f)
        val half = vocalDb(KaraokeAudioProcessor.MODE_REMOVE, 0.5f)
        val full = vocalDb(KaraokeAudioProcessor.MODE_REMOVE, 1f)
        assertTrue("soft should reduce >= 6 dB, got $soft", soft <= -6.0)
        assertTrue("soft ($soft) must be gentler than remove ($full)", soft > full)
        assertTrue("half strength ($half) between soft and full ($full)", half > full && half < -3.0)
    }

    @Test
    fun monoSourceKeepsMusicInsteadOfSilencing() {
        val mono = listOf(Tone(1000, 0.2, 0.2), Tone(60, 0.2, 0.2), Tone(8000, 0.1, 0.1))
        val (inp, out) = run(mono, KaraokeAudioProcessor.MODE_REMOVE)
        val vocalBand = deltaDb(inp, out, 1000)
        assertTrue("mono fallback must stay audible (> -13 dB), got $vocalBand", vocalBand > -13.0)
        assertTrue("mono fallback should still duck (< -3 dB), got $vocalBand", vocalBand < -3.0)
        assertEquals(0.0, deltaDb(inp, out, 60), 1.0)
        assertEquals(0.0, deltaDb(inp, out, 8000), 1.5)
    }

    @Test
    fun offAndZeroStrengthAreExactPassthrough() {
        val samples = listOf(-0.85f to 0.42f, 0.123f to -0.99f, 0.0f to 0.5f)
        for ((mode, strength) in listOf(
            KaraokeAudioProcessor.MODE_OFF to 1f,
            KaraokeAudioProcessor.MODE_REMOVE to 0f
        )) {
            val dsp = KaraokeDsp(sr)
            dsp.setParams(mode, strength)
            for ((l, r) in samples) {
                dsp.process(l, r)
                assertEquals(l, dsp.outL, 0f)
                assertEquals(r, dsp.outR, 0f)
            }
        }
    }

    @Test
    fun outputNeverExceedsFullScale() {
        val dsp = KaraokeDsp(sr)
        dsp.setParams(KaraokeAudioProcessor.MODE_REMOVE, 1f)
        var seed = 12345L
        var peak = 0f
        repeat(sr) { i ->
            seed = seed * 6364136223846793005L + 1442695040888963407L
            val noise = ((seed ushr 33).toDouble() / (1L shl 31).toDouble() * 2.0 - 1.0).toFloat()
            val l = if (i % 2 == 0) 1f else noise
            val r = if (i % 3 == 0) -1f else noise
            dsp.process(l, r)
            peak = maxOf(peak, abs(dsp.outL), abs(dsp.outR))
        }
        assertTrue("peak=$peak", peak <= 1f)
    }

    private val classicMix = listOf(
        Tone(1000, 0.20, 0.20), // centered vocal
        Tone(3000, 0.20, 0.0), // left-only instrument
        Tone(80, 0.20, 0.20) // centered bass
    )

    @Test
    fun classicModeKillsCenterVocalButKeepsBassAndSideInstrument() {
        val (inp, out) = run(classicMix, KaraokeAudioProcessor.MODE_CLASSIC)
        assertTrue("vocal must drop >= 20 dB, got ${deltaDb(inp, out, 1000)}", deltaDb(inp, out, 1000) <= -20.0)
        assertEquals("bass", 0.0, deltaDb(inp, out, 80), 3.0)
        assertEquals("side instrument", 0.0, deltaDb(inp, out, 3000), 3.0)
    }

    @Test
    fun vocalsModeKeepsCenterVocalAndDropsRest() {
        val mix = listOf(Tone(1000, 0.20, 0.20), Tone(2500, 0.15, -0.15), Tone(80, 0.20, 0.20))
        val (inp, out) = run(mix, KaraokeAudioProcessor.MODE_VOCALS)
        assertEquals("vocal", 0.0, deltaDb(inp, out, 1000), 1.5)
        assertTrue("side tone must drop >= 15 dB", deltaDb(inp, out, 2500) <= -15.0)
        assertTrue("bass must drop >= 15 dB", deltaDb(inp, out, 80) <= -15.0)
    }

    @Test
    fun classicAndVocalsZeroStrengthIsIdentityAndNeverNaN() {
        for (mode in listOf(KaraokeAudioProcessor.MODE_CLASSIC, KaraokeAudioProcessor.MODE_VOCALS)) {
            val dsp = KaraokeDsp(sr)
            dsp.setParams(mode, 0f)
            for ((l, r) in listOf(-0.85f to 0.42f, 0.123f to -0.99f, 0.0f to 0.5f)) {
                dsp.process(l, r)
                assertEquals(l, dsp.outL, 0f)
                assertEquals(r, dsp.outR, 0f)
            }
            dsp.setParams(mode, 1f)
            repeat(sr) { i ->
                dsp.process(sin(i * 0.01).toFloat(), if (i % 7 == 0) 1f else -0.3f)
                assertTrue(dsp.outL.isFinite() && dsp.outR.isFinite())
                assertTrue(abs(dsp.outL) <= 1f && abs(dsp.outR) <= 1f)
            }
        }
    }

    @Test
    fun classicOnMonoSourceStaysAudible() {
        val mono = listOf(Tone(1000, 0.2, 0.2), Tone(80, 0.2, 0.2))
        val (inp, out) = run(mono, KaraokeAudioProcessor.MODE_CLASSIC)
        assertTrue("mono must not vanish, got ${deltaDb(inp, out, 1000)}", deltaDb(inp, out, 1000) > -12.0)
    }

    @Test
    fun normalizeModeHandlesInvalidValues() {
        assertEquals("classic", KaraokeAudioProcessor.normalizeMode("Classic"))
        assertEquals("vocals", KaraokeAudioProcessor.normalizeMode(" vocals "))
        assertEquals("off", KaraokeAudioProcessor.normalizeMode(null))
        assertEquals("off", KaraokeAudioProcessor.normalizeMode(""))
        assertEquals("off", KaraokeAudioProcessor.normalizeMode("invalid"))
        assertEquals("soft", KaraokeAudioProcessor.normalizeMode(" SOFT "))
        assertEquals("remove", KaraokeAudioProcessor.normalizeMode("Remove"))
    }
}
