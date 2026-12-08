package com.wfsproject.wetubestream.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wfsproject.wetubestream.core.CategoryDto
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.ui.components.YouTubeCategoryChip
import com.wfsproject.wetubestream.ui.components.YouTubeShortsShelf
import com.wfsproject.wetubestream.ui.components.YouTubeVideoCard
import com.wfsproject.wetubestream.ui.components.YouTubeVideoSkeletonCard
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    categories: List<CategoryDto>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    cachedVideosByTab: Map<Int, List<VideoItem>>,
    cachedContByTab: Map<Int, String?>,
    onUpdateCache: (tab: Int, videos: List<VideoItem>, continuation: String?) -> Unit,
    downloadManager: DownloadManager,
    tr: (String) -> String,
    onPlayVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit,
    onDownloadVideo: (VideoItem) -> Unit,
    onSavePlaylistVideo: (VideoItem) -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    onPlayNext: (VideoItem) -> Unit = {},
    onAddToQueue: (VideoItem) -> Unit = {},
    onBlockChannel: (channelId: String, channelName: String) -> Unit = { _, _ -> },
    onCastToDesktop: ((VideoItem) -> Unit)? = null,
    onQueueOnDesktop: ((VideoItem) -> Unit)? = null,
    hideViewCounts: Boolean = false,
    hideShorts: Boolean = false
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val videos = cachedVideosByTab[selectedTab].orEmpty()
    val continuation = cachedContByTab[selectedTab]
    var loading by remember(selectedTab) { mutableStateOf(videos.isEmpty()) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun load(tab: Int, forceRefresh: Boolean) {
        scope.launch {
            if (forceRefresh) refreshing = true else if (cachedVideosByTab[tab].isNullOrEmpty()) loading = true
            error = null
            WeTubeRepository.getHomeFeed(tab).fold(
                onSuccess = {
                    onUpdateCache(tab, it.videos.distinctBy { v -> v.id }, it.continuation)
                    loading = false
                    refreshing = false
                    if (!forceRefresh) {
                        runCatching { listState.scrollToItem(0) }
                        runCatching { gridState.scrollToItem(0) }
                    }
                },
                onFailure = {
                    error = it.message ?: "Failed to load"
                    loading = false
                    refreshing = false
                }
            )
        }
    }

    fun loadMore() {
        val tok = continuation ?: return
        if (loadingMore) return
        scope.launch {
            loadingMore = true
            WeTubeRepository.getHomeFeed(selectedTab, tok).onSuccess { next ->
                val existing = videos.map { it.id }.toHashSet()
                val merged = videos + next.videos.filter { it.id !in existing }
                onUpdateCache(selectedTab, merged, next.continuation)
            }
            loadingMore = false
        }
    }

    LaunchedEffect(selectedTab) {
        if (cachedVideosByTab[selectedTab].isNullOrEmpty()) {
            load(selectedTab, forceRefresh = false)
        } else {
            loading = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 10.dp)
            ) {
                items(categories, key = { it.index }) { cat ->
                    YouTubeCategoryChip(
                        label = if (cat.index == 0) tr("home.all") else cat.title,
                        selected = selectedTab == cat.index,
                        onClick = { onSelectTab(cat.index) }
                    )
                }
            }
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .width(1.dp)
                    .height(22.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            )
            IconButton(
                onClick = { load(selectedTab, forceRefresh = true) },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = tr("subs.refresh"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

        LaunchedEffect(listState, gridState, selectedTab, continuation, loadingMore) {
            snapshotFlow {
                val listTotal = listState.layoutInfo.totalItemsCount
                val listLast = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                val gridTotal = gridState.layoutInfo.totalItemsCount
                val gridLast = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                (listTotal > 0 && listLast >= listTotal - 3) || (gridTotal > 0 && gridLast >= gridTotal - 4)
            }.distinctUntilChanged().collect { nearEnd ->
                if (nearEnd && continuation != null && !loadingMore) {
                    loadMore()
                }
            }
        }

        when {
            loading && videos.isEmpty() -> BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val skelCols = when {
                    maxWidth >= 1200.dp -> 4
                    maxWidth >= 840.dp -> 3
                    maxWidth >= 600.dp -> 2
                    else -> 1
                }
                if (skelCols == 1) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp)
                    ) {
                        items(3) { YouTubeVideoSkeletonCard() }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(skelCols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(skelCols * 2) { YouTubeVideoSkeletonCard() }
                    }
                }
            }
            error != null && videos.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { load(selectedTab, forceRefresh = false) }) {
                        Text(tr("common.retry"))
                    }
                }
            }
            else -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { load(selectedTab, forceRefresh = true) },
                modifier = Modifier.fillMaxSize()
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val cols = when {
                        maxWidth >= 1200.dp -> 4
                        maxWidth >= 840.dp -> 3
                        maxWidth >= 600.dp -> 2
                        else -> 1
                    }
                    val regularVideos = remember(videos) { videos.filterNot { it.isShort } }
                    val shortVideos = remember(videos, hideShorts) {
                        if (hideShorts) emptyList() else videos.filter { it.isShort }
                    }
                    if (regularVideos.isEmpty() && shortVideos.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(tr("mobile.no_results"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(10.dp))
                                Button(onClick = { load(selectedTab, forceRefresh = true) }) {
                                    Text(tr("common.retry"))
                                }
                            }
                        }
                    } else if (cols == 1) {
                        val topVideos = if (shortVideos.isNotEmpty()) regularVideos.take(1) else regularVideos
                        val restVideos = if (shortVideos.isNotEmpty()) regularVideos.drop(1) else emptyList()
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 104.dp)
                        ) {
                            itemsIndexed(topVideos, key = { idx, v -> "top_${v.id}_$idx" }) { _, v ->
                                HomeFeedCard(
                                    video = v,
                                    roundedCorners = false,
                                    hideViewCounts = hideViewCounts,
                                    downloadManager = downloadManager,
                                    tr = tr,
                                    onPlayVideo = onPlayVideo,
                                    onOpenChannel = onOpenChannel,
                                    onDownloadVideo = onDownloadVideo,
                                    onSavePlaylistVideo = onSavePlaylistVideo,
                                    onShareVideo = onShareVideo,
                                    onPlayNext = onPlayNext,
                                    onAddToQueue = onAddToQueue,
                                    onBlockChannel = onBlockChannel,
                                    onCastToDesktop = onCastToDesktop,
                                    onQueueOnDesktop = onQueueOnDesktop
                                )
                            }
                            if (shortVideos.isNotEmpty()) {
                                item(key = "home_shorts_shelf") {
                                    YouTubeShortsShelf(
                                        shorts = shortVideos,
                                        tr = tr,
                                        onPlayShort = onPlayVideo,
                                        hideViewCounts = hideViewCounts
                                    )
                                }
                            }
                            itemsIndexed(restVideos, key = { idx, v -> "rest_${v.id}_$idx" }) { _, v ->
                                HomeFeedCard(
                                    video = v,
                                    roundedCorners = false,
                                    hideViewCounts = hideViewCounts,
                                    downloadManager = downloadManager,
                                    tr = tr,
                                    onPlayVideo = onPlayVideo,
                                    onOpenChannel = onOpenChannel,
                                    onDownloadVideo = onDownloadVideo,
                                    onSavePlaylistVideo = onSavePlaylistVideo,
                                    onShareVideo = onShareVideo,
                                    onPlayNext = onPlayNext,
                                    onAddToQueue = onAddToQueue,
                                    onBlockChannel = onBlockChannel,
                                    onCastToDesktop = onCastToDesktop,
                                    onQueueOnDesktop = onQueueOnDesktop
                                )
                            }
                            if (continuation != null) {
                                item {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (loadingMore) {
                                            CircularProgressIndicator(modifier = Modifier.size(26.dp), color = MaterialTheme.colorScheme.primary)
                                        } else {
                                            OutlinedButton(onClick = { loadMore() }) {
                                                Text(tr("common.load_more"))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val topVideos = if (shortVideos.isNotEmpty()) regularVideos.take(cols) else regularVideos
                        val restVideos = if (shortVideos.isNotEmpty()) regularVideos.drop(cols) else emptyList()
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(cols),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 104.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            gridItemsIndexed(topVideos, key = { idx, v -> "gtop_${v.id}_$idx" }) { _, v ->
                                HomeFeedCard(
                                    video = v,
                                    roundedCorners = true,
                                    hideViewCounts = hideViewCounts,
                                    downloadManager = downloadManager,
                                    tr = tr,
                                    onPlayVideo = onPlayVideo,
                                    onOpenChannel = onOpenChannel,
                                    onDownloadVideo = onDownloadVideo,
                                    onSavePlaylistVideo = onSavePlaylistVideo,
                                    onShareVideo = onShareVideo,
                                    onPlayNext = onPlayNext,
                                    onAddToQueue = onAddToQueue,
                                    onBlockChannel = onBlockChannel,
                                    onCastToDesktop = onCastToDesktop,
                                    onQueueOnDesktop = onQueueOnDesktop
                                )
                            }
                            if (shortVideos.isNotEmpty()) {
                                item(key = "home_shorts_shelf", span = { GridItemSpan(cols) }) {
                                    YouTubeShortsShelf(
                                        shorts = shortVideos,
                                        tr = tr,
                                        onPlayShort = onPlayVideo,
                                        hideViewCounts = hideViewCounts
                                    )
                                }
                            }
                            gridItemsIndexed(restVideos, key = { idx, v -> "grest_${v.id}_$idx" }) { _, v ->
                                HomeFeedCard(
                                    video = v,
                                    roundedCorners = true,
                                    hideViewCounts = hideViewCounts,
                                    downloadManager = downloadManager,
                                    tr = tr,
                                    onPlayVideo = onPlayVideo,
                                    onOpenChannel = onOpenChannel,
                                    onDownloadVideo = onDownloadVideo,
                                    onSavePlaylistVideo = onSavePlaylistVideo,
                                    onShareVideo = onShareVideo,
                                    onPlayNext = onPlayNext,
                                    onAddToQueue = onAddToQueue,
                                    onBlockChannel = onBlockChannel,
                                    onCastToDesktop = onCastToDesktop,
                                    onQueueOnDesktop = onQueueOnDesktop
                                )
                            }
                            if (continuation != null) {
                                item(span = { GridItemSpan(cols) }) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (loadingMore) {
                                            CircularProgressIndicator(modifier = Modifier.size(26.dp), color = MaterialTheme.colorScheme.primary)
                                        } else {
                                            OutlinedButton(onClick = { loadMore() }) {
                                                Text(tr("common.load_more"))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeFeedCard(
    video: VideoItem,
    roundedCorners: Boolean,
    hideViewCounts: Boolean,
    downloadManager: DownloadManager,
    tr: (String) -> String,
    onPlayVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit,
    onDownloadVideo: (VideoItem) -> Unit,
    onSavePlaylistVideo: (VideoItem) -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    onPlayNext: (VideoItem) -> Unit,
    onAddToQueue: (VideoItem) -> Unit,
    onBlockChannel: (channelId: String, channelName: String) -> Unit,
    onCastToDesktop: ((VideoItem) -> Unit)?,
    onQueueOnDesktop: ((VideoItem) -> Unit)?
) {
    YouTubeVideoCard(
        video = video,
        tr = tr,
        isDownloaded = downloadManager.findCompletedForVideo(video.id) != null,
        roundedCorners = roundedCorners,
        hideViewCounts = hideViewCounts,
        onClick = { onPlayVideo(video) },
        onChannelClick = video.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
            { onOpenChannel(cid) }
        },
        onDownloadClick = { onDownloadVideo(video) },
        onSavePlaylistClick = { onSavePlaylistVideo(video) },
        onShareClick = { onShareVideo(video) },
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        onBlockChannel = onBlockChannel,
        onCastToDesktop = onCastToDesktop,
        onQueueOnDesktop = onQueueOnDesktop
    )
}
