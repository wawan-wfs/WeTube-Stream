package com.wfsproject.wetubestream.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.wfsproject.wetubestream.WeTubeApplication
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadItem
import com.wfsproject.wetubestream.downloads.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Browse tree for Android Auto / Bluetooth head units: Recent, Downloads, Playlists.
 * Playback itself is delegated to [com.wfsproject.wetubestream.player.PlayerController] so the app UI,
 * queue and notification stay in sync; the session player is only cleared here.
 */
@OptIn(UnstableApi::class)
class AutoLibraryCallback(context: Context) : MediaLibraryService.MediaLibrarySession.Callback {
    private val app = context.applicationContext as WeTubeApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())

    fun release() {
        scope.cancel()
    }

    override fun onGetLibraryRoot(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val root = if (params?.isRecent == true) {
            folder(AutoMediaId.Recent, "Recent")
        } else {
            folder(AutoMediaId.Root, "WeTube Stream")
        }
        return immediate(LibraryResult.ofItem(root, params))
    }

    override fun onGetItem(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val future = SettableFuture.create<LibraryResult<MediaItem>>()
        scope.launch {
            val item = runCatching { resolveItem(AutoMediaId.parse(mediaId)) }.getOrNull()
            future.set(
                if (item != null) LibraryResult.ofItem(item, null)
                else LibraryResult.ofError<MediaItem>(SessionError.ERROR_BAD_VALUE)
            )
        }
        return future
    }

    override fun onGetChildren(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        scope.launch {
            val result = runCatching { children(AutoMediaId.parse(parentId)) }
            future.set(
                result.fold(
                    onSuccess = { all ->
                        val from = (page.coerceAtLeast(0).toLong() * pageSize.coerceAtLeast(1))
                            .coerceAtMost(all.size.toLong()).toInt()
                        val to = (from.toLong() + pageSize.coerceAtLeast(1)).coerceAtMost(all.size.toLong()).toInt()
                        LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
                    },
                    onFailure = { LibraryResult.ofError<ImmutableList<MediaItem>>(SessionError.ERROR_UNKNOWN) }
                )
            )
        }
        return future
    }

    /** Called when a controller asks to play ids it got from the tree: route to PlayerController instead of ExoPlayer. */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val ids = mediaItems.map { it.mediaId }
        val start = startIndex.coerceAtLeast(0)
        return clearThenRun { dispatchPlay(ids, start) }
    }

    /** Headset play button with no active playback. */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        clearThenRun { ResumeLast.resume(app) }

    /**
     * The session applies the returned (empty) list to the shared player. The real playback must start
     * after that, otherwise the clear would stop what PlayerController just prepared.
     */
    private fun clearThenRun(block: suspend () -> Unit): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        future.set(MediaSession.MediaItemsWithStartPosition(emptyList(), C.INDEX_UNSET, C.TIME_UNSET))
        main.post { main.post { scope.launch { runCatching { block() } } } }
        return future
    }

    private suspend fun dispatchPlay(ids: List<String>, startIndex: Int) {
        val parsed = ids.map { AutoMediaId.parse(it) }
        val first = parsed.getOrNull(startIndex) ?: parsed.firstOrNull() ?: return
        if (!HeadlessCore.ensure(app)) return
        val pc = app.playerController
        when (first) {
            is AutoMediaId.Video -> {
                val videos = parsed.filterIsInstance<AutoMediaId.Video>()
                if (videos.size > 1) {
                    val items = videos.map { VideoItem(id = it.videoId) }
                    pc.playQueue(items, items.indexOfFirst { it.id == first.videoId }.coerceAtLeast(0))
                } else {
                    pc.playVideo(first.videoId)
                }
            }
            is AutoMediaId.PlaylistVideo -> {
                val vids = WeTubeRepository.getPlaylistVideos(first.playlistId).getOrNull().orEmpty()
                val idx = vids.indexOfFirst { it.id == first.videoId }
                if (vids.isNotEmpty() && idx >= 0) pc.playQueue(vids, idx) else pc.playVideo(first.videoId)
            }
            is AutoMediaId.Download -> {
                val done = completedDownloads()
                val idx = done.indexOfFirst { it.id == first.downloadId }
                if (idx >= 0) {
                    if (done.size > 1) pc.playOfflineQueue(done, idx) else pc.playOffline(done[idx])
                }
            }
            is AutoMediaId.Playlist -> {
                val vids = WeTubeRepository.getPlaylistVideos(first.playlistId).getOrNull().orEmpty()
                if (vids.isNotEmpty()) pc.playQueue(vids, 0)
            }
            AutoMediaId.Downloads -> {
                val done = completedDownloads()
                if (done.isNotEmpty()) pc.playOfflineQueue(done, 0)
            }
            AutoMediaId.Recent -> ResumeLast.resume(app)
            AutoMediaId.Root, AutoMediaId.Playlists -> Unit
        }
    }

    private suspend fun children(parent: AutoMediaId?): List<MediaItem> = when (parent) {
        AutoMediaId.Root -> listOf(
            folder(AutoMediaId.Recent, "Recent"),
            folder(AutoMediaId.Downloads, "Downloads"),
            folder(AutoMediaId.Playlists, "Playlists")
        )
        AutoMediaId.Recent -> {
            HeadlessCore.ensure(app)
            WeTubeRepository.getHistory("", 50).getOrNull().orEmpty()
                .map { it.video }
                .filter { it.id.isNotBlank() && !it.isLive }
                .distinctBy { it.id }
                .map { videoItem(AutoMediaId.Video(it.id), it) }
        }
        AutoMediaId.Downloads -> completedDownloads().map { downloadItem(it) }
        AutoMediaId.Playlists -> {
            HeadlessCore.ensure(app)
            WeTubeRepository.getPlaylists().getOrNull().orEmpty().map {
                folder(AutoMediaId.Playlist(it.id), it.name, artwork = it.thumbnail, subtitle = "${it.count}")
            }
        }
        is AutoMediaId.Playlist -> {
            HeadlessCore.ensure(app)
            WeTubeRepository.getPlaylistVideos(parent.playlistId).getOrNull().orEmpty()
                .filter { it.id.isNotBlank() }
                .map { videoItem(AutoMediaId.PlaylistVideo(parent.playlistId, it.id), it) }
        }
        else -> emptyList()
    }

    private suspend fun resolveItem(id: AutoMediaId?): MediaItem? = when (id) {
        null -> null
        AutoMediaId.Root -> folder(AutoMediaId.Root, "WeTube Stream")
        AutoMediaId.Recent -> folder(AutoMediaId.Recent, "Recent")
        AutoMediaId.Downloads -> folder(AutoMediaId.Downloads, "Downloads")
        AutoMediaId.Playlists -> folder(AutoMediaId.Playlists, "Playlists")
        is AutoMediaId.Download -> completedDownloads().firstOrNull { it.id == id.downloadId }?.let { downloadItem(it) }
        is AutoMediaId.Video -> videoItem(id, VideoItem(id = id.videoId, title = id.videoId))
        is AutoMediaId.PlaylistVideo -> videoItem(id, VideoItem(id = id.videoId, title = id.videoId))
        is AutoMediaId.Playlist -> folder(id, "Playlist")
    }

    /** DownloadManager loads its index on a background thread right after process start. */
    private suspend fun completedDownloads(): List<DownloadItem> {
        val dm = app.downloadManager
        var tries = 0
        while (dm.items.isEmpty() && tries < 4) {
            delay(300)
            tries++
        }
        return dm.items.filter { it.status == DownloadStatus.COMPLETED && it.localPlayPath.isNotBlank() }
    }

    private fun folder(id: AutoMediaId, title: String, artwork: String? = null, subtitle: String? = null): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.format())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtworkUri(artwork?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .build()
            )
            .build()

    private fun videoItem(id: AutoMediaId, v: VideoItem): MediaItem =
        playable(id.format(), v.title.ifBlank { v.id }, v.channelName, v.thumbnail, v.durationSecs)

    private fun downloadItem(d: DownloadItem): MediaItem {
        val art = d.localThumbPath?.takeIf { it.isNotBlank() }?.let { Uri.fromFile(java.io.File(it)).toString() }
            ?: d.thumbnail
        return playable(AutoMediaId.Download(d.id).format(), d.title, d.channelName, art, d.durationSecs)
    }

    private fun playable(mediaId: String, title: String, artist: String, art: String, durationSecs: Long?): MediaItem {
        val extras = Bundle()
        durationSecs?.takeIf { it > 0 }?.let { extras.putLong("duration_secs", it) }
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist.ifBlank { null })
                    .setArtworkUri(art.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    private fun <T> immediate(v: T): ListenableFuture<T> = SettableFuture.create<T>().also { it.set(v) }

    companion object {
        fun isTrusted(packageName: String, uid: Int, myUid: Int, myPackage: String): Boolean =
            uid == myUid || packageName == myPackage || packageName in AutoMediaId.TRUSTED_PACKAGES
    }
}
