package com.wfsproject.wetubestream.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateGateTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private val sha = "a".repeat(64)
    private val url = "https://github.com/wawan-wfs/WeTube-Stream/releases/download/v0.12.0/app-arm64-v8a-release.apk"

    private fun asset(sha256: String? = sha) =
        AppUpdater.apkAssetFromMeta("app-arm64-v8a-release.apk", url, 1000L, sha256)

    private fun release(
        tag: String = "v0.12.0",
        publishedAgoMs: Long? = 31 * day,
        asset: AndroidReleaseAsset? = asset()
    ) = AndroidReleaseInfo(
        tag = tag,
        name = tag,
        notes = "",
        pageUrl = AppUpdater.RELEASES_URL,
        prerelease = false,
        asset = asset,
        publishedAtMs = publishedAgoMs?.let { now - it }
    )

    private fun gated(r: AndroidReleaseInfo?, installed: String = "0.11.0-alpha", maxAge: Long = UpdateGate.MAX_AGE_MS) =
        UpdateGate.isGated(r, installed, now, maxAge)

    @Test
    fun overThirtyDaysIsGated() {
        assertTrue(gated(release(publishedAgoMs = 31 * day)))
        assertTrue(gated(release(publishedAgoMs = UpdateGate.MAX_AGE_MS + 1L)))
    }

    @Test
    fun exactlyOrUnderThirtyDaysIsNotGated() {
        assertFalse(gated(release(publishedAgoMs = UpdateGate.MAX_AGE_MS)))
        assertFalse(gated(release(publishedAgoMs = 29 * day + 23 * 3_600_000L)))
        assertFalse(gated(release(publishedAgoMs = 1L)))
    }

    @Test
    fun sameOrOlderVersionIsNeverGated() {
        assertFalse(gated(release(tag = "v0.11.0-alpha"), installed = "0.11.0-alpha"))
        assertFalse(gated(release(tag = "v0.10.0"), installed = "0.11.0-alpha"))
    }

    @Test
    fun finalReleaseIsNewerThanSameAlpha() {
        assertTrue(gated(release(tag = "v0.11.0"), installed = "0.11.0-alpha"))
        assertTrue(gated(release(tag = "v0.12.0-alpha"), installed = "0.11.0-alpha"))
    }

    @Test
    fun missingOrFutureDateIsNeverGated() {
        assertFalse(gated(release(publishedAgoMs = null)))
        assertFalse(gated(release(publishedAgoMs = -5 * day)))
        assertFalse(gated(release().copy(publishedAtMs = 0L)))
    }

    @Test
    fun missingOrUnusableAssetIsNeverGated() {
        assertFalse(gated(release(asset = null)))
        assertFalse(gated(release(asset = asset(sha256 = null))))
        assertNull(AppUpdater.apkAssetFromMeta("evil.apk", "https://evil.example/evil.apk", 1L, sha))
    }

    @Test
    fun neverCheckedIsNeverGated() {
        assertFalse(gated(null))
    }

    @Test
    fun cachedResultStaysGatedWithoutNetwork() {
        // The decision only depends on the cached release and the clock, so an offline start still gates.
        val cached = release(publishedAgoMs = 40 * day)
        assertTrue(gated(cached))
        assertTrue(UpdateGate.isGated(cached, "0.11.0-alpha", now + 10 * day))
    }

    @Test
    fun cachedGateClearsOnceInstalledVersionCatchesUp() {
        val cached = release(tag = "v0.12.0", publishedAgoMs = 40 * day)
        assertTrue(gated(cached, installed = "0.11.0-alpha"))
        assertFalse(gated(cached, installed = "0.12.0"))
    }

    @Test
    fun limitIsInjectable() {
        val r = release(publishedAgoMs = 2 * day)
        assertFalse(gated(r))
        assertTrue(gated(r, maxAge = day))
    }

    @Test
    fun parsesGithubTimestamps() {
        assertEquals(1_767_225_600_000L, UpdateGate.parseIsoMs("2026-01-01T00:00:00Z"))
        assertNotNull(UpdateGate.parseIsoMs("2026-12-25T01:02:03Z"))
        assertNull(UpdateGate.parseIsoMs("yesterday"))
        assertNull(UpdateGate.parseIsoMs(""))
        assertNull(UpdateGate.parseIsoMs(null))
    }

    @Test
    fun daysSinceHandlesBadInput() {
        assertEquals(40L, UpdateGate.daysSince(now - 40 * day, now))
        assertNull(UpdateGate.daysSince(null, now))
        assertNull(UpdateGate.daysSince(now + day, now))
    }

    @Test
    fun formatsProgressText() {
        assertEquals("14.0 MB", UpdateFormat.bytes(14 * 1024 * 1024L))
        assertEquals("512 KB", UpdateFormat.bytes(512 * 1024L))
        assertEquals("1.5 MB/s", UpdateFormat.speed((1.5 * 1024 * 1024).toLong()))
        assertEquals("", UpdateFormat.speed(0))
        assertEquals("5s", UpdateFormat.eta(5_000L, 1_000L))
        assertEquals("1m 20s", UpdateFormat.eta(80_000L, 1_000L))
        assertEquals("", UpdateFormat.eta(100L, 0L))
    }
}
