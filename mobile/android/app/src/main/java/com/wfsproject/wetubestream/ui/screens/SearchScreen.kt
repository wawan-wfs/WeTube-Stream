package com.wfsproject.wetubestream.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.ChannelItem
import com.wfsproject.wetubestream.core.PlaylistItem
import com.wfsproject.wetubestream.core.SearchSuggestionDto
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.core.YouTubeUrlHelpers
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.ui.LocalBottomOverlayPadding
import com.wfsproject.wetubestream.ui.components.ChannelAvatar
import com.wfsproject.wetubestream.ui.components.YouTubeHorizontalVideoCard
import com.wfsproject.wetubestream.ui.components.YouTubeVideoCard
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** What the Search screen shows. Held by the caller so it outlives the screen itself. */
class SearchUiState {
    var query by mutableStateOf("")
    var submitted by mutableStateOf("")
    var channels by mutableStateOf<List<ChannelItem>>(emptyList())
    var playlists by mutableStateOf<List<PlaylistItem>>(emptyList())
    var results by mutableStateOf<List<VideoItem>>(emptyList())
    var continuation by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var filterSort by mutableIntStateOf(0)
    var filterDate by mutableIntStateOf(0)
    var filterDuration by mutableIntStateOf(0)
    var filterKind by mutableIntStateOf(0)
    var filterFeaturesMask by mutableIntStateOf(0)
}

@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState = remember { SearchUiState() },
    downloadManager: DownloadManager,
    tr: (String) -> String,
    onBack: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit,
    onDownloadVideo: (VideoItem) -> Unit,
    onSavePlaylistVideo: (VideoItem) -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    onOpenPlaylist: (String) -> Unit = {},
    onPlayNext: (VideoItem) -> Unit = {},
    onAddToQueue: (VideoItem) -> Unit = {},
    onBlockChannel: (channelId: String, channelName: String) -> Unit = { _, _ -> },
    onCastToDesktop: ((VideoItem) -> Unit)? = null,
    onQueueOnDesktop: ((VideoItem) -> Unit)? = null,
    hideViewCounts: Boolean = false,
    hideShorts: Boolean = false,
    onResultsVisibleChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    var query by state::query
    var submitted by state::submitted
    var suggestions by remember { mutableStateOf<List<SearchSuggestionDto>>(emptyList()) }
    var searchHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var channels by state::channels
    var playlists by state::playlists
    var results by state::results
    var continuation by state::continuation
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var error by state::error
    var searchGen by remember { mutableIntStateOf(0) }

    var showFilterSheet by remember { mutableStateOf(false) }
    var filterSort by state::filterSort
    var filterDate by state::filterDate
    var filterDuration by state::filterDuration
    var filterKind by state::filterKind
    var filterFeaturesMask by state::filterFeaturesMask

    fun submit(q: String) {
        val clean = q.trim()
        if (clean.isEmpty()) return
        keyboardController?.hide()
        focusManager.clearFocus()
        YouTubeUrlHelpers.extractVideoId(clean)?.let { vid ->
            onPlayVideo(
                VideoItem(
                    id = vid,
                    title = vid,
                    thumbnail = "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                )
            )
            return
        }
        YouTubeUrlHelpers.extractPlaylistId(clean)?.let { pid ->
            onOpenPlaylist(pid)
            return
        }
        query = clean
        suggestions = emptyList()
        continuation = null
        loadMoreError = null
        loadingMore = false
        val gen = ++searchGen
        val isUrl = YouTubeUrlHelpers.isLikelyYouTubeUrl(clean)
        if (!isUrl) {
            submitted = clean
        }
        scope.launch {
            loading = true
            error = null
            if (isUrl) {
                val resolved = WeTubeRepository.resolveYouTubeUrl(clean).getOrNull()
                if (gen != searchGen) return@launch
                when (resolved?.kind) {
                    "video" -> if (resolved.id.isNotBlank()) {
                        loading = false
                        onPlayVideo(
                            VideoItem(
                                id = resolved.id,
                                title = resolved.id,
                                thumbnail = "https://i.ytimg.com/vi/${resolved.id}/hqdefault.jpg"
                            )
                        )
                        return@launch
                    }
                    "playlist" -> if (resolved.id.isNotBlank()) {
                        loading = false
                        onOpenPlaylist(resolved.id)
                        return@launch
                    }
                    "channel" -> if (resolved.id.isNotBlank()) {
                        loading = false
                        onOpenChannel(resolved.id)
                        return@launch
                    }
                }
                submitted = clean
            }
            WeTubeRepository.searchVideosFilteredV2(clean, filterSort, filterDate, filterDuration, filterKind, filterFeaturesMask).fold(
                onSuccess = {
                    if (gen == searchGen) {
                        channels = it.channels.distinctBy { c -> c.id }
                        playlists = it.playlists.distinctBy { p -> p.id }
                        results = it.videos.distinctBy { v -> v.id }
                        continuation = it.continuation
                        loading = false
                        WeTubeRepository.getSearchHistory("").onSuccess { h ->
                            if (gen == searchGen) searchHistory = h
                        }
                    }
                },
                onFailure = {
                    if (gen == searchGen) {
                        error = it.message ?: "Search failed"
                        loading = false
                    }
                }
            )
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                submit(spoken)
            }
        }
    }

    val hasVoiceSearch = remember(context) {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null
    }

    fun launchVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, tr("mobile.voice_search"))
        }
        if (hasVoiceSearch) {
            runCatching { voiceLauncher.launch(intent) }
        }
    }

    fun loadMore(manualRetry: Boolean = false) {
        val tok = continuation ?: return
        if (loadingMore || submitted.isBlank()) return
        if (!manualRetry && loadMoreError != null) return
        val gen = searchGen
        loadMoreError = null
        scope.launch {
            loadingMore = true
            WeTubeRepository.searchVideosFilteredV2(submitted, filterSort, filterDate, filterDuration, filterKind, filterFeaturesMask, tok).fold(
                onSuccess = { next ->
                    if (gen == searchGen) {
                        val existingIds = results.map { it.id }.toHashSet()
                        val added = next.videos.filter { it.id !in existingIds }.distinctBy { it.id }
                        results = results + added
                        continuation = if (added.isEmpty() && next.continuation == tok) null else next.continuation
                    }
                },
                onFailure = { e ->
                    if (gen == searchGen) {
                        loadMoreError = e.message ?: tr("common.retry")
                    }
                }
            )
            if (gen == searchGen) {
                loadingMore = false
            }
        }
    }

    val currentOnResultsVisible by rememberUpdatedState(onResultsVisibleChange)
    LaunchedEffect(submitted) {
        currentOnResultsVisible(submitted.isNotBlank())
    }

    DisposableEffect(Unit) {
        onDispose { currentOnResultsVisible(false) }
    }

    LaunchedEffect(Unit) {
        if (submitted.isBlank()) {
            runCatching { focusRequester.requestFocus() }
        } else if (results.isEmpty() && channels.isEmpty() && playlists.isEmpty() && error == null) {
            // left while the first page was still loading
            submit(submitted)
        }
        WeTubeRepository.getSearchHistory("").onSuccess { searchHistory = it }
    }

    LaunchedEffect(query) {
        if (query != submitted) {
            delay(180)
            WeTubeRepository.getSuggestionsDetailed(query).onSuccess {
                suggestions = it
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onBack()
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("mobile.back"))
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    text = tr("topbar.search_placeholder"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontSize = 15.sp
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submit(query) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.key == Key.Enter || ev.key == Key.NumPadEnter) {
                                            if (ev.type == KeyEventType.KeyUp) {
                                                submit(query)
                                            }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    searchGen++
                                    query = ""
                                    submitted = ""
                                    channels = emptyList()
                                    playlists = emptyList()
                                    results = emptyList()
                                    continuation = null
                                    loading = false
                                    loadingMore = false
                                    error = null
                                    loadMoreError = null
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = tr("common.clear"))
                            }
                        }
                    }
                }
                if (hasVoiceSearch) {
                    IconButton(onClick = { launchVoiceSearch() }) {
                        Icon(Icons.Default.Mic, contentDescription = tr("mobile.voice_search"))
                    }
                }
                val hasFilters = filterSort != 0 || filterDate != 0 || filterDuration != 0 || filterKind != 0 || filterFeaturesMask != 0
                IconButton(onClick = { showFilterSheet = true }) {
                    Icon(
                        Icons.Default.Tune,
                        contentDescription = tr("mobile.search_filters"),
                        tint = if (hasFilters) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            val activeFilters = buildList<Pair<String, () -> Unit>> {
                if (filterSort != 0) add(
                    tr(
                        when (filterSort) {
                            1 -> "mobile.sort_rating"
                            2 -> "mobile.sort_date"
                            3 -> "mobile.sort_views"
                            else -> "mobile.sort_relevance"
                        }
                    ) to { filterSort = 0 }
                )
                if (filterDate != 0) add(
                    tr(
                        when (filterDate) {
                            1 -> "mobile.filter_hour"
                            2 -> "mobile.filter_today"
                            3 -> "mobile.filter_week"
                            4 -> "mobile.filter_month"
                            else -> "mobile.filter_year"
                        }
                    ) to { filterDate = 0 }
                )
                if (filterDuration != 0) add(
                    tr(
                        when (filterDuration) {
                            1 -> "mobile.filter_short"
                            3 -> "mobile.filter_medium"
                            else -> "mobile.filter_long"
                        }
                    ) to { filterDuration = 0 }
                )
                if (filterKind != 0) add(
                    tr(
                        when (filterKind) {
                            1 -> "mobile.videos"
                            2 -> "nav.channel"
                            else -> "nav.playlists"
                        }
                    ) to { filterKind = 0 }
                )
                if (filterFeaturesMask != 0) {
                    val featureLabels = listOf(
                        1 to tr("mobile.hd"),
                        4 to tr("mobile.four_k"),
                        2 to tr("mobile.subtitles_filter"),
                        8 to tr("live.badge"),
                        16 to tr("mobile.creative_commons"),
                        32 to "HDR"
                    )
                    featureLabels.forEach { (flag, lbl) ->
                        if ((filterFeaturesMask and flag) != 0) {
                            add(lbl to { filterFeaturesMask = filterFeaturesMask and flag.inv() })
                        }
                    }
                }
            }
            if (activeFilters.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    items(activeFilters) { (label, onClearChip) ->
                        FilterChip(
                            selected = true,
                            onClick = {
                                onClearChip()
                                if (submitted.isNotBlank()) submit(submitted)
                            },
                            label = { Text("$label ✕", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }

            val listBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp)
            if (query.isEmpty() && submitted.isEmpty() && searchHistory.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = listBottomPad)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                tr("nav.history"),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                scope.launch {
                                    WeTubeRepository.clearSearchHistory()
                                    searchHistory = emptyList()
                                }
                            }) {
                                Text(tr("common.clear"), color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                            }
                        }
                    }
                    items(searchHistory) { itemQ ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { submit(itemQ) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(14.dp))
                            Text(itemQ, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                scope.launch {
                                    WeTubeRepository.removeSearchHistory(itemQ)
                                    searchHistory = searchHistory.filterNot { it == itemQ }
                                }
                            }) {
                                Icon(Icons.Default.Close, contentDescription = tr("common.delete"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            } else if (query != submitted && suggestions.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = listBottomPad)
                ) {
                    items(suggestions) { sug ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { submit(sug.text) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (sug.isHistory) Icons.Default.History else Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(sug.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = { query = sug.text }) {
                                Icon(
                                    Icons.Default.NorthWest,
                                    contentDescription = tr("topbar.search_placeholder"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (error != null) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error!!, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { if (submitted.isNotBlank()) submit(submitted) }) {
                            Text(tr("common.retry"))
                        }
                    }
                }
            } else if (submitted.isBlank()) {
                val matchedHistory = remember(searchHistory, query) {
                    val q = query.trim()
                    if (q.isEmpty()) searchHistory
                    else searchHistory.filter { it.contains(q, ignoreCase = true) }
                }
                if (matchedHistory.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = listBottomPad)
                    ) {
                        items(matchedHistory) { itemQ ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { submit(itemQ) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(14.dp))
                                Text(itemQ, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                IconButton(onClick = { query = itemQ }) {
                                    Icon(
                                        Icons.Default.NorthWest,
                                        contentDescription = tr("topbar.search_placeholder"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize())
                }
            } else {
                val visibleResults = remember(results, hideShorts) {
                    if (hideShorts) results.filterNot { it.isShort } else results
                }
                if (channels.isEmpty() && playlists.isEmpty() && visibleResults.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(tr("mobile.no_results"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val isTabletSearch = maxWidth >= 600.dp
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
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .then(if (isTabletSearch) Modifier.widthIn(max = 1040.dp).fillMaxSize() else Modifier.fillMaxSize()),
                        contentPadding = PaddingValues(top = 6.dp, bottom = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp))
                    ) {
                        itemsIndexed(channels, key = { idx, ch -> "ch_${ch.id}_$idx" }) { _, ch ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .clickable { onOpenChannel(ch.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    ChannelAvatar(name = ch.name, avatarUrl = ch.avatar, size = 48.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ch.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val subMeta = listOfNotNull(
                                            ch.handle?.takeIf { it.isNotBlank() },
                                            ch.subscribersText?.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (subMeta.isNotBlank()) {
                                            Text(subMeta, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                        itemsIndexed(playlists, key = { idx, pl -> "pl_${pl.id}_$idx" }) { _, pl ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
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
                                        Text(pl.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        val plMeta = listOfNotNull(
                                            pl.channelName?.takeIf { it.isNotBlank() },
                                            pl.videoCountText?.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (plMeta.isNotBlank()) {
                                            Text(plMeta, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                        itemsIndexed(visibleResults, key = { idx, v -> "sr_${v.id}_$idx" }) { _, v ->
                            if (isTabletSearch) {
                                YouTubeHorizontalVideoCard(
                                    video = v,
                                    tr = tr,
                                    thumbWidth = 252.dp,
                                    isDownloaded = downloadManager.findCompletedForVideo(v.id) != null,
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
                            } else {
                                YouTubeVideoCard(
                                    video = v,
                                    tr = tr,
                                    isDownloaded = downloadManager.findCompletedForVideo(v.id) != null,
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

    if (showFilterSheet) {
        ModalBottomSheet(onDismissRequest = { showFilterSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr("mobile.search_filters"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        filterSort = 0
                        filterDate = 0
                        filterDuration = 0
                        filterKind = 0
                        filterFeaturesMask = 0
                    }) {
                        Text(tr("common.clear"), color = MaterialTheme.colorScheme.primary)
                    }
                }
                HorizontalDivider()

                SearchFilterGroup(
                    title = tr("mobile.sort_by"),
                    options = listOf(
                        0 to tr("mobile.sort_relevance"),
                        2 to tr("mobile.sort_date"),
                        3 to tr("mobile.sort_views"),
                        1 to tr("mobile.sort_rating")
                    ),
                    selected = filterSort,
                    onSelect = { filterSort = it }
                )
                SearchFilterGroup(
                    title = tr("mobile.upload_date"),
                    options = listOf(
                        0 to tr("mobile.filter_all"),
                        1 to tr("mobile.filter_hour"),
                        2 to tr("mobile.filter_today"),
                        3 to tr("mobile.filter_week"),
                        4 to tr("mobile.filter_month"),
                        5 to tr("mobile.filter_year")
                    ),
                    selected = filterDate,
                    onSelect = { filterDate = it }
                )
                SearchFilterGroup(
                    title = tr("mobile.duration"),
                    options = listOf(
                        0 to tr("mobile.filter_all"),
                        1 to tr("mobile.filter_short"),
                        3 to tr("mobile.filter_medium"),
                        2 to tr("mobile.filter_long")
                    ),
                    selected = filterDuration,
                    onSelect = { filterDuration = it }
                )
                SearchFilterGroup(
                    title = tr("mobile.type"),
                    options = listOf(
                        0 to tr("mobile.filter_all"),
                        1 to tr("mobile.videos"),
                        2 to tr("nav.channel"),
                        3 to tr("nav.playlists")
                    ),
                    selected = filterKind,
                    onSelect = { filterKind = it }
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("mobile.search_filters"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            1 to tr("mobile.hd"),
                            4 to tr("mobile.four_k"),
                            2 to tr("mobile.subtitles_filter"),
                            8 to tr("live.badge"),
                            16 to tr("mobile.creative_commons"),
                            32 to "HDR"
                        ).forEach { (flag, label) ->
                            val selected = (filterFeaturesMask and flag) != 0
                            FilterChip(
                                selected = selected,
                                onClick = { filterFeaturesMask = filterFeaturesMask xor flag },
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        showFilterSheet = false
                        if (submitted.isNotBlank()) submit(submitted)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(tr("common.ok"))
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchFilterGroup(
    title: String,
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (idx, label) ->
                FilterChip(
                    selected = selected == idx,
                    onClick = { onSelect(idx) },
                    label = { Text(label, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    )
                )
            }
        }
    }
}
