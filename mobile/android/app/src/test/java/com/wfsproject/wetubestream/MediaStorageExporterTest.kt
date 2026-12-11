package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.downloads.MediaStorageExporter
import android.media.AudioFormat
import org.junit.Assert.assertArrayEquals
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

    @Test
    fun clampMonotonicPts_fixesRegressingAndDuplicateTimestamps() {
        assertEquals(0L, MediaStorageExporter.clampMonotonicPts(-50L, Long.MIN_VALUE))
        assertEquals(1000L, MediaStorageExporter.clampMonotonicPts(1000L, 500L))
        assertEquals(1001L, MediaStorageExporter.clampMonotonicPts(1000L, 1000L))
        assertEquals(1002L, MediaStorageExporter.clampMonotonicPts(800L, 1001L))
    }

    @Test
    fun convertPcmToS16Le_convertsFloatAndWidthsProperly() {
        // 8-bit unsigned 0x80 -> 0, 0xFF -> (127 << 8)
        val pcm8 = byteArrayOf(0x80.toByte(), 0xFF.toByte())
        val conv8 = MediaStorageExporter.convertPcmToS16Le(pcm8, pcm8.size, AudioFormat.ENCODING_PCM_8BIT)
        assertArrayEquals(byteArrayOf(0x00, 0x00, 0x00, 0x7F), conv8)

        // 24-bit packed takes upper 16 bits
        val pcm24 = byteArrayOf(0x11, 0x22, 0x33)
        val conv24 = MediaStorageExporter.convertPcmToS16Le(pcm24, pcm24.size, AudioFormat.ENCODING_PCM_24BIT_PACKED)
        assertArrayEquals(byteArrayOf(0x22, 0x33), conv24)

        // 32-bit integer takes upper 16 bits
        val pcm32 = byteArrayOf(0x11, 0x22, 0x44, 0x55)
        val conv32 = MediaStorageExporter.convertPcmToS16Le(pcm32, pcm32.size, AudioFormat.ENCODING_PCM_32BIT)
        assertArrayEquals(byteArrayOf(0x44, 0x55), conv32)

        // Float 1.0f -> 32767 (0xFF, 0x7F LE)
        val floatBits = java.lang.Float.floatToRawIntBits(1.0f)
        val pcmFloat = byteArrayOf(
            (floatBits and 0xFF).toByte(),
            ((floatBits ushr 8) and 0xFF).toByte(),
            ((floatBits ushr 16) and 0xFF).toByte(),
            ((floatBits ushr 24) and 0xFF).toByte()
        )
        val convFloat = MediaStorageExporter.convertPcmToS16Le(pcmFloat, pcmFloat.size, AudioFormat.ENCODING_PCM_FLOAT)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0x7F), convFloat)
    }
}
