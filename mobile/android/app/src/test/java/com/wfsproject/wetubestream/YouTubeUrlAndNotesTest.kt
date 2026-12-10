package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.core.TranscriptCueDto
import com.wfsproject.wetubestream.core.VideoNoteDto
import com.wfsproject.wetubestream.core.YouTubeUrlHelpers
import com.wfsproject.wetubestream.downloads.DownloadManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class YouTubeUrlAndNotesTest {
    @Test
    fun extractVideoIdAndPlaylistIdHandleStandardAndDeepLinkUrls() {
        assertEquals("dQw4w9WgXcQ", YouTubeUrlHelpers.extractVideoId("dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlHelpers.extractVideoId("https://youtu.be/dQw4w9WgXcQ?t=42"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlHelpers.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeUrlHelpers.extractVideoId("wetube-stream://watch?url=https%3A%2F%2Fyoutu.be%2FdQw4w9WgXcQ")
        )
        assertNull(YouTubeUrlHelpers.extractVideoId("https://evil.com/?v=dQw4w9WgXcQ"))

        assertEquals(
            "PL1234567890",
            YouTubeUrlHelpers.extractPlaylistId("https://www.youtube.com/playlist?list=PL1234567890")
        )
        assertNull(YouTubeUrlHelpers.extractPlaylistId("https://example.com/playlist?list=PL1234567890"))
    }

    @Test
    fun likelyYouTubeUrlRecognizesHandlesAndLinks() {
        assertTrue(YouTubeUrlHelpers.isLikelyYouTubeUrl("@GoogleDevelopers"))
        assertTrue(YouTubeUrlHelpers.isLikelyYouTubeUrl("https://www.youtube.com/@mkbhd"))
        assertFalse(YouTubeUrlHelpers.isLikelyYouTubeUrl("lofi hip hop mix"))
    }

    @Test
    fun timestampAndNotesMarkdownFormatCleanly() {
        assertEquals("0:45", YouTubeUrlHelpers.formatTimestampSecs(45))
        assertEquals("1:05:09", YouTubeUrlHelpers.formatTimestampSecs(3909))

        val notes = listOf(
            VideoNoteDto(id = 1, videoId = "abc12345678", videoTitle = "Sample Video", timestampSecs = 75.0, note = "Key point"),
            VideoNoteDto(id = 2, videoId = "abc12345678", videoTitle = "Sample Video", timestampSecs = 10.0, note = "Intro")
        )
        val singleMd = YouTubeUrlHelpers.formatNotesMarkdown("abc12345678", "Sample Video", notes)
        assertTrue(singleMd.contains("# Sample Video"))
        assertTrue(singleMd.contains("[1:15](https://youtu.be/abc12345678?t=75) — Key point"))

        val allMd = YouTubeUrlHelpers.formatAllNotesMarkdown(notes)
        assertTrue(allMd.contains("## Sample Video"))
        val introIdx = allMd.indexOf("Intro")
        val keyIdx = allMd.indexOf("Key point")
        assertTrue(introIdx in 0 until keyIdx)
    }

    @Test
    fun commentTimestampsExtractValidDistinctSecondsInOrder() {
        val text = "Start 0:15, chapter 1:05:09, repeat 0:15, invalid 12:65 and 2:99:10!"
        assertEquals(listOf(15L, 3909L), YouTubeUrlHelpers.extractCommentTimestampsSecs(text))
        assertTrue(YouTubeUrlHelpers.extractCommentTimestampsSecs("No timestamps here 99").isEmpty())
    }

    @Test
    fun webVttRoundTripPreservesMultiLineCuesAndDecimalVariants() {
        val original = listOf(
            TranscriptCueDto(start = 1.25, end = 4.5, text = "Hello --> world"),
            TranscriptCueDto(start = 65.0, end = 70.125, text = "Line one\nLine two")
        )
        val vtt = YouTubeUrlHelpers.formatCuesToVtt(original)
        assertTrue(vtt.startsWith("WEBVTT"))
        val parsed = YouTubeUrlHelpers.parseSimpleVtt(vtt)
        assertEquals(2, parsed.size)
        assertEquals(1.25, parsed[0].start, 0.001)
        assertEquals("Hello -> world", parsed[0].text)
        assertEquals(65.0, parsed[1].start, 0.001)
        assertEquals("Line one\nLine two", parsed[1].text)

        val customVtt = """
            WEBVTT

            1
            00:12,500 --> 00:15,000 align:start position:0%
            Short stamp cue
        """.trimIndent()
        val parsedShort = YouTubeUrlHelpers.parseSimpleVtt(customVtt)
        assertEquals(1, parsedShort.size)
        assertEquals(12.5, parsedShort[0].start, 0.001)
        assertEquals(15.0, parsedShort[0].end, 0.001)
        assertEquals("Short stamp cue", parsedShort[0].text)
    }

    @Test
    fun readStreamBoundedRejectsOversizedInputsAndPreservesSmallOnes() {
        val small = ByteArrayInputStream("hello".toByteArray(Charsets.UTF_8))
        assertArrayEquals(
            "hello".toByteArray(Charsets.UTF_8),
            YouTubeUrlHelpers.readStreamBounded(small, 10)
        )
        val tooBig = ByteArrayInputStream(ByteArray(32) { 65 })
        assertThrows(IllegalStateException::class.java) {
            YouTubeUrlHelpers.readStreamBounded(tooBig, 16)
        }
    }

    @Test
    fun downloadUrlValidatorBlocksUserinfoSmugglingAndUntrustedHosts() {
        assertTrue(DownloadManager.isSafeDownloadUrl("https://rr1---sn.googlevideo.com/videoplayback"))
        assertTrue(DownloadManager.isSafeDownloadUrl("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"))
        assertTrue(DownloadManager.isSafeDownloadUrl("http://127.0.0.1:45123/h/1.m3u8"))
        assertFalse(DownloadManager.isSafeDownloadUrl("http://127.0.0.1:80@evil.com/payload.mp4"))
        assertFalse(DownloadManager.isSafeDownloadUrl("https://evil.com/googlevideo.com"))
        assertFalse(DownloadManager.isSafeDownloadUrl("http://192.168.1.1/test.mp4"))
    }
}
