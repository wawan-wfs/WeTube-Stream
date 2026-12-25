package com.wfsproject.wetubestream.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EqCurvesAndTonesTest {
    @Test
    fun curveTable_hasAtLeast30CurvesWithTenBoundedGainsAndUniqueIds() {
        val curves = AudioEqMath.CURVE_PRESETS
        assertTrue("only ${curves.size} curves", curves.size >= 30)
        assertEquals(curves.size, curves.map { it.first }.toSet().size)
        for ((id, bands) in curves) {
            assertEquals(id, 10, bands.size)
            assertTrue(id, bands.all { it in -12f..12f })
            assertEquals(id, id, AudioEqMath.curveIdFor(bands))
        }
    }

    @Test
    fun curveGroups_coverEveryNonFlatCurveExactlyOnce() {
        val grouped = AudioEqMath.CURVE_GROUPS.flatMap { it.second }
        val expected = AudioEqMath.CURVE_PRESETS.map { it.first }.filter { it != "flat" }
        assertEquals(expected.sorted(), grouped.sorted())
        assertEquals(grouped.size, grouped.toSet().size)
    }

    @Test
    fun headroom_neverExceedsSixDbForAnyCurve() {
        for ((id, bands) in AudioEqMath.CURVE_PRESETS) {
            val h = AudioEqMath.headroomDb(bands.toFloatArray())
            assertTrue(id, h <= 0f && h >= -6f)
            if (bands.max() > 0.05f) assertTrue(id, h < 0f)
        }
    }

    @Test
    fun toneKnobs_zeroIsNeutralAndWeightsSitInTheirBand() {
        val flat = AudioMixerState(preset = "custom")
        assertTrue(AudioEqMath.toneGainsDb(flat).all { it == 0f })

        val lowMid = AudioEqMath.toneGainsDb(flat.copy(lowMidDb = 6f))
        assertEquals(6f, lowMid[4], 0.001f) // 500 Hz
        assertTrue(lowMid[3] > 3f) // 250 Hz
        assertEquals(0f, lowMid[0], 0.001f)
        assertEquals(0f, lowMid[9], 0.001f)

        val mid = AudioEqMath.toneGainsDb(flat.copy(midDb = -6f))
        assertEquals(-6f, mid[5], 0.001f) // 1 kHz
        assertEquals(0f, mid[9], 0.001f)

        val presence = AudioEqMath.toneGainsDb(flat.copy(presenceDb = 4f))
        assertEquals(4f, presence[6], 0.001f)
        assertEquals(4f, presence[7], 0.001f)
        assertEquals(0f, presence[0], 0.001f)

        val clarity = AudioEqMath.toneGainsDb(flat.copy(clarityDb = 5f))
        assertEquals(5f, clarity[8], 0.001f)
        val warmth = AudioEqMath.toneGainsDb(flat.copy(warmthDb = 5f))
        assertEquals(5f, warmth[3], 0.001f)
    }

    @Test
    fun effectiveGains_addToneToBandsAndClampAtTwelve() {
        val s = AudioMixerState(
            preset = "custom",
            bands = List(10) { if (it == 5) 10f else 0f },
            midDb = 6f
        )
        val eff = AudioEqMath.effectiveBandGainsDb(s)
        assertEquals(12f, eff[5], 0.001f) // 10 + 6 clamped
        assertEquals(0f, eff[0], 0.001f)
        // tone knobs have no effect outside the custom preset
        assertTrue(AudioEqMath.effectiveBandGainsDb(AudioMixerState(preset = "flat", midDb = 6f)).all { it == 0f })
    }

    @Test
    fun normalized_clampsToneKnobsAndRejectsNaN() {
        val n = AudioMixerState(lowMidDb = 99f, midDb = Float.NaN, presenceDb = -99f, warmthDb = 3f, clarityDb = Float.POSITIVE_INFINITY)
            .normalized()
        assertEquals(12f, n.lowMidDb, 0f)
        assertEquals(0f, n.midDb, 0f)
        assertEquals(-12f, n.presenceDb, 0f)
        assertEquals(3f, n.warmthDb, 0f)
        assertEquals(0f, n.clarityDb, 0f)
    }

    @Test
    fun toneAdjustments_detectedAndCleared() {
        assertFalse(AudioMixerState().hasToneAdjustments())
        val s = AudioMixerState(bassDb = 2f, clarityDb = -1f)
        assertTrue(s.hasToneAdjustments())
        assertFalse(s.withoutTone().hasToneAdjustments())
    }

    // --- user presets ---

    @Test
    fun userPreset_roundTripsThroughStateAndJson() {
        val state = AudioMixerState(
            preset = "custom",
            bands = AudioEqMath.CURVE_PRESETS.first { it.first == "rock" }.second,
            preampDb = -2f, bassDb = 3f, midDb = 1.5f, presenceDb = -2f
        )
        val p = UserEqPresets.fromState("  My   Rock  ", state)
        assertEquals("My Rock", p.name)
        val list = UserEqPresets.add(emptyList(), p)!!
        val back = UserEqPresets.decode(UserEqPresets.encode(list))
        assertEquals(list, back)
        val applied = UserEqPresets.toState(back[0], AudioMixerState(boostMb = 300, surround = 40))
        assertEquals("custom", applied.preset)
        assertEquals(state.bands, applied.bands)
        assertEquals(3f, applied.bassDb, 0f)
        assertEquals(1.5f, applied.midDb, 0f)
        assertEquals(300, applied.boostMb) // non-EQ settings kept
        assertEquals(40, applied.surround)
    }

    @Test
    fun userPresets_sameNameReplacesAndLimitIsEnforced() {
        val base = UserEqPresets.fromState("a", AudioMixerState())
        var list = UserEqPresets.add(emptyList(), base)!!
        list = UserEqPresets.add(list, base.copy(name = "A", bassDb = 4f))!!
        assertEquals(1, list.size)
        assertEquals(4f, list[0].bassDb, 0f)

        var full = emptyList<UserEqPreset>()
        for (i in 1..UserEqPresets.MAX_PRESETS) full = UserEqPresets.add(full, base.copy(name = "p$i"))!!
        assertNull(UserEqPresets.add(full, base.copy(name = "one-too-many")))
        assertNotNull(UserEqPresets.add(full, base.copy(name = "P3"))) // replacing is still allowed
        assertNull(UserEqPresets.add(emptyList(), base.copy(name = "   ")))
        assertEquals(19, UserEqPresets.remove(full, "P1").size)
    }

    @Test
    fun userPresets_decodeIsTolerant() {
        assertTrue(UserEqPresets.decode(null).isEmpty())
        assertTrue(UserEqPresets.decode("not json").isEmpty())
        val raw = """[{"name":"ok","bands":[0,0,0,0,0,0,0,0,0,0]},{"name":"short","bands":[1,2]},{"name":" ","bands":[0,0,0,0,0,0,0,0,0,0]},{"name":"OK","bands":[0,0,0,0,0,0,0,0,0,0]},{"name":"x","bands":[0,0,0,0,0,0,0,0,0,0],"future":1}]"""
        val out = UserEqPresets.decode(raw)
        assertEquals(listOf("ok", "x"), out.map { it.name })
        assertTrue(abs(out[0].bassDb) < 1e-6f)
    }
}
