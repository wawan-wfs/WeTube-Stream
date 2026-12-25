package com.wfsproject.wetubestream.core

import com.wfsproject.wetubestream.player.PlayerNetworkTuning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApiDiskCacheTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun freshnessAndStaleWindows() {
        assertTrue(CachePolicy.isFresh(0, 1_000))
        assertTrue(CachePolicy.isFresh(999, 1_000))
        assertFalse(CachePolicy.isFresh(1_000, 1_000))
        assertFalse(CachePolicy.isFresh(-1, 1_000)) // clock moved back
        assertTrue(CachePolicy.isServable(5_000, 5_000))
        assertFalse(CachePolicy.isServable(5_001, 5_000))
        assertFalse(CachePolicy.isServable(-1, 5_000))
    }

    @Test
    fun onlySuccessfulEnvelopesAreCacheable() {
        assertTrue(CachePolicy.isOkEnvelope("""{"data":{"videos":[]},"ok":true}"""))
        assertTrue(CachePolicy.isOkEnvelope("""{"ok":true,"data":[]}"""))
        assertFalse(CachePolicy.isOkEnvelope("""{"error":"HTTP 429","ok":false}"""))
        assertFalse(CachePolicy.isOkEnvelope(""))
    }

    @Test
    fun roundTripAgeAndRemove() {
        var t = 1_000_000L
        val cache = ApiDiskCache(tmp.newFolder("c"), 1_000_000, now = { t })
        assertNull(cache.get("k"))
        cache.put("k", "v1")
        t += 90_000
        val hit = cache.get("k")
        assertNotNull(hit)
        assertEquals("v1", hit!!.raw)
        assertEquals(90_000L, hit.ageMs)
        cache.put("k", "v2") // overwrite resets age
        assertEquals(0L, cache.get("k")!!.ageMs)
        cache.remove("k")
        assertNull(cache.get("k"))
    }

    @Test
    fun evictsOldestPastCapAndClearCounts() {
        var t = 1_000_000L
        val cache = ApiDiskCache(tmp.newFolder("e"), maxBytes = 100, now = { t })
        for (i in 0 until 5) {
            t += 1_000
            cache.put("k$i", "x".repeat(40))
        }
        assertTrue(cache.sizeBytes() <= 100)
        assertNull(cache.get("k0")) // oldest evicted
        assertNotNull(cache.get("k4")) // newest kept
        assertTrue(cache.clear() >= 1)
        assertEquals(0L, cache.sizeBytes())
    }

    @Test
    fun openWipesOtherVersions() {
        val root = tmp.newFolder("root")
        val old = java.io.File(root, "api_cache_v0").apply { mkdirs() }
        java.io.File(old, "stale").writeText("x")
        ApiDiskCache.open(root, "feed", 1_000)
        assertFalse(old.exists())
    }

    @Test
    fun linkClassificationDrivesBuffers() {
        assertEquals(PlayerNetworkTuning.Link.NORMAL, PlayerNetworkTuning.classify(0))
        assertEquals(PlayerNetworkTuning.Link.SLOW, PlayerNetworkTuning.classify(1_500))
        assertEquals(PlayerNetworkTuning.Link.FAST, PlayerNetworkTuning.classify(50_000))
        val slow = PlayerNetworkTuning.bufferMs(PlayerNetworkTuning.Link.SLOW)
        val fast = PlayerNetworkTuning.bufferMs(PlayerNetworkTuning.Link.FAST)
        assertTrue(slow[1] > fast[1] && slow[3] > fast[3])
        assertNull(PlayerNetworkTuning.initialBitrateBps(0))
        assertEquals(30_000_000L, PlayerNetworkTuning.initialBitrateBps(1_000_000))
    }
}
