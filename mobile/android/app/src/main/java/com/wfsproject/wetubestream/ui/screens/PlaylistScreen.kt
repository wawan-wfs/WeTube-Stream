package com.wfsproject.wetubestream.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.OnlinePlaylistPayload
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.ui.LocalBottomOverlayPadding
import com.wfsproject.wetubestream.ui.LocalTabletUiConfig
import com.wfsproject.wetubestream.ui.components.YouTubeVideoCard
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun PlaylistScreen(
    playlistId: String,
    downloadManager: DownloadManager,
    tr: (String) -> String,
    onBack: () -> Unit,
    onPlayQueue: (videos: List<VideoItem>, startIdx: Int, shuffle: Boolean) -> Unit,
    onPlayNext: (VideoItem) -> Unit,
    onAddToQueue: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit,
    onDownloadVideo: (VideoItem) -> Unit,
    onSavePlaylistVideo: (VideoItem) -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    onBlockChannel: (channelId: String, channelName: String) -> Unit,
    onCastToDesktop: ((VideoItem) -> Unit)? = null,
    onQueueOnDesktop: ((VideoItem) -> Unit)? = null,
    hideViewCounts: Boolean = false,
    defaultQuality: Int = 720
) {
    val scope = rememberCoroutineScope()
    var payload by remember(playlistId) { mutableStateOf<OnlinePlaylistPayload?>(null) }
    var isSaved by remember(playlistId) { mutableStateOf(false) }
    var loading by remember(playlistId) { mutableStateOf(true) }
    var loadingMore by remember(playlistId) { mutableStateOf(false) }
    var loadMoreError by remember(playlistId) { mutableStateOf<String?>(null) }
    var error by remember(playlistId) { mutableStateOf<String?>(null) }
    var statusNotice by remember(playlistId) { mutableStateOf<String?>(null) }
    var loadGen by remember(playlistId) { mutableIntStateOf(0) }
    var showDownloadAllDialog by remember(playlistId) { mutableStateOf(false) }

    fun enqueuePlaylistAll(quality: Int, audioOnly: Boolean, audioFormat: String) {
        val vids = payload?.videos.orEmpty()
        var count = 0
        vids.forEach { v ->
            if (downloadManager.findCompletedForVideo(v.id) == null &&
                downloadManager.findActiveForVideo(v.id) == null
            ) {
                downloadManager.enqueueDownload(
                    video = v,
                    quality = quality,
                    audioOnly = audioOnly,
                    audioFormat = audioFormat
                )
                count++
            }
        }
        statusNotice = tr("mobile.queued_downloads").replace("{n}", count.toString())
        showDownloadAllDialog = false
    }

    fun loadMore(manualRetry: Boolean = false) {
        val tok = payload?.continuation ?: return
        if (loadingMore) return
        if (!manualRetry && loadMoreError != null) return
        val gen = loadGen
        loadMoreError = null
        loadingMore = true
        scope.launch {
            WeTubeRepository.getOnlinePlaylistMore(tok).fold(
                onSuccess = { more ->
                    if (gen == loadGen) {
                        payload = payload?.let { cur ->
                            val seen = cur.videos.map { it.id }.toHashSet()
                            val added = more.videos.filter { it.id !in seen }.distinctBy { it.id }
                            cur.copy(
                                videos = cur.videos + added,
                                continuation = if (added.isEmpty() && more.continuation == tok) null else more.continuation
                            )
                        }
                        loadingMore = false
                    }
                },
                onFailure = { e ->
                    if (gen == loadGen) {
                        loadMoreError = e.message ?: tr("common.retry")
                        loadingMore = false
                    }
                }
            )
        }
    }

    fun load() {
        val gen = ++loadGen
        val retry = error != null
        scope.launch {
            loading = true
            error = null
            loadMoreError = null
            loadingMore = false
            WeTubeRepository.getOnlinePlaylist(playlistId, forceRefresh = retry).fold(
                onSuccess = {
                    if (gen == loadGen) {
                        payload = it
                        isSaved = it.isSaved
                        loading = false
                    }
                },
                onFailure = {
                    if (gen == loadGen) {
                        error = it.message ?: "Failed to load playlist"
                        loading = false
                    }
                }
            )
        }
    }

    LaunchedEffect(playlistId) {
        load()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("mobile.back"))
                }
                Text(
                    payload?.info?.title?.ifBlank { tr("nav.playlists") } ?: tr("nav.playlists"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider()

            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                error != null || payload == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error ?: "Unavailable", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { load() }) { Text(tr("common.retry")) }
                            Button(onClick = onBack) { Text(tr("common.ok")) }
                        }
                    }
                }
                else -> {
                    val pl = payload!!
                    val info = pl.info
                    val listState = rememberLazyListState()
                    LaunchedEffect(listState, pl.continuation, loadingMore, loadMoreError) {
                        snapshotFlow {
                            val total = listState.layoutInfo.totalItemsCount
                            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                            total > 0 && last >= total - 4 && loadMoreError == null
                        }.distinctUntilChanged().collect { nearEnd ->
                            if (nearEnd && !pl.continuation.isNullOrBlank() && !loadingMore) {
                                loadMore(manualRetry = false)
                            }
                        }
                    }

                    @Composable
                    fun PlaylistHeaderContent() {
                        Column(modifier = Modifier.padding(16.dp)) {
                            val cover = info.thumbnail?.takeIf { it.isNotBlank() }
                                ?: pl.videos.firstOrNull()?.thumbnail
                            if (!cover.isNullOrBlank()) {
                                AsyncImage(
                                    model = cover,
                                    contentDescription = info.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(Modifier.height(12.dp))
                            }
                            Text(
                                info.title,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                info.channelName?.takeIf { it.isNotBlank() }?.let { chName ->
                                    Text(
                                        chName,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .clickable(enabled = !info.channelId.isNullOrBlank()) {
                                                info.channelId?.let(onOpenChannel)
                                            }
                                    )
                                    Text(" • ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    info.videoCountText ?: "${pl.videos.size} videos",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            if (pl.description.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    pl.description,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onPlayQueue(pl.videos, 0, false) },
                                    enabled = pl.videos.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onBackground,
                                        contentColor = MaterialTheme.colorScheme.background
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("mobile.play_all"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { onPlayQueue(pl.videos, 0, true) },
                                    enabled = pl.videos.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("mobile.shuffle"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            WeTubeRepository.toggleSavePlaylist(info).onSuccess {
                                                isSaved = it.saved
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                        contentDescription = null,
                                        tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr("mobile.save_playlist"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { showDownloadAllDialog = true },
                                    enabled = pl.videos.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr("mobile.download_all"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            statusNotice?.let { msg ->
                                Spacer(Modifier.height(6.dp))
                                Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    val listBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp)
                    val tabletCfg = LocalTabletUiConfig.current
                    val screenCfg = LocalConfiguration.current
                    val isTabletMode = TabletUiPrefs.resolveIsTablet(screenCfg.screenWidthDp, screenCfg.screenHeightDp, tabletCfg)
                    @Composable
                    fun PlaylistVideosList(cols: Int, includeHeader: Boolean, modifier: Modifier) {
                        val chunks = remember(pl.videos, cols) { pl.videos.withIndex().toList().chunked(cols) }
                        LazyColumn(
                            state = listState,
                            modifier = modifier.navigationBarsPadding(),
                            contentPadding = PaddingValues(top = if (includeHeader) 0.dp else 10.dp, bottom = listBottomPad)
                        ) {
                            if (includeHeader) {
                                item {
                                    PlaylistHeaderContent()
                                    HorizontalDivider()
                                }
                            }
                            if (pl.videos.isEmpty()) {
                                item {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            tr("mobile.no_uploads_hint"),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 13.sp
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        OutlinedButton(onClick = { load() }) {
                                            Text(tr("common.retry"))
                                        }
                                    }
                                }
                            }
                            if (cols == 1) {
                                itemsIndexed(pl.videos, key = { idx, v -> "pl_${v.id}_$idx" }) { idx, v ->
                                    YouTubeVideoCard(
                                        video = v,
                                        tr = tr,
                                        isDownloaded = downloadManager.findCompletedForVideo(v.id) != null,
                                        hideViewCounts = hideViewCounts,
                                        onClick = { onPlayQueue(pl.videos, idx, false) },
                                        onChannelClick = v.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
                                            { onOpenChannel(cid) }
                                        },
                                        onDownloadClick = { onDownloadVideo(v) },
                                        onSavePlaylistClick = { onSavePlaylistVideo(v) },
                                        onShareClick = { onShareVideo(v) },
                                        onPlayNext = onPlayNext,
                                        onAddToQueue = onAddToQueue,
                                        onBlockChannel = onBlockChannel,
                                        onCastToDesktop = onCastToDesktop,
                                        onQueueOnDesktop = onQueueOnDesktop
                                    )
                                }
                            } else {
                                items(chunks, key = { row -> "plrow_${row.first().index}_${row.first().value.id}" }) { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        row.forEach { (idx, v) ->
                                            YouTubeVideoCard(
                                                video = v,
                                                tr = tr,
                                                roundedCorners = true,
                                                isDownloaded = downloadManager.findCompletedForVideo(v.id) != null,
                                                hideViewCounts = hideViewCounts,
                                                onClick = { onPlayQueue(pl.videos, idx, false) },
                                                onChannelClick = v.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
                                                    { onOpenChannel(cid) }
                                                },
                                                onDownloadClick = { onDownloadVideo(v) },
                                                onSavePlaylistClick = { onSavePlaylistVideo(v) },
                                                onShareClick = { onShareVideo(v) },
                                                onPlayNext = onPlayNext,
                                                onAddToQueue = onAddToQueue,
                                                onBlockChannel = onBlockChannel,
                                                onCastToDesktop = onCastToDesktop,
                                                onQueueOnDesktop = onQueueOnDesktop,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                            val nextTok = pl.continuation
                            if (!nextTok.isNullOrBlank()) {
                                item {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        OutlinedButton(onClick = { loadMore(manualRetry = true) }, enabled = !loadingMore) {
                                            if (loadingMore) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                Spacer(Modifier.width(8.dp))
                                            }
                                            Text(if (loadMoreError != null) tr("common.retry") else tr("common.load_more"))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isTwoPane = tabletCfg.layoutMode != "phone" && maxWidth >= 840.dp
                        if (isTwoPane) {
                            val listCols = if (maxWidth >= 1120.dp) 2 else 1
                            Row(modifier = Modifier.fillMaxSize()) {
                                Column(
                                    modifier = Modifier
                                        .width(340.dp)
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState())
                                        .navigationBarsPadding()
                                        .padding(bottom = listBottomPad)
                                ) {
                                    PlaylistHeaderContent()
                                }
                                VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                PlaylistVideosList(
                                    cols = listCols,
                                    includeHeader = false,
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            }
                        } else {
                            val listCols = TabletUiPrefs.resolveFeedColumns(maxWidth.value.toInt(), isTabletMode, tabletCfg).coerceAtMost(2)
                            PlaylistVideosList(
                                cols = listCols,
                                includeHeader = true,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDownloadAllDialog && payload != null) {
        val videoQuality = if (defaultQuality > 0) defaultQuality else 720
        AlertDialog(
            onDismissRequest = { showDownloadAllDialog = false },
            title = { Text(tr("mobile.download_all")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { enqueuePlaylistAll(quality = videoQuality, audioOnly = false, audioFormat = "m4a") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("MP4 (${videoQuality}p)")
                    }
                    OutlinedButton(
                        onClick = { enqueuePlaylistAll(quality = videoQuality, audioOnly = true, audioFormat = "mp3") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${tr("player.audio_only")} (MP3)")
                    }
                    OutlinedButton(
                        onClick = { enqueuePlaylistAll(quality = videoQuality, audioOnly = true, audioFormat = "m4a") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${tr("player.audio_only")} (M4A)")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showDownloadAllDialog = false }) {
                    Text(tr("common.cancel"))
                }
            }
        )
    }
}
