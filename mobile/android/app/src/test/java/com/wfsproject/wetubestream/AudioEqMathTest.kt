package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.player.AudioEqMath
import com.wfsproject.wetubestream.player.AudioMixerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioEqMathTest {
    @Test
    fun mixerState_normalizedClampsAndPadsCleanly() {
        val raw = AudioMixerState(
            preset = "unknown",
            boostMb = 2500,
            stableVolume = true,
            bands = listOf(-25f, Float.NaN, 5f, 18f),
            preampDb = -19f,
            bassDb = 16f,
            trebleDb = Float.POSITIVE_INFINITY,
            pitchSemitones = 20f,
            surround = 140,
            reverb = "cave"
        )
        val norm = raw.normalized()
        assertEquals("flat", norm.preset)
        assertEquals(1000, norm.boostMb)
        assertEquals(AudioEqMath.BAND_COUNT, norm.bands.size)
        assertEquals(-12f, norm.bands[0], 0.001f)
        assertEquals(0f, norm.bands[1], 0.001f)
        assertEquals(5f, norm.bands[2], 0.001f)
        assertEquals(12f, norm.bands[3], 0.001f)
        assertEquals(0f, norm.bands[9], 0.001f)
        assertEquals(-12f, norm.preampDb, 0.001f)
        assertEquals(12f, norm.bassDb, 0.001f)
        assertEquals(0f, norm.trebleDb, 0.001f)
        assertEquals(12f, norm.pitchSemitones, 0.001f)
        assertEquals(100, norm.surround)
        assertEquals("none", norm.reverb)
        assertTrue(norm.hasActiveDsp())
    }

    @Test
    fun effectiveBandGainsDb_blendsCustomBandsWithBassAndTrebleShelves() {
        val flat = AudioEqMath.effectiveBandGainsDb(AudioMixerState(preset = "flat"))
        assertEquals(AudioEqMath.BAND_COUNT, flat.size)
        assertTrue(flat.all { it == 0f })

        val custom = AudioMixerState(
            preset = "custom",
            bands = listOf(8f, 0f, 0f, 0f, 2f, 0f, 0f, 0f, 0f, -3f),
            bassDb = 8f,
            trebleDb = 6f
        )
        val gains = AudioEqMath.effectiveBandGainsDb(custom)
        // 31 Hz = 8 + 8 * 1.0 -> clamped to +12 dB
        assertEquals(12f, gains[0], 0.001f)
        // 62 Hz = 0 + 8 * 0.72 = 5.76 dB
        assertEquals(5.76f, gains[1], 0.01f)
        // 500 Hz unaffected by bass/treble shelves
        assertEquals(2f, gains[4], 0.001f)
        // 16 kHz = -3 + 6 * 1.0 = +3 dB
        assertEquals(3f, gains[9], 0.001f)
        assertFalse(AudioMixerState(preset = "flat", boostMb = 0, stableVolume = false).hasActiveDsp())
    }

    @Test
    fun sampleCurveAtHz_interpolatesLogarithmicallyAndClampsEnds() {
        val gains = floatArrayOf(-6f, 0f, 6f, 0f, 0f, 0f, 0f, 0f, 0f, 4f)
        assertEquals(-6f, AudioEqMath.sampleCurveAtHz(gains, 10f), 0.001f)
        assertEquals(-6f, AudioEqMath.sampleCurveAtHz(gains, 31f), 0.001f)
        // Exact midpoint between 62 Hz (0 dB) and 125 Hz (6 dB) in log2 frequency is ~88 Hz -> ~3 dB
        val mid = AudioEqMath.sampleCurveAtHz(gains, 88.03f)
        assertEquals(3f, mid, 0.1f)
        assertEquals(4f, AudioEqMath.sampleCurveAtHz(gains, 22000f), 0.001f)
    }

    @Test
    fun curvePresets_areWellFormedUniqueAndIdentifiable() {
        val ids = AudioEqMath.CURVE_PRESETS.map { it.first }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.size >= 14)
        for ((id, bands) in AudioEqMath.CURVE_PRESETS) {
            assertEquals(id, AudioEqMath.BAND_COUNT, bands.size)
            assertTrue(id, bands.all { it in -12f..12f })
            assertEquals(id, AudioEqMath.curveIdFor(bands))
        }
        assertEquals(null, AudioEqMath.curveIdFor(List(AudioEqMath.BAND_COUNT) { 11f }))
    }

    @Test
    fun headroomDb_onlyForBoostedCurvesAndCapped() {
        assertEquals(0f, AudioEqMath.headroomDb(FloatArray(10)), 0.001f)
        assertEquals(0f, AudioEqMath.headroomDb(FloatArray(10) { -3f }), 0.001f)
        assertEquals(-3f, AudioEqMath.headroomDb(floatArrayOf(6f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)), 0.001f)
        assertEquals(-6f, AudioEqMath.headroomDb(FloatArray(10) { 12f }), 0.001f)
    }

    @Test
    fun averageCurveDb_mapsWideDeviceBandsOntoTenBands() {
        val gains = floatArrayOf(6f, 6f, 0f, 0f, 0f, 0f, 0f, 0f, -6f, -6f)
        assertEquals(6f, AudioEqMath.averageCurveDb(gains, 20f, 50f), 0.05f)
        assertEquals(0f, AudioEqMath.averageCurveDb(gains, 300f, 3000f), 0.05f)
        assertEquals(-6f, AudioEqMath.averageCurveDb(gains, 10000f, 20000f), 0.05f)
        // A wide span straddling the 62 Hz -> 125 Hz slope lies strictly between the two.
        val wide = AudioEqMath.averageCurveDb(gains, 62f, 125f)
        assertTrue("wide=$wide", wide > 0f && wide < 6f)
        assertEquals(6f, AudioEqMath.averageCurveDb(gains, 40f, 40f), 0.001f)
    }

    @Test
    fun semitonesToPitchFactor_mapsOctavesAndClamps() {
        assertEquals(1.0f, AudioEqMath.semitonesToPitchFactor(0f), 0.001f)
        assertEquals(2.0f, AudioEqMath.semitonesToPitchFactor(12f), 0.001f)
        assertEquals(2.0f, AudioEqMath.semitonesToPitchFactor(18f), 0.001f)
        assertEquals(0.5f, AudioEqMath.semitonesToPitchFactor(-12f), 0.001f)
        assertEquals(0.5f, AudioEqMath.semitonesToPitchFactor(-24f), 0.001f)
        assertEquals(1.05946f, AudioEqMath.semitonesToPitchFactor(1f), 0.001f)
    }
}
