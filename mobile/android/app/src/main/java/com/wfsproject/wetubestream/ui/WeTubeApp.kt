package com.wfsproject.wetubestream.ui

import android.view.LayoutInflater
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.wfsproject.wetubestream.R
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.AndroidUpdateStatus
import com.wfsproject.wetubestream.core.AppSettings
import com.wfsproject.wetubestream.core.AppUpdater
import com.wfsproject.wetubestream.core.CategoryDto
import com.wfsproject.wetubestream.core.LanguageOption
import com.wfsproject.wetubestream.core.LocalPlaylistSummary
import com.wfsproject.wetubestream.core.SubscriptionItem
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.downloads.DownloadStatus
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.remote.RemoteController
import com.wfsproject.wetubestream.ui.components.CastConnectSheet
import com.wfsproject.wetubestream.ui.components.DesktopRemoteControlSheet
import com.wfsproject.wetubestream.ui.components.DownloadQualitySheet
import com.wfsproject.wetubestream.ui.components.SaveToPlaylistSheet
import com.wfsproject.wetubestream.ui.components.YouTubeBrandLogo
import com.wfsproject.wetubestream.ui.components.shareVideoLink
import com.wfsproject.wetubestream.ui.screens.ChannelScreen
import com.wfsproject.wetubestream.ui.screens.DownloadsScreen
import com.wfsproject.wetubestream.ui.screens.HomeScreen
import com.wfsproject.wetubestream.ui.screens.LibraryScreen
import com.wfsproject.wetubestream.ui.screens.MusicGalleryScreen
import com.wfsproject.wetubestream.ui.screens.PlaylistScreen
import com.wfsproject.wetubestream.ui.screens.SearchScreen
import com.wfsproject.wetubestream.ui.screens.SettingsScreen
import com.wfsproject.wetubestream.ui.screens.ShortsScreen
import com.wfsproject.wetubestream.ui.screens.SubscriptionsScreen
import com.wfsproject.wetubestream.ui.screens.WatchScreen
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

@Composable
fun WeTubeApp(
    settings: AppSettings,
    i18nMap: Map<String, String>,
    languages: List<LanguageOption>,
    categories: List<CategoryDto>,
    playerController: PlayerController,
    downloadManager: DownloadManager,
    remoteController: RemoteController,
    appUpdater: AppUpdater,
    watchOpen: Boolean,
    onWatchOpenChange: (Boolean) -> Unit,
    isInPip: Boolean,
    isFullscreen: Boolean,
    onSetFullscreen: (Boolean) -> Unit,
    onEnterPip: () -> Unit,
    onPatchSettings: (JsonObjectBuilder.() -> Unit) -> Unit,
    onSettingsUpdated: (AppSettings) -> Unit = {},
    onSwitchLanguage: (String) -> Unit,
    initialRouteEvent: String? = null,
    onConsumeRouteEvent: () -> Unit = {},
    onShortsActiveChange: (Boolean) -> Unit = {},
    onPlayerBoundsChanged: (android.graphics.Rect) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val tr: (String) -> String = { key -> i18nMap[key] ?: key }
    val notifyUser: (String) -> Unit = { msg ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    // 5 real YouTube bottom tabs: 0=Home, 1=Shorts, 2=Subscriptions, 3=Downloads, 4=You
    var navIndex by remember { mutableIntStateOf(0) }
    var searchOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var musicGalleryOpen by remember { mutableStateOf(false) }
    var activeChannelId by remember { mutableStateOf<String?>(null) }
    var activePlaylistId by remember { mutableStateOf<String?>(null) }
    var langMenuOpen by remember { mutableStateOf(false) }
    var showCastConnectSheet by remember { mutableStateOf(false) }
    var showRemoteControlSheet by remember { mutableStateOf(false) }

    LaunchedEffect(settings) {
        playerController.syncSettings(settings)
    }

    LaunchedEffect(settings.checkUpdates, settings.version) {
        if (settings.checkUpdates) {
            appUpdater.autoCheckIfEnabled(settings.version)
        }
    }

    LaunchedEffect(
        navIndex,
        searchOpen,
        settingsOpen,
        musicGalleryOpen,
        activeChannelId,
        activePlaylistId,
        watchOpen
    ) {
        onShortsActiveChange(
            !watchOpen &&
                !musicGalleryOpen &&
                !searchOpen &&
                !settingsOpen &&
                activeChannelId == null &&
                activePlaylistId == null &&
                navIndex == 1
        )
    }

    LaunchedEffect(initialRouteEvent) {
        val route = initialRouteEvent ?: return@LaunchedEffect
        when {
            route == "search" -> {
                onWatchOpenChange(false)
                settingsOpen = false
                musicGalleryOpen = false
                activeChannelId = null
                activePlaylistId = null
                searchOpen = true
            }
            route == "shorts" -> {
                onWatchOpenChange(false)
                settingsOpen = false
                musicGalleryOpen = false
                searchOpen = false
                activeChannelId = null
                activePlaylistId = null
                navIndex = 1
            }
            route == "downloads" -> {
                onWatchOpenChange(false)
                settingsOpen = false
                musicGalleryOpen = false
                searchOpen = false
                activeChannelId = null
                activePlaylistId = null
                navIndex = 3
            }
            route.startsWith("playlist:") -> {
                onWatchOpenChange(false)
                settingsOpen = false
                musicGalleryOpen = false
                searchOpen = false
                activeChannelId = null
                activePlaylistId = route.removePrefix("playlist:")
            }
            route == "cast_connected" -> {
                showCastConnectSheet = false
                showRemoteControlSheet = true
                notifyUser(tr("mobile.cast_connected"))
            }
            route.startsWith("cast_error:") -> {
                showCastConnectSheet = true
                notifyUser(route.removePrefix("cast_error:"))
            }
        }
        onConsumeRouteEvent()
    }

    // Hoisted tab caches so switching tabs is instant with zero re-fetch
    var homeSelectedTab by remember { mutableIntStateOf(0) }
    val homeVideosByTab = remember { mutableStateMapOf<Int, List<VideoItem>>() }
    val homeContByTab = remember { mutableStateMapOf<Int, String?>() }

    var subsList by remember { mutableStateOf<List<SubscriptionItem>>(emptyList()) }
    var subsFeed by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var subsLoadedOnce by remember { mutableStateOf(false) }

    var downloadTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var playlistTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var playlists by remember { mutableStateOf<List<LocalPlaylistSummary>>(emptyList()) }

    val openVideo: (VideoItem) -> Unit = { v ->
        if (playerController.activeBundle?.video?.id == v.id && !playerController.isOfflineMode && playerController.error == null) {
            if (!playerController.isPlaying) {
                playerController.togglePlayPause()
            }
        } else {
            playerController.playVideo(v.id)
        }
        onWatchOpenChange(true)
    }

    val playQueue: (List<VideoItem>, Int, Boolean) -> Unit = { vids, startIdx, shuf ->
        playerController.playQueue(vids, startIdx, shuf)
        onWatchOpenChange(true)
    }

    val openChannel: (String) -> Unit = { cid ->
        if (cid.isNotBlank()) {
            if (watchOpen) onWatchOpenChange(false)
            searchOpen = false
            activePlaylistId = null
            activeChannelId = cid
        }
    }

    val openPlaylist: (String) -> Unit = { pid ->
        if (pid.isNotBlank()) {
            if (watchOpen) onWatchOpenChange(false)
            searchOpen = false
            activePlaylistId = pid
        }
    }

    val blockChannel: (String, String) -> Unit = { cid, cname ->
        if (cid.isNotBlank()) {
            scope.launch {
                WeTubeRepository.blockChannel(cid, cname).onSuccess { updated ->
                    onSettingsUpdated(updated)
                }
                homeVideosByTab.keys.toList().forEach { tabKey ->
                    val existing = homeVideosByTab[tabKey] ?: return@forEach
                    homeVideosByTab[tabKey] = existing.filterNot { it.channelId == cid }
                }
                subsFeed = subsFeed.filterNot { it.channelId == cid }
                notifyUser(tr("mobile.channel_blocked"))
            }
        }
    }

    val enqueueNextFeedback: (VideoItem) -> Unit = { v ->
        playerController.enqueueNext(v)
        notifyUser(tr("mobile.playing_next"))
    }

    val enqueueLastFeedback: (VideoItem) -> Unit = { v ->
        playerController.enqueueLast(v)
        notifyUser(tr("mobile.added_to_queue"))
    }

    val triggerSavePlaylist: (VideoItem) -> Unit = { v ->
        playlistTargetVideo = v
        scope.launch {
            WeTubeRepository.getPlaylists().onSuccess { playlists = it }
        }
    }

    val activeDownloadCount = downloadManager.items.count {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
    }

    BackHandler(
        enabled = isFullscreen || watchOpen || musicGalleryOpen || activePlaylistId != null || activeChannelId != null || searchOpen || settingsOpen || navIndex != 0
    ) {
        when {
            isFullscreen -> onSetFullscreen(false)
            watchOpen -> onWatchOpenChange(false)
            musicGalleryOpen -> musicGalleryOpen = false
            activePlaylistId != null -> activePlaylistId = null
            activeChannelId != null -> activeChannelId = null
            searchOpen -> searchOpen = false
            settingsOpen -> settingsOpen = false
            navIndex != 0 -> navIndex = 0
        }
    }

    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val inMainTabsShell = !watchOpen && !musicGalleryOpen && activePlaylistId == null && activeChannelId == null && !searchOpen && !settingsOpen
    val hideMiniOverlay = watchOpen || musicGalleryOpen || (inMainTabsShell && navIndex == 1)

    Box(modifier = Modifier.fillMaxSize()) {
    if (watchOpen) {
        WatchScreen(
            controller = playerController,
            downloadManager = downloadManager,
            settings = settings,
            isInPip = isInPip,
            isFullscreen = isFullscreen,
            tr = tr,
            onBack = { onWatchOpenChange(false) },
            onEnterPip = onEnterPip,
            onSetFullscreen = onSetFullscreen,
            onPlayVideo = openVideo,
            onOpenChannel = openChannel,
            onDownloadVideo = { downloadTargetVideo = it },
            onSavePlaylistVideo = triggerSavePlaylist,
            onPlayNext = enqueueNextFeedback,
            onAddToQueue = enqueueLastFeedback,
            onBlockChannel = blockChannel,
            onSubscriptionChanged = { subsLoadedOnce = false },
            onPatchSettings = onPatchSettings,
            isCastConnected = remoteController.isConnected,
            onOpenCast = {
                if (remoteController.isConnected) showRemoteControlSheet = true else showCastConnectSheet = true
            },
            onCastToDesktop = if (remoteController.isConnected) {
                { v -> remoteController.castVideo(v) }
            } else null,
            onQueueOnDesktop = if (remoteController.isConnected) {
                { v -> remoteController.queueAdd(v) }
            } else null,
            onPlayerBoundsChanged = onPlayerBoundsChanged
        )
    } else if (musicGalleryOpen) {
        MusicGalleryScreen(
            controller = playerController,
            downloadManager = downloadManager,
            tr = tr,
            onBack = { musicGalleryOpen = false },
            onPatchSettings = onPatchSettings
        )
    } else if (activePlaylistId != null) {
        PlaylistScreen(
            playlistId = activePlaylistId!!,
            downloadManager = downloadManager,
            tr = tr,
            onBack = { activePlaylistId = null },
            onPlayQueue = playQueue,
            onPlayNext = enqueueNextFeedback,
            onAddToQueue = enqueueLastFeedback,
            onOpenChannel = openChannel,
            onDownloadVideo = { downloadTargetVideo = it },
            onSavePlaylistVideo = triggerSavePlaylist,
            onShareVideo = { shareVideoLink(context, it.id, it.title) },
            onBlockChannel = blockChannel,
            onCastToDesktop = if (remoteController.isConnected) {
                { v -> remoteController.castVideo(v) }
            } else null,
            onQueueOnDesktop = if (remoteController.isConnected) {
                { v -> remoteController.queueAdd(v) }
            } else null
        )
    } else if (activeChannelId != null) {
        ChannelScreen(
            channelId = activeChannelId!!,
            downloadManager = downloadManager,
            tr = tr,
            onBack = { activeChannelId = null },
            onPlayVideo = openVideo,
            onDownloadVideo = { downloadTargetVideo = it },
            onSavePlaylistVideo = triggerSavePlaylist,
            onShareVideo = { shareVideoLink(context, it.id, it.title) },
            onSubscriptionChanged = { subsLoadedOnce = false },
            onOpenPlaylist = openPlaylist,
            onPlayNext = enqueueNextFeedback,
            onAddToQueue = enqueueLastFeedback,
            onBlockChannel = blockChannel,
            onCastToDesktop = if (remoteController.isConnected) {
                { v -> remoteController.castVideo(v) }
            } else null,
            onQueueOnDesktop = if (remoteController.isConnected) {
                { v -> remoteController.queueAdd(v) }
            } else null
        )
    } else if (searchOpen) {
        SearchScreen(
            downloadManager = downloadManager,
            tr = tr,
            onBack = { searchOpen = false },
            onPlayVideo = openVideo,
            onOpenChannel = openChannel,
            onDownloadVideo = { downloadTargetVideo = it },
            onSavePlaylistVideo = triggerSavePlaylist,
            onShareVideo = { shareVideoLink(context, it.id, it.title) },
            onOpenPlaylist = openPlaylist,
            onPlayNext = enqueueNextFeedback,
            onAddToQueue = enqueueLastFeedback,
            onBlockChannel = blockChannel,
            onCastToDesktop = if (remoteController.isConnected) {
                { v -> remoteController.castVideo(v) }
            } else null,
            onQueueOnDesktop = if (remoteController.isConnected) {
                { v -> remoteController.queueAdd(v) }
            } else null
        )
    } else if (settingsOpen) {
        SettingsScreen(
            settings = settings,
            languages = languages,
            downloadManager = downloadManager,
            appUpdater = appUpdater,
            tr = tr,
            onBack = { settingsOpen = false },
            onPatchSettings = onPatchSettings,
            onSettingsUpdated = onSettingsUpdated,
            onSwitchLanguage = onSwitchLanguage
        )
    } else {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (navIndex != 1) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .height(54.dp)
                                .padding(start = 14.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            YouTubeBrandLogo(accentHex = settings.accent)
                            if (isTablet) {
                                Spacer(Modifier.width(16.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(24.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .widthIn(max = 520.dp)
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(24.dp))
                                            .testTag("top_search_btn")
                                            .clickable { searchOpen = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Default.Search,
                                                contentDescription = tr("topbar.search_placeholder"),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = tr("topbar.search_placeholder"),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            if (settings.incognito) {
                                IconButton(onClick = { onPatchSettings { put("incognito", false) } }) {
                                    Icon(
                                        Icons.Default.VisibilityOff,
                                        contentDescription = tr("topbar.incognito"),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (activeDownloadCount > 0) {
                                Box(modifier = Modifier.clickable { navIndex = 3 }.padding(horizontal = 6.dp)) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = "↓$activeDownloadCount",
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = {
                                    if (remoteController.isConnected) showRemoteControlSheet = true else showCastConnectSheet = true
                                },
                                modifier = Modifier.testTag("top_cast_btn")
                            ) {
                                Icon(
                                    if (remoteController.isConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                                    contentDescription = tr("mobile.cast_remote"),
                                    tint = if (remoteController.isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                                )
                            }
                            if (!isTablet) {
                                IconButton(
                                    onClick = { searchOpen = true },
                                    modifier = Modifier.testTag("top_search_btn")
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = tr("topbar.search_placeholder"))
                                }
                            }
                            Box {
                                IconButton(onClick = { langMenuOpen = true }) {
                                    Icon(Icons.Default.Language, contentDescription = tr("set.ui_lang"))
                                }
                                DropdownMenu(expanded = langMenuOpen, onDismissRequest = { langMenuOpen = false }) {
                                    languages.forEach { lang ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(if (lang.code == settings.uiLanguage) "✓ ${lang.name}" else lang.name)
                                            },
                                            onClick = {
                                                langMenuOpen = false
                                                onSwitchLanguage(lang.code)
                                            }
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { settingsOpen = true },
                                modifier = Modifier.testTag("top_settings_btn")
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = tr("nav.settings"))
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!isTablet) {
                    Column(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surface)
                            .navigationBarsPadding()
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                                .background(MaterialTheme.colorScheme.surface),
                            horizontalArrangement = Arrangement.SpaceAround,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            YouTubeNavItem(
                                selected = navIndex == 0,
                                selectedIcon = Icons.Default.Home,
                                unselectedIcon = Icons.Outlined.Home,
                                label = tr("nav.home"),
                                onClick = { navIndex = 0 },
                                modifier = Modifier.weight(1f)
                            )
                            YouTubeNavItem(
                                selected = navIndex == 1,
                                selectedIcon = Icons.Default.PlayCircle,
                                unselectedIcon = Icons.Outlined.PlayCircle,
                                label = tr("nav.shorts"),
                                onClick = { navIndex = 1 },
                                modifier = Modifier.weight(1f)
                            )
                            YouTubeNavItem(
                                selected = navIndex == 2,
                                selectedIcon = Icons.Default.Subscriptions,
                                unselectedIcon = Icons.Outlined.Subscriptions,
                                label = tr("nav.subscriptions"),
                                onClick = { navIndex = 2 },
                                modifier = Modifier.weight(1f)
                            )
                            YouTubeNavItem(
                                selected = navIndex == 3,
                                selectedIcon = Icons.Default.Download,
                                unselectedIcon = Icons.Outlined.Download,
                                label = tr("nav.downloads"),
                                onClick = { navIndex = 3 },
                                modifier = Modifier.weight(1f)
                            )
                            YouTubeNavItem(
                                selected = navIndex == 4,
                                selectedIcon = Icons.Default.AccountCircle,
                                unselectedIcon = Icons.Outlined.AccountCircle,
                                label = tr("nav.you"),
                                onClick = { navIndex = 4 },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (isTablet) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        val navItems = listOf(
                            Triple(0, Icons.Default.Home to Icons.Outlined.Home, tr("nav.home")),
                            Triple(1, Icons.Default.PlayCircle to Icons.Outlined.PlayCircle, tr("nav.shorts")),
                            Triple(2, Icons.Default.Subscriptions to Icons.Outlined.Subscriptions, tr("nav.subscriptions")),
                            Triple(3, Icons.Default.Download to Icons.Outlined.Download, tr("nav.downloads")),
                            Triple(4, Icons.Default.AccountCircle to Icons.Outlined.AccountCircle, tr("nav.you")),
                        )
                        Spacer(Modifier.height(8.dp))
                        navItems.forEach { (idx, icons, lbl) ->
                            val sel = navIndex == idx
                            NavigationRailItem(
                                selected = sel,
                                onClick = { navIndex = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (sel) icons.first else icons.second,
                                        contentDescription = lbl
                                    )
                                },
                                label = {
                                    Text(lbl, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                )
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (navIndex) {
                    0 -> HomeScreen(
                        categories = categories,
                        selectedTab = homeSelectedTab,
                        onSelectTab = { homeSelectedTab = it },
                        cachedVideosByTab = homeVideosByTab,
                        cachedContByTab = homeContByTab,
                        onUpdateCache = { tab, vids, cont ->
                            homeVideosByTab[tab] = vids
                            homeContByTab[tab] = cont
                        },
                        downloadManager = downloadManager,
                        tr = tr,
                        onPlayVideo = openVideo,
                        onOpenChannel = openChannel,
                        onDownloadVideo = { downloadTargetVideo = it },
                        onSavePlaylistVideo = triggerSavePlaylist,
                        onShareVideo = { shareVideoLink(context, it.id, it.title) },
                        onPlayNext = enqueueNextFeedback,
                        onAddToQueue = enqueueLastFeedback,
                        onBlockChannel = blockChannel,
                        onCastToDesktop = if (remoteController.isConnected) {
                            { v -> remoteController.castVideo(v) }
                        } else null,
                        onQueueOnDesktop = if (remoteController.isConnected) {
                            { v -> remoteController.queueAdd(v) }
                        } else null
                    )
                    1 -> ShortsScreen(
                        controller = playerController,
                        settings = settings,
                        tr = tr,
                        onOpenFullPlayer = { openVideo(it) },
                        onDownloadVideo = { downloadTargetVideo = it },
                        onShareVideo = { shareVideoLink(context, it.id, it.title) },
                        onOpenChannel = openChannel,
                        onSubscriptionChanged = { subsLoadedOnce = false },
                        onPatchSettings = onPatchSettings
                    )
                    2 -> SubscriptionsScreen(
                        subs = subsList,
                        feed = subsFeed,
                        loadedOnce = subsLoadedOnce,
                        onUpdateSubsCache = { s, f ->
                            subsList = s
                            subsFeed = f
                            subsLoadedOnce = true
                        },
                        downloadManager = downloadManager,
                        tr = tr,
                        onPlayVideo = openVideo,
                        onOpenChannel = openChannel,
                        onDownloadVideo = { downloadTargetVideo = it },
                        onSavePlaylistVideo = triggerSavePlaylist,
                        onShareVideo = { shareVideoLink(context, it.id, it.title) },
                        onPlayNext = enqueueNextFeedback,
                        onAddToQueue = enqueueLastFeedback,
                        onBlockChannel = blockChannel,
                        onCastToDesktop = if (remoteController.isConnected) {
                            { v -> remoteController.castVideo(v) }
                        } else null,
                        onQueueOnDesktop = if (remoteController.isConnected) {
                            { v -> remoteController.queueAdd(v) }
                        } else null
                    )
                    3 -> DownloadsScreen(
                        downloadManager = downloadManager,
                        tr = tr,
                        onPlayOffline = { item ->
                            playerController.playOffline(item)
                            onWatchOpenChange(true)
                        },
                        onOpenMusicGallery = { musicGalleryOpen = true }
                    )
                    else -> LibraryScreen(
                        incognito = settings.incognito,
                        downloadManager = downloadManager,
                        tr = tr,
                        onPlayVideo = openVideo,
                        onOpenChannel = openChannel,
                        onDownloadVideo = { downloadTargetVideo = it },
                        onSavePlaylistVideo = triggerSavePlaylist,
                        onShareVideo = { shareVideoLink(context, it.id, it.title) },
                        onOpenDownloadsTab = { navIndex = 3 },
                        onOpenSettings = { settingsOpen = true },
                        onToggleIncognito = { onPatchSettings { put("incognito", !settings.incognito) } },
                        onPlayQueue = playQueue,
                        onPlayVideoAt = { v, secs ->
                            playerController.playVideo(v.id, startSecsOverride = secs)
                            onWatchOpenChange(true)
                        },
                        onOpenPlaylist = openPlaylist,
                        onPlayNext = enqueueNextFeedback,
                        onAddToQueue = enqueueLastFeedback,
                        onBlockChannel = blockChannel,
                        onCastToDesktop = if (remoteController.isConnected) {
                            { v -> remoteController.castVideo(v) }
                        } else null,
                        onQueueOnDesktop = if (remoteController.isConnected) {
                            { v -> remoteController.queueAdd(v) }
                        } else null
                    )
                }
                }
            }
        }
    }

    val activeMini = playerController.activeBundle
    val activeMusicMini = playerController.activeMusicTrack
    val miniVisible = !hideMiniOverlay && (remoteController.isConnected || activeMini != null || activeMusicMini != null)
    if (miniVisible) {
        PersistentMiniPlayerOverlay(
            playerController = playerController,
            remoteController = remoteController,
            isTablet = isTablet,
            inMainTabsShell = inMainTabsShell,
            tr = tr,
            onOpenWatch = { onWatchOpenChange(true) },
            onOpenMusicGallery = { musicGalleryOpen = true },
            onOpenRemote = { showRemoteControlSheet = true },
            modifier = Modifier
                .align(if (isTablet) Alignment.BottomEnd else Alignment.BottomCenter)
        )
    }
    val density = LocalDensity.current
    val imeOpen = WindowInsets.ime.getBottom(density) > 0
    val snackBottom = (if (inMainTabsShell && !isTablet && !imeOpen) 68.dp else 12.dp) + if (miniVisible) 76.dp else 0.dp
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .padding(bottom = snackBottom)
    )
    }

    downloadTargetVideo?.let { vid ->
        DownloadQualitySheet(
            video = vid,
            defaultQuality = settings.defaultQuality,
            tr = tr,
            onDismiss = { downloadTargetVideo = null },
            onStartDownload = { quality, audioOnly ->
                downloadManager.startDownload(vid, quality, audioOnly)
            }
        )
    }

    playlistTargetVideo?.let { vid ->
        SaveToPlaylistSheet(
            playlists = playlists,
            tr = tr,
            onDismiss = { playlistTargetVideo = null },
            onSelectPlaylist = { pl ->
                playlistTargetVideo = null
                scope.launch {
                    WeTubeRepository.addToPlaylist(pl.id, vid).onSuccess {
                        notifyUser(tr("mobile.saved_to_playlist"))
                    }
                }
            },
            onCreatePlaylist = { name ->
                scope.launch {
                    WeTubeRepository.createPlaylist(name)
                    WeTubeRepository.getPlaylists().onSuccess { playlists = it }
                }
            }
        )
    }

    val currentPhoneVideo = playerController.activeBundle?.video
    val currentPhonePosSecs = playerController.positionMs / 1000.0
    val castFromPhone: (VideoItem, Double) -> Unit = { v, secs ->
        remoteController.castVideo(v, secs)
        if (playerController.isPlaying) playerController.pause()
    }

    if (showCastConnectSheet) {
        CastConnectSheet(
            remoteController = remoteController,
            currentPhoneVideo = currentPhoneVideo,
            currentPhonePosSecs = currentPhonePosSecs,
            tr = tr,
            onCastPhoneVideo = castFromPhone,
            onOpenRemoteControls = { showRemoteControlSheet = true },
            onDismiss = { showCastConnectSheet = false }
        )
    }

    if (showRemoteControlSheet) {
        DesktopRemoteControlSheet(
            remoteController = remoteController,
            currentPhoneVideo = currentPhoneVideo,
            currentPhonePosSecs = currentPhonePosSecs,
            tr = tr,
            onCastPhoneVideo = castFromPhone,
            onDismiss = { showRemoteControlSheet = false }
        )
    }

    if (appUpdater.showUpdateDialog) {
        val updState = appUpdater.status
        val release = when (updState) {
            is AndroidUpdateStatus.Available -> updState.release
            is AndroidUpdateStatus.Downloading -> updState.release
            else -> null
        }
        val progress = (updState as? AndroidUpdateStatus.Downloading)?.progress
        if (release != null) {
            AlertDialog(
                onDismissRequest = { if (progress == null) appUpdater.showUpdateDialog = false },
                title = {
                    Column {
                        Text(tr("mobile.outdated"), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        val abiTag = release.asset?.abiLabel ?: appUpdater.devicePrimaryAbi
                        Text(
                            "v${settings.version} -> ${release.tag} ($abiTag)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (release.notes.isNotBlank()) {
                            ReleaseNotesContent(release.notes)
                        }
                        if (progress != null) {
                            val pct = (progress * 100f).toInt().coerceIn(0, 100)
                            Text("Downloading APK ($pct%)…", style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = progress == null,
                        onClick = { appUpdater.downloadAndInstall(release) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(tr("mobile.update_now"))
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            enabled = progress == null,
                            onClick = { appUpdater.skipVersion(release.tag) }
                        ) {
                            Text("Skip")
                        }
                        TextButton(
                            enabled = progress == null,
                            onClick = { appUpdater.showUpdateDialog = false }
                        ) {
                            Text(tr("common.cancel"))
                        }
                    }
                }
            )
        }
    }
}

private fun stripNonChangelogSections(raw: String): String {
    val lines = raw.replace("\r\n", "\n").lines()
    val out = mutableListOf<String>()
    var skipping = false
    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("#")) {
            val headingText = trimmed.trimStart('#').trim().lowercase()
            skipping = headingText.startsWith("download") || headingText.startsWith("integrity")
            if (skipping) continue
        }
        if (skipping) continue
        if (trimmed.startsWith("|")) continue
        val lower = trimmed.lowercase()
        if (lower.startsWith("**license:**") || lower.startsWith("**full changelog:**")) continue
        out += line
    }
    return out.joinToString("\n").trim()
}

private fun parseInlineMarkdown(text: String, boldColor: Color, codeBg: Color): AnnotatedString {
    val normalizedLinks = Regex("""\[([^\]]+)\]\(([^)]+)\)""").replace(text) { it.groupValues[1] }
    return buildAnnotatedString {
        var i = 0
        val n = normalizedLinks.length
        while (i < n) {
            if (i + 1 < n && normalizedLinks[i] == '*' && normalizedLinks[i + 1] == '*') {
                val close = normalizedLinks.indexOf("**", startIndex = i + 2)
                if (close > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = boldColor)) {
                        append(normalizedLinks.substring(i + 2, close))
                    }
                    i = close + 2
                    continue
                }
            }
            if (normalizedLinks[i] == '`') {
                val close = normalizedLinks.indexOf('`', startIndex = i + 1)
                if (close > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) {
                        append(normalizedLinks.substring(i + 1, close))
                    }
                    i = close + 1
                    continue
                }
            }
            append(normalizedLinks[i])
            i++
        }
    }
}

@Composable
private fun ReleaseNotesContent(markdown: String) {
    val cleaned = remember(markdown) { stripNonChangelogSections(markdown) }
    val boldColor = MaterialTheme.colorScheme.onSurface
    val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val numberedRegex = remember { Regex("""^(\d+\.)\s+(.+)$""") }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (rawLine in cleaned.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                Spacer(Modifier.height(2.dp))
                continue
            }
            if (trimmed == "---" || trimmed == "***") {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                continue
            }
            if (trimmed.startsWith("#")) {
                val level = trimmed.takeWhile { it == '#' }.length
                val titleText = trimmed.drop(level).trim()
                if (level <= 2 && titleText.startsWith("WeTube Stream", ignoreCase = true)) {
                    continue
                }
                Text(
                    text = parseInlineMarkdown(titleText, boldColor, codeBg),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = boldColor,
                    modifier = Modifier.padding(top = 4.dp)
                )
                continue
            }
            val isIndented = rawLine.length > rawLine.trimStart().length
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                val content = trimmed.drop(2).trimStart()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = if (isIndented) 14.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isIndented) "◦" else "•",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = boldColor
                    )
                    Text(
                        text = parseInlineMarkdown(content, boldColor, codeBg),
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 18.sp,
                        color = bodyColor,
                        modifier = Modifier.weight(1f)
                    )
                }
                continue
            }
            val numMatch = numberedRegex.matchEntire(trimmed)
            if (numMatch != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = numMatch.groupValues[1],
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = boldColor
                    )
                    Text(
                        text = parseInlineMarkdown(numMatch.groupValues[2], boldColor, codeBg),
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 18.sp,
                        color = bodyColor,
                        modifier = Modifier.weight(1f)
                    )
                }
                continue
            }
            Text(
                text = parseInlineMarkdown(trimmed, boldColor, codeBg),
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 18.sp,
                color = bodyColor
            )
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PersistentMiniPlayerOverlay(
    playerController: PlayerController,
    remoteController: RemoteController,
    isTablet: Boolean,
    inMainTabsShell: Boolean,
    tr: (String) -> String,
    onOpenWatch: () -> Unit,
    onOpenMusicGallery: () -> Unit,
    onOpenRemote: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = playerController.activeBundle
    val activeMusic = playerController.activeMusicTrack
    val density = LocalDensity.current
    val cfg = LocalConfiguration.current
    val imeOpen = WindowInsets.ime.getBottom(density) > 0
    val bottomClearance = if (inMainTabsShell && !isTablet && !imeOpen) 64.dp else 10.dp
    val vertSwipeThresholdPx = with(density) { 48.dp.toPx() }
    val horizDismissPx = with(density) { 112.dp.toPx() }
    val railPx = if (isTablet && inMainTabsShell) with(density) { 80.dp.toPx() } else 0f
    val pipWidthDp = 336.dp
    val maxLeftDragPx = with(density) { (cfg.screenWidthDp.dp - pipWidthDp - 32.dp).toPx() }.let { (it - railPx).coerceAtLeast(80f) }
    val maxUpDragPx = with(density) { (cfg.screenHeightDp.dp - 240.dp).toPx().coerceAtLeast(120f) }
    val pipDismissDownPx = with(density) { 64.dp.toPx() }

    Column(
        modifier = modifier
            .navigationBarsPadding()
            .imePadding()
            .padding(
                start = if (isTablet) 16.dp else 8.dp,
                end = if (isTablet) 16.dp else 8.dp,
                bottom = bottomClearance
            ),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (remoteController.isConnected) {
            val rDev = remoteController.connectedDevice
            val rState = remoteController.desktopState
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .then(if (isTablet) Modifier.width(336.dp) else Modifier.fillMaxWidth())
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenRemote)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Computer, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = rState?.title?.takeIf { it.isNotBlank() }
                            ?: "${tr("mobile.cast_connected")} ${rDev?.name ?: "Desktop"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { remoteController.togglePause() }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (rState?.isPlaying == true) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Remote Play/Pause",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (active == null && activeMusic != null) {
            val frac = if (playerController.durationMs > 0L) {
                (playerController.positionMs.toFloat() / playerController.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            var dragDx by remember { mutableFloatStateOf(0f) }
            var dragDy by remember { mutableFloatStateOf(0f) }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 10.dp,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .then(if (isTablet) Modifier.width(336.dp) else Modifier.fillMaxWidth())
                    .pointerInput(activeMusic.contentUri) {
                        detectDragGestures(
                            onDragStart = {
                                dragDx = 0f
                                dragDy = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragDx += amount.x
                                dragDy += amount.y
                            },
                            onDragEnd = {
                                when {
                                    dragDy < -vertSwipeThresholdPx -> onOpenMusicGallery()
                                    dragDy > vertSwipeThresholdPx || kotlin.math.abs(dragDx) > horizDismissPx -> playerController.stopAndClear()
                                }
                                dragDx = 0f
                                dragDy = 0f
                            },
                            onDragCancel = {
                                dragDx = 0f
                                dragDy = 0f
                            }
                        )
                    }
                    .offset { IntOffset(dragDx.roundToInt(), dragDy.roundToInt()) }
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenMusicGallery)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                activeMusic.albumArtUri?.takeIf { it.isNotBlank() }?.let { art ->
                                    AsyncImage(
                                        model = art,
                                        contentDescription = activeMusic.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(activeMusic.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(activeMusic.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (playerController.musicQueue.size > 1) {
                            IconButton(onClick = { playerController.playLocalMusicPrevious() }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = tr("mobile.previous"), modifier = Modifier.size(20.dp))
                            }
                        }
                        IconButton(onClick = { playerController.togglePlayPause() }, modifier = Modifier.size(38.dp)) {
                            Icon(if (playerController.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play/Pause")
                        }
                        if (playerController.musicQueue.size > 1) {
                            IconButton(onClick = { playerController.playLocalMusicNext() }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.SkipNext, contentDescription = tr("mobile.next"), modifier = Modifier.size(20.dp))
                            }
                        }
                        IconButton(onClick = { playerController.stopAndClear() }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(18.dp))
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(2.5.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
                        Box(modifier = Modifier.fillMaxWidth(frac).height(2.5.dp).background(MaterialTheme.colorScheme.primary))
                    }
                }
            }
        } else if (active != null) {
            val frac = if (playerController.durationMs > 0L) {
                (playerController.positionMs.toFloat() / playerController.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            val pipScope = rememberCoroutineScope()
            val pipX = remember(active.video.id, cfg.screenWidthDp, cfg.screenHeightDp) { Animatable(0f) }
            val pipY = remember(active.video.id, cfg.screenWidthDp, cfg.screenHeightDp) { Animatable(0f) }
            var dragDx by remember { mutableFloatStateOf(0f) }
            var dragDy by remember { mutableFloatStateOf(0f) }
            if (isTablet) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 14.dp,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .width(pipWidthDp)
                        .pointerInput(active.video.id, maxLeftDragPx, maxUpDragPx) {
                            detectDragGestures(
                                onDrag = { change, amount ->
                                    change.consume()
                                    pipScope.launch {
                                        pipX.snapTo((pipX.value + amount.x).coerceIn(-maxLeftDragPx, 0f))
                                        pipY.snapTo((pipY.value + amount.y).coerceIn(-maxUpDragPx, pipDismissDownPx * 1.4f))
                                    }
                                },
                                onDragEnd = {
                                    pipScope.launch {
                                        if (pipY.value > pipDismissDownPx) {
                                            playerController.stopAndClear()
                                            pipX.snapTo(0f)
                                            pipY.snapTo(0f)
                                        } else {
                                            val snapX = if (pipX.value < -maxLeftDragPx * 0.5f) -maxLeftDragPx else 0f
                                            val snapY = if (pipY.value < -maxUpDragPx * 0.5f) -maxUpDragPx else 0f
                                            launch { pipX.animateTo(snapX, spring(stiffness = Spring.StiffnessMediumLow)) }
                                            launch { pipY.animateTo(snapY, spring(stiffness = Spring.StiffnessMediumLow)) }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    pipScope.launch {
                                        launch { pipX.animateTo(0f) }
                                        launch { pipY.animateTo(0f) }
                                    }
                                }
                            )
                        }
                        .offset { IntOffset(pipX.value.roundToInt(), pipY.value.roundToInt()) }
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenWatch)
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(189.dp)
                                .background(Color.Black)
                        ) {
                            if (playerController.playerReady && !playerController.audioOnly) {
                                AndroidView(
                                    factory = { ctx ->
                                        val parent = android.widget.FrameLayout(ctx)
                                        (LayoutInflater.from(ctx).inflate(R.layout.pip_texture_player_view, parent, false) as PlayerView).apply {
                                            useController = false
                                            subtitleView?.visibility = View.GONE
                                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                            player = playerController.exoPlayer
                                        }
                                    },
                                    update = { pv ->
                                        pv.subtitleView?.visibility = View.GONE
                                        if (pv.player !== playerController.exoPlayer) {
                                            pv.player = playerController.exoPlayer
                                        }
                                    },
                                    onRelease = { pv -> pv.player = null },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            if (!playerController.hasRenderedFirstFrame || playerController.audioOnly || playerController.loading) {
                                AsyncImage(
                                    model = active.video.thumbnail,
                                    contentDescription = active.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Surface(
                                color = Color(0x99000000),
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp)
                                    .size(36.dp)
                                    .clickable { playerController.togglePlayPause() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        if (playerController.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Surface(
                                color = Color(0x99000000),
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(36.dp)
                                    .clickable { playerController.stopAndClear() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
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
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(active.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(active.channelName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (playerController.queueIndex > 0) {
                                IconButton(onClick = { playerController.playPrevious() }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = tr("mobile.previous"), modifier = Modifier.size(18.dp))
                                }
                            }
                            if (playerController.queue.size > 1 || active.related.isNotEmpty()) {
                                IconButton(onClick = { playerController.playNext() }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.SkipNext, contentDescription = tr("mobile.next"), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 10.dp,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(active.video.id) {
                            detectDragGestures(
                                onDragStart = {
                                    dragDx = 0f
                                    dragDy = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragDx += amount.x
                                    dragDy += amount.y
                                },
                                onDragEnd = {
                                    when {
                                        dragDy < -vertSwipeThresholdPx -> onOpenWatch()
                                        dragDy > vertSwipeThresholdPx || kotlin.math.abs(dragDx) > horizDismissPx -> playerController.stopAndClear()
                                    }
                                    dragDx = 0f
                                    dragDy = 0f
                                },
                                onDragCancel = {
                                    dragDx = 0f
                                    dragDy = 0f
                                }
                            )
                        }
                        .offset { IntOffset(dragDx.roundToInt(), dragDy.roundToInt()) }
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenWatch)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = active.video.thumbnail,
                                contentDescription = active.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 96.dp, height = 56.dp)
                                    .background(Color.Black)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    active.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    active.channelName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (playerController.queueIndex > 0) {
                                IconButton(onClick = { playerController.playPrevious() }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = tr("mobile.previous"), modifier = Modifier.size(19.dp))
                                }
                            }
                            IconButton(onClick = { playerController.togglePlayPause() }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    if (playerController.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause"
                                )
                            }
                            if (playerController.queue.size > 1 || active.related.isNotEmpty()) {
                                IconButton(onClick = { playerController.playNext() }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.SkipNext, contentDescription = tr("mobile.next"), modifier = Modifier.size(19.dp))
                                }
                            }
                            IconButton(onClick = { playerController.stopAndClear() }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(2.dp))
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(frac)
                                    .height(2.5.dp)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeNavItem(
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(58.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (selected) selectedIcon else unselectedIcon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
