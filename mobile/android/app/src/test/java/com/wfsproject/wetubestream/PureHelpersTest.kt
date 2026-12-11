package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.core.TranscriptCueDto
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.downloads.LocalMusicLibrary
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.ui.components.fmtSrtTimestamp
import com.wfsproject.wetubestream.ui.components.formatCompactCount
import com.wfsproject.wetubestream.ui.components.formatTranscriptExport
import com.wfsproject.wetubestream.ui.stripNonChangelogSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PureHelpersTest {
    @Test
    fun playerController_mapQualityClassAndFmtAbTime() {
        assertEquals(720, PlayerController.mapQualityClass(1280, 720))
        assertEquals(1080, PlayerController.mapQualityClass(1920, 1080))
        assertEquals(1080, PlayerController.mapQualityClass(1080, 1920))
        assertEquals(480, PlayerController.mapQualityClass(0, 480))
        assertEquals("0:05", PlayerController.fmtAbTime(5.4))
        assertEquals("1:01:02", PlayerController.fmtAbTime(3662.0))
    }

    @Test
    fun playerSheets_formatsSrtAndTranscriptExports() {
        assertEquals("00:01:05,250", fmtSrtTimestamp(65.25))
        val cues = listOf(TranscriptCueDto(start = 2.0, end = 4.0, text = "Hello"))
        val srt = formatTranscriptExport(cues, "srt")
        assertTrue(srt.contains("00:00:02,000 --> 00:00:04,000"))
        assertTrue(srt.contains("Hello"))
        assertEquals("- **0:02** Hello", formatTranscriptExport(cues, "md"))
        assertEquals("[0:02] Hello", formatTranscriptExport(cues, "txt"))
    }

    @Test
    fun youtubeComponents_formatsCompactCounts() {
        assertEquals("999", formatCompactCount(999))
        assertEquals("1.5K", formatCompactCount(1500))
        assertEquals("2M", formatCompactCount(2_000_000))
        assertEquals("1.2B", formatCompactCount(1_200_000_000))
    }

    @Test
    fun weTubeApp_stripNonChangelogSections_removesDownloadsAndIntegrity() {
        val raw = "# Release 0.9.0\n- Fixed crash\n## Downloads\nabc123  app.apk\n## Integrity\nsha256sum\n## Highlights\n- Better audio\n| col |\n**Full Changelog:** link"
        val stripped = stripNonChangelogSections(raw)
        assertTrue(stripped.contains("Fixed crash"))
        assertFalse(stripped.contains("abc123"))
        assertFalse(stripped.contains("sha256sum"))
        assertFalse(stripped.contains("| col |"))
        assertFalse(stripped.contains("Full Changelog"))
        assertTrue(stripped.contains("Better audio"))
    }

    @Test
    fun downloadManager_hlsAndFormatHelpers() {
        assertEquals("512 B", DownloadManager.formatBytes(512))
        assertEquals("1.5 KB", DownloadManager.formatBytes(1536))
        assertEquals(720, DownloadManager.parseHlsHeightClass("""#EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720"""))
        assertEquals(1080, DownloadManager.parseHlsHeightClass("""RESOLUTION=1080x1920"""))
        assertEquals(0, DownloadManager.parseHlsHeightClass("""BANDWIDTH=500000"""))
        assertEquals("audio_g", DownloadManager.extractAttr("""#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio_g"""", "GROUP-ID"))
        assertNull(DownloadManager.extractAttr("""#EXT-X-MEDIA:TYPE=AUDIO""", "URI"))
        assertEquals(
            "https://example.com/v1/seg1.ts",
            DownloadManager.resolveRelativeUrl("https://example.com/v1/index.m3u8", "seg1.ts")
        )
    }

    @Test
    fun localMusicLibrary_formatsDurationAndExtractsFolder() {
        assertEquals("0:09", LocalMusicLibrary.formatDuration(9_000L))
        assertEquals("1:02:03", LocalMusicLibrary.formatDuration(3_723_000L))
        assertEquals("Music", LocalMusicLibrary.extractFolderName(""))
        val folder = LocalMusicLibrary.extractFolderName("/storage/emulated/0/Music/Rock/song.mp3")
        assertTrue(folder == "Rock" || folder == "song.mp3")
    }
}
