package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.downloads.MediaStorageExporter
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaStorageExporterTest {
    @Test
    fun parseHlsSegments_associatesExtXMapWithFollowingSegments() {
        val lines = listOf(
            "#EXTM3U",
            "#EXT-X-VERSION:7",
            "#EXT-X-MAP:URI=\"a_init_0.mp4\"",
            "#EXTINF:5.000,",
            "a_seg_00000.ts",
            "#EXTINF:5.000,",
            "a_seg_00001.ts",
            "#EXT-X-DISCONTINUITY",
            "#EXT-X-MAP:URI=\"a_init_1.mp4\"",
            "#EXTINF:4.250,",
            "a_seg_00002.ts",
            "#EXT-X-ENDLIST"
        )
        val entries = MediaStorageExporter.parseHlsSegments(lines)
        assertEquals(3, entries.size)
        assertEquals("a_seg_00000.ts", entries[0].segmentFile)
        assertEquals("a_init_0.mp4", entries[0].initFile)
        assertEquals("a_seg_00001.ts", entries[1].segmentFile)
        assertEquals("a_init_0.mp4", entries[1].initFile)
        assertEquals("a_seg_00002.ts", entries[2].segmentFile)
        assertEquals("a_init_1.mp4", entries[2].initFile)
    }

    @Test
    fun parseHlsSegments_handlesPlainTsWithoutInitMap() {
        val lines = listOf(
            "#EXTM3U",
            "#EXTINF:6.0,",
            "m_seg_00000.ts",
            "m_seg_00001.ts",
            "#EXT-X-ENDLIST"
        )
        val entries = MediaStorageExporter.parseHlsSegments(lines)
        assertEquals(2, entries.size)
        assertEquals(null, entries[0].initFile)
        assertEquals("m_seg_00001.ts", entries[1].segmentFile)
    }

    @Test
    fun buildPublicDisplayName_formatsAudioAndVideoSafely() {
        assertEquals(
            "Lagu Favorit [abc123].mp3",
            MediaStorageExporter.buildPublicDisplayName("Lagu: Favorit?", "abc123", "mp3", audioOnly = true, quality = 0)
        )
        assertEquals(
            "Demo Video [vid99_1080p].mp4",
            MediaStorageExporter.buildPublicDisplayName("Demo / Video", "vid99", "mp4", audioOnly = false, quality = 1080)
        )
    }
}
