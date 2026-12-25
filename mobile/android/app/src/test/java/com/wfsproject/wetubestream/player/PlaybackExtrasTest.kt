package com.wfsproject.wetubestream.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PlaybackExtrasTest {
    private val fade = 6_000L
    private val dur = 200_000L

    @Test fun fadeInStartsSilentAndReachesFull() {
        assertEquals(0f, FadeMath.gain(0, dur, fade, true), 1e-4f)
        assertEquals(1f, FadeMath.gain(fade, dur, fade, true), 1e-4f)
        assertEquals(1f, FadeMath.gain(100_000, dur, fade, true), 1e-4f)
    }

    @Test fun fadeOutOnlyWhenNextExists() {
        assertEquals(0f, FadeMath.gain(dur, dur, fade, true), 1e-4f)
        assertEquals(1f, FadeMath.gain(dur - 1_000, dur, fade, false), 1e-4f)
    }

    @Test fun gainIsMonotonicAcrossFades() {
        var prev = -1f
        for (p in 0L..fade step 250L) {
            val g = FadeMath.gain(p, dur, fade, true)
            assertTrue(g >= prev); prev = g
        }
        prev = 2f
        for (p in (dur - fade)..dur step 250L) {
            val g = FadeMath.gain(p, dur, fade, true)
            assertTrue(g <= prev); prev = g
        }
    }

    @Test fun equalPowerSumsToOne() {
        for (i in 0..20) {
            val t = i / 20f
            val p = FadeMath.inCurve(t).let { it * it } + FadeMath.outCurve(t).let { it * it }
            assertTrue(abs(p - 1f) < 1e-4f)
        }
    }

    @Test fun shortOrLiveTracksAreUntouched() {
        assertEquals(1f, FadeMath.gain(0, 10_000, fade, true), 0f)
        assertEquals(1f, FadeMath.gain(0, 0, fade, true), 0f)
        assertEquals(1f, FadeMath.gain(0, -1, fade, true), 0f)
    }

    @Test fun fadeSecsClamped() {
        assertEquals(FadeMath.MIN_FADE_SECS, FadeMath.clampSecs(-5))
        assertEquals(FadeMath.MAX_FADE_SECS, FadeMath.clampSecs(99))
        assertEquals(6, FadeMath.clampSecs(6))
    }

    @Test fun abRangeOrdersAndRejectsTinySpan() {
        assertEquals(10.0 to 20.0, AbLoopMath.range(20.0, 10.0))
        assertNull(AbLoopMath.range(10.0, 10.3))
        assertNotNull(AbLoopMath.range(10.0, 10.5))
        assertEquals(0.0 to 5.0, AbLoopMath.range(-3.0, 5.0))
    }

    @Test fun abWrapOnlyAtOrAfterB() {
        assertNull(AbLoopMath.wrapTargetMs(19_999, 10.0, 20.0))
        assertEquals(10_000L, AbLoopMath.wrapTargetMs(20_000, 10.0, 20.0))
        assertEquals(10_000L, AbLoopMath.wrapTargetMs(25_000, 10.0, 20.0))
        assertNull(AbLoopMath.wrapTargetMs(25_000, 10.0, null))
        assertNull(AbLoopMath.wrapTargetMs(25_000, null, 20.0))
    }
}
