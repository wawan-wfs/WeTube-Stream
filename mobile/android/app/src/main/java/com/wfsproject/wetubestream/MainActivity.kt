package com.wfsproject.wetubestream

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.wfsproject.wetubestream.core.AppSettings
import com.wfsproject.wetubestream.core.CategoryDto
import com.wfsproject.wetubestream.core.LanguageOption
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.remote.RemoteController
import com.wfsproject.wetubestream.ui.WeTubeApp
import com.wfsproject.wetubestream.ui.components.WeTubeLogoMark
import com.wfsproject.wetubestream.ui.theme.WeTubeTheme
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.put
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var playerController: PlayerController
    private lateinit var downloadManager: DownloadManager
    private lateinit var remoteController: RemoteController
    private var watchOpenState by mutableStateOf(false)
    private var inPipState by mutableStateOf(false)
    private var fullscreenState by mutableStateOf(false)
    private var shortsActiveState by mutableStateOf(false)
    private var backgroundPlayEnabled by mutableStateOf(true)
    private var coreReadyState by mutableStateOf(false)
    private var pendingDeepLinkVideoId: String? = null
    private var routeEventState by mutableStateOf<String?>(null)
    private var playerSourceRect: android.graphics.Rect? = null
    private var pendingSessionRestore = false
    private var keepPlayingInBackground = false

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_CONTROL) return
            when (intent.getStringExtra(EXTRA_PIP_CMD)) {
                "toggle" -> playerController.togglePlayPause()
                "prev" -> playerController.playPrevious()
                "next" -> playerController.playNext()
                "audio" -> playerController.toggleAudioOnly()
                "background" -> {
                    playInBackgroundFromPip()
                    return
                }
            }
            updatePipParams()
        }
    }

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val app = application as WeTubeApplication
        playerController = app.playerController
        downloadManager = app.downloadManager
        remoteController = app.remoteController
        if (savedInstanceState != null && savedInstanceState.getBoolean("watch_open", false)) {
            if (playerController.activeBundle != null) {
                watchOpenState = true
                if (savedInstanceState.getBoolean("fullscreen", false)) {
                    setFullscreen(true)
                }
            } else if (playerController.lastRequestedVideoId == null) {
                // Process was killed while backgrounded: reload the last video paused once the core is ready.
                pendingSessionRestore = true
            }
        }
        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            IntentFilter(ACTION_PIP_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        handleIncomingIntent(intent)

        setContent {
            val scope = rememberCoroutineScope()
            var ready by remember { mutableStateOf(false) }
            var initError by remember { mutableStateOf<String?>(null) }
            var settings by remember { mutableStateOf(AppSettings()) }
            var strings by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
            var languages by remember { mutableStateOf<List<LanguageOption>>(emptyList()) }
            var categories by remember { mutableStateOf<List<CategoryDto>>(emptyList()) }
            val uiPrefs = remember { getSharedPreferences("wetube_bootstrap", MODE_PRIVATE) }
            var dynamicColor by remember { mutableStateOf(uiPrefs.getBoolean("dynamic_color", false)) }
            var tabletConfig by remember { mutableStateOf(TabletUiPrefs.load(uiPrefs)) }

            fun loadCore() {
                scope.launch {
                    initError = null
                    val settingsFileExisted = File(filesDir, "settings.json").exists()
                    val bootstrapPrefs = getSharedPreferences("wetube_bootstrap", MODE_PRIVATE)
                    val needDeviceLocale = !settingsFileExisted && !bootstrapPrefs.getBoolean("device_locale_applied", false)
                    WeTubeRepository.initCore(filesDir.absolutePath).fold(
                        onSuccess = { init ->
                            var resolvedSettings = init.settings
                            var resolvedStrings = init.i18n.strings
                            var resolvedLanguages = init.i18n.languages
                            if (needDeviceLocale) {
                                val loc = Locale.getDefault()
                                val rawLang = when (val l = loc.language.lowercase(Locale.ROOT)) {
                                    "in" -> "id"
                                    "he" -> "iw"
                                    "ji" -> "yi"
                                    else -> l
                                }
                                val rawCountry = loc.country.uppercase(Locale.ROOT)
                                val uiLang = when {
                                    rawLang == "zh" && resolvedLanguages.any { it.code == "zh" } -> "zh"
                                    resolvedLanguages.any { it.code == rawLang } -> rawLang
                                    else -> "en"
                                }
                                val localeOpts = WeTubeRepository.getLocaleOptions().getOrNull()
                                val matchedRegion = localeOpts?.regions
                                    ?.firstOrNull { it.code.equals(rawCountry, ignoreCase = true) }
                                    ?.code
                                    ?: when (rawLang) {
                                        "id" -> "ID"
                                        "ja" -> "JP"
                                        "ko" -> "KR"
                                        else -> "US"
                                    }
                                val matchedContentLang = localeOpts?.languages
                                    ?.firstOrNull { it.code.equals("$rawLang-$rawCountry", ignoreCase = true) }
                                    ?.code
                                    ?: localeOpts?.languages
                                        ?.firstOrNull { it.code.equals(rawLang, ignoreCase = true) }
                                        ?.code
                                    ?: if (rawLang == "zh") "zh-CN" else "en"

                                WeTubeRepository.updateSettingsPatch {
                                    put("ui_language", uiLang)
                                    put("region", matchedRegion)
                                    put("content_language", matchedContentLang)
                                }.onSuccess { updated ->
                                    resolvedSettings = updated
                                }
                                if (uiLang != init.settings.uiLanguage) {
                                    WeTubeRepository.getTranslations(uiLang).onSuccess { t ->
                                        resolvedStrings = t.strings
                                        resolvedLanguages = t.languages
                                    }
                                }
                            }
                            bootstrapPrefs.edit().putBoolean("device_locale_applied", true).apply()

                            settings = resolvedSettings
                            backgroundPlayEnabled = resolvedSettings.backgroundPlay
                            strings = resolvedStrings
                            languages = resolvedLanguages
                            categories = init.categories
                            ready = true
                            coreReadyState = true
                            val deepLinkVid = pendingDeepLinkVideoId
                            if (deepLinkVid != null) {
                                pendingDeepLinkVideoId = null
                                pendingSessionRestore = false
                                playerController.playVideo(deepLinkVid)
                                watchOpenState = true
                            } else if (pendingSessionRestore) {
                                pendingSessionRestore = false
                                if (playerController.restoreSessionSnapshot()) watchOpenState = true
                            }
                        },
                        onFailure = { e ->
                            initError = e.message ?: "Failed to initialize core"
                        }
                    )
                }
            }

            LaunchedEffect(Unit) {
                loadCore()
            }

            val cfg = androidx.compose.ui.platform.LocalConfiguration.current
            val isTabletLayout = TabletUiPrefs.resolveIsTablet(cfg.screenWidthDp, cfg.screenHeightDp, tabletConfig)
            val darkTheme = when (settings.theme) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            val darkStatus = darkTheme || fullscreenState || (watchOpenState && !isTabletLayout)
            val darkNav = darkTheme || fullscreenState
            LaunchedEffect(darkStatus, darkNav) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkStatus) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkNav) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }
            LaunchedEffect(fullscreenState, playerController.isPortraitVideo) {
                if (fullscreenState) {
                    requestedOrientation = if (playerController.isPortraitVideo) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }
                }
            }

            WeTubeTheme(
                themeMode = settings.theme,
                accentHex = settings.accent,
                oledBlack = settings.oledBlack,
                highContrast = settings.highContrast,
                dynamicColor = dynamicColor
            ) {
                if (!ready) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            WeTubeLogoMark(accentHex = 0xF0307EL, size = 64.dp)
                            if (initError != null) {
                                Text(
                                    text = initError!!,
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = { loadCore() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                ) {
                                    Text(strings["common.retry"] ?: "Retry")
                                }
                            } else {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp
                                )
                            }
                        }
                    }
                } else {
                    WeTubeApp(
                        settings = settings,
                        i18nMap = strings,
                        languages = languages,
                        categories = categories,
                        playerController = playerController,
                        downloadManager = downloadManager,
                        remoteController = remoteController,
                        appUpdater = app.appUpdater,
                        dynamicColor = dynamicColor,
                        onDynamicColorChange = { enabled ->
                            dynamicColor = enabled
                            uiPrefs.edit().putBoolean("dynamic_color", enabled).apply()
                        },
                        tabletConfig = tabletConfig,
                        onTabletConfigChange = { next ->
                            tabletConfig = next
                            TabletUiPrefs.save(uiPrefs, next)
                        },
                        watchOpen = watchOpenState,
                        onWatchOpenChange = { watchOpenState = it },
                        isInPip = inPipState,
                        isFullscreen = fullscreenState,
                        onSetFullscreen = { enable -> setFullscreen(enable) },
                        onEnterPip = { enterPipIfPossible() },
                        onPatchSettings = { block ->
                            scope.launch {
                                WeTubeRepository.updateSettingsPatch(block).onSuccess {
                                    settings = it
                                    backgroundPlayEnabled = it.backgroundPlay
                                }
                            }
                        },
                        onSettingsUpdated = {
                            settings = it
                            backgroundPlayEnabled = it.backgroundPlay
                        },
                        onSwitchLanguage = { code ->
                            scope.launch {
                                WeTubeRepository.updateSettingsPatch { put("ui_language", code) }.onSuccess {
                                    settings = it
                                    backgroundPlayEnabled = it.backgroundPlay
                                }
                                WeTubeRepository.getTranslations(code).onSuccess { t ->
                                    strings = t.strings
                                    languages = t.languages
                                }
                            }
                        },
                        onShortsActiveChange = { shortsActiveState = it },
                        initialRouteEvent = routeEventState,
                        onConsumeRouteEvent = { routeEventState = null },
                        onPlayerBoundsChanged = { rect ->
                            if (playerSourceRect != rect) {
                                playerSourceRect = rect
                                updatePipParams()
                            }
                        }
                    )
                    LaunchedEffect(
                        watchOpenState,
                        playerController.isPlaying,
                        playerController.isPortraitVideo,
                        playerController.audioOnly,
                        playerController.queueIndex,
                        playerController.queue.size,
                        playerController.activeBundle?.video?.id
                    ) {
                        updatePipParams()
                    }
                }
            }
        }
    }

    private fun setFullscreen(enable: Boolean) {
        fullscreenState = enable
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enable) {
            requestedOrientation = if (playerController.isPortraitVideo) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            watchOpenState &&
            playerController.isPlaying &&
            !playerController.audioOnly
        ) {
            enterPipIfPossible()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipState = isInPictureInPictureMode
        if (!isInPictureInPictureMode) {
            val dismissed = lifecycle.currentState == androidx.lifecycle.Lifecycle.State.CREATED
            if (dismissed && keepPlayingInBackground) {
                // "Play in background" action: leave audio running, drop the video track.
                if (!playerController.audioOnly) playerController.toggleAudioOnly()
            } else if (dismissed && !backgroundPlayEnabled) {
                playerController.pause()
            } else if (dismissed) {
                // PiP closed with X while background play is on: keep the sound, stop pulling video data.
                if (playerController.isPlaying && !playerController.audioOnly) playerController.toggleAudioOnly()
            } else if (fullscreenState) {
                setFullscreen(true)
            }
        }
    }

    private fun playInBackgroundFromPip() {
        keepPlayingInBackground = true
        if (!playerController.isPlaying) playerController.togglePlayPause()
        if (!playerController.audioOnly) playerController.toggleAudioOnly()
        // Dismisses the PiP window without finishing; the PlaybackService keeps the audio and its notification alive.
        moveTaskToBack(true)
    }

    override fun onStart() {
        super.onStart()
        keepPlayingInBackground = false
        (application as WeTubeApplication).appUpdater.onForeground()
    }

    private fun isTypingInTextField(): Boolean {
        if (currentFocus is EditText) return true
        val imm = getSystemService(InputMethodManager::class.java)
        if (imm?.isAcceptingText == true) return true
        val rootInsets = window?.decorView?.let { decor ->
            decor.rootWindowInsets?.let { WindowInsetsCompat.toWindowInsetsCompat(it, decor) }
        }
        return rootInsets?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_ESCAPE && fullscreenState) {
                setFullscreen(false)
                return true
            }
            val hasModifier = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed
            if (!hasModifier && !isTypingInTextField()) {
                val hasMedia = watchOpenState || playerController.activeBundle != null || playerController.activeMusicTrack != null
                if (hasMedia) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K -> {
                        playerController.togglePlayPause()
                        return true
                    }
                    KeyEvent.KEYCODE_J -> {
                        playerController.seekByMs(-playerController.seekStepMs)
                        return true
                    }
                    KeyEvent.KEYCODE_L -> {
                        playerController.seekByMs(playerController.seekStepMs)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (watchOpenState) {
                        playerController.seekByMs(-5_000L)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (watchOpenState) {
                        playerController.seekByMs(5_000L)
                        return true
                    }
                    KeyEvent.KEYCODE_F -> if (watchOpenState) {
                        setFullscreen(!fullscreenState)
                        return true
                    }
                    KeyEvent.KEYCODE_M -> {
                        if (playerController.toggleMute()) {
                            return true
                        }
                    }
                    KeyEvent.KEYCODE_C -> if (watchOpenState) {
                        val bundle = playerController.activeBundle
                        val caps = bundle?.captions.orEmpty()
                        if (caps.isNotEmpty()) {
                            if (playerController.activeCaptionLang != null) {
                                playerController.selectCaption(null)
                            } else {
                                playerController.selectCaption(caps.first())
                            }
                            return true
                        }
                    }
                }
            }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        super.onStop()
        playerController.saveSessionSnapshot()
        if (!backgroundPlayEnabled && !keepPlayingInBackground && !isInPictureInPictureMode && !isChangingConfigurations) {
            playerController.pause()
            playerController.flushWatchStopOnBackground()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipActionReceiver) }
        super.onDestroy()
    }

    private fun pipBroadcastIntent(cmd: String, reqCode: Int): PendingIntent {
        val intent = Intent(ACTION_PIP_CONTROL).setPackage(packageName).putExtra(EXTRA_PIP_CMD, cmd)
        return PendingIntent.getBroadcast(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildPipParams(): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(if (playerController.isPortraitVideo) Rational(9, 16) else Rational(16, 9))
        playerSourceRect?.takeIf { !it.isEmpty }?.let { rect ->
            builder.setSourceRectHint(rect)
        }
        val playing = playerController.isPlaying
        val maxActions = maxNumPictureInPictureActions.coerceAtLeast(1)
        val delegate = com.wfsproject.wetubestream.player.PlaybackService.queueDelegate
        val hasPrev = delegate?.hasPrevious() == true && playerController.queueIndex > 0
        val hasNext = delegate?.hasNext() == true
        fun action(icon: Int, title: String, cmd: String, req: Int) = RemoteAction(
            Icon.createWithResource(this, icon), title, title, pipBroadcastIntent(cmd, req)
        )
        // Display order is prev, play/pause, next, background; when the system allows fewer slots drop prev, then next, then background.
        val wanted = buildList {
            if (hasPrev) add("prev")
            add("toggle")
            if (hasNext) add("next")
            add("background")
        }.toMutableList()
        for (drop in listOf("prev", "next", "background")) {
            if (wanted.size > maxActions) wanted.remove(drop)
        }
        val actions = wanted.map { cmd ->
            when (cmd) {
                "prev" -> action(R.drawable.ic_pip_prev, "Previous", "prev", 2002)
                "next" -> action(R.drawable.ic_pip_next, "Next", "next", 2004)
                "background" -> action(R.drawable.ic_pip_audio, "Play in background", "background", 2001)
                else -> action(
                    if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play,
                    if (playing) "Pause" else "Play",
                    "toggle",
                    2003
                )
            }
        }
        builder.setActions(actions)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(watchOpenState && playing && !playerController.audioOnly)
        }
        return builder.build()
    }

    private fun updatePipParams() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching { setPictureInPictureParams(buildPipParams()) }
    }

    private fun enterPipIfPossible() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            enterPictureInPictureMode(buildPipParams())
        }
    }

    private fun isValidPlaylistId(raw: String?): Boolean =
        raw != null && YT_PLAYLIST_ID_REGEX.matches(raw.trim())

    private fun handleIncomingIntent(intent: Intent?) {
        val uri: Uri = intent?.data ?: return
        if (uri.scheme == "wetube-stream" || uri.scheme == "wetube") {
            if (uri.host == "pair") {
                remoteController.pairFromUri(uri.toString()) { ok, msg ->
                    routeEventState = if (ok) "cast_connected" else "cast_error:${msg ?: "Pairing failed"}"
                }
                return
            }
            if (uri.host == "resume") {
                val savedId = com.wfsproject.wetubestream.player.ResumeLast.savedVideoId(this)
                if (playerController.activeBundle != null || playerController.lastRequestedVideoId != null) {
                    if (!playerController.isPlaying) playerController.togglePlayPause()
                    watchOpenState = true
                } else if (coreReadyState) {
                    if (playerController.restoreSessionSnapshot(autoPlay = true)) watchOpenState = true
                } else if (savedId != null) {
                    pendingDeepLinkVideoId = savedId
                }
                return
            }
            val tab = uri.getQueryParameter("tab")
            if (uri.host == "open" && !tab.isNullOrBlank()) {
                routeEventState = tab
                return
            }
            if (uri.host == "playlist") {
                val pid = uri.pathSegments.firstOrNull() ?: uri.getQueryParameter("list")
                if (isValidPlaylistId(pid)) {
                    routeEventState = "playlist:${pid!!.trim()}"
                    return
                }
            }
        }
        val uriStr = uri.toString()
        val listParam = com.wfsproject.wetubestream.core.YouTubeUrlHelpers.extractPlaylistId(uriStr)
        val vid = com.wfsproject.wetubestream.core.YouTubeUrlHelpers.extractVideoId(uriStr)
        if (listParam != null && vid == null) {
            routeEventState = "playlist:$listParam"
            return
        }
        if (vid == null) return
        if (coreReadyState) {
            playerController.playVideo(vid)
            watchOpenState = true
        } else {
            pendingDeepLinkVideoId = vid
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("watch_open", watchOpenState)
        outState.putBoolean("fullscreen", fullscreenState)
    }

    companion object {
        private const val ACTION_PIP_CONTROL = "com.wfsproject.wetubestream.PIP_CONTROL"
        private const val EXTRA_PIP_CMD = "cmd"
        private val YT_PLAYLIST_ID_REGEX = Regex("^[A-Za-z0-9_-]{2,64}$")
    }
}
