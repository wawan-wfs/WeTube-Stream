package com.wfsproject.wetubestream.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.CategoryDto
import com.wfsproject.wetubestream.core.ContinueWatchingItemDto
import com.wfsproject.wetubestream.core.TabletUiConfig
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.ui.LocalBottomOverlayPadding
import com.wfsproject.wetubestream.ui.LocalTabletUiConfig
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
    onCategoriesUpdated: (List<CategoryDto>) -> Unit = {},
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
    hideShorts: Boolean = false,
    showContinueWatching: Boolean = true,
    refreshEpoch: Int = 0,
    progressRevision: Int = 0,
    scrollToTopSeq: Int = 0,
    reducedMotion: Boolean = false,
    isTabletMode: Boolean = false,
    tabletGridColumns: Int = 0
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val pullRefreshState = rememberPullToRefreshState()
    val videos = cachedVideosByTab[selectedTab].orEmpty()
    val continuation = cachedContByTab[selectedTab]
    var loading by remember(selectedTab) { mutableStateOf(videos.isEmpty()) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember(selectedTab) { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var loadGen by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var continueWatching by remember { mutableStateOf<List<ContinueWatchingItemDto>>(emptyList()) }
    var progressByVideo by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    var lastScrolledTab by remember { mutableIntStateOf(selectedTab) }

    val latestContinuation by rememberUpdatedState(continuation)
    val latestLoadingMore by rememberUpdatedState(loadingMore)
    val latestLoadMoreError by rememberUpdatedState(loadMoreError)
    val latestVideos by rememberUpdatedState(videos)

    fun refreshContinueWatching() {
        scope.launch {
            val progMap = HashMap<String, Float>()
            if (showContinueWatching) {
                WeTubeRepository.getContinueWatching(8).onSuccess { cwList ->
                    continueWatching = cwList.distinctBy { it.video.id }
                    cwList.forEach { e ->
                        if (e.duration > 0.0 && e.progress > 0.0) {
                            progMap[e.video.id] = (e.progress / e.duration).toFloat().coerceIn(0.03f, 1f)
                        }
                    }
                }
            } else {
                continueWatching = emptyList()
            }
            WeTubeRepository.getHistory("", 80).onSuccess { hist ->
                hist.forEach { h ->
                    if (h.duration > 0.0 && h.progress > 0.0) {
                        progMap.putIfAbsent(h.video.id, (h.progress / h.duration).toFloat().coerceIn(0.03f, 1f))
                    }
                }
            }
            progressByVideo = progMap
        }
    }

    fun prefetchCategoryTabs(cats: List<CategoryDto>, forceRefresh: Boolean) {
        val targets = cats.filter { it.index > 0 }.take(4).map { it.index }
        targets.forEach { catIdx ->
            if (!forceRefresh && !cachedVideosByTab[catIdx].isNullOrEmpty()) return@forEach
            scope.launch {
                WeTubeRepository.getHomeFeed(catIdx, forceRefresh = forceRefresh).onSuccess { feed ->
                    if (cachedVideosByTab[catIdx].isNullOrEmpty() || forceRefresh) {
                        onUpdateCache(catIdx, feed.videos.distinctBy { v -> v.id }, feed.continuation)
                    }
                }
            }
        }
    }

    fun load(tab: Int, forceRefresh: Boolean) {
        if (forceRefresh && refreshing) return
        val gen = ++loadGen
        loadingMore = false
        loadMoreError = null
        scope.launch {
            try {
                if (forceRefresh) refreshing = true else if (cachedVideosByTab[tab].isNullOrEmpty()) loading = true
                error = null
                WeTubeRepository.getHomeFeed(tab, forceRefresh = forceRefresh).fold(
                    onSuccess = {
                        if (gen == loadGen) {
                            onUpdateCache(tab, it.videos.distinctBy { v -> v.id }, it.continuation)
                            if (tab == 0) {
                                WeTubeRepository.getHomeCategories().onSuccess { latestCats ->
                                    if (latestCats.isNotEmpty()) {
                                        onCategoriesUpdated(latestCats)
                                        prefetchCategoryTabs(latestCats, forceRefresh)
                                    }
                                }
                            }
                        }
                    },
                    onFailure = {
                        if (gen == loadGen) {
                            error = it.message ?: "Failed to load"
                        }
                    }
                )
                if (tab == 0) refreshContinueWatching()
            } finally {
                if (gen == loadGen) {
                    loading = false
                    refreshing = false
                }
            }
        }
    }

    fun loadMore(manualRetry: Boolean = false) {
        val tok = latestContinuation ?: return
        if (latestLoadingMore) return
        if (!manualRetry && latestLoadMoreError != null) return
        val reqTab = selectedTab
        val gen = loadGen
        loadMoreError = null
        scope.launch {
            loadingMore = true
            try {
                WeTubeRepository.getHomeFeed(reqTab, tok).fold(
                    onSuccess = { next ->
                        if (reqTab == selectedTab && gen == loadGen) {
                            val cur = cachedVideosByTab[reqTab] ?: latestVideos
                            val existing = cur.map { it.id }.toHashSet()
                            val added = next.videos.filter { it.id !in existing }.distinctBy { it.id }
                            val merged = cur + added
                            val nextTok = if (added.isEmpty() && next.continuation == tok) null else next.continuation
                            onUpdateCache(reqTab, merged, nextTok)
                        }
                    },
                    onFailure = { e ->
                        if (reqTab == selectedTab && gen == loadGen) {
                            loadMoreError = e.message ?: tr("common.retry")
                        }
                    }
                )
            } finally {
                if (reqTab == selectedTab && gen == loadGen) {
                    loadingMore = false
                }
            }
        }
    }

    LaunchedEffect(categories, selectedTab) {
        if (categories.isNotEmpty() && categories.none { it.index == selectedTab }) {
            onSelectTab(0)
        }
    }

    LaunchedEffect(refreshing) {
        if (!refreshing) {
            runCatching { pullRefreshState.animateToHidden() }
        }
    }

    LaunchedEffect(selectedTab, showContinueWatching, refreshEpoch, progressRevision) {
        if (selectedTab != lastScrolledTab) {
            lastScrolledTab = selectedTab
            loadMoreError = null
            runCatching { listState.scrollToItem(0) }
            runCatching { gridState.scrollToItem(0) }
        }
        if (selectedTab == 0) {
            refreshContinueWatching()
        }
        if (cachedVideosByTab[selectedTab].isNullOrEmpty()) {
            load(selectedTab, forceRefresh = false)
        } else {
            loading = false
            if (selectedTab == 0) {
                prefetchCategoryTabs(categories, forceRefresh = false)
            }
        }
    }

    LaunchedEffect(scrollToTopSeq) {
        if (scrollToTopSeq > 0) {
            if (reducedMotion) {
                runCatching { listState.scrollToItem(0) }
                runCatching { gridState.scrollToItem(0) }
            } else {
                runCatching { listState.animateScrollToItem(0) }
                runCatching { gridState.animateScrollToItem(0) }
            }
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
                        label = when (cat.index) {
                            0 -> tr("home.all")
                            -1 -> tr("home.recent")
                            else -> cat.title
                        },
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
                modifier = Modifier.size(48.dp)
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

        LaunchedEffect(listState, gridState, selectedTab) {
            snapshotFlow {
                val listTotal = listState.layoutInfo.totalItemsCount
                val listLast = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                val gridTotal = gridState.layoutInfo.totalItemsCount
                val gridLast = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                val nearList = listTotal > 0 && (listLast >= listTotal - 4 || !listState.canScrollForward)
                val nearGrid = gridTotal > 0 && (gridLast >= gridTotal - 4 || !gridState.canScrollForward)
                (nearList || nearGrid) && latestContinuation != null && !latestLoadingMore && latestLoadMoreError == null
            }.distinctUntilChanged().collect { shouldLoad ->
                if (shouldLoad) {
                    loadMore(manualRetry = false)
                }
            }
        }

        val tabletCfg = LocalTabletUiConfig.current
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        when {
            loading && videos.isEmpty() -> BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val skelCols = TabletUiPrefs.resolveFeedColumns(
                    maxWidthDp = maxWidth.value.toInt(),
                    isTablet = isTabletMode,
                    cfg = tabletCfg
                )
                val listBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp) + navBarBottom
                if (skelCols == 1) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = listBottomPad)
                    ) {
                        items(3) { YouTubeVideoSkeletonCard(reducedMotion = reducedMotion) }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(skelCols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = listBottomPad),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(skelCols * 2) { YouTubeVideoSkeletonCard(reducedMotion = reducedMotion) }
                    }
                }
            }
            error != null && videos.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { load(selectedTab, forceRefresh = true) }) {
                        Text(tr("common.retry"))
                    }
                }
            }
            else -> BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val cols = TabletUiPrefs.resolveFeedColumns(
                    maxWidthDp = maxWidth.value.toInt(),
                    isTablet = isTabletMode,
                    cfg = tabletCfg
                )
                val listBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp) + navBarBottom
                val regularVideos = remember(videos) { videos.filterNot { it.isShort } }
                val shortVideos = remember(videos, hideShorts) {
                    if (hideShorts) emptyList() else videos.filter { it.isShort }
                }
                val cwVisible = selectedTab == 0 && showContinueWatching && continueWatching.isNotEmpty()
                PullToRefreshBox(
                    state = pullRefreshState,
                    isRefreshing = refreshing,
                    onRefresh = { load(selectedTab, forceRefresh = true) },
                    modifier = Modifier.fillMaxSize()
                ) {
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
                            contentPadding = PaddingValues(top = 4.dp, bottom = listBottomPad)
                        ) {
                            if (cwVisible) {
                                item(key = "home_continue_watching") {
                                    ContinueWatchingShelf(
                                        items = continueWatching,
                                        title = tr("home.continue_watching"),
                                        dismissLabel = tr("common.cancel"),
                                        onPlay = onPlayVideo,
                                        onDismiss = { vid ->
                                            continueWatching = continueWatching.filterNot { it.video.id == vid }
                                            scope.launch { WeTubeRepository.dismissContinueWatching(vid) }
                                        }
                                    )
                                }
                            }
                            itemsIndexed(topVideos, key = { _, v -> "top_${v.id}" }) { _, v ->
                                HomeFeedCard(
                                    video = v,
                                    roundedCorners = false,
                                    hideViewCounts = hideViewCounts,
                                    progressFraction = progressByVideo[v.id],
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
                            itemsIndexed(restVideos, key = { _, v -> "rest_${v.id}" }) { _, v ->
                                HomeFeedCard(
                                    video = v,
                                    roundedCorners = false,
                                    hideViewCounts = hideViewCounts,
                                    progressFraction = progressByVideo[v.id],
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
                                            OutlinedButton(onClick = { loadMore(manualRetry = true) }) {
                                                Text(if (loadMoreError != null) tr("common.retry") else tr("common.load_more"))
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
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = listBottomPad),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (cwVisible) {
                                item(key = "home_continue_watching", span = { GridItemSpan(cols) }) {
                                    ContinueWatchingShelf(
                                        items = continueWatching,
                                        title = tr("home.continue_watching"),
                                        dismissLabel = tr("common.cancel"),
                                        onPlay = onPlayVideo,
                                        onDismiss = { vid ->
                                            continueWatching = continueWatching.filterNot { it.video.id == vid }
                                            scope.launch { WeTubeRepository.dismissContinueWatching(vid) }
                                        }
                                    )
                                }
                            }
                            gridItemsIndexed(topVideos, key = { _, v -> "gtop_${v.id}" }) { _, v ->
                                HomeFeedCard(
                                    video = v,
                                    roundedCorners = true,
                                    hideViewCounts = hideViewCounts,
                                    progressFraction = progressByVideo[v.id],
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
                            gridItemsIndexed(restVideos, key = { _, v -> "grest_${v.id}" }) { _, v ->
                                HomeFeedCard(
                                    video = v,
                                    roundedCorners = true,
                                    hideViewCounts = hideViewCounts,
                                    progressFraction = progressByVideo[v.id],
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
                                            OutlinedButton(onClick = { loadMore(manualRetry = true) }) {
                                                Text(if (loadMoreError != null) tr("common.retry") else tr("common.load_more"))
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
    progressFraction: Float? = null,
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
        progressFraction = progressFraction,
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

@Composable
private fun ContinueWatchingShelf(
    items: List<ContinueWatchingItemDto>,
    title: String,
    dismissLabel: String = "",
    onPlay: (VideoItem) -> Unit,
    onDismiss: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { "cw_${it.video.id}" }) { entry ->
                val v = entry.video
                val frac = if (entry.duration > 0.0) (entry.progress / entry.duration).toFloat().coerceIn(0.03f, 1f) else 0f
                Column(
                    modifier = Modifier
                        .width(214.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPlay(v) }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        AsyncImage(
                            model = com.wfsproject.wetubestream.core.DataSaver.thumbnail(v.thumbnail),
                            contentDescription = v.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(44.dp)
                                .clickable { onDismiss(v.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                color = Color(0xAA000000),
                                shape = CircleShape,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = dismissLabel.ifBlank { null },
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        v.durationText?.takeIf { it.isNotBlank() }?.let { dur ->
                            Surface(
                                color = Color(0xDE0F0F0F),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                            ) {
                                Text(
                                    dur,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (frac > 0f) {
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
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = v.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                    if (v.channelName.isNotBlank()) {
                        Text(
                            text = v.channelName,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }
    }
}
