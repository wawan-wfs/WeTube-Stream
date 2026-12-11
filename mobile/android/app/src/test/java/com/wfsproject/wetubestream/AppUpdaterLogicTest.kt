package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.core.AndroidReleaseAsset
import com.wfsproject.wetubestream.core.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterLogicTest {
    @Test
    fun compareVersions_ordersSemverAndPrereleases() {
        assertTrue(AppUpdater.compareVersions("v1.0.0", "0.9.0-alpha") > 0)
        assertTrue(AppUpdater.compareVersions("0.9.0", "0.9.0-rc1") > 0)
        assertTrue(AppUpdater.compareVersions("0.9.0-beta2", "0.9.0-alpha") > 0)
        assertEquals(0, AppUpdater.compareVersions("v0.9.0-alpha", "0.9.0-alpha"))
    }

    @Test
    fun selectBestApk_prefersMatchingAbiOverUniversal() {
        val universal = AndroidReleaseAsset("app-universal.apk", "https://github.com/wawan-wfs/WeTube-Stream/releases/download/v1/u.apk", 100L, null, "universal")
        val arm64 = AndroidReleaseAsset("app-arm64-v8a.apk", "https://github.com/wawan-wfs/WeTube-Stream/releases/download/v1/a.apk", 100L, null, "arm64-v8a")
        val x64 = AndroidReleaseAsset("app-x86_64.apk", "https://github.com/wawan-wfs/WeTube-Stream/releases/download/v1/x.apk", 100L, null, "x86_64")

        val pickedX64 = AppUpdater.selectBestApk(listOf(universal, arm64, x64), listOf("x86_64", "x86"))
        assertEquals("x86_64", pickedX64?.abiLabel)

        val pickedFallback = AppUpdater.selectBestApk(listOf(universal, arm64), listOf("mips"))
        assertEquals("universal", pickedFallback?.abiLabel)
    }
}
