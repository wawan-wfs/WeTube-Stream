package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.core.WatchStatsData
import com.wfsproject.wetubestream.core.WatchStatsMath
import com.wfsproject.wetubestream.ui.fx.AccentMath
import com.wfsproject.wetubestream.ui.screens.GestureMath
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchStatsGesturesAccentTest {
    // ---- gestures ----
    @Test fun seekRangeScalesAndClamps() {
        assertEquals(0L, GestureMath.seekRangeMs(0))
        assertEquals(30_000L, GestureMath.seekRangeMs(30_000)) // never more than the video
        assertEquals(150_000L, GestureMath.seekRangeMs(600_000))
        assertEquals(300_000L, GestureMath.seekRangeMs(10_000_000))
    }

    @Test fun seekTargetMapsDragAndClamps() {
        val d = 600_000L
        assertEquals(150_000L, GestureMath.seekTarget(0, 1000f, 1000f, d))
        assertEquals(225_000L, GestureMath.seekTarget(300_000, -500f, 1000f, d))
        assertEquals(0L, GestureMath.seekTarget(10_000, -5000f, 1000f, d))
        assertEquals(d, GestureMath.seekTarget(590_000, 5000f, 1000f, d))
        assertEquals(42L, GestureMath.seekTarget(42, 100f, 0f, d)) // no width: unchanged
        assertEquals(42L, GestureMath.seekTarget(42, 100f, 1000f, 0)) // no duration: unchanged
    }

    @Test fun brightnessAndVolumeMapping() {
        assertEquals(0.05f, GestureMath.brightness(0.1f, -1f), 1e-6f)
        assertEquals(1.0f, GestureMath.brightness(0.9f, 1f), 1e-6f)
        assertEquals(0.64f, GestureMath.brightness(0.5f, 0.1f), 1e-5f)
        assertEquals(3f, GestureMath.volumeSteps(0.2f, 10), 1e-5f)
        assertTrue(GestureMath.volumeSteps(-0.2f, 10) < 0f)
    }

    @Test fun timeFormatting() {
        assertEquals("0:00", GestureMath.formatTime(-5))
        assertEquals("1:05", GestureMath.formatTime(65_000))
        assertEquals("1:02:05", GestureMath.formatTime(3_725_000))
        assertEquals("+0:15", GestureMath.formatDelta(15_000))
        assertEquals("-1:00", GestureMath.formatDelta(-60_000))
    }

    // ---- watch stats ----
    private val today = 20_000L

    @Test fun addAccumulatesPerDayAndChannel() {
        var s = WatchStatsData()
        s = WatchStatsMath.add(s, today, "UCa", "A", 5_000)
        s = WatchStatsMath.add(s, today, "UCa", "A", 5_000)
        s = WatchStatsMath.add(s, today, "UCb", "B", 1_000)
        assertEquals(11_000L, s.d[today])
        assertEquals(10_000L, s.c[today]!!["UCa"])
        assertEquals("B", s.n["UCb"])
        assertEquals(s, WatchStatsMath.add(s, today, "UCa", "A", 0)) // zero delta ignored
    }

    @Test fun overlongChannelIdCountsTimeButNotChannel() {
        val s = WatchStatsMath.add(WatchStatsData(), today, "x".repeat(41), "N", 1_000)
        assertEquals(1_000L, s.d[today])
        assertTrue(s.c.isEmpty() && s.n.isEmpty())
    }

    @Test fun pruneDropsOldDaysAndOrphanNames() {
        var s = WatchStatsData()
        s = WatchStatsMath.add(s, today - 70, "UCold", "Old", 1_000)
        s = WatchStatsMath.add(s, today - 9, "UCmid", "Mid", 1_000)
        s = WatchStatsMath.add(s, today, "UCnew", "New", 1_000)
        assertTrue((today - 70) !in s.d) // pruned once a later day is recorded
        assertTrue((today - 9) in s.d) // total kept 60 days
        assertTrue((today - 9) !in s.c) // channel detail only 8 days
        assertEquals(setOf("UCnew"), s.n.keys)
    }

    @Test fun streakCountsBackFromTodayOrYesterday() {
        assertEquals(0, WatchStatsMath.streak(emptySet(), today))
        assertEquals(3, WatchStatsMath.streak(setOf(today, today - 1, today - 2, today - 4), today))
        assertEquals(2, WatchStatsMath.streak(setOf(today - 1, today - 2), today)) // nothing yet today
        assertEquals(0, WatchStatsMath.streak(setOf(today - 2), today))
    }

    @Test fun summaryWeekTopAndPerDay() {
        var s = WatchStatsData()
        // chronological, as in real use: each add prunes relative to its own day
        s = WatchStatsMath.add(s, today - 7, "UCd", "D", 999_999) // outside the 7-day window
        s = WatchStatsMath.add(s, today - 6, "UCc", "C", 60_000)
        s = WatchStatsMath.add(s, today - 1, "UCb", "B", 900_000)
        s = WatchStatsMath.add(s, today - 1, "UCa", "A", 100_000)
        s = WatchStatsMath.add(s, today, "UCa", "A", 600_000)
        val sum = WatchStatsMath.summarize(s, today)
        assertEquals(1_660_000L, sum.weekMs)
        assertEquals(7, sum.perDayMs.size)
        assertEquals(600_000L, sum.perDayMs.last())
        assertEquals(60_000L, sum.perDayMs.first())
        assertEquals(listOf("UCb", "UCa", "UCc"), sum.top.map { it.first })
        assertEquals("B", sum.top.first().second)
        assertEquals(2, sum.streak)
    }

    @Test fun durationFormat() {
        assertEquals("0m", WatchStatsMath.formatDuration(-1))
        assertEquals("59m", WatchStatsMath.formatDuration(59 * 60_000L))
        assertEquals("1h 5m", WatchStatsMath.formatDuration(65 * 60_000L))
    }

    @Test fun epochDayRespectsTimezoneOffset() {
        val ms = 23L * 3_600_000 // 23:00 UTC on day 0
        assertEquals(0L, WatchStatsMath.epochDay(ms, 0))
        assertEquals(1L, WatchStatsMath.epochDay(ms, 2 * 3_600_000L)) // UTC+2 is already day 1
        assertEquals(-1L, WatchStatsMath.epochDay(0, -3_600_000L))
    }

    @Test fun serializationRoundTripAndBackupSizeCap() {
        val json = Json { ignoreUnknownKeys = true }
        var s = WatchStatsData()
        for (day in 0 until 60) for (ch in 0 until 25) {
            s = WatchStatsMath.add(s, today - 59 + day, "UC" + "x".repeat(22) + "%02d".format(ch), "Channel number $ch with a long name", 1_000L * (ch + 1))
        }
        val text = json.encodeToString(WatchStatsData.serializer(), s)
        assertTrue("backup string limit is 16KB, was ${text.length}", text.length <= 16 * 1024)
        assertEquals(s, json.decodeFromString(WatchStatsData.serializer(), text))
        assertEquals(WatchStatsData(), json.decodeFromString(WatchStatsData.serializer(), "{}"))
    }

    // ---- dynamic accent ----
    private fun argb(r: Int, g: Int, b: Int, a: Int = 255) = (a shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun dominantPicksSaturatedColourOverGreyAndExtremes() {
        val px = IntArray(100) { argb(200, 30, 30) } + IntArray(50) { argb(128, 128, 128) } +
            IntArray(50) { argb(0, 0, 0) } + IntArray(50) { argb(255, 255, 255) } + IntArray(20) { argb(0, 255, 0, a = 10) }
        val c = AccentMath.dominant(px)
        assertNotNull(c)
        val r = (c!! shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        assertTrue("expected red-ish, was r=$r g=$g", r > 180 && g < 60)
    }

    @Test fun dominantIsNullForGreyscaleOrEmpty() {
        assertNull(AccentMath.dominant(IntArray(0)))
        assertNull(AccentMath.dominant(IntArray(64) { argb(120, 120, 120) }))
        assertNull(AccentMath.dominant(IntArray(64) { argb(0, 0, 0) }))
    }
}
