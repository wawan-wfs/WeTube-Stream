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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.ChannelPayload
import com.wfsproject.wetubestream.core.PlaylistItem
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.ui.LocalBottomOverlayPadding
import com.wfsproject.wetubestream.ui.LocalTabletUiConfig
import com.wfsproject.wetubestream.ui.components.ChannelAvatar
import com.wfsproject.wetubestream.ui.components.YouTubeCategoryChip
import com.wfsproject.wetubestream.ui.components.YouTubeVideoCard
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.launch

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelScreen(
    channelId: String,
    downloadManager: DownloadManager,
    tr: (String) -> String,
    onBack: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onDownloadVideo: (VideoItem) -> Unit,
    onSavePlaylistVideo: (VideoItem) -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    onSubscriptionChanged: () -> Unit,
    onOpenPlaylist: (String) -> Unit = {},
    onPlayNext: (VideoItem) -> Unit = {},
    onAddToQueue: (VideoItem) -> Unit = {},
    onBlockChannel: (channelId: String, channelName: String) -> Unit = { _, _ -> },
    onCastToDesktop: ((VideoItem) -> Unit)? = null,
    onQueueOnDesktop: ((VideoItem) -> Unit)? = null,
    hideViewCounts: Boolean = false,
    hideShorts: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var loadGen by remember(channelId) { mutableIntStateOf(0) }
    var payload by remember(channelId) { mutableStateOf<ChannelPayload?>(null) }
    var videos by remember(channelId) { mutableStateOf<List<VideoItem>>(emptyList()) }
    var playlists by remember(channelId) { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var continuation by remember(channelId) { mutableStateOf<String?>(null) }
    var subscribed by remember(channelId) { mutableStateOf(false) }
    var selectedTabIdx by remember(channelId) { mutableIntStateOf(0) }
    var searchOpen by remember(channelId) { mutableStateOf(false) }
    var searchQuery by remember(channelId) { mutableStateOf("") }
    var inSearchResults by remember(channelId) { mutableStateOf(false) }
    var loading by remember(channelId) { mutableStateOf(true) }
    var tabLoading by remember(channelId) { mutableStateOf(false) }
    var tabError by remember(channelId) { mutableStateOf<String?>(null) }
    var loadingMore by remember(channelId) { mutableStateOf(false) }
    var loadMoreError by remember(channelId) { mutableStateOf<String?>(null) }
    var showAboutSheet by remember { mutableStateOf(false) }
    var error by remember(channelId) { mutableStateOf<String?>(null) }

    fun load() {
        val gen = ++loadGen
        val retry = error != null
        scope.launch {
            loading = true
            error = null
            tabError = null
            loadMoreError = null
            loadingMore = false
            inSearchResults = false
            WeTubeRepository.getChannelTab(channelId, "", forceRefresh = retry).fold(
                onSuccess = { cp ->
                    if (gen == loadGen) {
                        payload = cp
                        videos = cp.videos
                        playlists = cp.playlists
                        continuation = cp.continuation
                        subscribed = cp.isSubscribed
                        val selIdx = cp.tabs.indexOfFirst { it.selected }
                        selectedTabIdx = if (selIdx >= 0) selIdx else 0
                        loading = false
                    }
                },
                onFailure = { e ->
                    if (gen == loadGen) {
                        error = e.message ?: "Failed to load channel"
                        loading = false
                    }
                }
            )
        }
    }

    fun loadTab(idx: Int, tabParams: String?) {
        val gen = ++loadGen
        selectedTabIdx = idx
        inSearchResults = false
        loadMoreError = null
        loadingMore = false
        scope.launch {
            tabLoading = true
            tabError = null
            WeTubeRepository.getChannelTab(channelId, tabParams ?: "").fold(
                onSuccess = { cp ->
                    if (gen == loadGen) {
                        if (cp.info.name.isNotBlank()) {
                            payload = cp.copy(tabs = cp.tabs.ifEmpty { payload?.tabs.orEmpty() })
                        }
                        videos = cp.videos
                        playlists = cp.playlists
                        continuation = cp.continuation
                    }
                },
                onFailure = { e ->
                    if (gen == loadGen) {
                        tabError = e.message ?: "Failed to load tab"
                    }
                }
            )
            if (gen == loadGen) {
                tabLoading = false
            }
        }
    }

    fun runChannelSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        keyboardController?.hide()
        focusManager.clearFocus()
        val gen = ++loadGen
        loadMoreError = null
        loadingMore = false
        scope.launch {
            tabLoading = true
            tabError = null
            inSearchResults = true
            WeTubeRepository.searchChannel(channelId, q).fold(
                onSuccess = { res ->
                    if (gen == loadGen) {
                        videos = res.videos
                        playlists = res.playlists
                        continuation = res.continuation
                    }
                },
                onFailure = { e ->
                    if (gen == loadGen) {
                        tabError = e.message ?: "Search failed"
                    }
                }
            )
            if (gen == loadGen) {
                tabLoading = false
            }
        }
    }

    fun loadMore(manualRetry: Boolean = false) {
        val tok = continuation ?: return
        if (loadingMore) return
        if (!manualRetry && loadMoreError != null) return
        val gen = loadGen
        loadMoreError = null
        val reqChannel = channelId
        scope.launch {
            loadingMore = true
            WeTubeRepository.getHomeFeed(0, tok).fold(
                onSuccess = { next ->
                    if (reqChannel == channelId && gen == loadGen) {
                        val existing = videos.map { it.id }.toHashSet()
                        val addedVids = next.videos.filter { it.id !in existing }.distinctBy { it.id }
                        videos = videos + addedVids
                        val existingPl = playlists.map { it.id }.toHashSet()
                        val addedPls = next.playlists.filter { it.id !in existingPl }.distinctBy { it.id }
                        playlists = playlists + addedPls
                        continuation = if (addedVids.isEmpty() && addedPls.isEmpty() && next.continuation == tok) null else next.continuation
                    }
                },
                onFailure = { e ->
                    if (reqChannel == channelId && gen == loadGen) {
                        loadMoreError = e.message ?: tr("common.retry")
                    }
                }
            )
            if (gen == loadGen) {
                loadingMore = false
            }
        }
    }

    LaunchedEffect(channelId) { load() }
    BackHandler(enabled = searchOpen) {
        searchOpen = false
        searchQuery = ""
        if (inSearchResults) {
            val curTab = payload?.tabs?.getOrNull(selectedTabIdx)
            loadTab(selectedTabIdx, curTab?.params)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("mobile.back"))
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = payload?.info?.name ?: tr("nav.channel"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    val info = payload?.info
                    val cid = info?.id?.ifBlank { channelId } ?: channelId
                    val title = info?.name?.ifBlank { cid } ?: cid
                    val url = "https://www.youtube.com/channel/$cid"
                    runCatching {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, title)
                            putExtra(Intent.EXTRA_TEXT, "$title\n$url")
                        }
                        context.startActivity(Intent.createChooser(intent, title))
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = tr("watch.share"))
                }
                IconButton(onClick = {
                    searchOpen = !searchOpen
                    if (!searchOpen) {
                        searchQuery = ""
                        if (inSearchResults) {
                            val curTab = payload?.tabs?.getOrNull(selectedTabIdx)
                            loadTab(selectedTabIdx, curTab?.params)
                        }
                    }
                }) {
                    Icon(
                        if (searchOpen) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = tr("mobile.search_channel")
                    )
                }
            }
            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(tr("mobile.search_channel")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runChannelSearch() }),
                    trailingIcon = {
                        IconButton(onClick = { runChannelSearch() }) {
                            Icon(Icons.Default.Search, contentDescription = null)
                        }
                    },
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error!!, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { load() }) { Text(tr("common.retry")) }
                    }
                }
                else -> {
                    val cp = payload!!
                    val visibleVideos = remember(videos, hideShorts) {
                        if (hideShorts) videos.filterNot { it.isShort } else videos
                    }
                    val listState = rememberLazyListState()
                    LaunchedEffect(listState, continuation, loadingMore, loadMoreError) {
                        snapshotFlow {
                            val total = listState.layoutInfo.totalItemsCount
                            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                            total > 0 && last >= total - 4 && loadMoreError == null
                        }.distinctUntilChanged().collect { nearEnd ->
                            if (nearEnd && continuation != null && !loadingMore) {
                                loadMore(manualRetry = false)
                            }
                        }
                    }
                    val tabletCfg = LocalTabletUiConfig.current
                    val screenCfg = LocalConfiguration.current
                    val isTabletMode = TabletUiPrefs.resolveIsTablet(screenCfg.screenWidthDp, screenCfg.screenHeightDp, tabletCfg)
                    val bottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp)
                    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        val cols = TabletUiPrefs.resolveFeedColumns(maxWidth.value.toInt(), isTabletMode, tabletCfg).coerceAtMost(3)
                        val chunks = remember(visibleVideos, cols) { visibleVideos.withIndex().toList().chunked(cols) }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                            contentPadding = PaddingValues(bottom = bottomPad)
                        ) {
                        item {
                            if (!cp.banner.isNullOrBlank()) {
                                AsyncImage(
                                    model = cp.banner,
                                    contentDescription = cp.info.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(108.dp)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                            }
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ChannelAvatar(
                                        name = cp.info.name,
                                        avatarUrl = cp.info.avatar,
                                        size = 68.dp
                                    )
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cp.info.name,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        val meta = listOfNotNull(
                                            cp.info.handle?.takeIf { it.isNotBlank() },
                                            cp.info.subscribersText?.takeIf { it.isNotBlank() },
                                            cp.info.videoCountText?.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (meta.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = meta,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                cp.info.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = desc,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showAboutSheet = true }
                                            .padding(vertical = 4.dp)
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        scope.launch {
                                            WeTubeRepository.toggleSubscribe(
                                                cp.info.id.ifBlank { channelId },
                                                cp.info.name,
                                                cp.info.avatar
                                            ).onSuccess {
                                                subscribed = it.subscribed
                                                onSubscriptionChanged()
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(22.dp),
                                    colors = if (subscribed) {
                                        ButtonDefaults.filledTonalButtonColors()
                                    } else {
                                        ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onBackground,
                                            contentColor = MaterialTheme.colorScheme.background
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = tr(if (subscribed) "chan.subscribed" else "chan.subscribe"),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            val visibleTabs = remember(cp.tabs, hideShorts) {
                                cp.tabs.withIndex().filter { (_, tab) ->
                                    !hideShorts || !tab.title.equals("Shorts", ignoreCase = true)
                                }
                            }
                            if (visibleTabs.isNotEmpty() && !inSearchResults) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    items(visibleTabs.size, key = { i -> "tab_${visibleTabs[i].index}" }) { i ->
                                        val (origIdx, tab) = visibleTabs[i]
                                        YouTubeCategoryChip(
                                            label = tab.title,
                                            selected = origIdx == selectedTabIdx,
                                            onClick = { loadTab(origIdx, tab.params) }
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
                        }
                        if (tabLoading) {
                            item {
                                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        } else if (tabError != null && playlists.isEmpty() && visibleVideos.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(tabError!!, color = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedButton(onClick = {
                                        if (inSearchResults) runChannelSearch()
                                        else loadTab(selectedTabIdx, cp.tabs.getOrNull(selectedTabIdx)?.params)
                                    }) {
                                        Text(tr("common.retry"))
                                    }
                                }
                            }
                        } else if (playlists.isEmpty() && visibleVideos.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (inSearchResults) tr("mobile.no_results") else tr("mobile.no_uploads_hint"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(playlists, key = { idx, pl -> "pl_${pl.id}_$idx" }) { _, pl ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .clickable { onOpenPlaylist(pl.id) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(120.dp)
                                                .aspectRatio(16f / 9f)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surface),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!pl.thumbnail.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = pl.thumbnail,
                                                    contentDescription = pl.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pl.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            pl.videoCountText?.takeIf { it.isNotBlank() }?.let { cnt ->
                                                Spacer(Modifier.height(3.dp))
                                                Text(cnt, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                            if (cols == 1) {
                                itemsIndexed(visibleVideos, key = { idx, v -> "ch_${v.id}_$idx" }) { _, v ->
                                    YouTubeVideoCard(
                                        video = v,
                                        tr = tr,
                                        isDownloaded = downloadManager.findCompletedForVideo(v.id) != null,
                                        hideViewCounts = hideViewCounts,
                                        onClick = { onPlayVideo(v) },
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
                                items(chunks, key = { row -> "chr_${row.first().index}_${row.first().value.id}" }) { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        row.forEach { (_, v) ->
                                            YouTubeVideoCard(
                                                video = v,
                                                tr = tr,
                                                roundedCorners = true,
                                                isDownloaded = downloadManager.findCompletedForVideo(v.id) != null,
                                                hideViewCounts = hideViewCounts,
                                                onClick = { onPlayVideo(v) },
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
                    }
                }
            }
        }
    }

    val aboutPayload = payload
    if (showAboutSheet && aboutPayload != null) {
        ModalBottomSheet(onDismissRequest = { showAboutSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    tr("mobile.about_channel"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                HorizontalDivider()
                Text(
                    aboutPayload.info.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                val aboutMeta = listOfNotNull(
                    aboutPayload.info.handle?.takeIf { it.isNotBlank() },
                    aboutPayload.info.subscribersText?.takeIf { it.isNotBlank() },
                    aboutPayload.info.videoCountText?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                if (aboutMeta.isNotBlank()) {
                    Text(aboutMeta, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                aboutPayload.info.description?.takeIf { it.isNotBlank() }?.let { fullDesc ->
                    Text(fullDesc, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}
