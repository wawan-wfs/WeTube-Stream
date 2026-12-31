package com.wfsproject.wetubestream.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ApiEnvelope<T>(
    val ok: Boolean,
    val data: T? = null,
    val error: String? = null
)

@Serializable
data class VideoItem(
    val id: String = "",
    val title: String = "",
    @SerialName("channel_name") val channelName: String = "",
    @SerialName("channel_id") val channelId: String? = null,
    @SerialName("channel_avatar") val channelAvatar: String? = null,
    val thumbnail: String = "",
    @SerialName("duration_text") val durationText: String? = null,
    @SerialName("duration_secs") val durationSecs: Long? = null,
    @SerialName("views_text") val viewsText: String? = null,
    @SerialName("published_text") val publishedText: String? = null,
    @SerialName("description_snippet") val descriptionSnippet: String? = null,
    @SerialName("is_live") val isLive: Boolean = false,
    @SerialName("is_short") val isShort: Boolean = false,
    @SerialName("is_upcoming") val isUpcoming: Boolean = false
)

@Serializable
data class ChannelItem(
    val id: String = "",
    val name: String = "",
    val avatar: String? = null,
    val handle: String? = null,
    @SerialName("subscribers_text") val subscribersText: String? = null,
    @SerialName("video_count_text") val videoCountText: String? = null,
    val description: String? = null
)

@Serializable
data class PlaylistItem(
    val id: String = "",
    val title: String = "",
    val thumbnail: String? = null,
    @SerialName("channel_name") val channelName: String? = null,
    @SerialName("channel_id") val channelId: String? = null,
    @SerialName("video_count_text") val videoCountText: String? = null,
    @SerialName("first_video_id") val firstVideoId: String? = null
)

@Serializable
data class LanguageOption(
    val code: String,
    val name: String
)

@Serializable
data class CategoryDto(
    val index: Int,
    val title: String
)

@Serializable
data class SearchSuggestionDto(
    val text: String = "",
    @SerialName("is_history") val isHistory: Boolean = false
)

@Serializable
data class TranslationsPayload(
    val lang: String,
    val strings: Map<String, String> = emptyMap(),
    val languages: List<LanguageOption> = emptyList()
)

@Serializable
data class BlockedChannelDto(
    val id: String = "",
    val name: String = ""
)

@Serializable
data class AppSettings(
    @SerialName("ui_language") val uiLanguage: String = "en",
    val theme: String = "dark",
    val accent: Long = 0xFF0033,
    @SerialName("oled_black") val oledBlack: Boolean = false,
    @SerialName("high_contrast") val highContrast: Boolean = false,
    @SerialName("default_quality") val defaultQuality: Int = 0,
    val sponsorblock: Boolean = true,
    @SerialName("dearrow_titles") val dearrowTitles: Boolean = false,
    val ryd: Boolean = true,
    @SerialName("background_play") val backgroundPlay: Boolean = true,
    @SerialName("ipv4_only") val ipv4Only: Boolean = true,
    val incognito: Boolean = false,
    @SerialName("history_enabled") val historyEnabled: Boolean = true,
    val region: String = "US",
    @SerialName("content_language") val contentLanguage: String = "en",
    @SerialName("hide_shorts") val hideShorts: Boolean = false,
    @SerialName("blocked_keywords") val blockedKeywords: List<String> = emptyList(),
    @SerialName("blocked_channels") val blockedChannels: List<BlockedChannelDto> = emptyList(),
    @SerialName("ambient_mode") val ambientMode: Boolean = true,
    @SerialName("stable_volume") val stableVolume: Boolean = false,
    @SerialName("audio_preset") val audioPreset: String = "flat",
    @SerialName("audio_boost_mb") val audioBoostMb: Int = 0,
    @SerialName("eq_custom_bands") val eqCustomBands: List<Float> = List(10) { 0f },
    @SerialName("eq_preamp_db") val eqPreampDb: Float = 0f,
    @SerialName("eq_bass_db") val eqBassDb: Float = 0f,
    @SerialName("eq_treble_db") val eqTrebleDb: Float = 0f,
    @SerialName("eq_pitch_semitones") val eqPitchSemitones: Float = 0f,
    @SerialName("eq_surround") val eqSurround: Int = 0,
    @SerialName("eq_reverb") val eqReverb: String = "none",
    @SerialName("karaoke_mode") val karaokeMode: String = "off",
    @SerialName("jump_ahead") val jumpAhead: Boolean = true,
    @SerialName("resume_playback") val resumePlayback: Boolean = false,
    @SerialName("check_updates") val checkUpdates: Boolean = true,
    val version: String = "1.0.0",
    @SerialName("dearrow_thumbnails") val dearrowThumbnails: Boolean = false,
    @SerialName("hide_live") val hideLive: Boolean = false,
    @SerialName("hide_related") val hideRelated: Boolean = false,
    @SerialName("hide_view_counts") val hideViewCounts: Boolean = false,
    @SerialName("hide_comments") val hideComments: Boolean = false,
    @SerialName("hide_description") val hideDescription: Boolean = false,
    @SerialName("hide_chapters") val hideChapters: Boolean = false,
    @SerialName("hide_watched_in_feed") val hideWatchedInFeed: Boolean = false,
    @SerialName("default_speed") val defaultSpeed: Double = 1.0,
    @SerialName("remember_speed_per_channel") val rememberSpeedPerChannel: Boolean = true,
    @SerialName("seek_step") val seekStep: Double = 5.0,
    @SerialName("captions_enabled") val captionsEnabled: Boolean = false,
    @SerialName("captions_lang") val captionsLang: String = "en",
    @SerialName("caption_size") val captionSize: Int = 100,
    @SerialName("caption_font") val captionFont: String = "sans",
    @SerialName("caption_color") val captionColor: Long = 0xFFFFFF,
    @SerialName("caption_bg_opacity") val captionBgOpacity: Int = 75,
    @SerialName("caption_edge") val captionEdge: String = "outline-shadow",
    @SerialName("show_storyboard") val showStoryboard: Boolean = true,
    @SerialName("show_heatmap") val showHeatmap: Boolean = true,
    @SerialName("shorts_autoadvance") val shortsAutoadvance: Boolean = false,
    @SerialName("show_continue_watching") val showContinueWatching: Boolean = true,
    @SerialName("sb_actions") val sbActions: Map<String, String> = emptyMap(),
    @SerialName("autoplay_next") val autoplayNext: Boolean = true,
    @SerialName("hide_upcoming") val hideUpcoming: Boolean = false,
    @SerialName("search_history_enabled") val searchHistoryEnabled: Boolean = true,
    @SerialName("sb_min_duration") val sbMinDuration: Double = 0.0,
    @SerialName("sb_notify") val sbNotify: Boolean = true,
    @SerialName("controls_hide_ms") val controlsHideMs: Long = 2500L,
    @SerialName("exit_fullscreen_at_end") val exitFullscreenAtEnd: Boolean = true,
    @SerialName("original_audio") val originalAudio: Boolean = true
)

@Serializable
data class InitPayload(
    val settings: AppSettings,
    val i18n: TranslationsPayload,
    val categories: List<CategoryDto> = emptyList()
)

@Serializable
data class FeedPayload(
    val videos: List<VideoItem> = emptyList(),
    val channels: List<ChannelItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val continuation: String? = null
)

@Serializable
data class ChapterDto(
    val title: String = "",
    @SerialName("start_secs") val startSecs: Double = 0.0,
    val thumbnail: String? = null
)

@Serializable
data class CaptionDto(
    val lang: String = "",
    val name: String = "",
    val url: String = "",
    val auto: Boolean = false
)

@Serializable
data class StoryboardDto(
    @SerialName("url_template") val urlTemplate: String = "",
    val width: Int = 160,
    val height: Int = 90,
    val count: Int = 0,
    val cols: Int = 5,
    val rows: Int = 5,
    @SerialName("interval_ms") val intervalMs: Int = 2000
)

@Serializable
data class HeatmapPointDto(
    @SerialName("start_secs") val startSecs: Double = 0.0,
    @SerialName("duration_secs") val durationSecs: Double = 0.0,
    val intensity: Float = 0f
)

@Serializable
data class SponsorSegmentDto(
    val uuid: String = "",
    val category: String = "",
    @SerialName("category_name") val categoryName: String = "",
    val action: String = "off",
    @SerialName("start_secs") val startSecs: Double = 0.0,
    @SerialName("end_secs") val endSecs: Double = 0.0
)

@Serializable
data class WatchBundle(
    val video: VideoItem = VideoItem(),
    val title: String = "",
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("dearrow_applied") val dearrowApplied: Boolean = false,
    @SerialName("views_text") val viewsText: String = "",
    @SerialName("date_text") val dateText: String = "",
    @SerialName("likes_text") val likesText: String? = null,
    val dislikes: Long? = null,
    @SerialName("likes_count") val likesCount: Long? = null,
    val description: String = "",
    @SerialName("channel_id") val channelId: String = "",
    @SerialName("channel_name") val channelName: String = "",
    @SerialName("channel_avatar") val channelAvatar: String? = null,
    @SerialName("subscribers_text") val subscribersText: String? = null,
    @SerialName("is_subscribed") val isSubscribed: Boolean = false,
    @SerialName("is_live") val isLive: Boolean = false,
    @SerialName("duration_secs") val durationSecs: Long = 0,
    @SerialName("resume_secs") val resumeSecs: Double = 0.0,
    @SerialName("video_url") val videoUrl: String? = null,
    @SerialName("audio_url") val audioUrl: String? = null,
    @SerialName("muxed_url") val muxedUrl: String? = null,
    @SerialName("muxed_height") val muxedHeight: Int? = null,
    @SerialName("hls_url") val hlsUrl: String? = null,
    @SerialName("hls_only") val hlsOnly: Boolean = false,
    @SerialName("stream_source") val streamSource: String = "",
    @SerialName("comments_token") val commentsToken: String? = null,
    @SerialName("comment_count_text") val commentCountText: String? = null,
    @SerialName("comments_sort_top") val commentsSortTop: String? = null,
    @SerialName("comments_sort_new") val commentsSortNew: String? = null,
    @SerialName("live_chat_token") val liveChatToken: String? = null,
    @SerialName("live_chat_all_token") val liveChatAllToken: String? = null,
    @SerialName("heatmap_peak_secs") val heatmapPeakSecs: Double? = null,
    val heatmap: List<HeatmapPointDto> = emptyList(),
    val storyboard: StoryboardDto? = null,
    @SerialName("user_rating") val userRating: Int = 0,
    val qualities: List<Int> = listOf(1080, 720, 480, 360),
    @SerialName("selected_quality") val selectedQuality: Int = 1080,
    val chapters: List<ChapterDto> = emptyList(),
    val captions: List<CaptionDto> = emptyList(),
    @SerialName("sponsor_segments") val sponsorSegments: List<SponsorSegmentDto> = emptyList(),
    val related: List<VideoItem> = emptyList(),
    @SerialName("related_continuation") val relatedContinuation: String? = null
)

@Serializable
data class ChannelTabDto(
    val title: String = "",
    val params: String? = null,
    val selected: Boolean = false
)

@Serializable
data class ChannelPayload(
    val info: ChannelItem = ChannelItem(),
    val banner: String? = null,
    val tabs: List<ChannelTabDto> = emptyList(),
    val videos: List<VideoItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val continuation: String? = null,
    @SerialName("is_subscribed") val isSubscribed: Boolean = false
)

@Serializable
data class SubscriptionItem(
    @SerialName("channel_id") val channelId: String = "",
    val name: String = "",
    val avatar: String? = null
)

@Serializable
data class ToggleSubPayload(
    val subscribed: Boolean = false,
    val synced: Boolean = false,
    @SerialName("local_only") val localOnly: Boolean = false
)

@Serializable
data class HistoryEntry(
    val video: VideoItem = VideoItem(),
    @SerialName("watched_at") val watchedAt: Long = 0,
    val progress: Double = 0.0,
    val duration: Double = 0.0
)

@Serializable
data class ChannelStatDto(
    @SerialName("channel_name") val channelName: String = "",
    @SerialName("channel_id") val channelId: String? = null,
    val videos: Int = 0,
    @SerialName("watched_secs") val watchedSecs: Double = 0.0
)

@Serializable
data class DailyActivityDto(
    val day: Long = 0,
    val count: Int = 0
)

@Serializable
data class WatchInsightsDto(
    @SerialName("total_videos") val totalVideos: Int = 0,
    @SerialName("total_watched_secs") val totalWatchedSecs: Double = 0.0,
    @SerialName("completed_videos") val completedVideos: Int = 0,
    @SerialName("streak_days") val streakDays: Int = 0,
    @SerialName("top_channels") val topChannels: List<ChannelStatDto> = emptyList(),
    @SerialName("daily_activity") val dailyActivity: List<DailyActivityDto> = emptyList()
)

@Serializable
data class LocalPlaylistSummary(
    val id: Long = 0,
    val name: String = "",
    val count: Int = 0,
    @SerialName("protected") val isProtected: Boolean = false,
    val thumbnail: String? = null
)

@Serializable
data class VideoNoteDto(
    val id: Long = 0,
    @SerialName("video_id") val videoId: String = "",
    @SerialName("video_title") val videoTitle: String = "",
    @SerialName("channel_name") val channelName: String = "",
    val thumbnail: String = "",
    @SerialName("timestamp_secs") val timestampSecs: Double = 0.0,
    val note: String = "",
    @SerialName("created_at") val createdAt: Long = 0
)

@Serializable
data class CreatedIdDto(
    val id: Long = 0
)

@Serializable
data class CommentDto(
    val id: String = "",
    val author: String = "",
    @SerialName("author_id") val authorId: String? = null,
    @SerialName("author_avatar") val authorAvatar: String? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
    val text: String = "",
    val published: String = "",
    val likes: String = "",
    @SerialName("reply_count") val replyCount: String = "",
    @SerialName("replies_token") val repliesToken: String? = null,
    @SerialName("is_creator") val isCreator: Boolean = false,
    @SerialName("is_pinned") val isPinned: Boolean = false,
    val hearted: Boolean = false,
    @SerialName("page_token") val pageToken: String? = null
)

@Serializable
data class CommentPageDto(
    val comments: List<CommentDto> = emptyList(),
    val continuation: String? = null,
    @SerialName("count_text") val countText: String? = null,
    @SerialName("sort_top_token") val sortTopToken: String? = null,
    @SerialName("sort_new_token") val sortNewToken: String? = null
)

@Serializable
data class OnlinePlaylistPayload(
    val info: PlaylistItem = PlaylistItem(),
    val description: String = "",
    val videos: List<VideoItem> = emptyList(),
    val continuation: String? = null,
    @SerialName("is_saved") val isSaved: Boolean = false
)

@Serializable
data class OnlinePlaylistMoreDto(
    val videos: List<VideoItem> = emptyList(),
    val continuation: String? = null
)

@Serializable
data class TranscriptCueDto(
    val start: Double = 0.0,
    val end: Double = 0.0,
    val text: String = ""
)

@Serializable
data class LiveChatMessageDto(
    val id: String = "",
    val author: String = "",
    @SerialName("author_photo") val authorPhoto: String? = null,
    val text: String = "",
    val role: String = "viewer",
    val verified: Boolean = false,
    val paid: String? = null
)

@Serializable
data class LiveChatBatchDto(
    val messages: List<LiveChatMessageDto> = emptyList(),
    val next: String? = null,
    @SerialName("timeout_ms") val timeoutMs: Long = 5000
)

@Serializable
data class LocaleOptionDto(
    val code: String = "",
    val name: String = ""
)

@Serializable
data class LocaleOptionsPayload(
    val regions: List<LocaleOptionDto> = emptyList(),
    val languages: List<LocaleOptionDto> = emptyList()
)

@Serializable
data class DbStatsDto(
    @SerialName("db_size_bytes") val dbSizeBytes: Long = 0,
    @SerialName("db_size_label") val dbSizeLabel: String = "0 B"
)

@Serializable
data class ProfileDto(
    val id: Long = 0,
    val name: String = "",
    val color: Long = 0xFF0033,
    val channels: List<String> = emptyList()
)

@Serializable
data class ImportReportDto(
    val subscriptions: Int = 0,
    val history: Int = 0,
    val playlists: Int = 0,
    @SerialName("playlist_videos") val playlistVideos: Int = 0
)

@Serializable
data class RatingPayload(
    val rating: Int = 0,
    val synced: Boolean = false,
    @SerialName("local_only") val localOnly: Boolean = false
)

@Serializable
data class SavedPayload(
    val saved: Boolean = false
)

@Serializable
data class RemovedCountDto(
    val removed: Long = 0
)

@Serializable
data class AccountDto(
    val name: String = "",
    val handle: String? = null,
    val avatar: String? = null
)

@Serializable
data class AuthStatusDto(
    @SerialName("signed_in") val signedIn: Boolean = false,
    val account: AccountDto? = null,
    @SerialName("web_connected") val webConnected: Boolean = false,
    @SerialName("web_account_name") val webAccountName: String? = null,
    @SerialName("web_expired") val webExpired: Boolean = false
)

@Serializable
data class DeviceCodeDto(
    @SerialName("device_code") val deviceCode: String = "",
    @SerialName("user_code") val userCode: String = "",
    @SerialName("verification_url") val verificationUrl: String = "https://www.google.com/device",
    val interval: Long = 5,
    @SerialName("expires_in") val expiresIn: Long = 1800
)

@Serializable
data class AuthPollDto(
    val status: String = "pending",
    val account: AccountDto? = null
)

@Serializable
data class AuthSyncResultDto(
    @SerialName("subs_added") val subsAdded: Long = 0,
    @SerialName("history_added") val historyAdded: Long = 0,
    @SerialName("searches_added") val searchesAdded: Long = 0
)

@Serializable
data class WebConnectResultDto(
    @SerialName("account_name") val accountName: String = ""
)

@Serializable
data class ContinueWatchingItemDto(
    val video: VideoItem = VideoItem(),
    val progress: Double = 0.0,
    val duration: Double = 0.0
)

@Serializable
data class ResolvedUrlDto(
    val kind: String = "",
    val id: String = ""
)

@Serializable
data class RelatedMoreDto(
    val videos: List<VideoItem> = emptyList(),
    val continuation: String? = null
)

@Serializable
data class SponsorStatsDto(
    val configured: Boolean = false,
    @SerialName("user_name") val userName: String = "",
    val segments: Long = 0,
    val views: Long = 0,
    @SerialName("minutes_saved") val minutesSaved: Double = 0.0,
    @SerialName("saved_formatted") val savedFormatted: String = "0s",
    val reputation: Double = 0.0,
    val warnings: Long = 0,
    val vip: Boolean = false
)

@Serializable
data class SponsorVoteDto(
    val voted: Boolean = false,
    val upvote: Boolean = true
)

@Serializable
data class DedupResultDto(
    val removed: Long = 0
)
