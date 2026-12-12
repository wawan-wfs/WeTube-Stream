package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.core.AppSettings
import com.wfsproject.wetubestream.core.AuthStatusDto
import com.wfsproject.wetubestream.core.DedupResultDto
import com.wfsproject.wetubestream.core.RelatedMoreDto
import com.wfsproject.wetubestream.core.ResolvedUrlDto
import com.wfsproject.wetubestream.core.SponsorStatsDto
import com.wfsproject.wetubestream.core.SponsorVoteDto
import com.wfsproject.wetubestream.core.WatchBundle
import com.wfsproject.wetubestream.core.WatchInsightsDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsSerializationTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun appSettingsDecodesPartialAndUnknownKeysSafely() {
        val raw = """{"ui_language":"id","show_continue_watching":false,"future_flag":123}"""
        val decoded = json.decodeFromString<AppSettings>(raw)
        assertEquals("id", decoded.uiLanguage)
        assertFalse(decoded.showContinueWatching)
        assertTrue(decoded.rememberSpeedPerChannel)
        assertEquals("0.10.0-alpha", decoded.version)
    }

    @Test
    fun watchBundleDecodesNewWave13Fields() {
        val raw = """
            {
              "video":{"id":"dQw4w9WgXcQ","title":"Clean Title","channel_name":"Chan"},
              "title":"Clean Title",
              "original_title":"CLICKBAIT ORIGINAL",
              "dearrow_applied":true,
              "live_chat_all_token":"all_tok_123",
              "related_continuation":"rel_tok_456"
            }
        """.trimIndent()
        val bundle = json.decodeFromString<WatchBundle>(raw)
        assertEquals("CLICKBAIT ORIGINAL", bundle.originalTitle)
        assertTrue(bundle.dearrowApplied)
        assertEquals("all_tok_123", bundle.liveChatAllToken)
        assertEquals("rel_tok_456", bundle.relatedContinuation)
    }

    @Test
    fun authInsightsResolvedAndRelatedMoreDecode() {
        val auth = json.decodeFromString<AuthStatusDto>(
            """{"signed_in":true,"web_connected":true,"web_account_name":"Tester","web_expired":true}"""
        )
        assertTrue(auth.signedIn)
        assertTrue(auth.webConnected)
        assertTrue(auth.webExpired)
        assertEquals("Tester", auth.webAccountName)

        val insights = json.decodeFromString<WatchInsightsDto>(
            """{"total_videos":5,"streak_days":3,"daily_activity":[{"day":1,"count":2},{"day":2,"count":4}]}"""
        )
        assertEquals(5, insights.totalVideos)
        assertEquals(2, insights.dailyActivity.size)
        assertEquals(4, insights.dailyActivity[1].count)

        val resolved = json.decodeFromString<ResolvedUrlDto>("""{"kind":"channel","id":"UC123456"}""")
        assertEquals("channel", resolved.kind)
        assertEquals("UC123456", resolved.id)

        val relatedMore = json.decodeFromString<RelatedMoreDto>("""{"videos":[]}""")
        assertTrue(relatedMore.videos.isEmpty())
        assertNull(relatedMore.continuation)
    }

    @Test
    fun wave14DtosDecodeSafelyWithDefaults() {
        val stats = json.decodeFromString<SponsorStatsDto>(
            """{"configured":true,"user_name":"Hero","segments":12,"views":340,"minutes_saved":45.5,"saved_formatted":"45.5m","reputation":9.5,"warnings":0,"vip":true}"""
        )
        assertTrue(stats.configured)
        assertEquals("Hero", stats.userName)
        assertEquals(12L, stats.segments)
        assertEquals(340L, stats.views)
        assertEquals("45.5m", stats.savedFormatted)
        assertTrue(stats.vip)

        val vote = json.decodeFromString<SponsorVoteDto>("""{"voted":true,"upvote":false}""")
        assertTrue(vote.voted)
        assertFalse(vote.upvote)

        val dedup = json.decodeFromString<DedupResultDto>("""{"removed":3}""")
        assertEquals(3L, dedup.removed)
    }
}
