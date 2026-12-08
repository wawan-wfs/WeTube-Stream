package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.downloads.LrcParser
import com.wfsproject.wetubestream.ui.DevicePosture
import com.wfsproject.wetubestream.ui.classifyPosture
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalLyricsAndPostureTest {
    @Test
    fun parsesLrcWithMetadataMultiTagsAndFractionalDigits() {
        val raw = """
            [ti:Test Song]
            [ar:Test Artist]
            [00:10.5][01:02.25]Chorus refrain
            [00:02.05]Opening line
            [00:15:40]Line with colon fraction
            [00:20]
        """.trimIndent()
        val lines = LrcParser.parse(raw)
        assertEquals(4, lines.size)
        assertEquals(2050L, lines[0].timeMs)
        assertEquals("Opening line", lines[0].text)
        assertEquals(10_500L, lines[1].timeMs)
        assertEquals("Chorus refrain", lines[1].text)
        assertEquals(15_400L, lines[2].timeMs)
        assertEquals(62_250L, lines[3].timeMs)

        assertEquals(-1, LrcParser.activeIndex(lines, 500L))
        assertEquals(0, LrcParser.activeIndex(lines, 2000L)) // 50ms lookahead
        assertEquals(1, LrcParser.activeIndex(lines, 12_000L))
        assertEquals(3, LrcParser.activeIndex(lines, 90_000L))
    }

    @Test
    fun parsesWebVttAndSrtCuesAndStripsMarkup() {
        val raw = """
            WEBVTT

            1
            00:00:01,500 --> 00:00:04,000
            <i>First</i> subtitle

            01:05.250 --> 01:08.000
            Second line
            continued
        """.trimIndent()
        val lines = LrcParser.parseVttOrSrt(raw)
        assertEquals(2, lines.size)
        assertEquals(1500L, lines[0].timeMs)
        assertEquals("First subtitle", lines[0].text)
        assertEquals(65_250L, lines[1].timeMs)
        assertEquals("Second line continued", lines[1].text)
    }

    @Test
    fun classifiesFoldablePosturesCorrectly() {
        val flat = classifyPosture(isHalfOpened = false, isHorizontal = true, hingeSizeDp = 24, topBoundPx = 800)
        assertEquals(DevicePosture.Normal, flat.posture)

        val tabletop = classifyPosture(isHalfOpened = true, isHorizontal = true, hingeSizeDp = 16, topBoundPx = 900)
        assertEquals(DevicePosture.Tabletop, tabletop.posture)
        assertEquals(16, tabletop.hingeSizeDp)
        assertEquals(900, tabletop.topBoundPx)

        val book = classifyPosture(isHalfOpened = true, isHorizontal = false, hingeSizeDp = 20, topBoundPx = 0)
        assertEquals(DevicePosture.Book, book.posture)
        assertEquals(20, book.hingeSizeDp)
    }
}
