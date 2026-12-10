package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.core.YouTubeUrlHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebCookieValidationTest {
    @Test
    fun allowedGoogleAuthHostsAllowGoogleRegionalAndYouTube() {
        assertTrue(YouTubeUrlHelpers.isAllowedGoogleAuthHost("accounts.google.com"))
        assertTrue(YouTubeUrlHelpers.isAllowedGoogleAuthHost("accounts.google.co.id"))
        assertTrue(YouTubeUrlHelpers.isAllowedGoogleAuthHost("www.youtube.com"))
        assertTrue(YouTubeUrlHelpers.isAllowedGoogleAuthHost("m.youtube.com"))
        assertFalse(YouTubeUrlHelpers.isAllowedGoogleAuthHost("evil.com"))
        assertFalse(YouTubeUrlHelpers.isAllowedGoogleAuthHost("youtube.com.evil.com"))
        assertFalse(YouTubeUrlHelpers.isAllowedGoogleAuthHost("bad\\accounts.google.com"))
        assertFalse(YouTubeUrlHelpers.isAllowedGoogleAuthHost(""))
    }

    @Test
    fun youTubeWebHostCheckMatchesExpectedHostsOnly() {
        assertTrue(YouTubeUrlHelpers.isYouTubeWebHost("www.youtube.com"))
        assertTrue(YouTubeUrlHelpers.isYouTubeWebHost("m.youtube.com"))
        assertTrue(YouTubeUrlHelpers.isYouTubeWebHost("YOUTUBE.COM"))
        assertFalse(YouTubeUrlHelpers.isYouTubeWebHost("accounts.google.com"))
        assertFalse(YouTubeUrlHelpers.isYouTubeWebHost("evil-youtube.com"))
    }

    @Test
    fun webCookieRequirementChecksSidApiSidAndLoginInfo() {
        assertFalse(YouTubeUrlHelpers.hasRequiredYouTubeWebCookies(""))
        assertFalse(
            YouTubeUrlHelpers.hasRequiredYouTubeWebCookies(
                "SAPISID=abc; SID=def",
                requireLoginInfo = true
            )
        )
        assertTrue(
            YouTubeUrlHelpers.hasRequiredYouTubeWebCookies(
                "SAPISID=abc; SID=def",
                requireLoginInfo = false
            )
        )
        assertTrue(
            YouTubeUrlHelpers.hasRequiredYouTubeWebCookies(
                "__Secure-3PAPISID=abc; __Secure-1PSID=def; LOGIN_INFO=ghi",
                requireLoginInfo = true
            )
        )
    }

    @Test
    fun sanitizeUaAndMergeCookieHeadersPreserveValidCookies() {
        val cleaned = YouTubeUrlHelpers.sanitizeWebViewUserAgent(
            "Mozilla/5.0 (Linux; Android 14; wv) Version/4.0 Chrome/120.0; wv"
        )
        assertFalse(cleaned.contains("; wv"))
        assertFalse(cleaned.contains("Version/4.0"))

        val merged = YouTubeUrlHelpers.mergeCookieHeaders(
            "SAPISID=old; PREF=tz=UTC",
            "SAPISID=new; SID=s123; LOGIN_INFO=ok"
        )
        assertEquals("SAPISID=new; PREF=tz=UTC; SID=s123; LOGIN_INFO=ok", merged)
    }
}
