package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.core.VideoNoteDto
import com.wfsproject.wetubestream.core.YouTubeUrlHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
