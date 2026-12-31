@file:kotlin.OptIn(ExperimentalMaterial3Api::class)

package com.wfsproject.wetubestream.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.downloads.DownloadStatus
import com.wfsproject.wetubestream.downloads.LocalAudioTrack
import com.wfsproject.wetubestream.downloads.LocalMusicLibrary
import com.wfsproject.wetubestream.downloads.LrcParser
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.ui.components.AudioFxSheet
import com.wfsproject.wetubestream.ui.components.persistAudioMixerPatch
import com.wfsproject.wetubestream.ui.components.SleepTimerSheet
import com.wfsproject.wetubestream.ui.components.YouTubeCategoryChip
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

@Serializable
private data class LocalMusicPlaylist(
    val id: String,
    val name: String,
    val uris: List<String> = emptyList()
)

private val galleryJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

@Composable
fun MusicGalleryScreen(
    controller: PlayerController,
    downloadManager: DownloadManager,
    tr: (String) -> String,
    onBack: () -> Unit,
    onPatchSettings: (JsonObjectBuilder.() -> Unit) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val galleryPrefs = remember { context.getSharedPreferences("wetube_music_gallery", Context.MODE_PRIVATE) }

    var hasPerm by remember { mutableStateOf(LocalMusicLibrary.hasAudioPermission(context)) }
    var deviceTracks by remember { mutableStateOf<List<LocalAudioTrack>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }

    var isGridView by remember { mutableStateOf(galleryPrefs.getBoolean("is_grid_view", true)) }
    var categoryIdx by remember { mutableIntStateOf(galleryPrefs.getInt("category_idx", 0).coerceIn(0, 6)) } // 0=All, 1=Albums, 2=Artists, 3=Folders, 4=Downloads, 5=Favorites, 6=Playlists
    var selectedGroup by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = selectedGroup != null) { selectedGroup = null }
    var favoriteUris by remember {
        mutableStateOf(galleryPrefs.getStringSet("favorite_uris", emptySet())?.toSet() ?: emptySet())
    }
    var localPlaylists by remember {
        mutableStateOf(
            runCatching {
                val raw = galleryPrefs.getString("local_playlists_json", "[]") ?: "[]"
                galleryJson.decodeFromString<List<LocalMusicPlaylist>>(raw)
            }.getOrDefault(emptyList())
        )
    }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var addToPlaylistTrack by remember { mutableStateOf<LocalAudioTrack?>(null) }
    var pendingTrackForNewPlaylist by remember { mutableStateOf<LocalAudioTrack?>(null) }

    fun toggleFavorite(uri: String) {
        val next = if (favoriteUris.contains(uri)) favoriteUris - uri else favoriteUris + uri
        favoriteUris = next
        galleryPrefs.edit().putStringSet("favorite_uris", next).apply()
    }

    fun savePlaylists(next: List<LocalMusicPlaylist>) {
        localPlaylists = next
        runCatching {
            galleryPrefs.edit().putString("local_playlists_json", galleryJson.encodeToString(next)).apply()
        }
    }
    var sortMode by remember { mutableIntStateOf(galleryPrefs.getInt("sort_mode", 0).coerceIn(0, 3)) } // 0=A-Z, 1=Newest, 2=Artist, 3=Duration
    var sortMenuOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    BackHandler(enabled = searchOpen && selectedGroup == null) {
        searchOpen = false
        searchQuery = ""
    }

    var actionTrack by remember { mutableStateOf<LocalAudioTrack?>(null) }
    var showNowPlayingSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showAudioFxSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }

    fun scanAll() {
        scope.launch {
            scanning = true
            hasPerm = LocalMusicLibrary.hasAudioPermission(context)
            deviceTracks = if (hasPerm) LocalMusicLibrary.scanDeviceMusic(context) else emptyList()
            scanning = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPerm = granted
        if (granted) scanAll()
    }

    LaunchedEffect(Unit) {
        scanAll()
    }

    var offlineAudioTracks by remember { mutableStateOf<List<LocalAudioTrack>>(emptyList()) }
    val completedAudioKey by remember {
        derivedStateOf {
            downloadManager.items
                .filter { it.status == DownloadStatus.COMPLETED }
                .map { it.id to it.localPlayPath }
        }
    }
    LaunchedEffect(completedAudioKey) {
        val itemsSnapshot = downloadManager.items
        offlineAudioTracks = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            LocalMusicLibrary.fromOfflineDownloads(itemsSnapshot)
        }
    }

    val allCombined = remember(deviceTracks, offlineAudioTracks) {
        val seen = HashSet<String>(deviceTracks.size + offlineAudioTracks.size)
        buildList {
            deviceTracks.forEach { if (seen.add(it.contentUri)) add(it) }
            offlineAudioTracks.forEach { if (seen.add(it.contentUri)) add(it) }
        }
    }

    val groupItems = remember(categoryIdx, allCombined, searchQuery, sortMode) {
        val grouped = when (categoryIdx) {
            1 -> allCombined.groupBy { it.album }.entries.map { it.key to it.value }
            2 -> allCombined.groupBy { it.artist }.entries.map { it.key to it.value }
            3 -> allCombined.groupBy { it.folderName }.entries.map { it.key to it.value }
            else -> emptyList()
        }
        val raw = when (sortMode) {
            1 -> grouped.sortedByDescending { (_, tracks) -> tracks.maxOfOrNull { it.dateAdded } ?: 0L }
            3 -> grouped.sortedByDescending { (_, tracks) -> tracks.sumOf { it.durationMs } }
            else -> grouped.sortedBy { (name, _) -> name.lowercase() }
        }
        val q = searchQuery.trim()
        if (q.isEmpty()) raw else raw.filter { (name, tracks) ->
            name.contains(q, ignoreCase = true) || tracks.any { t ->
                t.title.contains(q, ignoreCase = true) ||
                    t.artist.contains(q, ignoreCase = true) ||
                    t.album.contains(q, ignoreCase = true)
            }
        }
    }

    val baseList = remember(categoryIdx, selectedGroup, allCombined, offlineAudioTracks, favoriteUris, localPlaylists) {
        when {
            categoryIdx == 4 -> offlineAudioTracks
            categoryIdx == 5 -> allCombined.filter { favoriteUris.contains(it.contentUri) }
            categoryIdx == 6 && selectedGroup != null -> {
                val uris = localPlaylists.firstOrNull { it.name == selectedGroup }?.uris?.toSet() ?: emptySet()
                allCombined.filter { uris.contains(it.contentUri) }
            }
            categoryIdx in 1..3 && selectedGroup != null -> {
                allCombined.filter { t ->
                    when (categoryIdx) {
                        1 -> t.album == selectedGroup
                        2 -> t.artist == selectedGroup
                        else -> t.folderName == selectedGroup
                    }
                }
            }
            else -> allCombined
        }
    }

    val visibleTracks = remember(baseList, searchQuery, sortMode) {
        val q = searchQuery.trim()
        val searched = if (q.isEmpty()) baseList else baseList.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.artist.contains(q, ignoreCase = true) ||
                it.album.contains(q, ignoreCase = true)
        }
        when (sortMode) {
            1 -> searched.sortedByDescending { it.dateAdded }
            2 -> searched.sortedBy { it.artist.lowercase() }
            3 -> searched.sortedByDescending { it.durationMs }
            else -> searched.sortedBy { it.title.lowercase() }
        }
    }

    val activeTrack = controller.activeMusicTrack

    LaunchedEffect(allCombined) {
        controller.updateLocalMusicCatalog(allCombined)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            // Top App Bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (selectedGroup != null) selectedGroup = null else onBack()
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("mobile.back"))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedGroup ?: tr("mobile.music_gallery"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitleText = when {
                        categoryIdx == 1 && selectedGroup == null -> "${groupItems.size} ${tr("mobile.albums")}"
                        categoryIdx == 2 && selectedGroup == null -> "${groupItems.size} ${tr("mobile.artists")}"
                        categoryIdx == 3 && selectedGroup == null -> "${groupItems.size} ${tr("mobile.folders")}"
                        categoryIdx == 6 && selectedGroup == null -> "${localPlaylists.size} ${tr("nav.playlists")}"
                        else -> "${visibleTracks.size} ${tr("mobile.songs")}"
                    }
                    Text(
                        text = subtitleText,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    searchOpen = !searchOpen
                    if (!searchOpen) searchQuery = ""
                }) {
                    Icon(if (searchOpen) Icons.Default.Close else Icons.Default.Search, contentDescription = tr("topbar.search_placeholder"))
                }
                val showingTrackList = (categoryIdx !in 1..3 && categoryIdx != 6) || selectedGroup != null
                if (showingTrackList) {
                    IconButton(onClick = {
                        isGridView = !isGridView
                        galleryPrefs.edit().putBoolean("is_grid_view", isGridView).apply()
                    }) {
                        Icon(
                            if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            contentDescription = if (isGridView) tr("mobile.list_view") else tr("mobile.grid_view")
                        )
                    }
                }
                Box {
                    IconButton(onClick = { sortMenuOpen = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = tr("mobile.sort"))
                    }
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        listOf(0 to "A - Z", 1 to tr("mobile.sort_newest"), 2 to tr("mobile.artists"), 3 to tr("mobile.duration")).forEach { (idx, lbl) ->
                            DropdownMenuItem(
                                text = { Text(if (sortMode == idx) "✓ $lbl" else lbl) },
                                onClick = {
                                    sortMode = idx
                                    galleryPrefs.edit().putInt("sort_mode", idx).apply()
                                    sortMenuOpen = false
                                }
                            )
                        }
                    }
                }
                IconButton(onClick = { scanAll() }) {
                    Icon(Icons.Default.Refresh, contentDescription = tr("subs.refresh"))
                }
            }

            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(tr("topbar.search_placeholder")) },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            // View & Category chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                val cats = listOf(
                    0 to tr("subs.all"),
                    5 to tr("nav.favorites"),
                    6 to tr("nav.playlists"),
                    1 to tr("mobile.albums"),
                    2 to tr("mobile.artists"),
                    3 to tr("mobile.folders"),
                    4 to tr("nav.downloads")
                )
                items(cats, key = { it.first }) { (idx, label) ->
                    YouTubeCategoryChip(
                        label = label,
                        selected = categoryIdx == idx,
                        onClick = {
                            categoryIdx = idx
                            galleryPrefs.edit().putInt("category_idx", idx).apply()
                            selectedGroup = null
                        }
                    )
                }
            }

            if (!hasPerm) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            tr("mobile.grant_audio_permission"),
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { permissionLauncher.launch(LocalMusicLibrary.requiredAudioPermission()) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(tr("common.ok"), fontSize = 12.sp)
                        }
                    }
                }
            }

            if (controller.isLocalMusicMode && controller.error != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            controller.error ?: "",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { controller.stopAndClear() }) {
                            Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), tint = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }

            if (visibleTracks.isNotEmpty() && (categoryIdx == 0 || categoryIdx == 4 || categoryIdx == 5 || selectedGroup != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { controller.playLocalMusicQueue(visibleTracks, 0, false) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onBackground,
                            contentColor = MaterialTheme.colorScheme.background
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("mobile.play_all"), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { controller.playLocalMusicQueue(visibleTracks, -1, true) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("mobile.shuffle"), maxLines = 1)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    scanning && allCombined.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                    categoryIdx == 6 && selectedGroup == null -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(tr("nav.playlists"), fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = {
                                    newPlaylistName = ""
                                    showCreatePlaylistDialog = true
                                }) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("lib.new_playlist"), fontSize = 12.sp)
                                }
                            }
                            val plQuery = searchQuery.trim()
                            val filteredPlaylists = remember(localPlaylists, plQuery) {
                                if (plQuery.isEmpty()) localPlaylists
                                else localPlaylists.filter { it.name.contains(plQuery, ignoreCase = true) }
                            }
                            if (filteredPlaylists.isEmpty()) {
                                EmptyMusicPlaceholder(tr("mobile.no_music_found"))
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(filteredPlaylists, key = { it.id }) { pl ->
                                        val plTracks = allCombined.filter { pl.uris.contains(it.contentUri) }
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().clickable { selectedGroup = pl.name }
                                        ) {
                                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                MusicArtworkBox(
                                                    artUri = plTracks.firstOrNull { !it.albumArtUri.isNullOrBlank() }?.albumArtUri,
                                                    fallbackIcon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
                                                )
                                                Spacer(Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(pl.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("${plTracks.size} ${tr("mobile.songs")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                IconButton(onClick = {
                                                    if (plTracks.isNotEmpty()) controller.playLocalMusicQueue(plTracks, 0, false)
                                                }) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = tr("mobile.play_all"), tint = MaterialTheme.colorScheme.primary)
                                                }
                                                IconButton(onClick = {
                                                    savePlaylists(localPlaylists.filterNot { it.id == pl.id })
                                                }) {
                                                    Icon(Icons.Default.Delete, contentDescription = tr("common.delete"), modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    categoryIdx in 1..3 && selectedGroup == null -> {
                        if (groupItems.isEmpty()) {
                            EmptyMusicPlaceholder(tr("mobile.no_music_found"))
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(groupItems, key = { it.first }) { (groupName, tracks) ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedGroup = groupName }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            MusicArtworkBox(
                                                artUri = tracks.firstOrNull { !it.albumArtUri.isNullOrBlank() }?.albumArtUri,
                                                fallbackIcon = when (categoryIdx) {
                                                    1 -> Icons.Default.Album
                                                    2 -> Icons.Default.Person
                                                    else -> Icons.Default.Folder
                                                },
                                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(groupName, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${tracks.size} ${tr("mobile.songs")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    visibleTracks.isEmpty() -> EmptyMusicPlaceholder(tr("mobile.no_music_found"))
                    isGridView -> {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val cols = when {
                                maxWidth >= 840.dp -> 4
                                maxWidth >= 600.dp -> 3
                                else -> 2
                            }
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(cols),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(visibleTracks, key = { _, t -> "${t.id}_${t.contentUri}" }) { idx, track ->
                                    val isPlayingThis = activeTrack?.contentUri == track.contentUri
                                    Surface(
                                        color = if (isPlayingThis) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { controller.playLocalMusicQueue(visibleTracks, idx, false) }
                                    ) {
                                        Column {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(1f)
                                            ) {
                                                MusicArtworkBox(
                                                    artUri = track.albumArtUri,
                                                    fallbackIcon = Icons.Default.MusicNote,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Surface(
                                                    color = Color(0xAA000000),
                                                    shape = RoundedCornerShape(4.dp),
                                                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                                                ) {
                                                    Text(
                                                        LocalMusicLibrary.formatDuration(track.durationMs),
                                                        color = Color.White,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                    )
                                                }
                                                if (isPlayingThis) {
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.primary,
                                                        shape = CircleShape,
                                                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(26.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(48.dp)
                                                        .clickable { actionTrack = track },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Surface(
                                                        color = Color(0x88000000),
                                                        shape = CircleShape,
                                                        modifier = Modifier.size(30.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                Icons.Default.MoreVert,
                                                                contentDescription = tr("common.more"),
                                                                tint = Color.White,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                Text(
                                                    track.title,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isPlayingThis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    track.artist,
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
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            itemsIndexed(visibleTracks, key = { _, t -> "${t.id}_${t.contentUri}" }) { idx, track ->
                                val isPlayingThis = activeTrack?.contentUri == track.contentUri
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isPlayingThis) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                                        .clickable { controller.playLocalMusicQueue(visibleTracks, idx, false) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MusicArtworkBox(
                                        artUri = track.albumArtUri,
                                        fallbackIcon = Icons.Default.MusicNote,
                                        modifier = Modifier.size(50.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            track.title,
                                            fontSize = 14.sp,
                                            fontWeight = if (isPlayingThis) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isPlayingThis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${track.artist} • ${track.album} • ${LocalMusicLibrary.formatDuration(track.durationMs)}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val isFav = favoriteUris.contains(track.contentUri)
                                    IconButton(onClick = { toggleFavorite(track.contentUri) }, modifier = Modifier.size(48.dp)) {
                                        Icon(
                                            if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                            contentDescription = tr("nav.favorites"),
                                            tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = { actionTrack = track }) {
                                        Icon(Icons.Default.MoreVert, contentDescription = tr("common.more"))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Docked Music Mini-Player
            if (activeTrack != null) {
                val frac = if (controller.durationMs > 0L) {
                    (controller.positionMs.toFloat() / controller.durationMs.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showNowPlayingSheet = true }
                ) {
                    Column {
                        Box(modifier = Modifier.fillMaxWidth().height(2.5.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
                            Box(modifier = Modifier.fillMaxWidth(frac).height(2.5.dp).background(MaterialTheme.colorScheme.primary))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicArtworkBox(
                                artUri = activeTrack.albumArtUri,
                                fallbackIcon = Icons.Default.MusicNote,
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(activeTrack.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(activeTrack.artist, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { controller.playLocalMusicPrevious() }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = tr("mobile.previous"))
                            }
                            IconButton(onClick = { controller.togglePlayPause() }, modifier = Modifier.size(40.dp)) {
                                Icon(if (controller.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = tr("mobile.play_pause"))
                            }
                            IconButton(onClick = { controller.playLocalMusicNext() }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Default.SkipNext, contentDescription = tr("mobile.next"))
                            }
                            IconButton(onClick = { showQueueSheet = true }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = tr("mobile.queue"))
                            }
                        }
                    }
                }
            }
        }
    }

    // Track 3-dot Menu Sheet
    actionTrack?.let { trk ->
        ModalBottomSheet(onDismissRequest = { actionTrack = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicArtworkBox(
                        artUri = trk.albumArtUri,
                        fallbackIcon = Icons.Default.MusicNote,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(trk.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${trk.artist} • ${trk.album}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        actionTrack = null
                        controller.enqueueLocalMusicNext(trk)
                    }.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null)
                    Spacer(Modifier.width(16.dp))
                    Text(tr("mobile.play_next"), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        actionTrack = null
                        controller.enqueueLocalMusicLast(trk)
                    }.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null)
                    Spacer(Modifier.width(16.dp))
                    Text(tr("mobile.add_to_queue"), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                val isFavAction = favoriteUris.contains(trk.contentUri)
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        toggleFavorite(trk.contentUri)
                        actionTrack = null
                    }.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (isFavAction) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = null,
                        tint = if (isFavAction) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(tr("nav.favorites"), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        actionTrack = null
                        addToPlaylistTrack = trk
                    }.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null)
                    Spacer(Modifier.width(16.dp))
                    Text(tr("watch.save"), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = {
                pendingTrackForNewPlaylist = null
                showCreatePlaylistDialog = false
            },
            title = { Text(tr("lib.new_playlist")) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text(tr("lib.new_playlist")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val nm = newPlaylistName.trim()
                    showCreatePlaylistDialog = false
                    newPlaylistName = ""
                    if (nm.isNotEmpty() && localPlaylists.none { it.name.equals(nm, ignoreCase = true) }) {
                        val id = "pl_${System.currentTimeMillis()}"
                        val initialUris = pendingTrackForNewPlaylist?.let { listOf(it.contentUri) } ?: emptyList()
                        savePlaylists(localPlaylists + LocalMusicPlaylist(id = id, name = nm, uris = initialUris))
                    }
                    pendingTrackForNewPlaylist = null
                }) { Text(tr("watch.add")) }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingTrackForNewPlaylist = null
                    showCreatePlaylistDialog = false
                }) { Text(tr("common.cancel")) }
            }
        )
    }

    addToPlaylistTrack?.let { trk ->
        AlertDialog(
            onDismissRequest = { addToPlaylistTrack = null },
            title = { Text(tr("nav.playlists")) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    localPlaylists.forEach { pl ->
                        val has = pl.uris.contains(trk.contentUri)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val nextUris = if (has) pl.uris.filterNot { it == trk.contentUri } else pl.uris + trk.contentUri
                                    savePlaylists(localPlaylists.map { if (it.id == pl.id) it.copy(uris = nextUris) else it })
                                    addToPlaylistTrack = null
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.PlaylistPlay,
                                contentDescription = null,
                                tint = if (has) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(if (has) "✓ ${pl.name}" else pl.name, modifier = Modifier.weight(1f))
                            Text("${pl.uris.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    TextButton(onClick = {
                        pendingTrackForNewPlaylist = trk
                        addToPlaylistTrack = null
                        newPlaylistName = ""
                        showCreatePlaylistDialog = true
                    }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("lib.new_playlist"))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addToPlaylistTrack = null }) { Text(tr("common.ok")) }
            }
        )
    }

    if (showNowPlayingSheet && activeTrack != null) {
        MusicNowPlayingSheet(
            controller = controller,
            track = activeTrack,
            tr = tr,
            onOpenQueue = {
                showNowPlayingSheet = false
                showQueueSheet = true
            },
            onOpenAudioFx = {
                showNowPlayingSheet = false
                showAudioFxSheet = true
            },
            onOpenSleepTimer = {
                showNowPlayingSheet = false
                showSleepSheet = true
            },
            onDismiss = { showNowPlayingSheet = false }
        )
    }

    if (showQueueSheet) {
        MusicQueueSheet(controller = controller, tr = tr, onDismiss = { showQueueSheet = false })
    }

    if (showAudioFxSheet) {
        AudioFxSheet(
            controller = controller,
            tr = tr,
            onPersistAudio = { mixerState ->
                persistAudioMixerPatch(mixerState, onPatchSettings)
            },
            onDismiss = { showAudioFxSheet = false }
        )
    }

    if (showSleepSheet) {
        SleepTimerSheet(controller = controller, tr = tr, onDismiss = { showSleepSheet = false })
    }
}

@Composable
private fun MusicNowPlayingSheet(
    controller: PlayerController,
    track: LocalAudioTrack,
    tr: (String) -> String,
    onOpenQueue: () -> Unit,
    onOpenAudioFx: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val dur = controller.durationMs.coerceAtLeast(track.durationMs).coerceAtLeast(1L)
    var dragPos by remember(track.contentUri) { mutableFloatStateOf(-1f) }
    val pos = if (dragPos >= 0f) dragPos.toLong() else controller.positionMs.coerceIn(0L, dur)
    var showLyrics by remember { mutableStateOf(false) }
    val lyrics = controller.activeMusicLyrics
    val activeLyricIdx = remember(lyrics, pos) { LrcParser.activeIndex(lyrics, pos) }
    val lyricsListState = rememberLazyListState()
    val npSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(showLyrics, activeLyricIdx) {
        if (showLyrics && activeLyricIdx >= 0 && activeLyricIdx < lyrics.size) {
            lyricsListState.animateScrollToItem((activeLyricIdx - 1).coerceAtLeast(0))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = npSheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (showLyrics) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                ) {
                    if (lyrics.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                            Text(
                                tr("mobile.no_lyrics"),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyColumn(
                            state = lyricsListState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(lyrics) { lIdx, line ->
                                val isCurLine = lIdx == activeLyricIdx
                                Text(
                                    text = line.text,
                                    fontSize = if (isCurLine) 15.sp else 13.sp,
                                    fontWeight = if (isCurLine) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurLine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { controller.seekToMs(line.timeMs) }
                                        .padding(vertical = 4.dp, horizontal = 6.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                MusicArtworkBox(
                    artUri = track.albumArtUri,
                    fallbackIcon = Icons.Default.MusicNote,
                    modifier = Modifier.size(210.dp).clip(RoundedCornerShape(18.dp))
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                track.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "${track.artist} • ${track.album}",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(14.dp))
            Slider(
                value = pos.toFloat(),
                onValueChange = { dragPos = it },
                onValueChangeFinished = {
                    if (dragPos >= 0f) controller.seekToMs(dragPos.toLong())
                    dragPos = -1f
                },
                valueRange = 0f..dur.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                )
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(LocalMusicLibrary.formatDuration(pos), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(LocalMusicLibrary.formatDuration(dur), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { controller.toggleMusicShuffle() }) {
                    Icon(
                        Icons.Default.Shuffle,
                        contentDescription = tr("mobile.shuffle"),
                        tint = if (controller.musicShuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { controller.playLocalMusicPrevious() }) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = tr("mobile.previous"), modifier = Modifier.size(32.dp))
                }
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier.size(58.dp).clip(CircleShape).clickable { controller.togglePlayPause() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (controller.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = tr("mobile.play_pause"),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
                IconButton(onClick = { controller.playLocalMusicNext() }) {
                    Icon(Icons.Default.SkipNext, contentDescription = tr("mobile.next"), modifier = Modifier.size(32.dp))
                }
                IconButton(onClick = { controller.cycleMusicRepeatMode() }) {
                    Icon(
                        if (controller.musicRepeatMode == 2) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        contentDescription = if (controller.musicRepeatMode == 2) "Repeat one" else "Repeat",
                        tint = if (controller.musicRepeatMode > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenQueue,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${tr("mobile.queue")} (${controller.musicQueue.size})",
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onOpenAudioFx,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("EQ", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenSleepTimer,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.NightsStay, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        controller.sleepTimerLabel ?: tr("mobile.sleep_timer"),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (showLyrics) {
                    Button(
                        onClick = { showLyrics = false },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Lyrics, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("mobile.lyrics"), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    OutlinedButton(
                        onClick = { showLyrics = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Lyrics, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("mobile.lyrics"), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicQueueSheet(
    controller: PlayerController,
    tr: (String) -> String,
    onDismiss: () -> Unit
) {
    val queueSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = queueSheetState) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text(
                    "${tr("mobile.queue")} (${controller.musicQueue.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (controller.musicQueue.size > 1) {
                    TextButton(onClick = { controller.clearLocalMusicQueue() }) {
                        Text(tr("mobile.clear_queue"), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            HorizontalDivider()
            if (controller.musicQueue.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                    Text(tr("mobile.queue_empty"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val rowStepPx = with(LocalDensity.current) { 58.dp.toPx() }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    itemsIndexed(controller.musicQueue, key = { _, t -> t.contentUri }) { idx, track ->
                        val isCur = idx == controller.musicQueueIndex
                        val curIdxState = rememberUpdatedState(idx)
                        val maxIdxState = rememberUpdatedState(controller.musicQueue.lastIndex)
                        var dragAccum by remember(track.contentUri) { mutableFloatStateOf(0f) }
                        var isDragging by remember(track.contentUri) { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    when {
                                        isDragging -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                        isCur -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        else -> Color.Transparent
                                    }
                                )
                                .clickable { controller.playLocalMusicAt(idx) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .pointerInput(track.contentUri) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                isDragging = true
                                                dragAccum = 0f
                                            },
                                            onDragEnd = {
                                                isDragging = false
                                                dragAccum = 0f
                                            },
                                            onDragCancel = {
                                                isDragging = false
                                                dragAccum = 0f
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                dragAccum += dragAmount
                                                val steps = (dragAccum / rowStepPx).toInt()
                                                if (steps != 0) {
                                                    val from = curIdxState.value
                                                    val to = (from + steps).coerceIn(0, maxIdxState.value)
                                                    if (from != to) {
                                                        controller.moveLocalMusicQueueItem(from, to)
                                                        dragAccum -= steps * rowStepPx
                                                    }
                                                }
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.DragHandle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            MusicArtworkBox(
                                artUri = track.albumArtUri,
                                fallbackIcon = Icons.Default.MusicNote,
                                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp))
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    fontSize = 13.sp,
                                    fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    track.artist,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { controller.moveLocalMusicQueueItem(idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = tr("mobile.queue") + " +", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { controller.moveLocalMusicQueueItem(idx, idx + 1) }, enabled = idx < controller.musicQueue.lastIndex, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = tr("mobile.queue") + " -", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { controller.removeLocalMusicFromQueue(idx) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = tr("common.delete"), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicArtworkBox(
    artUri: String?,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(Color(0xFF281A22), Color(0xFF141418)))
        ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = fallbackIcon,
            contentDescription = null,
            tint = Color(0xAAFFFFFF),
            modifier = Modifier.size(28.dp)
        )
        if (!artUri.isNullOrBlank()) {
            AsyncImage(
                model = artUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun EmptyMusicPlaceholder(text: String) {
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(10.dp))
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}
