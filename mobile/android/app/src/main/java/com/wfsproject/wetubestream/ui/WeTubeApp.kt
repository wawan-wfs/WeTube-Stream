package com.wfsproject.wetubestream.ui

import android.view.LayoutInflater
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import com.wfsproject.wetubestream.ui.fx.FxHaptic
import com.wfsproject.wetubestream.ui.fx.LocalUiFx
import com.wfsproject.wetubestream.ui.fx.UiFxConfig
import com.wfsproject.wetubestream.ui.fx.UiFxPrefs
import com.wfsproject.wetubestream.ui.fx.rememberFxHaptic
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Headphones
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import com.wfsproject.wetubestream.core.Connectivity
import com.wfsproject.wetubestream.ui.components.OfflineBanner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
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
import com.wfsproject.wetubestream.core.AuthStatusDto
import com.wfsproject.wetubestream.core.CategoryDto
import com.wfsproject.wetubestream.core.LanguageOption
import com.wfsproject.wetubestream.core.LocalPlaylistSummary
import com.wfsproject.wetubestream.core.PlaylistItem
import com.wfsproject.wetubestream.core.SubscriptionItem
import com.wfsproject.wetubestream.core.TabletUiConfig
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.downloads.DownloadStatus
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.remote.RemoteController
import com.wfsproject.wetubestream.ui.components.AccountQuickSheet
import com.wfsproject.wetubestream.ui.components.CastConnectSheet
import com.wfsproject.wetubestream.ui.components.ChannelAvatar
import com.wfsproject.wetubestream.ui.components.DesktopRemoteControlSheet
import com.wfsproject.wetubestream.ui.components.DownloadQualitySheet
import com.wfsproject.wetubestream.ui.components.GoogleDeviceLoginDialog
import com.wfsproject.wetubestream.ui.components.AudioFxSheet
import com.wfsproject.wetubestream.ui.components.SaveToPlaylistSheet
import com.wfsproject.wetubestream.ui.components.persistAudioMixerPatch
import com.wfsproject.wetubestream.ui.components.WebWatchHistoryLoginSheet
import com.wfsproject.wetubestream.ui.components.YouTubeBrandLogo
import com.wfsproject.wetubestream.ui.components.shareVideoLink
import com.wfsproject.wetubestream.ui.screens.ChannelScreen
import com.wfsproject.wetubestream.ui.screens.UpdateDownloadPanel
import com.wfsproject.wetubestream.ui.screens.UpdateRequiredScreen
import com.wfsproject.wetubestream.ui.screens.DownloadsScreen
import com.wfsproject.wetubestream.ui.screens.HomeScreen
import com.wfsproject.wetubestream.ui.screens.LibraryScreen
import com.wfsproject.wetubestream.ui.screens.MusicGalleryScreen
import com.wfsproject.wetubestream.ui.screens.PlaylistScreen
import com.wfsproject.wetubestream.ui.screens.SearchScreen
import com.wfsproject.wetubestream.ui.screens.SearchUiState
import com.wfsproject.wetubestream.ui.screens.SettingsScreen
import com.wfsproject.wetubestream.ui.screens.ShortsScreen
import com.wfsproject.wetubestream.ui.screens.SubscriptionsScreen
import com.wfsproject.wetubestream.ui.screens.WatchScreen
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.snapshotFlow
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

val LocalBottomOverlayPadding = compositionLocalOf { 0.dp }
val LocalTabletUiConfig = compositionLocalOf { TabletUiConfig() }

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
    dynamicColor: Boolean = false,
    onDynamicColorChange: (Boolean) -> Unit = {},
    tabletConfig: TabletUiConfig = TabletUiConfig(),
    onTabletConfigChange: (TabletUiConfig) -> Unit = {},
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
    androidx.compose.runtime.SideEffect { com.wfsproject.wetubestream.ui.fx.ExtraStrings.appLang = settings.uiLanguage }
    val tr: (String) -> String = { key -> i18nMap[key] ?: com.wfsproject.wetubestream.ui.fx.ExtraStrings.get(key, settings.uiLanguage) ?: key }
    val notifyUser: (String) -> Unit = { msg ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    // like / subscribe account-sync feedback (rolled back, or saved on this device only)
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.wfsproject.wetubestream.core.SyncFeedback.events.collect { key -> notifyUser(tr(key)) }
    }

    // 5 real YouTube bottom tabs: 0=Home, 1=Shorts, 2=Subscriptions, 3=Downloads, 4=You
    var navIndex by rememberSaveable { mutableIntStateOf(0) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchResultsVisible by remember { mutableStateOf(false) }
    var searchState by remember { mutableStateOf(SearchUiState()) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var musicGalleryOpen by rememberSaveable { mutableStateOf(false) }
    var activeChannelId by rememberSaveable { mutableStateOf<String?>(null) }
    var activePlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var langMenuOpen by remember { mutableStateOf(false) }
    var showCastConnectSheet by remember { mutableStateOf(false) }
    var showRemoteControlSheet by remember { mutableStateOf(false) }
    var authStatus by remember { mutableStateOf(AuthStatusDto()) }
    var showAccountQuickSheet by remember { mutableStateOf(false) }
    var showGoogleLoginDialog by remember { mutableStateOf(false) }
    var showWebHistorySheet by remember { mutableStateOf(false) }
    var authSyncing by remember { mutableStateOf(false) }
    var accountPlaylists by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var feedEpoch by remember { mutableIntStateOf(0) }
    var libraryEpoch by remember { mutableIntStateOf(0) }

    LaunchedEffect(settings) {
        playerController.syncSettings(settings)
    }

    LaunchedEffect(settings.checkUpdates, settings.version) {
        val currentAppVer = appUpdater.effectiveVersion(settings.version)
        appUpdater.startupCheck(settings.checkUpdates)
        if (settings.checkUpdates) {
            appUpdater.autoCheckIfEnabled(currentAppVer)
        }
    }

    val gateRelease = appUpdater.gateRelease
    LaunchedEffect(gateRelease != null) {
        if (gateRelease != null) playerController.pause()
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
            route == "watch" -> {
                if (playerController.activeBundle != null) {
                    musicGalleryOpen = false
                    onWatchOpenChange(true)
                } else if (playerController.activeMusicTrack != null) {
                    onWatchOpenChange(false)
                    musicGalleryOpen = true
                }
            }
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

    // Cold start with no network: land on saved downloads instead of an empty feed (once per task).
    var offlineStartChecked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (offlineStartChecked) return@LaunchedEffect
        offlineStartChecked = true
        if (Connectivity.recheck() || initialRouteEvent != null || navIndex != 0) return@LaunchedEffect
        val hasDownloads = withTimeoutOrNull(2000) {
            snapshotFlow { downloadManager.items.any { it.status == DownloadStatus.COMPLETED } }.first { it }
        } == true
        if (hasDownloads && navIndex == 0 && !Connectivity.isOnline) navIndex = 3
    }

    LaunchedEffect(settings.hideShorts) {
        if (settings.hideShorts && navIndex == 1) {
            navIndex = 0
        }
    }

    // Hoisted tab caches so switching tabs is instant with zero re-fetch
    var homeSelectedTab by rememberSaveable { mutableIntStateOf(0) }
    var activeCategories by remember(categories) { mutableStateOf(categories) }
    val homeVideosByTab = remember { mutableStateMapOf<Int, List<VideoItem>>() }
    val homeContByTab = remember { mutableStateMapOf<Int, String?>() }

    var shortsPageIdx by rememberSaveable { mutableIntStateOf(0) }
    var shortsItemsCache by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var shortsContCache by remember { mutableStateOf<String?>(null) }

    var subsList by remember { mutableStateOf<List<SubscriptionItem>>(emptyList()) }
    var subsFeed by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var subsLoadedOnce by remember { mutableStateOf(false) }

    var downloadTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var playlistTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var showSettingsAudioFxSheet by remember { mutableStateOf(false) }
    var playlists by remember { mutableStateOf<List<LocalPlaylistSummary>>(emptyList()) }

    val refreshAuthAndFeed: () -> Unit = {
        homeVideosByTab.clear()
        homeContByTab.clear()
        shortsItemsCache = emptyList()
        shortsContCache = null
        shortsPageIdx = 0
        subsLoadedOnce = false
        scope.launch {
            WeTubeRepository.getHomeCategories().onSuccess { latestCats ->
                if (latestCats.isNotEmpty()) activeCategories = latestCats
            }
        }
        feedEpoch++
        libraryEpoch++
    }

    val feedFilterSignature = remember(
        settings.hideShorts,
        settings.hideLive,
        settings.hideWatchedInFeed,
        settings.showContinueWatching,
        settings.incognito,
        settings.blockedKeywords,
        settings.blockedChannels,
        settings.region,
        settings.contentLanguage
    ) {
        Triple(
            listOf(settings.hideShorts, settings.hideLive, settings.hideWatchedInFeed, settings.showContinueWatching, settings.incognito),
            settings.blockedKeywords to settings.blockedChannels,
            settings.region to settings.contentLanguage
        )
    }
    var feedFilterInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(feedFilterSignature) {
        if (!feedFilterInitialized) {
            feedFilterInitialized = true
        } else {
            refreshAuthAndFeed()
        }
    }

    val triggerAccountSync: () -> Unit = {
        if (!authSyncing) {
            scope.launch {
                authSyncing = true
                WeTubeRepository.authSyncNow().onSuccess {
                    refreshAuthAndFeed()
                    WeTubeRepository.authMyPlaylists().onSuccess { accountPlaylists = it }
                }
                WeTubeRepository.getAuthStatus().onSuccess { authStatus = it }
                authSyncing = false
            }
        }
    }

    val triggerSignOutGoogle: () -> Unit = {
        scope.launch {
            WeTubeRepository.authSignOut().onSuccess {
                WeTubeRepository.getAuthStatus().onSuccess { authStatus = it }
                accountPlaylists = emptyList()
                refreshAuthAndFeed()
            }
        }
    }

    val triggerDisconnectWeb: () -> Unit = {
        scope.launch {
            WeTubeRepository.webDisconnect().onSuccess {
                WeTubeRepository.getAuthStatus().onSuccess { authStatus = it }
                refreshAuthAndFeed()
            }
        }
    }

    LaunchedEffect(Unit) {
        WeTubeRepository.getAuthStatus().onSuccess { st ->
            authStatus = st
            if (st.signedIn) {
                WeTubeRepository.authMyPlaylists().onSuccess { accountPlaylists = it }
                scope.launch {
                    WeTubeRepository.authSyncNow().onSuccess {
                        subsLoadedOnce = false
                    }
                }
            }
        }
    }

    val openVideo: (VideoItem) -> Unit = { v ->
        if (playerController.activeBundle?.video?.id == v.id && playerController.lastRequestedVideoId.let { it == null || it == v.id } &&
            !playerController.isOfflineMode && playerController.error == null
        ) {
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
            activePlaylistId = null
            activeChannelId = cid
        }
    }

    val openPlaylist: (String) -> Unit = { pid ->
        if (pid.isNotBlank()) {
            if (watchOpen) onWatchOpenChange(false)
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
                shortsItemsCache = shortsItemsCache.filterNot { it.channelId == cid }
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

    val activeDownloadCount by remember {
        derivedStateOf {
            downloadManager.items.count {
                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
            }
        }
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
            searchOpen -> {
                searchOpen = false
                searchResultsVisible = false
            }
            settingsOpen -> settingsOpen = false
            navIndex != 0 -> navIndex = 0
        }
    }

    val cfg = LocalConfiguration.current
    val isTablet = TabletUiPrefs.resolveIsTablet(cfg.screenWidthDp, cfg.screenHeightDp, tabletConfig)
    val isLandscape = cfg.screenWidthDp > cfg.screenHeightDp
    val useNavRail = TabletUiPrefs.resolveUseNavRail(isTablet, isLandscape, tabletConfig)
    val showTopSearchPill = isTablet && tabletConfig.topSearchBar && cfg.screenWidthDp >= 560
    val density = LocalDensity.current
    val imeState = WindowInsets.ime
    val imeOpen by remember(density) {
        derivedStateOf { imeState.getBottom(density) > 0 }
    }
    val subScreenOpen = musicGalleryOpen || activePlaylistId != null || activeChannelId != null || searchOpen || settingsOpen
    val inMainTabsShell = !watchOpen && !subScreenOpen
    val hasFloatingBottomBar = !useNavRail && !watchOpen && !musicGalleryOpen &&
        activePlaylistId == null && activeChannelId == null && !settingsOpen &&
        (!searchOpen || (searchResultsVisible && !imeOpen))
    val hideMiniOverlay = watchOpen || musicGalleryOpen || (inMainTabsShell && navIndex == 1)
    val hasMiniOverlay = !hideMiniOverlay && (playerController.activeBundle != null || playerController.activeMusicTrack != null)
    val bottomOverlayPad = (if (hasFloatingBottomBar) 88.dp else 20.dp) +
        (if (hasMiniOverlay) 72.dp else 0.dp) +
        (if (!hideMiniOverlay && remoteController.isConnected) 62.dp else 0.dp)
    LaunchedEffect(searchOpen) {
        if (!searchOpen) {
            searchResultsVisible = false
            searchState = SearchUiState()
        }
    }
    LaunchedEffect(settingsOpen) {
        if (!settingsOpen) showSettingsAudioFxSheet = false
    }
    val reduceMotion = remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
    val tabStateHolder = rememberSaveableStateHolder()
    var homeScrollTopSeq by remember { mutableIntStateOf(0) }

    val fxPrefs = remember(context) { UiFxPrefs.prefs(context) }
    var fxConfig by remember { mutableStateOf(UiFxPrefs.load(fxPrefs)) }
    val fxEffective = remember(fxConfig, reduceMotion) { fxConfig.copy(systemReducedMotion = reduceMotion) }

    CompositionLocalProvider(
        LocalBottomOverlayPadding provides bottomOverlayPad,
        LocalTabletUiConfig provides tabletConfig,
        LocalUiFx provides fxEffective
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
    com.wfsproject.wetubestream.ui.screens.WatchStatsRecorder(playerController, settings.incognito)
    if (musicGalleryOpen) {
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
            } else null,
            hideViewCounts = settings.hideViewCounts,
            defaultQuality = settings.defaultQuality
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
            } else null,
            hideViewCounts = settings.hideViewCounts,
            hideShorts = settings.hideShorts
        )
    } else if (searchOpen) {
        tabStateHolder.SaveableStateProvider("sub_search") {
            SearchScreen(
                state = searchState,
                downloadManager = downloadManager,
                tr = tr,
                onBack = {
                    searchOpen = false
                    searchResultsVisible = false
                },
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
                } else null,
                hideViewCounts = settings.hideViewCounts,
                hideShorts = settings.hideShorts,
                onResultsVisibleChange = { searchResultsVisible = it }
            )
        }
    } else if (settingsOpen) {
        SettingsScreen(
            settings = settings,
            languages = languages,
            downloadManager = downloadManager,
            appUpdater = appUpdater,
            dynamicColor = dynamicColor,
            onDynamicColorChange = onDynamicColorChange,
            tabletConfig = tabletConfig,
            onTabletConfigChange = onTabletConfigChange,
            fxConfig = fxEffective,
            onFxConfigChange = { n ->
                fxConfig = n.copy(systemReducedMotion = false)
                UiFxPrefs.save(fxPrefs, fxConfig)
            },
            tr = tr,
            onBack = { settingsOpen = false },
            onPatchSettings = onPatchSettings,
            onSettingsUpdated = onSettingsUpdated,
            onSwitchLanguage = onSwitchLanguage,
            onOpenCast = {
                if (remoteController.isConnected) showRemoteControlSheet = true else showCastConnectSheet = true
            },
            onOpenAudioFx = { showSettingsAudioFxSheet = true },
            authStatus = authStatus,
            authSyncing = authSyncing,
            onOpenSignIn = { showGoogleLoginDialog = true },
            onSyncAccount = triggerAccountSync,
            onSignOut = triggerSignOutGoogle,
            onConnectWebHistory = { showWebHistorySheet = true },
            onDisconnectWeb = triggerDisconnectWeb,
            onClearCaches = refreshAuthAndFeed
        )
        if (showSettingsAudioFxSheet) {
            AudioFxSheet(
                controller = playerController,
                tr = tr,
                onPersistAudio = { mixerState ->
                    persistAudioMixerPatch(mixerState, onPatchSettings)
                },
                onDismiss = { showSettingsAudioFxSheet = false }
            )
        }
    } else {
        Scaffold(
            containerColor = if (navIndex == 1) Color.Black else MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (navIndex != 1) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .heightIn(min = 56.dp)
                                .padding(start = 12.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            YouTubeBrandLogo(
                                modifier = if (showTopSearchPill) Modifier else Modifier.weight(1f),
                                accentHex = settings.accent,
                                compact = !isTablet || cfg.screenWidthDp < 600
                            )
                            if (showTopSearchPill) {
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
                                            .heightIn(min = 42.dp)
                                            .clip(RoundedCornerShape(24.dp))
                                            .testTag("top_search_btn")
                                            .clickable { searchOpen = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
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
                                Spacer(Modifier.width(4.dp))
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
                            if (!showTopSearchPill) {
                                IconButton(
                                    onClick = { searchOpen = true },
                                    modifier = Modifier.testTag("top_search_btn")
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = tr("topbar.search_placeholder"))
                                }
                            }
                            if (isTablet && cfg.screenWidthDp >= 560) {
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
                            }
                            IconButton(
                                onClick = { showAccountQuickSheet = true },
                                modifier = Modifier.testTag("top_account_btn")
                            ) {
                                val acc = authStatus.account
                                if (authStatus.signedIn && acc != null) {
                                    ChannelAvatar(name = acc.name, avatarUrl = acc.avatar, size = 26.dp)
                                } else {
                                    Icon(
                                        Icons.Default.AccountCircle,
                                        contentDescription = tr("mobile.account"),
                                        tint = if (authStatus.webConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                                    )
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
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useNavRail) {
                        val railItems = buildList {
                            add(Triple(0, Icons.Default.Home to Icons.Outlined.Home, tr("nav.home")))
                            if (!settings.hideShorts) {
                                add(Triple(1, Icons.Default.PlayCircle to Icons.Outlined.PlayCircle, tr("nav.shorts")))
                            }
                            add(Triple(2, Icons.Default.Subscriptions to Icons.Outlined.Subscriptions, tr("nav.subscriptions")))
                            add(Triple(3, Icons.Default.Download to Icons.Outlined.Download, tr("nav.downloads")))
                            add(Triple(4, Icons.Default.AccountCircle to Icons.Outlined.AccountCircle, tr("nav.you")))
                        }
                        val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
                        val accent = MaterialTheme.colorScheme.primary
                        val onAccent = MaterialTheme.colorScheme.onPrimary
                        val railBorder = if (isDarkSurface) {
                            Brush.verticalGradient(
                                colors = listOf(
                                    accent,
                                    Color(0xFF38BDF8),
                                    Color(0xFF3B82F6),
                                    Color(0xFF9333EA),
                                    Color(0xFF38BDF8)
                                )
                            )
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.outlineVariant,
                                    accent.copy(alpha = 0.35f),
                                    MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                        val railContainerColor = if (isDarkSurface) {
                            Color(0xFF0D111A)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .then(if (navIndex == 1) Modifier.statusBarsPadding() else Modifier)
                                .navigationBarsPadding()
                                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 10.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Surface(
                                shape = RoundedCornerShape(28.dp),
                                color = railContainerColor,
                                tonalElevation = 0.dp,
                                shadowElevation = if (isDarkSurface) 12.dp else 4.dp,
                                border = BorderStroke(if (isDarkSurface) 1.25.dp else 1.dp, railBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .width(78.dp)
                                        .verticalScroll(rememberScrollState())
                                        .padding(vertical = 10.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    railItems.forEach { (idx, icons, lbl) ->
                                        val sel = navIndex == idx
                                        val iconColor = if (sel) {
                                            onAccent
                                        } else if (isDarkSurface) {
                                            Color(0xFFE2E8F0)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                        val textColor = if (sel) {
                                            if (isDarkSurface) Color.White else accent
                                        } else if (isDarkSurface) {
                                            Color(0xB8CBD5E1)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(18.dp))
                                                .clickable {
                                                    if (idx == 0 && navIndex == 0) homeScrollTopSeq++ else navIndex = idx
                                                }
                                                .padding(vertical = 4.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .width(56.dp)
                                                    .height(32.dp)
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(if (sel) accent else Color.Transparent)
                                            ) {
                                                if (idx == 3 && activeDownloadCount > 0) {
                                                    BadgedBox(
                                                        badge = {
                                                            Badge {
                                                                Text(if (activeDownloadCount > 99) "99+" else activeDownloadCount.toString())
                                                            }
                                                        }
                                                    ) {
                                                        Icon(
                                                            imageVector = if (sel) icons.first else icons.second,
                                                            contentDescription = lbl,
                                                            tint = iconColor,
                                                            modifier = Modifier.size(22.dp)
                                                        )
                                                    }
                                                } else {
                                                    Icon(
                                                        imageVector = if (sel) icons.first else icons.second,
                                                        contentDescription = lbl,
                                                        tint = iconColor,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = lbl,
                                                fontSize = 10.sp,
                                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                                color = textColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Crossfade(
                            targetState = navIndex,
                            animationSpec = tween(durationMillis = if (reduceMotion) 0 else 160),
                            label = "mainTabCrossfade"
                        ) { targetIdx ->
                            tabStateHolder.SaveableStateProvider("main_tab_$targetIdx") {
                                when (targetIdx) {
                    0 -> HomeScreen(
                        categories = activeCategories,
                        selectedTab = homeSelectedTab,
                        onSelectTab = { homeSelectedTab = it },
                        onCategoriesUpdated = { latestCats ->
                            if (latestCats.isNotEmpty()) activeCategories = latestCats
                        },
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
                        } else null,
                        hideViewCounts = settings.hideViewCounts,
                        hideShorts = settings.hideShorts,
                        showContinueWatching = !settings.incognito && settings.showContinueWatching,
                        refreshEpoch = feedEpoch,
                        progressRevision = playerController.progressRevision,
                        scrollToTopSeq = homeScrollTopSeq,
                        reducedMotion = reduceMotion,
                        isTabletMode = isTablet,
                        tabletGridColumns = tabletConfig.gridColumns
                    )
                    1 -> ShortsScreen(
                        controller = playerController,
                        settings = settings,
                        tr = tr,
                        cachedShorts = shortsItemsCache.takeIf { it.isNotEmpty() },
                        cachedCont = shortsContCache,
                        initialPage = shortsPageIdx,
                        onUpdateShortsCache = { items, cont ->
                            shortsItemsCache = items
                            shortsContCache = cont
                        },
                        onPageChanged = { shortsPageIdx = it },
                        onOpenFullPlayer = { openVideo(it) },
                        onDownloadVideo = { downloadTargetVideo = it },
                        onShareVideo = { shareVideoLink(context, it.id, it.title) },
                        onOpenChannel = openChannel,
                        onSubscriptionChanged = { subsLoadedOnce = false },
                        onPatchSettings = onPatchSettings,
                        bottomOverlayPadding = if (useNavRail) 0.dp else 68.dp,
                        isVisible = !watchOpen && !subScreenOpen && navIndex == 1,
                        refreshEpoch = feedEpoch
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
                        } else null,
                        hideViewCounts = settings.hideViewCounts,
                        hideShorts = settings.hideShorts,
                        refreshEpoch = feedEpoch,
                        progressRevision = playerController.progressRevision,
                        onPlayQueue = playQueue,
                        isTabletMode = isTablet,
                        tabletGridColumns = tabletConfig.gridColumns
                    )
                    3 -> DownloadsScreen(
                        downloadManager = downloadManager,
                        tr = tr,
                        onPlayOffline = { item ->
                            if (playerController.playOffline(item)) {
                                onWatchOpenChange(true)
                            } else {
                                notifyUser(playerController.error ?: "Downloaded file not found on device")
                            }
                        },
                        onPlayOfflineQueue = { items, startIdx, shuffle ->
                            if (playerController.playOfflineQueue(items, startIdx, shuffle)) {
                                onWatchOpenChange(true)
                            } else {
                                notifyUser("No playable offline files found on device")
                            }
                        },
                        onOpenMusicGallery = { musicGalleryOpen = true },
                        onNotify = notifyUser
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
                        } else null,
                        hideViewCounts = settings.hideViewCounts,
                        authStatus = authStatus,
                        accountPlaylists = accountPlaylists,
                        onOpenAccount = { showAccountQuickSheet = true },
                        refreshEpoch = libraryEpoch,
                        progressRevision = playerController.progressRevision
                    )
                }
                }
                }
                }
                }
            }
        }
    }

    if (hasFloatingBottomBar) {
        val navItems = buildList {
            add(NavTabEntry(0, Icons.Default.Home, Icons.Outlined.Home, tr("nav.home"), 0))
            if (!settings.hideShorts) {
                add(NavTabEntry(1, Icons.Default.PlayCircle, Icons.Outlined.PlayCircle, tr("nav.shorts"), 0))
            }
            add(NavTabEntry(2, Icons.Default.Subscriptions, Icons.Outlined.Subscriptions, tr("nav.subscriptions"), 0))
            add(NavTabEntry(3, Icons.Default.Download, Icons.Outlined.Download, tr("nav.downloads"), activeDownloadCount))
            add(NavTabEntry(4, Icons.Default.AccountCircle, Icons.Outlined.AccountCircle, tr("nav.you"), 0))
        }
        val activeDisplayTab = if (searchOpen) -1 else navIndex
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            FloatingGlassBottomNav(
                items = navItems,
                selectedTabIndex = activeDisplayTab,
                maxWidthDp = if (isTablet) 580.dp else 440.dp,
                forceDark = false,
                onSelectTab = { idx ->
                    val wasSearch = searchOpen
                    if (wasSearch) {
                        searchOpen = false
                        searchResultsVisible = false
                    }
                    if (!wasSearch && idx == 0 && navIndex == 0) {
                        homeScrollTopSeq++
                    } else {
                        navIndex = idx
                    }
                }
            )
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
            useNavRail = useNavRail,
            tabletPipWidthDp = TabletUiPrefs.resolveTabletPipWidthDp(tabletConfig).dp,
            inMainTabsShell = inMainTabsShell,
            hasFloatingBottomBar = hasFloatingBottomBar,
            reduceMotion = reduceMotion,
            tr = tr,
            onOpenWatch = { onWatchOpenChange(true) },
            onOpenMusicGallery = { musicGalleryOpen = true },
            onOpenRemote = { showRemoteControlSheet = true },
            modifier = Modifier.fillMaxSize()
        )
    }
    val baseBarClearance = if (hasFloatingBottomBar) 76.dp else 12.dp
    val overlayClearance = when {
        !miniVisible -> 0.dp
        activeMini != null -> (if (isTablet) 232.dp else 128.dp) + if (remoteController.isConnected) 56.dp else 0.dp
        activeMusicMini != null -> 76.dp + if (remoteController.isConnected) 56.dp else 0.dp
        remoteController.isConnected -> 60.dp
        else -> 0.dp
    }
    val snackBottom = baseBarClearance + overlayClearance
    val online by Connectivity.online.collectAsState()
    OfflineBanner(
        online = online,
        onRetry = refreshAuthAndFeed,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp)
            .padding(bottom = snackBottom + 4.dp)
    )
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .padding(bottom = snackBottom)
    )
    if (watchOpen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Empty pointerInput isolates hit-testing from the background Scaffold without
                // consuming child pointer changes on high-refresh-rate touchscreens (e.g. 240Hz S22 Ultra).
                .pointerInput(Unit) {}
        ) {
            // Registered above the screens underneath, so their own Back handlers
            // (e.g. an open in-page search) don't run while the player covers them
            BackHandler {
                if (isFullscreen) onSetFullscreen(false) else onWatchOpenChange(false)
            }
            WatchScreen(
                controller = playerController,
                downloadManager = downloadManager,
                settings = settings,
                tabletConfig = tabletConfig,
                isInPip = isInPip,
                isFullscreen = isFullscreen,
                tr = tr,
                signedIn = authStatus.signedIn,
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
        }
    }
    }
    }

    downloadTargetVideo?.let { vid ->
        DownloadQualitySheet(
            video = vid,
            defaultQuality = settings.defaultQuality,
            tr = tr,
            onDismiss = { downloadTargetVideo = null },
            onStartDownload = { quality, audioOnly, audioFormat ->
                downloadManager.startDownload(vid, quality, audioOnly, audioFormat)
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
    val castFromPhone: (VideoItem, Double) -> Unit = { v, secs ->
        remoteController.castVideo(v, secs)
        if (playerController.isPlaying) playerController.pause()
    }

    if (showCastConnectSheet) {
        val currentPhonePosSecs = playerController.positionMs / 1000.0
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
        val currentPhonePosSecs = playerController.positionMs / 1000.0
        DesktopRemoteControlSheet(
            remoteController = remoteController,
            currentPhoneVideo = currentPhoneVideo,
            currentPhonePosSecs = currentPhonePosSecs,
            tr = tr,
            onCastPhoneVideo = castFromPhone,
            onDismiss = { showRemoteControlSheet = false }
        )
    }

    if (showAccountQuickSheet) {
        AccountQuickSheet(
            authStatus = authStatus,
            syncing = authSyncing,
            tr = tr,
            onDismiss = { showAccountQuickSheet = false },
            onSignInGoogle = { showGoogleLoginDialog = true },
            onSyncNow = triggerAccountSync,
            onSignOutGoogle = {
                showAccountQuickSheet = false
                triggerSignOutGoogle()
            },
            onConnectWeb = { showWebHistorySheet = true },
            onDisconnectWeb = triggerDisconnectWeb,
            languages = languages,
            currentLang = settings.uiLanguage,
            onSwitchLanguage = onSwitchLanguage,
            onOpenSettings = { settingsOpen = true }
        )
    }

    if (showGoogleLoginDialog) {
        GoogleDeviceLoginDialog(
            tr = tr,
            onDismiss = { showGoogleLoginDialog = false },
            onSignedIn = { st ->
                showGoogleLoginDialog = false
                authStatus = st
                refreshAuthAndFeed()
                scope.launch {
                    WeTubeRepository.authMyPlaylists().onSuccess { accountPlaylists = it }
                }
                val name = st.account?.name?.ifBlank { null }
                if (name != null) notifyUser("${tr("mobile.connected_as")} $name")
            }
        )
    }

    if (showWebHistorySheet) {
        WebWatchHistoryLoginSheet(
            tr = tr,
            onDismiss = { showWebHistorySheet = false },
            onConnected = { name ->
                showWebHistorySheet = false
                scope.launch {
                    WeTubeRepository.getAuthStatus().onSuccess { authStatus = it }
                }
                refreshAuthAndFeed()
                notifyUser("${tr("mobile.connected_as")} $name")
            }
        )
    }

    if (appUpdater.showUpdateDialog && appUpdater.gateRelease == null) {
        val updState = appUpdater.status
        val release = when (updState) {
            is AndroidUpdateStatus.Available -> updState.release
            is AndroidUpdateStatus.Downloading -> updState.release
            is AndroidUpdateStatus.ReadyToInstall -> updState.release
            is AndroidUpdateStatus.Error -> updState.release
            else -> null
        }
        val progress = (updState as? AndroidUpdateStatus.Downloading)?.progress
        val updateErr = (updState as? AndroidUpdateStatus.Error)?.message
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
                        if (!updateErr.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    updateErr,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        if (progress != null) {
                            UpdateDownloadPanel(appUpdater, tr)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = progress == null,
                        onClick = {
                            if (updState is AndroidUpdateStatus.ReadyToInstall) {
                                appUpdater.retryPendingInstall()
                            } else {
                                appUpdater.downloadAndInstall(release)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            when {
                                updState is AndroidUpdateStatus.ReadyToInstall -> tr("mobile.install")
                                updateErr != null -> tr("common.retry")
                                else -> tr("mobile.update_now")
                            }
                        )
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (updateErr != null) {
                            TextButton(onClick = { appUpdater.openReleasesPage() }) {
                                Text(tr("mobile.releases_page"))
                            }
                        } else {
                            TextButton(
                                enabled = progress == null,
                                onClick = { appUpdater.skipVersion(release.tag) }
                            ) {
                                Text(tr("mobile.skip_version"))
                            }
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

    if (gateRelease != null) {
        UpdateRequiredScreen(
            release = gateRelease,
            updater = appUpdater,
            installedVersion = appUpdater.effectiveVersion(settings.version),
            tr = tr
        )
    }
}

internal fun stripNonChangelogSections(raw: String): String {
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
internal fun ReleaseNotesContent(markdown: String) {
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

@Composable
private fun MiniPlayerProgressBar(
    controller: PlayerController,
    height: Dp,
    trackColor: Color
) {
    val frac = if (controller.durationMs > 0L) {
        (controller.positionMs.toFloat() / controller.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(frac)
                .height(height)
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PersistentMiniPlayerOverlay(
    playerController: PlayerController,
    remoteController: RemoteController,
    isTablet: Boolean,
    useNavRail: Boolean,
    tabletPipWidthDp: Dp,
    inMainTabsShell: Boolean,
    hasFloatingBottomBar: Boolean,
    reduceMotion: Boolean,
    tr: (String) -> String,
    onOpenWatch: () -> Unit,
    onOpenMusicGallery: () -> Unit,
    onOpenRemote: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = playerController.activeBundle
    val activeMusic = playerController.activeMusicTrack
    val density = LocalDensity.current
    val bottomClearance = if (hasFloatingBottomBar) 74.dp else 10.dp
    val remoteOffsetDp = if (remoteController.isConnected) 62.dp else 0.dp
    val vertSwipeThresholdPx = with(density) { 48.dp.toPx() }
    val horizDismissPx = with(density) { 112.dp.toPx() }
    val railPx = if (useNavRail && inMainTabsShell) with(density) { 96.dp.toPx() } else 0f
    val pipWidthDp = if (isTablet) tabletPipWidthDp else 192.dp
    val pipVideoHeightDp = if (isTablet) (pipWidthDp * 9f / 16f) else 108.dp
    val horizPadDp = if (isTablet) 16.dp else 8.dp
    val pipWidthPx = with(density) { pipWidthDp.toPx() }
    val edgePeekPx = with(density) { 28.dp.toPx() }
    val horizPadPx = with(density) { horizPadDp.toPx() }
    val pipDismissDownPx = with(density) { 64.dp.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
            .padding(
                start = horizPadDp,
                end = horizPadDp,
                bottom = bottomClearance
            ),
        contentAlignment = Alignment.BottomEnd
    ) {
        val maxLeftDragPx = with(density) { (maxWidth - pipWidthDp).toPx() }.let { (it - railPx).coerceAtLeast(60f) }
        val tuckRightX = (pipWidthPx - edgePeekPx) + horizPadPx
        val canTuckLeft = railPx <= 0f
        // Flush positions: the container is inset by horizPad, so cancel it to let the card touch the screen edge.
        val flushRightX = horizPadPx
        val flushLeftX = -maxLeftDragPx - horizPadPx
        val minDragX = if (canTuckLeft) {
            -maxLeftDragPx - (pipWidthPx - edgePeekPx) - horizPadPx
        } else {
            flushLeftX
        }
        val tuckLeftX = if (canTuckLeft) minDragX else flushLeftX
        val maxUpDragPx = with(density) {
            val barExtra = if (isTablet) 66.dp else 0.dp
            (maxHeight - pipVideoHeightDp - barExtra - remoteOffsetDp - 24.dp).toPx().coerceAtLeast(80f)
        }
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
                    IconButton(onClick = { remoteController.togglePause() }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            if (rState?.isPlaying == true) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = tr("mobile.play_pause"),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (active == null && activeMusic != null) {
            var dragDx by remember { mutableFloatStateOf(0f) }
            var dragDy by remember { mutableFloatStateOf(0f) }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 10.dp,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .padding(bottom = remoteOffsetDp)
                    .offset { IntOffset(dragDx.roundToInt(), dragDy.roundToInt()) }
                    .then(if (isTablet) Modifier.width(336.dp) else Modifier.fillMaxWidth())
                    .clip(RoundedCornerShape(14.dp))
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
                            IconButton(onClick = { playerController.playLocalMusicPrevious() }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = tr("mobile.previous"), modifier = Modifier.size(20.dp))
                            }
                        }
                        IconButton(onClick = { playerController.togglePlayPause() }, modifier = Modifier.size(48.dp)) {
                            Icon(if (playerController.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = tr("mobile.play_pause"))
                        }
                        if (playerController.musicQueue.size > 1) {
                            IconButton(onClick = { playerController.playLocalMusicNext() }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.SkipNext, contentDescription = tr("mobile.next"), modifier = Modifier.size(20.dp))
                            }
                        }
                        IconButton(onClick = { playerController.stopAndClear() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(18.dp))
                        }
                    }
                    MiniPlayerProgressBar(
                        controller = playerController,
                        height = 2.5.dp,
                        trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    )
                }
            }
        } else if (active != null) {
            val pipScope = rememberCoroutineScope()
            val pipX = remember { Animatable(0f) }
            val pipY = remember { Animatable(0f) }
            var tuckedSide by remember { mutableIntStateOf(0) }
            LaunchedEffect(maxLeftDragPx, maxUpDragPx, railPx, canTuckLeft) {
                if (!canTuckLeft && tuckedSide < 0) tuckedSide = 0
                val clampedX = pipX.value.coerceIn(minDragX, tuckRightX)
                val clampedY = pipY.value.coerceIn(-maxUpDragPx, 0f)
                if (clampedX != pipX.value) pipX.snapTo(clampedX)
                if (clampedY != pipY.value) pipY.snapTo(clampedY)
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(if (isTablet) 16.dp else 14.dp),
                shadowElevation = 14.dp,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .padding(bottom = remoteOffsetDp)
                    .offset { IntOffset(pipX.value.roundToInt(), pipY.value.roundToInt()) }
                    .width(pipWidthDp)
                    .clip(RoundedCornerShape(if (isTablet) 16.dp else 14.dp))
                    .pointerInput(active.video.id, maxLeftDragPx, maxUpDragPx, minDragX, tuckRightX, canTuckLeft) {
                        detectDragGestures(
                            onDrag = { change, amount ->
                                change.consume()
                                pipScope.launch {
                                    pipX.snapTo((pipX.value + amount.x).coerceIn(minDragX, tuckRightX))
                                    pipY.snapTo((pipY.value + amount.y).coerceIn(-maxUpDragPx, pipDismissDownPx * 1.4f))
                                }
                            },
                            onDragEnd = {
                                pipScope.launch {
                                    if (pipY.value > pipDismissDownPx && tuckedSide == 0) {
                                        playerController.stopAndClear()
                                        pipX.snapTo(0f)
                                        pipY.snapTo(0f)
                                    } else if (pipX.value > pipWidthPx * 0.36f) {
                                        tuckedSide = 1
                                        val snapY = if (pipY.value < -maxUpDragPx * 0.5f) -maxUpDragPx else 0f
                                        if (reduceMotion) {
                                            launch { pipX.snapTo(tuckRightX) }
                                            launch { pipY.snapTo(snapY) }
                                        } else {
                                            launch { pipX.animateTo(tuckRightX, spring(stiffness = Spring.StiffnessMediumLow)) }
                                            launch { pipY.animateTo(snapY, spring(stiffness = Spring.StiffnessMediumLow)) }
                                        }
                                    } else if (canTuckLeft && pipX.value < -maxLeftDragPx - pipWidthPx * 0.36f) {
                                        tuckedSide = -1
                                        val snapY = if (pipY.value < -maxUpDragPx * 0.5f) -maxUpDragPx else 0f
                                        if (reduceMotion) {
                                            launch { pipX.snapTo(tuckLeftX) }
                                            launch { pipY.snapTo(snapY) }
                                        } else {
                                            launch { pipX.animateTo(tuckLeftX, spring(stiffness = Spring.StiffnessMediumLow)) }
                                            launch { pipY.animateTo(snapY, spring(stiffness = Spring.StiffnessMediumLow)) }
                                        }
                                    } else {
                                        tuckedSide = 0
                                        val snapX = if (pipX.value < -maxLeftDragPx * 0.5f) flushLeftX else flushRightX
                                        val snapY = if (pipY.value < -maxUpDragPx * 0.5f) -maxUpDragPx else 0f
                                        if (reduceMotion) {
                                            launch { pipX.snapTo(snapX) }
                                            launch { pipY.snapTo(snapY) }
                                        } else {
                                            launch { pipX.animateTo(snapX, spring(stiffness = Spring.StiffnessMediumLow)) }
                                            launch { pipY.animateTo(snapY, spring(stiffness = Spring.StiffnessMediumLow)) }
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                pipScope.launch {
                                    val targetX = when (tuckedSide) {
                                        1 -> tuckRightX
                                        -1 -> tuckLeftX
                                        else -> if (pipX.value < -maxLeftDragPx * 0.5f) flushLeftX else flushRightX
                                    }
                                    val targetY = if (pipY.value < -maxUpDragPx * 0.5f) -maxUpDragPx else 0f
                                    if (reduceMotion) {
                                        launch { pipX.snapTo(targetX) }
                                        launch { pipY.snapTo(targetY) }
                                    } else {
                                        launch { pipX.animateTo(targetX) }
                                        launch { pipY.animateTo(targetY) }
                                    }
                                }
                            }
                        )
                    }
                    .clickable {
                        if (tuckedSide != 0) {
                            val returnX = if (tuckedSide < 0) flushLeftX else flushRightX
                            tuckedSide = 0
                            pipScope.launch {
                                if (reduceMotion) {
                                    pipX.snapTo(returnX)
                                } else {
                                    pipX.animateTo(returnX, spring(stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                        } else {
                            onOpenWatch()
                        }
                    }
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(pipVideoHeightDp)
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
                                        isClickable = false
                                        isFocusable = false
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
                        if (playerController.audioOnly) {
                            val miniPhase = if (playerController.isPlaying) {
                                val trAnim = rememberInfiniteTransition(label = "miniSpec")
                                val ph by trAnim.animateFloat(
                                    initialValue = 0f,
                                    targetValue = (2.0 * kotlin.math.PI).toFloat(),
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(durationMillis = 1400, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "miniSpecPhase"
                                )
                                ph
                            } else {
                                0.5f
                            }
                            val miniAccent = MaterialTheme.colorScheme.primary
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0x99060912), Color(0xCC0A1020), Color(0xE005070E))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Surface(
                                        color = Color(0xCC0E1629),
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, miniAccent.copy(alpha = 0.78f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Headphones,
                                            contentDescription = tr("player.audio_only"),
                                            tint = Color.White,
                                            modifier = Modifier.padding(6.dp).size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Canvas(modifier = Modifier.width(46.dp).height(12.dp)) {
                                        val bars = 7
                                        val slot = size.width / bars.toFloat()
                                        val bw = (slot * 0.55f).coerceAtLeast(2.dp.toPx())
                                        val gap = (slot - bw) * 0.5f
                                        val cr = CornerRadius(bw * 0.5f, bw * 0.5f)
                                        for (i in 0 until bars) {
                                            val amp = if (playerController.isPlaying) {
                                                val w = 0.5f + 0.5f * kotlin.math.sin(miniPhase * 2f + i * 0.75f)
                                                (0.25f + 0.75f * w).coerceIn(0.2f, 1f)
                                            } else {
                                                0.25f
                                            }
                                            val bh = size.height * amp
                                            drawRoundRect(
                                                color = if (i % 2 == 0) Color(0xFF38BDF8) else miniAccent,
                                                topLeft = Offset(i * slot + gap, size.height - bh),
                                                size = Size(bw, bh),
                                                cornerRadius = cr
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (tuckedSide == 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .size(48.dp)
                                    .clickable { playerController.togglePlayPause() },
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    color = Color(0x99000000),
                                    shape = CircleShape,
                                    modifier = Modifier.size(if (isTablet) 36.dp else 30.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            if (playerController.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = tr("mobile.play_pause"),
                                            tint = Color.White,
                                            modifier = Modifier.size(if (isTablet) 20.dp else 18.dp)
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(48.dp)
                                    .clickable { playerController.stopAndClear() },
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    color = Color(0x99000000),
                                    shape = CircleShape,
                                    modifier = Modifier.size(if (isTablet) 36.dp else 30.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = tr("common.cancel"),
                                            tint = Color.White,
                                            modifier = Modifier.size(if (isTablet) 18.dp else 16.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (tuckedSide != 0) {
                            Box(
                                modifier = Modifier
                                    .align(if (tuckedSide > 0) Alignment.CenterStart else Alignment.CenterEnd)
                                    .padding(horizontal = 6.dp)
                                    .size(width = 4.dp, height = 36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.85f))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                        ) {
                            MiniPlayerProgressBar(
                                controller = playerController,
                                height = 3.dp,
                                trackColor = Color(0x55FFFFFF)
                            )
                        }
                    }
                    if (isTablet) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(active.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(active.channelName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (playerController.queueIndex > 0) {
                                IconButton(onClick = { playerController.playPrevious() }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = tr("mobile.previous"), modifier = Modifier.size(18.dp))
                                }
                            }
                            if (playerController.queue.size > 1 || active.related.isNotEmpty()) {
                                IconButton(onClick = { playerController.playNext() }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.SkipNext, contentDescription = tr("mobile.next"), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class NavTabEntry(
    val index: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val label: String,
    val badgeCount: Int = 0
)

@Composable
private fun FloatingGlassBottomNav(
    items: List<NavTabEntry>,
    selectedTabIndex: Int,
    maxWidthDp: Dp,
    forceDark: Boolean = false,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDarkSurface = forceDark || MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val lightContainer = MaterialTheme.colorScheme.surfaceContainerHigh
    val lightOutline = MaterialTheme.colorScheme.outlineVariant
    val capsuleShape = RoundedCornerShape(28.dp)
    val selectedPos = items.indexOfFirst { it.index == selectedTabIndex }
    val activeFraction = if (selectedPos >= 0 && items.isNotEmpty()) {
        (selectedPos + 0.5f) / items.size.toFloat()
    } else {
        0.5f
    }
    Box(
        modifier = modifier
            .widthIn(max = maxWidthDp)
            .fillMaxWidth()
            .drawBehind {
                val corner = 28.dp.toPx()
                if (selectedPos >= 0) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = if (isDarkSurface) 0.34f else 0.16f), Color.Transparent),
                            center = Offset(size.width * activeFraction, size.height * 0.90f),
                            radius = size.height * 1.45f
                        ),
                        center = Offset(size.width * activeFraction, size.height * 0.90f),
                        radius = size.height * 1.45f
                    )
                }
                drawRoundRect(
                    color = if (isDarkSurface) Color(0x3D1D4ED8) else Color(0x14000000),
                    topLeft = Offset(0f, 3.dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(corner, corner)
                )
            }
            .clip(capsuleShape)
            .background(
                brush = if (isDarkSurface) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xE8171C2B),
                            Color(0xF50B0D14),
                            Color(0xFA07090F)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            lightContainer.copy(alpha = 0.97f),
                            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.98f)
                        )
                    )
                }
            )
            .drawBehind {
                if (selectedPos >= 0) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = if (isDarkSurface) 0.30f else 0.14f), Color.Transparent),
                            center = Offset(size.width * activeFraction, size.height * 0.48f),
                            radius = size.height * 1.1f
                        ),
                        center = Offset(size.width * activeFraction, size.height * 0.48f),
                        radius = size.height * 1.1f
                    )
                }
            }
            .border(
                width = if (isDarkSurface) 1.35.dp else 1.dp,
                brush = if (isDarkSurface) {
                    Brush.horizontalGradient(
                        colors = listOf(
                            accent,
                            Color(0xFF38BDF8),
                            Color(0xFF3B82F6),
                            Color(0xFFA855F7),
                            Color(0xFF38BDF8)
                        )
                    )
                } else {
                    Brush.horizontalGradient(
                        colors = listOf(
                            lightOutline,
                            accent.copy(alpha = 0.35f),
                            lightOutline
                        )
                    )
                },
                shape = capsuleShape
            )
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        if (isDarkSurface) {
                            listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.28f),
                                Color(0xFF7DD3FC).copy(alpha = 0.45f),
                                Color.Transparent
                            )
                        } else {
                            listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.7f),
                                Color.Transparent
                            )
                        }
                    )
                )
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { pos, entry ->
                if (pos > 0) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(26.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        if (isDarkSurface) Color.White.copy(alpha = 0.14f) else lightOutline.copy(alpha = 0.55f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
                YouTubeNavItem(
                    selected = entry.index == selectedTabIndex,
                    selectedIcon = entry.selectedIcon,
                    unselectedIcon = entry.unselectedIcon,
                    label = entry.label,
                    isDarkSurface = isDarkSurface,
                    accent = accent,
                    onAccent = onAccent,
                    onClick = { onSelectTab(entry.index) },
                    modifier = Modifier.weight(1f),
                    badgeCount = entry.badgeCount
                )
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
    isDarkSurface: Boolean,
    accent: Color,
    onAccent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0
) {
    val pillShape = RoundedCornerShape(14.dp)
    val fx = LocalUiFx.current
    val haptic = rememberFxHaptic()
    var bounceTarget by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(selected) { bounceTarget = if (selected && fx.motion && fx.navBounce) 1.18f else 1f }
    val iconBounce by animateFloatAsState(
        targetValue = bounceTarget,
        animationSpec = spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMedium),
        finishedListener = { if (bounceTarget != 1f) bounceTarget = 1f },
        label = "navIconBounce"
    )
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(20.dp))
            .semantics {
                role = Role.Tab
                this.selected = selected
            }
            .clickable(onClick = {
                if (!selected) haptic(FxHaptic.Tick)
                onClick()
            }),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(top = 2.dp, bottom = 5.dp, start = 1.dp, end = 1.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            val pillBox = @Composable {
                Box(
                    modifier = Modifier
                        .widthIn(min = 46.dp)
                        .height(26.dp)
                        .then(
                            if (selected) {
                                Modifier
                                    .drawBehind {
                                        drawCircle(
                                            brush = Brush.radialGradient(
                                                listOf(accent.copy(alpha = 0.44f), Color.Transparent)
                                            ),
                                            radius = size.maxDimension * 0.72f
                                        )
                                    }
                                    .clip(pillShape)
                                    .background(accent)
                                    .border(
                                        width = 0.8.dp,
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                onAccent.copy(alpha = 0.35f),
                                                accent.copy(alpha = 0.25f)
                                            )
                                        ),
                                        shape = pillShape
                                    )
                            } else {
                                Modifier.clip(pillShape)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selected) selectedIcon else unselectedIcon,
                        contentDescription = label,
                        tint = if (selected) {
                            onAccent
                        } else if (isDarkSurface) {
                            Color(0xFFE2E8F0)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer { scaleX = iconBounce; scaleY = iconBounce }
                    )
                }
            }
            if (badgeCount > 0) {
                BadgedBox(
                    badge = {
                        Badge {
                            Text(if (badgeCount > 99) "99+" else badgeCount.toString())
                        }
                    }
                ) {
                    pillBox()
                }
            } else {
                pillBox()
            }
            Spacer(Modifier.height(1.dp))
            Text(
                text = label,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                letterSpacing = (-0.25).sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    selected && isDarkSurface -> Color.White
                    selected -> accent
                    isDarkSurface -> Color(0xB8CBD5E1)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .width(28.dp)
                    .height(2.5.dp)
                    .drawBehind {
                        drawRoundRect(
                            color = accent.copy(alpha = 0.65f),
                            topLeft = Offset(-3.dp.toPx(), -1.dp.toPx()),
                            size = size.copy(
                                width = size.width + 6.dp.toPx(),
                                height = size.height + 2.dp.toPx()
                            ),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                        )
                    }
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                accent,
                                onAccent.copy(alpha = 0.72f),
                                accent
                            )
                        )
                    )
            )
        }
    }
}
