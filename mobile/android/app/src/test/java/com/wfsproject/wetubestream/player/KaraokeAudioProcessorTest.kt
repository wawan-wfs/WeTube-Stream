package com.wfsproject.wetubestream.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class KaraokeAudioProcessorTest {

    private fun runSineRms(
        freqHz: Double,
        sampleRate: Int,
        mode: String,
        leftAmp: Double,
        rightAmp: Double
    ): Pair<Double, Double> {
        val alpha = KaraokeAudioProcessor.computeLowPassAlpha(sampleRate)
        val state = KaraokeAudioProcessor.StereoFrameState()
        val totalSamples = sampleRate / 2
        val warmup = totalSamples / 4
        var inSq = 0.0
        var outSq = 0.0
        var count = 0

        for (i in 0 until totalSamples) {
            val s = sin(2.0 * PI * freqHz * i / sampleRate)
            val l = (s * leftAmp).toFloat()
            val r = (s * rightAmp).toFloat()
            KaraokeAudioProcessor.processFrameInPlace(l, r, mode, alpha, state)
            if (i >= warmup) {
                inSq += 0.5 * (l * l + r * r)
                outSq += 0.5 * (state.outL * state.outL + state.outR * state.outR)
                count++
            }
        }
        return sqrt(inSq / count) to sqrt(outSq / count)
    }

    @Test
    fun offModeIsExactPassthrough() {
        val samples = listOf(-0.85f to 0.42f, 0.123f to -0.99f, 0.0f to 0.5f)
        val state = KaraokeAudioProcessor.StereoFrameState(lp1 = 0.3f, lp2 = 0.2f)
        for ((l, r) in samples) {
            KaraokeAudioProcessor.processFrameInPlace(
                l = l,
                r = r,
                mode = KaraokeAudioProcessor.MODE_OFF,
                alpha = 0.02f,
                state = state
            )
            assertEquals(l, state.outL, 0.0f)
            assertEquals(r, state.outR, 0.0f)
            assertEquals(0.3f, state.lp1, 0.0f)
            assertEquals(0.2f, state.lp2, 0.0f)
        }
    }

    @Test
    fun centerVocalsAt1kHzAreAttenuatedInSoftAndRemoveModes() {
        val (inSoft, outSoft) = runSineRms(1000.0, 48_000, KaraokeAudioProcessor.MODE_SOFT, 0.7, 0.7)
        val softDb = 20.0 * log10(outSoft / inSoft)
        assertTrue("Expected soft mode 1kHz attenuation (< -9 dB), got $softDb dB", softDb < -9.0)

        val (inRem, outRem) = runSineRms(1000.0, 48_000, KaraokeAudioProcessor.MODE_REMOVE, 0.7, 0.7)
        val remDb = 20.0 * log10(outRem / inRem)
        assertTrue("Expected remove mode 1kHz attenuation (< -30 dB), got $remDb dB", remDb < -30.0)
    }

    @Test
    fun stereoSideInstrumentsArePreserved() {
        val (inRms, outRms) = runSineRms(1000.0, 48_000, KaraokeAudioProcessor.MODE_REMOVE, 0.5, -0.5)
        assertTrue("Expected stereo side signal preserved/boosted, in=$inRms out=$outRms", outRms >= inRms)
    }

    @Test
    fun centerBassAt60HzIsPreserved() {
        val (inSoft, outSoft) = runSineRms(60.0, 48_000, KaraokeAudioProcessor.MODE_SOFT, 0.7, 0.7)
        assertTrue("Expected 60Hz bass preserved in soft mode: in=$inSoft out=$outSoft", outSoft > inSoft * 0.80)

        val (inRem, outRem) = runSineRms(60.0, 48_000, KaraokeAudioProcessor.MODE_REMOVE, 0.7, 0.7)
        assertTrue("Expected 60Hz bass preserved in remove mode: in=$inRem out=$outRem", outRem > inRem * 0.88)
    }

    @Test
    fun extremeInputsClampWithinUnitRange() {
        val state = KaraokeAudioProcessor.StereoFrameState()
        KaraokeAudioProcessor.processFrameInPlace(
            l = 1.0f,
            r = -1.0f,
            mode = KaraokeAudioProcessor.MODE_REMOVE,
            alpha = 0.02f,
            state = state
        )
        assertTrue(state.outL in -1.0f..1.0f)
        assertTrue(state.outR in -1.0f..1.0f)
    }

    @Test
    fun normalizeModeHandlesInvalidValues() {
        assertEquals("off", KaraokeAudioProcessor.normalizeMode(null))
        assertEquals("off", KaraokeAudioProcessor.normalizeMode(""))
        assertEquals("off", KaraokeAudioProcessor.normalizeMode("invalid"))
        assertEquals("soft", KaraokeAudioProcessor.normalizeMode(" SOFT "))
        assertEquals("remove", KaraokeAudioProcessor.normalizeMode("Remove"))
    }
}
