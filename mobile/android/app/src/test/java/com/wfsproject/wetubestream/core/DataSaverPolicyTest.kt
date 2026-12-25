package com.wfsproject.wetubestream.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DataSaverPolicyTest {
    @Test
    fun capsAutoAndHighQualities() {
        assertEquals(360, DataSaverPolicy.capQuality(requested = 0, userDefault = 0))
        assertEquals(360, DataSaverPolicy.capQuality(requested = 1080, userDefault = 0))
        assertEquals(360, DataSaverPolicy.capQuality(requested = 2160, userDefault = 720))
        assertEquals(360, DataSaverPolicy.capQuality(requested = 361, userDefault = 0))
    }

    @Test
    fun keepsLowerQualities() {
        assertEquals(144, DataSaverPolicy.capQuality(requested = 144, userDefault = 1080))
        assertEquals(360, DataSaverPolicy.capQuality(requested = 360, userDefault = 0))
    }

    @Test
    fun usesSavedDefaultWhenNoneRequested() {
        assertEquals(240, DataSaverPolicy.capQuality(requested = -1, userDefault = 240))
        assertEquals(360, DataSaverPolicy.capQuality(requested = -1, userDefault = 1080))
        assertEquals(360, DataSaverPolicy.capQuality(requested = -1, userDefault = 0))
    }

    @Test
    fun customCapIsHonoured() {
        assertEquals(480, DataSaverPolicy.capQuality(requested = 1080, userDefault = 0, cap = 480))
    }

    @Test
    fun swapsBigYouTubeThumbnailsForSmallOnes() {
        assertEquals(
            "https://i.ytimg.com/vi/abc123/mqdefault.jpg",
            DataSaverPolicy.smallThumbnail("https://i.ytimg.com/vi/abc123/maxresdefault.jpg")
        )
        assertEquals(
            "https://i3.ytimg.com/vi/abc123/mqdefault.jpg",
            DataSaverPolicy.smallThumbnail("https://i3.ytimg.com/vi/abc123/hq720.jpg")
        )
        assertEquals(
            "https://i.ytimg.com/vi_webp/abc123/mqdefault.webp",
            DataSaverPolicy.smallThumbnail("https://i.ytimg.com/vi_webp/abc123/sddefault.webp")
        )
    }

    @Test
    fun leavesSignedOrForeignOrAlreadySmallUrlsAlone() {
        val signed = "https://i.ytimg.com/vi/abc123/hq720.jpg?sqp=-oaymwEXCNAFEJQDSFryq4qpAwkIARUAAIhCGAE=&rs=AOn4CLB"
        assertEquals(signed, DataSaverPolicy.smallThumbnail(signed))
        val small = "https://i.ytimg.com/vi/abc123/mqdefault.jpg"
        assertEquals(small, DataSaverPolicy.smallThumbnail(small))
        val other = "https://example.com/vi/abc123/maxresdefault.jpg"
        assertEquals(other, DataSaverPolicy.smallThumbnail(other))
        assertNull(DataSaverPolicy.smallThumbnail(null))
        assertEquals("", DataSaverPolicy.smallThumbnail(""))
    }
}
