package com.wfsproject.wetubestream.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wfsproject.wetubestream.core.ProfileDto
import com.wfsproject.wetubestream.core.SubscriptionItem
import com.wfsproject.wetubestream.core.TabletUiConfig
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.ui.LocalBottomOverlayPadding
import com.wfsproject.wetubestream.ui.LocalTabletUiConfig
import com.wfsproject.wetubestream.ui.components.ChannelAvatar
import com.wfsproject.wetubestream.ui.components.YouTubeCategoryChip
import com.wfsproject.wetubestream.ui.components.YouTubeVideoCard
import com.wfsproject.wetubestream.ui.components.YouTubeVideoSkeletonCard
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    subs: List<SubscriptionItem>,
    feed: List<VideoItem>,
    loadedOnce: Boolean,
    onUpdateSubsCache: (List<SubscriptionItem>, List<VideoItem>) -> Unit,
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
    refreshEpoch: Int = 0,
    progressRevision: Int = 0,
    onPlayQueue: (videos: List<VideoItem>, startIdx: Int, shuffle: Boolean) -> Unit = { vids, i, _ ->
        vids.getOrNull(i)?.let(onPlayVideo)
    },
    isTabletMode: Boolean = false,
    tabletGridColumns: Int = 0
) {
    val scope = rememberCoroutineScope()
    var selectedChannelId by rememberSaveable { mutableStateOf<String?>(null) }
    var typeFilter by rememberSaveable { mutableIntStateOf(0) } // 0=All, 1=Videos, 2=Shorts, 3=Live
    var unwatchedOnly by rememberSaveable { mutableStateOf(false) }
    var durationFilter by rememberSaveable { mutableIntStateOf(0) } // 0=All, 1=<5m, 2=5-20m, 3=>20m
    var sortMode by rememberSaveable { mutableIntStateOf(0) } // 0=Newest, 1=Oldest, 2=Longest, 3=Shortest
    var sortMenuOpen by remember { mutableStateOf(false) }
    var feedQuery by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var watchedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var historyProgress by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    var profiles by remember { mutableStateOf<List<ProfileDto>>(emptyList()) }
    var selectedProfileId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    var newGroupChannels by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editingGroup by remember { mutableStateOf<ProfileDto?>(null) }
    var editGroupName by remember { mutableStateOf("") }
    var editGroupChannels by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(!loadedOnce) }
    var refreshing by remember { mutableStateOf(false) }
    var feedError by remember { mutableStateOf<String?>(null) }
    var loadGen by remember { mutableIntStateOf(0) }
    val pullRefreshState = rememberPullToRefreshState()

    fun loadProfilesAndHistory() {
        scope.launch {
            WeTubeRepository.getProfiles().onSuccess { profiles = it }
            WeTubeRepository.getHistory("", 250).onSuccess { entries ->
                watchedIds = entries.map { it.video.id }.toHashSet()
                historyProgress = entries.mapNotNull { e ->
                    if (e.duration > 1.0 && e.progress > 0.0) {
                        e.video.id to (e.progress / e.duration).toFloat().coerceIn(0f, 1f)
                    } else null
                }.toMap()
            }
        }
    }

    fun load(refresh: Boolean) {
        val gen = ++loadGen
        scope.launch {
            try {
                if (refresh) refreshing = true else if (!loadedOnce) loading = true
                feedError = null
                var latestSubs = subs
                var latestFeed = feed
                var feedOk = false
                WeTubeRepository.getSubscriptions().onSuccess { latestSubs = it }
                WeTubeRepository.getSubscriptionsFeed(refresh).fold(
                    onSuccess = {
                        latestFeed = it.distinctBy { v -> v.id }
                        feedOk = true
                    },
                    onFailure = { feedError = it.message ?: "Failed to load" }
                )
                if (gen == loadGen && feedOk) {
                    onUpdateSubsCache(latestSubs.distinctBy { it.channelId }, latestFeed)
                }
            } finally {
                if (gen == loadGen) {
                    loading = false
                    refreshing = false
                }
            }
        }
    }

    LaunchedEffect(refreshing) {
        if (!refreshing) {
            runCatching { pullRefreshState.animateToHidden() }
        }
    }

    var lastHandledRefreshEpoch by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(refreshEpoch, loadedOnce) {
        val forceRefresh = refreshEpoch > 0 && refreshEpoch != lastHandledRefreshEpoch
        if (!loadedOnce || forceRefresh) {
            lastHandledRefreshEpoch = refreshEpoch
            load(forceRefresh)
        }
    }
    LaunchedEffect(progressRevision) {
        loadProfilesAndHistory()
    }
    LaunchedEffect(hideShorts) {
        if (hideShorts && typeFilter == 2) typeFilter = 0
    }
    BackHandler(enabled = searchOpen) {
        searchOpen = false
        feedQuery = ""
    }

    val selectedGroupChannels = remember(profiles, selectedProfileId) {
        profiles.firstOrNull { it.id == selectedProfileId }?.channels?.toHashSet()
    }

    val visible = remember(feed, selectedChannelId, typeFilter, unwatchedOnly, durationFilter, feedQuery, watchedIds, selectedGroupChannels, hideShorts, sortMode) {
        val q = feedQuery.trim()
        val base = feed.filter { v ->
            val chMatch = selectedChannelId == null || v.channelId == selectedChannelId
            val grpMatch = selectedGroupChannels == null || (v.channelId != null && selectedGroupChannels.contains(v.channelId))
            val shortsMatch = !hideShorts || !v.isShort
            val typeMatch = when (typeFilter) {
                1 -> !v.isShort && !v.isLive
                2 -> v.isShort
                3 -> v.isLive
                else -> true
            }
            val watchMatch = !unwatchedOnly || !watchedIds.contains(v.id)
            val durSecs = v.durationSecs ?: -1L
            val durMatch = when (durationFilter) {
                1 -> durSecs in 1L..299L
                2 -> durSecs in 300L..1200L
                3 -> durSecs > 1200L
                else -> true
            }
            val qMatch = q.isEmpty() ||
                v.title.contains(q, ignoreCase = true) ||
                v.channelName.contains(q, ignoreCase = true)
            chMatch && grpMatch && shortsMatch && typeMatch && watchMatch && durMatch && qMatch
        }
        when (sortMode) {
            1 -> base.reversed()
            2 -> base.sortedByDescending { it.durationSecs ?: 0L }
            3 -> base.sortedBy { it.durationSecs ?: Long.MAX_VALUE }
            else -> base
        }
    }

    val filters = remember(hideShorts, tr) {
        buildList {
            add(0 to tr("subs.all"))
            add(1 to tr("mobile.videos"))
            if (!hideShorts) add(2 to tr("nav.shorts"))
            add(3 to tr("mobile.live"))
        }
    }

    val headerContent: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { edgePad ->
        Column(modifier = Modifier.fillMaxWidth()) {
            if (subs.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = edgePad, end = if (edgePad > 4.dp) 4.dp else 0.dp, top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(end = 6.dp)
                    ) {
                        itemsIndexed(subs, key = { idx, s -> "sub_${s.channelId}_$idx" }) { _, sub ->
                            val active = selectedChannelId == sub.channelId
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(56.dp)
                                    .clickable {
                                        selectedChannelId = if (active) null else sub.channelId
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .then(
                                            if (active) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(2.dp)
                                            else Modifier
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    ChannelAvatar(
                                        name = sub.name,
                                        avatarUrl = sub.avatar,
                                        size = if (active) 40.dp else 42.dp
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = sub.name,
                                    fontSize = 10.5.sp,
                                    lineHeight = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (selectedChannelId != null) {
                        TextButton(
                            onClick = { selectedChannelId = null },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(tr("subs.all"), fontSize = 11.5.sp)
                        }
                    } else {
                        IconButton(
                            onClick = { load(true) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = tr("subs.refresh"), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = edgePad, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr("nav.subscriptions"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { load(true) }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = tr("subs.refresh"), modifier = Modifier.size(18.dp))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(start = edgePad, end = if (edgePad > 4.dp) 4.dp else 0.dp, top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(filters, key = { "t_${it.first}" }) { (idx, label) ->
                        YouTubeCategoryChip(
                            label = label,
                            selected = typeFilter == idx,
                            onClick = { typeFilter = idx }
                        )
                    }
                    item(key = "unwatched_chip") {
                        YouTubeCategoryChip(
                            label = tr("mobile.unwatched"),
                            selected = unwatchedOnly,
                            onClick = { unwatchedOnly = !unwatchedOnly }
                        )
                    }
                    if (visible.isNotEmpty() && !loading) {
                        item(key = "play_all_inline") {
                            Surface(
                                onClick = { onPlayQueue(visible, 0, false) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = tr("mobile.play_all"),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    items(profiles, key = { "prof_${it.id}" }) { prof ->
                        YouTubeCategoryChip(
                            label = prof.name,
                            selected = selectedProfileId == prof.id,
                            onClick = {
                                selectedProfileId = if (selectedProfileId == prof.id) null else prof.id
                            }
                        )
                    }
                    if (selectedProfileId != null) {
                        val activeProf = profiles.firstOrNull { it.id == selectedProfileId }
                        if (activeProf != null) {
                            item(key = "edit_group_inline") {
                                IconButton(
                                    onClick = {
                                        editingGroup = activeProf
                                        editGroupName = activeProf.name
                                        editGroupChannels = activeProf.channels.toSet()
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = tr("mobile.edit_group"), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                    if (subs.isNotEmpty()) {
                        item(key = "add_group_inline") {
                            Surface(
                                onClick = {
                                    newGroupName = ""
                                    newGroupChannels = emptySet()
                                    showCreateGroupDialog = true
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = tr("mobile.channel_groups"),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                    val durFilters = listOf(1 to "<5m", 2 to "5–20m", 3 to ">20m")
                    items(durFilters, key = { "d_${it.first}" }) { (dIdx, dLabel) ->
                        YouTubeCategoryChip(
                            label = dLabel,
                            selected = durationFilter == dIdx,
                            onClick = { durationFilter = if (durationFilter == dIdx) 0 else dIdx }
                        )
                    }
                    item(key = "sub_sort_chip") {
                        Box {
                            YouTubeCategoryChip(
                                label = tr("mobile.sort"),
                                selected = sortMode != 0,
                                onClick = { sortMenuOpen = true }
                            )
                            DropdownMenu(
                                expanded = sortMenuOpen,
                                onDismissRequest = { sortMenuOpen = false }
                            ) {
                                listOf(
                                    0 to tr("mobile.sort_newest"),
                                    1 to tr("mobile.sort_oldest"),
                                    2 to tr("mobile.filter_long"),
                                    3 to tr("mobile.filter_short")
                                ).forEach { (m, label) ->
                                    DropdownMenuItem(
                                        text = { Text(if (sortMode == m) "✓ $label" else label) },
                                        onClick = {
                                            sortMode = m
                                            sortMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                IconButton(
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) feedQuery = ""
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        if (searchOpen) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = tr("topbar.search_placeholder"),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (searchOpen) {
            OutlinedTextField(
                value = feedQuery,
                onValueChange = { feedQuery = it },
                placeholder = { Text(tr("topbar.search_placeholder")) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
        if (loading || visible.isEmpty()) {
            headerContent(12.dp)
        }

        val tabletCfg = LocalTabletUiConfig.current
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val listBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp) + navBarBottom
        when {
            loading -> BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val skelCols = TabletUiPrefs.resolveFeedColumns(
                    maxWidthDp = maxWidth.value.toInt(),
                    isTablet = isTabletMode,
                    cfg = tabletCfg
                )
                if (skelCols == 1) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = listBottomPad)
                    ) {
                        items(3) { YouTubeVideoSkeletonCard() }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(skelCols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = listBottomPad),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(skelCols * 2) { YouTubeVideoSkeletonCard() }
                    }
                }
            }
            feedError != null && visible.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(feedError!!, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(10.dp))
                Button(onClick = { load(true) }) {
                    Text(tr("common.retry"))
                }
            }
            visible.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (subs.isEmpty()) tr("mobile.no_subs_hint") else tr("mobile.no_uploads_hint"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val cols = TabletUiPrefs.resolveFeedColumns(
                    maxWidthDp = maxWidth.value.toInt(),
                    isTablet = isTabletMode,
                    cfg = tabletCfg
                )
                PullToRefreshBox(
                    state = pullRefreshState,
                    isRefreshing = refreshing,
                    onRefresh = { load(true) },
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (cols == 1) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 0.dp, bottom = listBottomPad)
                        ) {
                            item(key = "subs_header") {
                                headerContent(12.dp)
                            }
                            itemsIndexed(visible, key = { idx, v -> "sf_${v.id}_$idx" }) { _, v ->
                                YouTubeVideoCard(
                                    video = v,
                                    tr = tr,
                                    isDownloaded = downloadManager.findCompletedForVideo(v.id) != null,
                                    progressFraction = historyProgress[v.id],
                                    hideViewCounts = hideViewCounts,
                                    onClick = { onPlayVideo(v) },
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
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(cols),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 0.dp, bottom = listBottomPad),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "subs_header", span = { GridItemSpan(maxLineSpan) }) {
                                headerContent(0.dp)
                            }
                            gridItemsIndexed(visible, key = { idx, v -> "sg_${v.id}_$idx" }) { _, v ->
                                YouTubeVideoCard(
                                    video = v,
                                    tr = tr,
                                    isDownloaded = downloadManager.findCompletedForVideo(v.id) != null,
                                    progressFraction = historyProgress[v.id],
                                    roundedCorners = true,
                                    hideViewCounts = hideViewCounts,
                                    onClick = { onPlayVideo(v) },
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
                    }
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        AlertDialog(
            onDismissRequest = { showCreateGroupDialog = false },
            title = { Text(tr("mobile.channel_groups")) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        placeholder = { Text(tr("mobile.channel_groups")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.fillMaxWidth().height(200.dp)) {
                        items(subs, key = { "g_${it.channelId}" }) { sub ->
                            val checked = newGroupChannels.contains(sub.channelId)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        newGroupChannels = if (checked) {
                                            newGroupChannels - sub.channelId
                                        } else {
                                            newGroupChannels + sub.channelId
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { c ->
                                        newGroupChannels = if (c) newGroupChannels + sub.channelId else newGroupChannels - sub.channelId
                                    }
                                )
                                Text(sub.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val nm = newGroupName.trim()
                    val selected = newGroupChannels.toList()
                    showCreateGroupDialog = false
                    if (nm.isNotEmpty()) {
                        scope.launch {
                            WeTubeRepository.createProfile(nm, 0xFF0033).onSuccess { created ->
                                selected.forEach { cid ->
                                    WeTubeRepository.setProfileChannel(created.id, cid, true)
                                }
                                WeTubeRepository.getProfiles().onSuccess { profiles = it }
                                selectedProfileId = created.id
                            }
                        }
                    }
                }) { Text(tr("watch.add")) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateGroupDialog = false }) { Text(tr("common.cancel")) }
            }
        )
    }

    editingGroup?.let { grp ->
        AlertDialog(
            onDismissRequest = { editingGroup = null },
            title = { Text(tr("mobile.edit_group")) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = editGroupName,
                        onValueChange = { editGroupName = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.fillMaxWidth().height(200.dp)) {
                        items(subs, key = { "eg_${it.channelId}" }) { sub ->
                            val checked = editGroupChannels.contains(sub.channelId)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        editGroupChannels = if (checked) editGroupChannels - sub.channelId else editGroupChannels + sub.channelId
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { c ->
                                        editGroupChannels = if (c) editGroupChannels + sub.channelId else editGroupChannels - sub.channelId
                                    }
                                )
                                Text(sub.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = {
                            editingGroup = null
                            scope.launch {
                                WeTubeRepository.deleteProfile(grp.id)
                                if (selectedProfileId == grp.id) selectedProfileId = null
                                WeTubeRepository.getProfiles().onSuccess { profiles = it }
                            }
                        }
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("common.delete"), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val nm = editGroupName.trim()
                    val orig = grp.channels.toSet()
                    val next = editGroupChannels
                    editingGroup = null
                    scope.launch {
                        if (nm.isNotEmpty() && nm != grp.name) {
                            WeTubeRepository.renameProfile(grp.id, nm)
                        }
                        subs.forEach { sub ->
                            val was = orig.contains(sub.channelId)
                            val now = next.contains(sub.channelId)
                            if (was != now) {
                                WeTubeRepository.setProfileChannel(grp.id, sub.channelId, now)
                            }
                        }
                        WeTubeRepository.getProfiles().onSuccess { profiles = it }
                    }
                }) { Text(tr("common.ok")) }
            },
            dismissButton = {
                TextButton(onClick = { editingGroup = null }) { Text(tr("common.cancel")) }
            }
        )
    }
}
