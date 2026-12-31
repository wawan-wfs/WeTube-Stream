package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.core.AndroidReleaseAsset
import com.wfsproject.wetubestream.core.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun isTrustedDownloadUrl_allowsOnlyGitHubHttpsWithoutUserInfo() {
        assertTrue(AppUpdater.isTrustedDownloadUrl("https://github.com/wawan-wfs/WeTube-Stream/releases/download/v1/app.apk"))
        assertTrue(AppUpdater.isTrustedDownloadUrl("https://objects.githubusercontent.com/release-assets/123"))
        assertFalse(AppUpdater.isTrustedDownloadUrl("http://github.com/wawan-wfs/WeTube-Stream/releases/download/v1/app.apk"))
        assertFalse(AppUpdater.isTrustedDownloadUrl("https://evil@github.com/app.apk"))
        assertFalse(AppUpdater.isTrustedDownloadUrl("https://github.com.evil.example/app.apk"))
    }

    @Test
    fun apkAssetFromMeta_validatesFilenameRepoUrlAndSha() {
        val validSha = "sha256:" + "a1".repeat(32)
        val asset = AppUpdater.apkAssetFromMeta(
            name = "wetube-arm64-v8a-release.apk",
            url = "https://github.com/wawan-wfs/WeTube-Stream/releases/download/v0.9.0/wetube-arm64-v8a-release.apk",
            size = 12_345L,
            sha256 = validSha
        )
        assertEquals("arm64-v8a", asset?.abiLabel)
        assertEquals("a1".repeat(32), asset?.sha256)

        assertNull(
            AppUpdater.apkAssetFromMeta(
                name = "../evil.apk",
                url = "https://github.com/wawan-wfs/WeTube-Stream/releases/download/v1/evil.apk",
                size = 10L,
                sha256 = null
            )
        )
        assertNull(
            AppUpdater.apkAssetFromMeta(
                name = "app.apk",
                url = "https://github.com/other/repo/releases/download/v1/app.apk",
                size = 10L,
                sha256 = null
            )
        )
    }

    @Test
    fun unescapeAndStripHtml_cleansReleaseNotes() {
        val raw = "<p>Added &amp; fixed &quot;bug&quot; &#39;one&#39;</p><li>&lt;tag&gt;&nbsp;ok</li>"
        val cleaned = AppUpdater.unescapeBasicHtml(AppUpdater.stripHtmlTags(raw))
        assertEquals("Added & fixed \"bug\" 'one'\n<tag> ok", cleaned)
    }

    @Test
    fun mobileTagFilter_andVersionComparison_supportSplitReleaseTags() {
        assertTrue(AppUpdater.isMobileTag("mobile-v1.1.0"))
        assertTrue(AppUpdater.isMobileTag("android-v1.1.0-alpha1"))
        assertTrue(AppUpdater.isMobileTag("v1.0.0"))
        assertFalse(AppUpdater.isMobileTag("desktop-v2.0.0"))
        assertFalse(AppUpdater.isMobileTag("desktop-v1.0.1"))
        assertTrue(AppUpdater.compareVersions("mobile-v1.1.0", "1.0.0") > 0)
        assertTrue(AppUpdater.compareVersions("android-v1.0.1", "mobile-v1.0.0") > 0)
        assertEquals(0, AppUpdater.compareVersions("mobile-v1.0.0", "1.0.0"))
        assertFalse(AppUpdater.isPreReleaseTag("mobile-v1.0.0"))
        assertTrue(AppUpdater.isPreReleaseTag("mobile-v1.1.0-rc1"))
    }
}
