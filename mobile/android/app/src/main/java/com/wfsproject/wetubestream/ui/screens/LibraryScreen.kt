package com.wfsproject.wetubestream.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.AuthStatusDto
import com.wfsproject.wetubestream.core.HistoryEntry
import com.wfsproject.wetubestream.core.LocalPlaylistSummary
import com.wfsproject.wetubestream.core.PlaylistItem
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.VideoNoteDto
import com.wfsproject.wetubestream.core.WatchInsightsDto
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.core.YouTubeUrlHelpers
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.downloads.DownloadStatus
import com.wfsproject.wetubestream.ui.LocalBottomOverlayPadding
import com.wfsproject.wetubestream.ui.LocalTabletUiConfig
import com.wfsproject.wetubestream.ui.components.ChannelAvatar
import com.wfsproject.wetubestream.ui.components.YouTubeVideoCard
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.launch

private fun formatMinutes(secs: Double): String {
    val mins = (secs / 60.0).toInt()
    val hrs = mins / 60
    return if (hrs > 0) "${hrs}h ${mins % 60}m" else "${mins}m"
}

@Composable
fun LibraryScreen(
    incognito: Boolean,
    downloadManager: DownloadManager,
    tr: (String) -> String,
    onPlayVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit,
    onDownloadVideo: (VideoItem) -> Unit,
    onSavePlaylistVideo: (VideoItem) -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    onOpenDownloadsTab: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleIncognito: () -> Unit,
    onPlayQueue: (videos: List<VideoItem>, startIdx: Int, shuffle: Boolean) -> Unit = { vids, i, _ ->
        vids.getOrNull(i)?.let(onPlayVideo)
    },
    onPlayVideoAt: (VideoItem, Double) -> Unit = { v, _ -> onPlayVideo(v) },
    onOpenPlaylist: (String) -> Unit = {},
    onPlayNext: (VideoItem) -> Unit = {},
    onAddToQueue: (VideoItem) -> Unit = {},
    onBlockChannel: (channelId: String, channelName: String) -> Unit = { _, _ -> },
    onCastToDesktop: ((VideoItem) -> Unit)? = null,
    onQueueOnDesktop: ((VideoItem) -> Unit)? = null,
    hideViewCounts: Boolean = false,
    authStatus: AuthStatusDto = AuthStatusDto(),
    accountPlaylists: List<PlaylistItem> = emptyList(),
    onOpenAccount: () -> Unit = {},
    refreshEpoch: Int = 0,
    progressRevision: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf<List<HistoryEntry>>(emptyList()) }
    var insights by remember { mutableStateOf(WatchInsightsDto()) }
    var playlists by remember { mutableStateOf<List<LocalPlaylistSummary>>(emptyList()) }
    var savedPlaylists by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var selectedPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedPlaylist by remember { mutableStateOf<LocalPlaylistSummary?>(null) }
    var playlistVideos by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var showFullHistory by rememberSaveable { mutableStateOf(false) }
    var historyQuery by rememberSaveable { mutableStateOf("") }
    var notes by remember { mutableStateOf<List<VideoNoteDto>>(emptyList()) }
    var notesQuery by rememberSaveable { mutableStateOf("") }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var newPlName by remember { mutableStateOf("") }
    var showRenamePlaylist by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf("") }
    var showDeletePlaylistConfirm by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var dedupMessage by remember { mutableStateOf<String?>(null) }
    var initialLoading by remember { mutableStateOf(true) }
    var playlistLoadGen by remember { mutableIntStateOf(0) }

    fun refreshAll() {
        scope.launch {
            try {
                WeTubeRepository.getHistory("", 80).onSuccess { history = it }
                WeTubeRepository.getWatchInsights().onSuccess { insights = it }
                WeTubeRepository.getPlaylists().onSuccess { playlists = it }
                WeTubeRepository.getSavedPlaylists().onSuccess { savedPlaylists = it }
                WeTubeRepository.getNotes("").onSuccess { notes = it }
            } finally {
                initialLoading = false
            }
        }
    }

    fun openLocalPlaylist(pl: LocalPlaylistSummary) {
        val gen = ++playlistLoadGen
        selectedPlaylistId = pl.id
        selectedPlaylist = pl
        playlistVideos = emptyList()
        dedupMessage = null
        scope.launch {
            WeTubeRepository.getPlaylistVideos(pl.id).onSuccess {
                if (gen == playlistLoadGen) playlistVideos = it
            }
        }
    }

    LaunchedEffect(refreshEpoch, progressRevision) { refreshAll() }

    LaunchedEffect(selectedPlaylistId, playlists) {
        val pid = selectedPlaylistId ?: return@LaunchedEffect
        val match = playlists.firstOrNull { it.id == pid }
        if (match != null) {
            if (selectedPlaylist == null) {
                openLocalPlaylist(match)
            } else if (selectedPlaylist?.id == pid && selectedPlaylist != match) {
                selectedPlaylist = match
            }
        }
    }

    val selPlaylist = selectedPlaylist
    BackHandler(enabled = selPlaylist != null) {
        selectedPlaylistId = null
        selectedPlaylist = null
    }
    if (selPlaylist != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    selectedPlaylistId = null
                    selectedPlaylist = null
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("mobile.back"))
                }
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(selPlaylist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${playlistVideos.size} ${tr("mobile.videos")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!selPlaylist.isProtected) {
                    IconButton(onClick = {
                        renameDraft = selPlaylist.name
                        showRenamePlaylist = true
                    }) {
                        Icon(Icons.Default.Edit, contentDescription = tr("mobile.rename_playlist"))
                    }
                    IconButton(onClick = { showDeletePlaylistConfirm = true }) {
                        Icon(Icons.Default.Delete, contentDescription = tr("mobile.delete_playlist"))
                    }
                }
            }
            if (playlistVideos.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onPlayQueue(playlistVideos, 0, false) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onBackground,
                            contentColor = MaterialTheme.colorScheme.background
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("mobile.play_all"))
                    }
                    OutlinedButton(
                        onClick = { onPlayQueue(playlistVideos, 0, true) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("mobile.shuffle"))
                    }
                    if (!selPlaylist.isProtected && playlistVideos.size > 1) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    WeTubeRepository.dedupPlaylist(selPlaylist.id).onSuccess { res ->
                                        WeTubeRepository.getPlaylistVideos(selPlaylist.id).onSuccess { playlistVideos = it }
                                        WeTubeRepository.getPlaylists().onSuccess { playlists = it }
                                        dedupMessage = "${tr("mobile.dedup_queue")}: ${res.removed}"
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = tr("mobile.dedup_queue"))
                        }
                    }
                }
                dedupMessage?.let { msg ->
                    Text(
                        text = msg,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                    )
                }
            }
            HorizontalDivider()
            @Composable
            fun LocalPlaylistItemBlock(idx: Int, v: VideoItem, rounded: Boolean, modifier: Modifier = Modifier) {
                Column(modifier = modifier) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    WeTubeRepository.moveInPlaylist(selPlaylist.id, v.id, -1L)
                                    WeTubeRepository.getPlaylistVideos(selPlaylist.id).onSuccess { playlistVideos = it }
                                }
                            },
                            enabled = idx > 0,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = tr("mobile.queue") + " +", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    WeTubeRepository.moveInPlaylist(selPlaylist.id, v.id, 1L)
                                    WeTubeRepository.getPlaylistVideos(selPlaylist.id).onSuccess { playlistVideos = it }
                                }
                            },
                            enabled = idx in 0 until playlistVideos.lastIndex,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = tr("mobile.queue") + " -", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    WeTubeRepository.removeFromPlaylist(selPlaylist.id, v.id)
                                    WeTubeRepository.getPlaylistVideos(selPlaylist.id).onSuccess { playlistVideos = it }
                                    WeTubeRepository.getPlaylists().onSuccess { playlists = it }
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = tr("common.delete"), modifier = Modifier.size(18.dp))
                        }
                    }
                    YouTubeVideoCard(
                        video = v,
                        tr = tr,
                        roundedCorners = rounded,
                        isDownloaded = downloadManager.findCompletedForVideo(v.id) != null,
                        hideViewCounts = hideViewCounts,
                        onClick = { onPlayQueue(playlistVideos, idx.coerceAtLeast(0), false) },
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
            }
            val tabletCfg = LocalTabletUiConfig.current
            val screenCfg = LocalConfiguration.current
            val isTabletMode = TabletUiPrefs.resolveIsTablet(screenCfg.screenWidthDp, screenCfg.screenHeightDp, tabletCfg)
            val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val listBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp) + navBarBottom
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val cols = TabletUiPrefs.resolveFeedColumns(maxWidth.value.toInt(), isTabletMode, tabletCfg).coerceAtMost(3)
                val chunks = remember(playlistVideos, cols) { playlistVideos.withIndex().toList().chunked(cols) }
                LazyColumn(contentPadding = PaddingValues(top = 6.dp, bottom = listBottomPad)) {
                    if (cols == 1) {
                        itemsIndexed(playlistVideos, key = { idx, v -> "lp_${v.id}_$idx" }) { idx, v ->
                            LocalPlaylistItemBlock(idx = idx, v = v, rounded = false)
                        }
                    } else {
                        items(chunks, key = { row -> "lpr_${row.first().index}_${row.first().value.id}" }) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                row.forEach { (idx, v) ->
                                    LocalPlaylistItemBlock(idx = idx, v = v, rounded = true, modifier = Modifier.weight(1f))
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }

        if (showRenamePlaylist) {
            AlertDialog(
                onDismissRequest = { showRenamePlaylist = false },
                title = { Text(tr("mobile.rename_playlist")) },
                text = {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        val clean = renameDraft.trim()
                        showRenamePlaylist = false
                        if (clean.isNotEmpty()) {
                            scope.launch {
                                WeTubeRepository.renamePlaylist(selPlaylist.id, clean)
                                selectedPlaylist = selPlaylist.copy(name = clean)
                                WeTubeRepository.getPlaylists().onSuccess { playlists = it }
                            }
                        }
                    }) { Text(tr("common.ok")) }
                },
                dismissButton = { TextButton(onClick = { showRenamePlaylist = false }) { Text(tr("common.cancel")) } }
            )
        }

        if (showDeletePlaylistConfirm) {
            AlertDialog(
                onDismissRequest = { showDeletePlaylistConfirm = false },
                title = { Text(tr("mobile.delete_playlist")) },
                text = { Text(selPlaylist.name) },
                confirmButton = {
                    Button(
                        onClick = {
                            showDeletePlaylistConfirm = false
                            scope.launch {
                                WeTubeRepository.deletePlaylist(selPlaylist.id)
                                selectedPlaylistId = null
                                selectedPlaylist = null
                                WeTubeRepository.getPlaylists().onSuccess { playlists = it }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) { Text(tr("common.delete")) }
                },
                dismissButton = { TextButton(onClick = { showDeletePlaylistConfirm = false }) { Text(tr("common.cancel")) } }
            )
        }
        return
    }

    BackHandler(enabled = showFullHistory && selectedPlaylist == null) { showFullHistory = false }
    if (showFullHistory) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { showFullHistory = false }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("mobile.back"))
                }
                Text(
                    tr("nav.history"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { showClearHistoryConfirm = true }) {
                    Text(tr("common.clear"), color = MaterialTheme.colorScheme.error)
                }
            }
            HorizontalDivider()
            OutlinedTextField(
                value = historyQuery,
                onValueChange = { historyQuery = it },
                placeholder = { Text(tr("topbar.search_placeholder")) },
                trailingIcon = if (historyQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { historyQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = tr("common.clear"))
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            )
            if (showClearHistoryConfirm) {
                AlertDialog(
                    onDismissRequest = { showClearHistoryConfirm = false },
                    title = { Text(tr("common.clear")) },
                    text = { Text(tr("mobile.clear_history_confirm")) },
                    confirmButton = {
                        Button(
                            onClick = {
                                showClearHistoryConfirm = false
                                scope.launch {
                                    WeTubeRepository.clearHistory()
                                    history = emptyList()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        ) { Text(tr("common.delete")) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showClearHistoryConfirm = false }) { Text(tr("common.cancel")) }
                    }
                )
            }
            val filteredHistory = remember(history, historyQuery) {
                val q = historyQuery.trim()
                if (q.isEmpty()) history else history.filter {
                    it.video.title.contains(q, ignoreCase = true) ||
                        it.video.channelName.contains(q, ignoreCase = true)
                }
            }
            val tabletCfg = LocalTabletUiConfig.current
            val screenCfg = LocalConfiguration.current
            val isTabletMode = TabletUiPrefs.resolveIsTablet(screenCfg.screenWidthDp, screenCfg.screenHeightDp, tabletCfg)
            val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val listBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp) + navBarBottom
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val cols = TabletUiPrefs.resolveFeedColumns(maxWidth.value.toInt(), isTabletMode, tabletCfg).coerceAtMost(3)
                val chunks = remember(filteredHistory, cols) { filteredHistory.withIndex().toList().chunked(cols) }
                @Composable
                fun HistoryRowItem(entry: HistoryEntry, rounded: Boolean, modifier: Modifier = Modifier) {
                    val frac = if (entry.duration > 0.0) (entry.progress / entry.duration).toFloat() else null
                    val onRemove: () -> Unit = {
                        scope.launch {
                            WeTubeRepository.removeHistoryItem(entry.video.id).onSuccess {
                                history = history.filterNot { it.video.id == entry.video.id }
                            }
                        }
                    }
                    if (cols > 1) {
                        Box(modifier = modifier) {
                            YouTubeVideoCard(
                                video = entry.video,
                                tr = tr,
                                roundedCorners = rounded,
                                isDownloaded = downloadManager.findCompletedForVideo(entry.video.id) != null,
                                progressFraction = frac,
                                hideViewCounts = hideViewCounts,
                                onClick = { onPlayVideo(entry.video) },
                                onChannelClick = entry.video.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
                                    { onOpenChannel(cid) }
                                },
                                onDownloadClick = { onDownloadVideo(entry.video) },
                                onSavePlaylistClick = { onSavePlaylistVideo(entry.video) },
                                onShareClick = { onShareVideo(entry.video) },
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onBlockChannel = onBlockChannel,
                                onCastToDesktop = onCastToDesktop,
                                onQueueOnDesktop = onQueueOnDesktop
                            )
                            Surface(
                                color = Color(0x99000000),
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onRemove)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = tr("common.delete"),
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = modifier,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                YouTubeVideoCard(
                                    video = entry.video,
                                    tr = tr,
                                    roundedCorners = rounded,
                                    isDownloaded = downloadManager.findCompletedForVideo(entry.video.id) != null,
                                    progressFraction = frac,
                                    hideViewCounts = hideViewCounts,
                                    onClick = { onPlayVideo(entry.video) },
                                    onChannelClick = entry.video.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
                                        { onOpenChannel(cid) }
                                    },
                                    onDownloadClick = { onDownloadVideo(entry.video) },
                                    onSavePlaylistClick = { onSavePlaylistVideo(entry.video) },
                                    onShareClick = { onShareVideo(entry.video) },
                                    onPlayNext = onPlayNext,
                                    onAddToQueue = onAddToQueue,
                                    onBlockChannel = onBlockChannel,
                                    onCastToDesktop = onCastToDesktop,
                                    onQueueOnDesktop = onQueueOnDesktop
                                )
                            }
                            IconButton(
                                onClick = onRemove,
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = tr("common.delete"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                if (filteredHistory.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(tr("mobile.no_results"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                LazyColumn(contentPadding = PaddingValues(top = 6.dp, bottom = listBottomPad)) {
                    if (cols == 1) {
                        itemsIndexed(filteredHistory, key = { idx, entry -> "fh_${entry.video.id}_$idx" }) { _, entry ->
                            HistoryRowItem(entry = entry, rounded = false, modifier = Modifier.fillMaxWidth())
                        }
                    } else {
                        items(chunks, key = { row -> "fhr_${row.first().index}_${row.first().value.video.id}" }) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                row.forEach { (_, entry) ->
                                    HistoryRowItem(entry = entry, rounded = true, modifier = Modifier.weight(1f))
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                }
            }
        }
        return
    }

    val downloadedCount = downloadManager.completedByVideoId.size
    val storageLabel = DownloadManager.formatBytes(downloadManager.totalStorageBytes())

    if (initialLoading && history.isEmpty() && playlists.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    val filteredNotes = remember(notes, notesQuery) {
        val q = notesQuery.trim()
        if (q.isEmpty()) notes else notes.filter {
            it.videoTitle.contains(q, ignoreCase = true) ||
                it.note.contains(q, ignoreCase = true) ||
                it.channelName.contains(q, ignoreCase = true)
        }
    }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
        modifier = Modifier.fillMaxHeight().widthIn(max = 1040.dp).fillMaxWidth(),
        contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp) + navBarBottom)
    ) {
        item {
            val acc = authStatus.account
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (authStatus.signedIn && acc != null) {
                    ChannelAvatar(name = acc.name, avatarUrl = acc.avatar, size = 56.dp)
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("W", color = MaterialTheme.colorScheme.onPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (authStatus.signedIn && acc != null) acc.name.ifBlank { "WeTube Stream" } else "WeTube Stream",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (authStatus.signedIn) {
                            acc?.handle ?: tr("mobile.account")
                        } else {
                            tr("mobile.local_profile")
                        },
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                item {
                    AssistChip(
                        onClick = onOpenAccount,
                        leadingIcon = { Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = {
                            Text(tr(if (authStatus.signedIn) "mobile.account" else "topbar.sign_in"))
                        }
                    )
                }
                item {
                    AssistChip(
                        onClick = onToggleIncognito,
                        leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = {
                            Text(if (incognito) tr("topbar.incognito_on") else tr("topbar.incognito"))
                        }
                    )
                }
                item {
                    AssistChip(
                        onClick = onOpenSettings,
                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(tr("nav.settings")) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val wl = playlists.firstOrNull { it.name.equals("Watch Later", ignoreCase = true) || it.name.equals(tr("nav.watch_later"), ignoreCase = true) }
                val fav = playlists.firstOrNull { it.name.equals("Favorites", ignoreCase = true) || it.name.equals(tr("nav.favorites"), ignoreCase = true) }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            if (wl != null) {
                                openLocalPlaylist(wl)
                            } else {
                                scope.launch {
                                    WeTubeRepository.createPlaylist("Watch Later").onSuccess { created ->
                                        WeTubeRepository.getPlaylists().onSuccess { playlists = it }
                                        openLocalPlaylist(created)
                                    }
                                }
                            }
                        }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WatchLater, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(tr("nav.watch_later"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${wl?.count ?: 0}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            if (fav != null) {
                                openLocalPlaylist(fav)
                            } else {
                                scope.launch {
                                    WeTubeRepository.createPlaylist("Favorites").onSuccess { created ->
                                        WeTubeRepository.getPlaylists().onSuccess { playlists = it }
                                        openLocalPlaylist(created)
                                    }
                                }
                            }
                        }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(tr("nav.favorites"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${fav?.count ?: 0}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item { RewindCard(tr) }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("nav.history"), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                if (history.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { showFullHistory = true }
                    ) {
                        Text(
                            tr("common.view_all"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
            if (history.isEmpty()) {
                Text(
                    tr("mobile.no_history"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    itemsIndexed(history.take(12), key = { idx, entry -> "hr_${entry.video.id}_$idx" }) { _, entry ->
                        val frac = if (entry.duration > 0.0) (entry.progress / entry.duration).toFloat().coerceIn(0f, 1f) else 0f
                        Column(
                            modifier = Modifier
                                .width(156.dp)
                                .clickable { onPlayVideo(entry.video) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                AsyncImage(
                                    model = entry.video.thumbnail,
                                    contentDescription = entry.video.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                entry.video.durationText?.takeIf { it.isNotBlank() }?.let { dur ->
                                    Surface(
                                        color = Color(0xCC000000),
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                    ) {
                                        Text(dur, color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                    }
                                }
                                if (frac > 0.02f) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .background(Color(0x55FFFFFF))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(frac)
                                                .height(3.dp)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(entry.video.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(entry.video.channelName, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("nav.playlists"), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = { showCreatePlaylist = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Add, contentDescription = tr("lib.new_playlist"))
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) {
                items(playlists, key = { it.id }) { pl ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .width(148.dp)
                            .clickable { openLocalPlaylist(pl) }
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(8.dp))
                            Text(pl.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${pl.count} ${tr("mobile.videos")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (accountPlaylists.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    tr("mobile.account_playlists"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    itemsIndexed(accountPlaylists, key = { idx, ap -> "ap_${ap.id}_$idx" }) { _, ap ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .width(164.dp)
                                .clickable { onOpenPlaylist(ap.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!ap.thumbnail.isNullOrBlank()) {
                                    AsyncImage(
                                        model = ap.thumbnail,
                                        contentDescription = ap.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.background)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.background),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.PlaylistPlay,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        ap.title,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    ap.videoCountText?.let {
                                        Text(
                                            it,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (savedPlaylists.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    tr("mobile.saved_playlists"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    itemsIndexed(savedPlaylists, key = { idx, sp -> "sv_${sp.id}_$idx" }) { _, sp ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .width(164.dp)
                                .clickable { onOpenPlaylist(sp.id) }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                if (!sp.thumbnail.isNullOrBlank()) {
                                    AsyncImage(
                                        model = sp.thumbnail,
                                        contentDescription = sp.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(6.dp))
                                    )
                                    Spacer(Modifier.height(6.dp))
                                }
                                Text(sp.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                sp.channelName?.takeIf { it.isNotBlank() }?.let { ch ->
                                    Text(ch, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenDownloadsTab)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.DownloadForOffline, contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("nav.downloads"), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "$downloadedCount • $storageLabel",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(tr("hist.insights"), fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        InsightStat(insights.totalVideos.toString(), tr("hist.videos"), Modifier.weight(1f))
                        InsightStat(formatMinutes(insights.totalWatchedSecs), tr("hist.watch_time"), Modifier.weight(1f))
                        InsightStat(insights.completedVideos.toString(), tr("hist.completed"), Modifier.weight(1f))
                        InsightStat("${insights.streakDays}d", tr("hist.streak"), Modifier.weight(1f))
                    }
                    if (insights.topChannels.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                        Text(tr("mobile.top_channels"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        insights.topChannels.take(5).forEach { ch ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !ch.channelId.isNullOrBlank()) {
                                        ch.channelId?.takeIf { it.isNotBlank() }?.let(onOpenChannel)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ch.channelName.ifBlank { tr("nav.channel") },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${ch.videos} • ${formatMinutes(ch.watchedSecs)}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (insights.dailyActivity.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                        val recentDays = insights.dailyActivity.takeLast(14)
                        val maxCount = (recentDays.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)
                        Text(
                            tr("hist.videos"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            recentDays.forEach { entry ->
                                val barFrac = if (entry.count <= 0) 0.12f else (entry.count.toFloat() / maxCount.toFloat()).coerceIn(0.2f, 1f)
                                val alpha = if (entry.count <= 0) 0.16f else (0.35f + 0.65f * barFrac)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(barFrac)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha))
                                )
                            }
                        }
                    }
                }
            }
        }

        if (notes.isNotEmpty()) {
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Bookmark, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${tr("lib.notes_section")} (${filteredNotes.size})",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val md = YouTubeUrlHelpers.formatAllNotesMarkdown(notes)
                                if (md.isNotBlank()) {
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, tr("lib.notes_section"))
                                            putExtra(Intent.EXTRA_TEXT, md)
                                        }
                                        context.startActivity(Intent.createChooser(intent, tr("lib.notes_section")))
                                    }
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = tr("watch.share"))
                        }
                    }
                    OutlinedTextField(
                        value = notesQuery,
                        onValueChange = { notesQuery = it },
                        placeholder = { Text(tr("topbar.search_placeholder")) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = if (notesQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { notesQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = tr("common.clear"))
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    )
                }
            }
            items(filteredNotes, key = { it.id }) { n ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clickable {
                            onPlayVideoAt(
                                VideoItem(id = n.videoId, title = n.videoTitle, channelName = n.channelName, thumbnail = n.thumbnail),
                                n.timestampSecs
                            )
                        }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = YouTubeUrlHelpers.formatTimestampSecs(n.timestampSecs.toLong()),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    n.videoTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(n.note, style = MaterialTheme.typography.bodyMedium)
                        }
                        IconButton(onClick = {
                            scope.launch {
                                WeTubeRepository.deleteNote(n.id)
                                WeTubeRepository.getNotes("").onSuccess { notes = it }
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = tr("common.delete"))
                        }
                    }
                }
            }
        }
    }
    }

    if (showCreatePlaylist) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
            title = { Text(tr("lib.new_playlist")) },
            text = {
                OutlinedTextField(
                    value = newPlName,
                    onValueChange = { newPlName = it },
                    placeholder = { Text(tr("lib.new_playlist")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val nm = newPlName.trim()
                    newPlName = ""
                    showCreatePlaylist = false
                    if (nm.isNotEmpty()) {
                        scope.launch {
                            WeTubeRepository.createPlaylist(nm)
                            WeTubeRepository.getPlaylists().onSuccess { playlists = it }
                        }
                    }
                }) { Text(tr("watch.add")) }
            },
            dismissButton = { TextButton(onClick = { showCreatePlaylist = false }) { Text(tr("common.cancel")) } }
        )
    }
}

@Composable
private fun InsightStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
