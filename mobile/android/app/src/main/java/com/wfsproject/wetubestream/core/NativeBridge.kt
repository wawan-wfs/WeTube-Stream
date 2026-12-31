package com.wfsproject.wetubestream.core

object NativeBridge {
    init {
        System.loadLibrary("wetube_android_ffi")
    }

    external fun initCore(dataDir: String): String?
    external fun getHomeCategories(): String?
    external fun getHomeFeed(tabIdx: Int, continuation: String): String?
    external fun searchVideos(query: String, continuation: String): String?
    external fun getSuggestions(query: String): String?
    external fun getSuggestionsDetailed(query: String): String?
    external fun getWatchBundle(videoId: String, quality: Int, audioOnly: Boolean): String?
    external fun getWatchBundleNoHistory(videoId: String, quality: Int, audioOnly: Boolean): String?
    external fun getChannel(channelId: String): String?
    external fun getSubscriptions(): String?
    external fun getSubscriptionsFeed(refresh: Boolean): String?
    external fun toggleSubscribe(channelId: String, name: String, avatar: String): String?
    external fun getHistory(query: String, limit: Int): String?
    external fun recordProgress(videoJson: String, progress: Double, duration: Double): String?
    external fun clearHistory(): String?
    external fun getWatchInsights(): String?
    external fun getPlaylists(): String?
    external fun getPlaylistVideos(playlistId: Long): String?
    external fun createPlaylist(name: String): String?
    external fun addToPlaylist(playlistId: Long, videoJson: String): String?
    external fun getNotes(videoId: String): String?
    external fun addNote(videoJson: String, timeSecs: Double, note: String): String?
    external fun deleteNote(noteId: Long): String?
    external fun getSettings(): String?
    external fun updateSettingsPatch(patchJson: String): String?
    external fun getTranslations(lang: String): String?
    external fun invalidateStream(videoId: String): String?
    external fun getComments(token: String): String?
    external fun postComment(videoId: String, commentsToken: String, text: String): String?
    external fun replyComment(commentId: String, pageToken: String, text: String): String?
    external fun getShortsFeed(continuation: String): String?
    external fun searchVideosFiltered(
        query: String,
        sort: Int,
        date: Int,
        duration: Int,
        kind: Int,
        continuation: String
    ): String?
    external fun getSearchHistory(prefix: String): String?
    external fun removeSearchHistory(query: String): String?
    external fun clearSearchHistory(): String?
    external fun getChannelTab(channelId: String, tabParams: String): String?
    external fun searchChannel(channelId: String, query: String): String?
    external fun getOnlinePlaylist(playlistId: String): String?
    external fun renamePlaylist(id: Long, name: String): String?
    external fun deletePlaylist(id: Long): String?
    external fun removeFromPlaylist(id: Long, videoId: String): String?
    external fun moveInPlaylist(id: Long, videoId: String, delta: Long): String?
    external fun getSavedPlaylists(): String?
    external fun toggleSavePlaylist(playlistJson: String): String?
    external fun setVideoRating(videoId: String, rating: Int): String?
    external fun getTranscript(captionUrl: String): String?
    external fun getLiveChat(token: String): String?
    external fun getLocaleOptions(): String?
    external fun blockChannel(channelId: String, name: String): String?
    external fun unblockChannel(channelId: String): String?
    external fun exportBackupJson(): String?
    external fun importBackupText(content: String): String?
    external fun trimOldHistory(days: Long): String?
    external fun optimizeDatabase(): String?
    external fun getDbStats(): String?
    external fun getProfiles(): String?
    external fun createProfile(name: String, color: Int): String?
    external fun deleteProfile(id: Long): String?
    external fun setProfileChannel(profileId: Long, channelId: String, member: Boolean): String?
    external fun searchVideosFilteredV2(
        query: String,
        sort: Int,
        date: Int,
        duration: Int,
        kind: Int,
        featuresMask: Int,
        continuation: String,
    ): String?

    external fun removeHistoryItem(videoId: String): String?
    external fun renameProfile(id: Long, name: String): String?
    external fun getChannelSpeed(channelId: String): String?
    external fun setChannelSpeed(channelId: String, speed: Double): String?
    external fun getOnlinePlaylistMore(continuation: String): String?
    external fun getContinueWatching(limit: Int): String?
    external fun dismissContinueWatching(videoId: String): String?
    external fun getAuthStatus(): String?
    external fun authStartLogin(): String?
    external fun authPollLogin(
        deviceCode: String,
        userCode: String,
        verificationUrl: String,
        interval: Long,
        expiresIn: Long
    ): String?

    external fun authSignOut(): String?
    external fun authSyncNow(): String?
    external fun authMyPlaylists(): String?
    external fun authSendLiveChat(channelId: String, videoId: String, message: String): String?
    external fun webConnectCookies(cookieHeader: String): String?
    external fun webImportCookiesTxt(text: String): String?
    external fun webDisconnect(): String?
    external fun webReportWatch(
        event: String,
        videoId: String,
        positionSecs: Double,
        durationSecs: Double,
        playing: Boolean
    ): String?

    external fun clearFeedCache(): String?
    external fun clearStreamCache(): String?
    external fun prefetchVideo(videoId: String): String?
    external fun sponsorViewed(uuid: String): String?
    external fun resolveYouTubeUrl(url: String): String?
    external fun getRelatedMore(continuation: String): String?
    external fun sponsorVote(uuid: String, upvote: Boolean): String?
    external fun getSponsorStats(): String?
    external fun getDiagnosticReport(): String?
    external fun dedupPlaylist(id: Long): String?
    external fun encodePcmFileToMp3(
        pcmPath: String,
        mp3Path: String,
        sampleRate: Int,
        channels: Int,
        bitrateKbps: Int,
        title: String,
        artist: String,
        album: String
    ): String?
}
