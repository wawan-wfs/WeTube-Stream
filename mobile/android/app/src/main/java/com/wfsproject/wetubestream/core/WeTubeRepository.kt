package com.wfsproject.wetubestream.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

object WeTubeRepository {
    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    private inline fun <reified T> unwrap(raw: String?): Result<T> = runCatching {
        if (raw.isNullOrBlank()) {
            error("Native JNI returned null response")
        }
        val env = json.decodeFromString<ApiEnvelope<T>>(raw)
        if (!env.ok) {
            error(env.error ?: "Unknown native error")
        }
        env.data ?: error("Empty native payload")
    }

    private inline fun <reified T> unwrapNullable(raw: String?): Result<T?> = runCatching {
        if (raw.isNullOrBlank()) {
            error("Native JNI returned null response")
        }
        val env = json.decodeFromString<ApiEnvelope<T>>(raw)
        if (!env.ok) {
            error(env.error ?: "Unknown native error")
        }
        env.data
    }

    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private val HOME_SPEC = CacheSpec(ttlMs = 20 * MIN, maxStaleMs = 24 * HOUR)
    private val SHORTS_SPEC = CacheSpec(ttlMs = 10 * MIN, maxStaleMs = 2 * HOUR)
    private val PAGE_SPEC = CacheSpec(ttlMs = 30 * MIN, maxStaleMs = 24 * HOUR)
    // short TTL: offline, native returns history-only suggestions as a "successful" payload
    private val SUGGEST_SPEC = CacheSpec(ttlMs = 2 * HOUR, maxStaleMs = 24 * HOUR)

    /** Settings that change what a feed contains; touching any of them drops cached feeds. */
    private val FEED_SETTING_KEYS = setOf(
        "region", "content_language", "ui_language", "hide_shorts", "hide_live", "hide_upcoming",
        "hide_watched_in_feed", "hide_explore", "blocked_keywords", "blocked_channels",
        "dearrow_titles", "dearrow_thumbnails", "ipv4_only", "proxy"
    )

    private var feedCache: ApiDiskCache? = null
    private var suggestCache: ApiDiskCache? = null
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inflight = HashMap<String, Deferred<String?>>()

    /**
     * Stale-while-revalidate over the native JSON envelope. A servable entry returns instantly;
     * a past-TTL entry is also refreshed in the background so the next open is fresh. Concurrent
     * identical requests share one native call, which finishes even if the caller leaves.
     */
    private suspend fun cachedRaw(
        cache: ApiDiskCache?,
        key: String,
        spec: CacheSpec,
        force: Boolean,
        fetch: () -> String?
    ): String? {
        if (cache != null && !force) {
            val hit = cache.get(key)
            // Offline: any saved copy beats an error, however old, and there is nothing to revalidate.
            if (hit != null && !Connectivity.isOnline) return hit.raw
            if (hit != null && CachePolicy.isServable(hit.ageMs, spec.maxStaleMs)) {
                if (!CachePolicy.isFresh(hit.ageMs, spec.ttlMs)) {
                    appScope.launch { fetchShared(cache, key, fetch) }
                }
                return hit.raw
            }
        }
        if (!Connectivity.isOnline) return OFFLINE_ENVELOPE
        return fetchShared(cache, key, fetch)
    }

    // Fail fast instead of waiting out network timeouts with no connection.
    private const val OFFLINE_ENVELOPE = "{\"ok\":false,\"error\":\"${Connectivity.OFFLINE_ERROR}\"}"

    private inline fun nativeOrOffline(call: () -> String?): String? =
        if (Connectivity.isOnline) call() else OFFLINE_ENVELOPE

    private suspend fun fetchShared(cache: ApiDiskCache?, key: String, fetch: () -> String?): String? {
        val job = synchronized(inflight) {
            inflight.getOrPut(key) {
                appScope.async {
                    try {
                        fetch()?.also { raw ->
                            if (CachePolicy.isOkEnvelope(raw)) cache?.put(key, raw)
                        }
                    } finally {
                        synchronized(inflight) { inflight.remove(key) }
                    }
                }
            }
        }
        return job.await()
    }

    fun cacheSizeBytes(): Long = (feedCache?.sizeBytes() ?: 0L) + (suggestCache?.sizeBytes() ?: 0L)

    fun clearApiCache(): Int = (feedCache?.clear() ?: 0) + (suggestCache?.clear() ?: 0)

    private fun invalidateSuggestions() {
        suggestCache?.clear()
    }

    suspend fun initCore(dataDir: String): Result<InitPayload> = withContext(Dispatchers.IO) {
        val root = File(dataDir, "net_cache")
        feedCache = ApiDiskCache.open(root, "feed", 24L * 1024 * 1024)
        suggestCache = ApiDiskCache.open(root, "suggest", 1L * 1024 * 1024)
        // resolve hosts in parallel so the first feed and thumbnails skip a DNS round-trip
        listOf("www.youtube.com", "youtubei.googleapis.com", "i.ytimg.com", "yt3.ggpht.com").forEach { host ->
            appScope.launch { runCatching { java.net.InetAddress.getAllByName(host) } }
        }
        unwrap(NativeBridge.initCore(dataDir))
    }

    suspend fun getHomeCategories(): Result<List<CategoryDto>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getHomeCategories())
        }

    suspend fun getHomeFeed(
        tabIdx: Int,
        continuation: String = "",
        forceRefresh: Boolean = false
    ): Result<FeedPayload> = withContext(Dispatchers.IO) {
        if (continuation.isNotEmpty()) {
            unwrap(nativeOrOffline { NativeBridge.getHomeFeed(tabIdx, continuation) })
        } else {
            unwrap(
                cachedRaw(feedCache, CachePolicy.feedKey("home", tabIdx), HOME_SPEC, forceRefresh) {
                    NativeBridge.getHomeFeed(tabIdx, "")
                }
            )
        }
    }

    suspend fun searchVideos(query: String, continuation: String = ""): Result<FeedPayload> =
        withContext(Dispatchers.IO) {
            unwrap(nativeOrOffline { NativeBridge.searchVideos(query, continuation) })
        }

    suspend fun getSuggestions(query: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            unwrap(
                cachedRaw(suggestCache, CachePolicy.feedKey("sug", query.trim().lowercase()), SUGGEST_SPEC, false) {
                    NativeBridge.getSuggestions(query)
                }
            )
        }

    suspend fun getSuggestionsDetailed(query: String): Result<List<SearchSuggestionDto>> =
        withContext(Dispatchers.IO) {
            unwrap(
                cachedRaw(suggestCache, CachePolicy.feedKey("sug_det", query.trim().lowercase()), SUGGEST_SPEC, false) {
                    NativeBridge.getSuggestionsDetailed(query)
                }
            )
        }

    suspend fun getWatchBundle(
        videoId: String,
        quality: Int = -1,
        audioOnly: Boolean = false
    ): Result<WatchBundle> = withContext(Dispatchers.IO) {
        val q = if (DataSaver.enabled && !audioOnly) {
            val userDefault = if (quality < 0) getSettings().getOrNull()?.defaultQuality ?: 0 else 0
            DataSaverPolicy.capQuality(quality, userDefault)
        } else {
            quality
        }
        unwrap(nativeOrOffline { NativeBridge.getWatchBundle(videoId, q, audioOnly) })
    }

    suspend fun getWatchBundleForDownload(
        videoId: String,
        quality: Int = -1,
        audioOnly: Boolean = false
    ): Result<WatchBundle> = withContext(Dispatchers.IO) {
        unwrap(NativeBridge.getWatchBundleNoHistory(videoId, quality, audioOnly))
    }

    suspend fun getChannel(channelId: String, forceRefresh: Boolean = false): Result<ChannelPayload> =
        getChannelTab(channelId, "", forceRefresh)

    suspend fun getSubscriptions(): Result<List<SubscriptionItem>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getSubscriptions())
        }

    suspend fun getSubscriptionsFeed(refresh: Boolean = false): Result<List<VideoItem>> =
        withContext(Dispatchers.IO) {
            // refresh=false is served by the core's local store, so only a forced refresh needs the network
            unwrap(if (refresh) nativeOrOffline { NativeBridge.getSubscriptionsFeed(true) } else NativeBridge.getSubscriptionsFeed(false))
        }

    suspend fun toggleSubscribe(
        channelId: String,
        name: String,
        avatar: String?
    ): Result<ToggleSubPayload> = withContext(Dispatchers.IO) {
        unwrap<ToggleSubPayload>(NativeBridge.toggleSubscribe(channelId, name, avatar ?: "")).also {
            SyncFeedback.report(it.exceptionOrNull(), it.getOrNull()?.localOnly == true)
        }.onSuccess {
            // channel pages embed is_subscribed
            feedCache?.remove(CachePolicy.feedKey("chan", channelId.trim(), ""))
        }
    }

    suspend fun getHistory(query: String = "", limit: Int = 100): Result<List<HistoryEntry>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getHistory(query, limit))
        }

    suspend fun recordProgress(video: VideoItem, progress: Double, duration: Double): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.recordProgress(json.encodeToString(video), progress, duration))
        }

    suspend fun clearHistory(): Result<Boolean> = withContext(Dispatchers.IO) {
        unwrap(NativeBridge.clearHistory())
    }

    suspend fun getWatchInsights(): Result<WatchInsightsDto> = withContext(Dispatchers.IO) {
        unwrap(NativeBridge.getWatchInsights())
    }

    suspend fun getPlaylists(): Result<List<LocalPlaylistSummary>> = withContext(Dispatchers.IO) {
        unwrap(NativeBridge.getPlaylists())
    }

    suspend fun getPlaylistVideos(playlistId: Long): Result<List<VideoItem>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getPlaylistVideos(playlistId))
        }

    suspend fun createPlaylist(name: String): Result<LocalPlaylistSummary> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.createPlaylist(name))
        }

    suspend fun addToPlaylist(playlistId: Long, video: VideoItem): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.addToPlaylist(playlistId, json.encodeToString(video)))
        }

    suspend fun getNotes(videoId: String): Result<List<VideoNoteDto>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getNotes(videoId))
        }

    suspend fun addNote(video: VideoItem, timeSecs: Double, note: String): Result<CreatedIdDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.addNote(json.encodeToString(video), timeSecs, note))
        }

    suspend fun deleteNote(noteId: Long): Result<Boolean> = withContext(Dispatchers.IO) {
        unwrap(NativeBridge.deleteNote(noteId))
    }

    suspend fun getSettings(): Result<AppSettings> = withContext(Dispatchers.IO) {
        unwrap(NativeBridge.getSettings())
    }

    suspend fun updateSettingsPatch(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): Result<AppSettings> =
        withContext(Dispatchers.IO) {
            val obj: JsonObject = buildJsonObject(block)
            unwrap<AppSettings>(NativeBridge.updateSettingsPatch(obj.toString())).onSuccess {
                if (obj.keys.any { k -> k in FEED_SETTING_KEYS }) clearApiCache()
            }
        }

    suspend fun getTranslations(lang: String): Result<TranslationsPayload> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getTranslations(lang))
        }

    suspend fun invalidateStream(videoId: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.invalidateStream(videoId))
        }

    suspend fun getComments(token: String): Result<CommentPageDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getComments(token))
        }

    /** Posts a top-level comment as the connected account. Failure message is `sync:<code>`. */
    suspend fun postComment(videoId: String, commentsToken: String, text: String): Result<CommentDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.postComment(videoId, commentsToken, text))
        }

    /** Replies to a top-level comment; [pageToken] is the page the comment was listed on. */
    suspend fun replyComment(commentId: String, pageToken: String, text: String): Result<CommentDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.replyComment(commentId, pageToken, text))
        }

    suspend fun getShortsFeed(continuation: String = "", forceRefresh: Boolean = false): Result<FeedPayload> =
        withContext(Dispatchers.IO) {
            if (continuation.isNotEmpty()) {
                unwrap(NativeBridge.getShortsFeed(continuation))
            } else {
                unwrap(
                    cachedRaw(feedCache, CachePolicy.feedKey("shorts"), SHORTS_SPEC, forceRefresh) {
                        NativeBridge.getShortsFeed("")
                    }
                )
            }
        }

    suspend fun searchVideosFiltered(
        query: String,
        sort: Int = 0,
        date: Int = 0,
        duration: Int = 0,
        kind: Int = 0,
        continuation: String = ""
    ): Result<FeedPayload> = withContext(Dispatchers.IO) {
        unwrap(NativeBridge.searchVideosFiltered(query, sort, date, duration, kind, continuation))
    }

    suspend fun searchVideosFilteredV2(
        query: String,
        sort: Int = 0,
        date: Int = 0,
        duration: Int = 0,
        kind: Int = 0,
        featuresMask: Int = 0,
        continuation: String = ""
    ): Result<FeedPayload> = withContext(Dispatchers.IO) {
        val raw = NativeBridge.searchVideosFilteredV2(query, sort, date, duration, kind, featuresMask, continuation)
        // native search adds the query to history, which suggestions embed
        if (continuation.isEmpty()) invalidateSuggestions()
        unwrap(raw)
    }

    suspend fun getSearchHistory(prefix: String = ""): Result<List<String>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getSearchHistory(prefix))
        }

    suspend fun removeSearchHistory(query: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap<Boolean>(NativeBridge.removeSearchHistory(query)).also { invalidateSuggestions() }
        }

    suspend fun clearSearchHistory(): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap<Boolean>(NativeBridge.clearSearchHistory()).also { invalidateSuggestions() }
        }

    suspend fun getChannelTab(
        channelId: String,
        tabParams: String = "",
        forceRefresh: Boolean = false
    ): Result<ChannelPayload> = withContext(Dispatchers.IO) {
        val cid = channelId.trim()
        // only the default tab is persisted: other tabs are cheap, rarely re-opened, and many
        unwrap(
            cachedRaw(
                if (tabParams.isEmpty()) feedCache else null,
                CachePolicy.feedKey("chan", cid, tabParams),
                PAGE_SPEC,
                forceRefresh
            ) { NativeBridge.getChannelTab(channelId, tabParams) }
        )
    }

    suspend fun searchChannel(channelId: String, query: String): Result<FeedPayload> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.searchChannel(channelId, query))
        }

    suspend fun getOnlinePlaylist(playlistId: String, forceRefresh: Boolean = false): Result<OnlinePlaylistPayload> =
        withContext(Dispatchers.IO) {
            unwrap(
                cachedRaw(feedCache, CachePolicy.feedKey("pl", playlistId.trim()), PAGE_SPEC, forceRefresh) {
                    NativeBridge.getOnlinePlaylist(playlistId)
                }
            )
        }

    suspend fun getOnlinePlaylistMore(continuation: String): Result<OnlinePlaylistMoreDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getOnlinePlaylistMore(continuation))
        }

    suspend fun renamePlaylist(id: Long, name: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.renamePlaylist(id, name))
        }

    suspend fun deletePlaylist(id: Long): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.deletePlaylist(id))
        }

    suspend fun removeFromPlaylist(id: Long, videoId: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.removeFromPlaylist(id, videoId))
        }

    suspend fun moveInPlaylist(id: Long, videoId: String, delta: Long): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.moveInPlaylist(id, videoId, delta))
        }

    suspend fun getSavedPlaylists(): Result<List<PlaylistItem>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getSavedPlaylists())
        }

    suspend fun toggleSavePlaylist(playlist: PlaylistItem): Result<SavedPayload> =
        withContext(Dispatchers.IO) {
            unwrap<SavedPayload>(NativeBridge.toggleSavePlaylist(json.encodeToString(playlist))).onSuccess {
                // playlist pages embed is_saved
                feedCache?.remove(CachePolicy.feedKey("pl", playlist.id.trim()))
            }
        }

    suspend fun setVideoRating(videoId: String, rating: Int): Result<RatingPayload> =
        withContext(Dispatchers.IO) {
            unwrap<RatingPayload>(NativeBridge.setVideoRating(videoId, rating)).also {
                SyncFeedback.report(it.exceptionOrNull(), it.getOrNull()?.localOnly == true)
            }
        }

    suspend fun getTranscript(captionUrl: String): Result<List<TranscriptCueDto>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getTranscript(captionUrl))
        }

    suspend fun getLiveChat(token: String): Result<LiveChatBatchDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getLiveChat(token))
        }

    suspend fun getLocaleOptions(): Result<LocaleOptionsPayload> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getLocaleOptions())
        }

    suspend fun blockChannel(channelId: String, name: String): Result<AppSettings> =
        withContext(Dispatchers.IO) {
            unwrap<AppSettings>(NativeBridge.blockChannel(channelId, name)).onSuccess { clearApiCache() }
        }

    suspend fun unblockChannel(channelId: String): Result<AppSettings> =
        withContext(Dispatchers.IO) {
            unwrap<AppSettings>(NativeBridge.unblockChannel(channelId)).onSuccess { clearApiCache() }
        }

    suspend fun exportBackupJson(): Result<String> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.exportBackupJson())
        }

    suspend fun importBackupText(content: String): Result<ImportReportDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.importBackupText(content))
        }

    suspend fun trimOldHistory(days: Long): Result<RemovedCountDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.trimOldHistory(days))
        }

    suspend fun optimizeDatabase(): Result<String> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.optimizeDatabase())
        }

    suspend fun getDbStats(): Result<DbStatsDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getDbStats())
        }

    suspend fun getProfiles(): Result<List<ProfileDto>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getProfiles())
        }

    suspend fun createProfile(name: String, color: Int): Result<LocalPlaylistSummary> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.createProfile(name, color))
        }

    suspend fun deleteProfile(id: Long): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.deleteProfile(id))
        }

    suspend fun renameProfile(id: Long, name: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.renameProfile(id, name))
        }

    suspend fun setProfileChannel(profileId: Long, channelId: String, member: Boolean): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.setProfileChannel(profileId, channelId, member))
        }

    suspend fun removeHistoryItem(videoId: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.removeHistoryItem(videoId))
        }

    suspend fun getChannelSpeed(channelId: String): Result<Double?> =
        withContext(Dispatchers.IO) {
            unwrapNullable(NativeBridge.getChannelSpeed(channelId))
        }

    suspend fun setChannelSpeed(channelId: String, speed: Double): Result<Double?> =
        withContext(Dispatchers.IO) {
            unwrapNullable(NativeBridge.setChannelSpeed(channelId, speed))
        }

    suspend fun getContinueWatching(limit: Int = 10): Result<List<ContinueWatchingItemDto>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getContinueWatching(limit))
        }

    suspend fun dismissContinueWatching(videoId: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.dismissContinueWatching(videoId))
        }

    suspend fun getAuthStatus(): Result<AuthStatusDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getAuthStatus())
        }

    suspend fun authStartLogin(): Result<DeviceCodeDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.authStartLogin())
        }

    suspend fun authPollLogin(dc: DeviceCodeDto): Result<AuthPollDto> =
        withContext(Dispatchers.IO) {
            unwrap<AuthPollDto>(
                NativeBridge.authPollLogin(
                    dc.deviceCode,
                    dc.userCode,
                    dc.verificationUrl,
                    dc.interval,
                    dc.expiresIn
                )
            ).onSuccess { if (it.account != null) clearApiCache() }
        }

    suspend fun authSignOut(): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap<Boolean>(NativeBridge.authSignOut()).onSuccess { clearApiCache() }
        }

    suspend fun authSyncNow(): Result<AuthSyncResultDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.authSyncNow())
        }

    suspend fun authMyPlaylists(): Result<List<PlaylistItem>> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.authMyPlaylists())
        }

    suspend fun authSendLiveChat(channelId: String, videoId: String, message: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.authSendLiveChat(channelId, videoId, message))
        }

    suspend fun webConnectCookies(cookieHeader: String): Result<WebConnectResultDto> =
        withContext(Dispatchers.IO) {
            unwrap<WebConnectResultDto>(NativeBridge.webConnectCookies(cookieHeader)).onSuccess { clearApiCache() }
        }

    suspend fun webImportCookiesTxt(text: String): Result<WebConnectResultDto> =
        withContext(Dispatchers.IO) {
            unwrap<WebConnectResultDto>(NativeBridge.webImportCookiesTxt(text)).onSuccess { clearApiCache() }
        }

    suspend fun webDisconnect(): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap<Boolean>(NativeBridge.webDisconnect()).onSuccess { clearApiCache() }
        }

    suspend fun webReportWatch(
        event: String,
        videoId: String,
        positionSecs: Double = 0.0,
        durationSecs: Double = 0.0,
        playing: Boolean = true
    ): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.webReportWatch(event, videoId, positionSecs, durationSecs, playing))
        }

    suspend fun clearFeedCache(): Result<RemovedCountDto> =
        withContext(Dispatchers.IO) {
            val res = unwrap<RemovedCountDto>(NativeBridge.clearFeedCache())
            val api = clearApiCache()
            res.map { it.copy(removed = it.removed + api) }
        }

    suspend fun clearStreamCache(): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.clearStreamCache())
        }

    suspend fun prefetchVideo(videoId: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            if (DataSaver.enabled || !Connectivity.isOnline) Result.success(false)
            else unwrap(NativeBridge.prefetchVideo(videoId))
        }

    suspend fun sponsorViewed(uuid: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.sponsorViewed(uuid))
        }

    suspend fun resolveYouTubeUrl(url: String): Result<ResolvedUrlDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.resolveYouTubeUrl(url))
        }

    suspend fun getRelatedMore(continuation: String): Result<RelatedMoreDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getRelatedMore(continuation))
        }

    suspend fun sponsorVote(uuid: String, upvote: Boolean): Result<SponsorVoteDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.sponsorVote(uuid, upvote))
        }

    suspend fun getSponsorStats(): Result<SponsorStatsDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getSponsorStats())
        }

    suspend fun getDiagnosticReport(): Result<String> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.getDiagnosticReport())
        }

    suspend fun dedupPlaylist(id: Long): Result<DedupResultDto> =
        withContext(Dispatchers.IO) {
            unwrap(NativeBridge.dedupPlaylist(id))
        }

    suspend fun encodePcmFileToMp3(
        pcmPath: String,
        mp3Path: String,
        sampleRate: Int,
        channels: Int,
        bitrateKbps: Int = 192,
        title: String = "",
        artist: String = "",
        album: String = "WeTube Stream"
    ): Result<Long> =
        withContext(Dispatchers.IO) {
            unwrap(
                NativeBridge.encodePcmFileToMp3(
                    pcmPath,
                    mp3Path,
                    sampleRate,
                    channels,
                    bitrateKbps,
                    title,
                    artist,
                    album
                )
            )
        }
}
