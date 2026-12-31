package com.wfsproject.wetubestream.ui.screens

import com.wfsproject.wetubestream.ui.fx.trx
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.AppSettings
import com.wfsproject.wetubestream.core.ChapterDto
import com.wfsproject.wetubestream.core.CommentDto
import com.wfsproject.wetubestream.core.HeatmapPointDto
import com.wfsproject.wetubestream.core.SponsorSegmentDto
import com.wfsproject.wetubestream.core.StoryboardDto
import com.wfsproject.wetubestream.core.TabletUiConfig
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.VideoNoteDto
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.ui.components.CommentComposer
import com.wfsproject.wetubestream.core.YouTubeUrlHelpers
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.ui.DevicePosture
import com.wfsproject.wetubestream.ui.rememberFoldState
import com.wfsproject.wetubestream.ui.components.AudioFxSheet
import com.wfsproject.wetubestream.ui.components.persistAudioMixerPatch
import com.wfsproject.wetubestream.ui.components.ChannelAvatar
import com.wfsproject.wetubestream.ui.components.ChaptersBottomSheet
import com.wfsproject.wetubestream.ui.components.LiveChatSheet
import com.wfsproject.wetubestream.ui.components.PlaybackExtrasSheet
import com.wfsproject.wetubestream.ui.components.PlaybackSpeedSheet
import com.wfsproject.wetubestream.ui.components.trOr
import com.wfsproject.wetubestream.ui.components.QueueBottomSheet
import com.wfsproject.wetubestream.ui.components.SleepTimerSheet
import com.wfsproject.wetubestream.ui.components.StatsForNerdsOverlay
import com.wfsproject.wetubestream.ui.components.TranscriptContent
import com.wfsproject.wetubestream.ui.components.TranscriptSheet
import com.wfsproject.wetubestream.ui.components.YouTubeHorizontalVideoCard
import com.wfsproject.wetubestream.ui.components.YouTubeVideoCard
import com.wfsproject.wetubestream.ui.fx.accentGlow
import com.wfsproject.wetubestream.ui.components.formatCompactCount
import com.wfsproject.wetubestream.ui.components.shareVideoLink
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put
import java.util.Locale
import kotlin.math.roundToInt

private fun fmtSecs(s: Long): String {
    val safe = s.coerceAtLeast(0L)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val sec = safe % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

private fun sponsorColor(cat: String): Color = when (cat) {
    "sponsor" -> Color(0xFF00D400)
    "selfpromo" -> Color(0xFFFFFF00)
    "interaction" -> Color(0xFFCC00FF)
    "intro", "outro" -> Color(0xFF00FFFF)
    "preview" -> Color(0xFF008FD6)
    "music_offtopic" -> Color(0xFFFF9900)
    else -> Color(0xFFFF5252)
}

@kotlin.OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun WatchScreen(
    controller: PlayerController,
    downloadManager: DownloadManager,
    settings: AppSettings = AppSettings(),
    isInPip: Boolean,
    isFullscreen: Boolean,
    tr: (String) -> String,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onSetFullscreen: (Boolean) -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit,
    onDownloadVideo: (VideoItem) -> Unit,
    onSavePlaylistVideo: (VideoItem) -> Unit,
    onPlayNext: (VideoItem) -> Unit = {},
    onAddToQueue: (VideoItem) -> Unit = {},
    onBlockChannel: (String, String) -> Unit = { _, _ -> },
    onSubscriptionChanged: () -> Unit,
    onPatchSettings: (JsonObjectBuilder.() -> Unit) -> Unit = {},
    isCastConnected: Boolean = false,
    onOpenCast: (() -> Unit)? = null,
    onCastToDesktop: ((VideoItem) -> Unit)? = null,
    onQueueOnDesktop: ((VideoItem) -> Unit)? = null,
    onPlayerBoundsChanged: (android.graphics.Rect) -> Unit = {},
    signedIn: Boolean = false,
    tabletConfig: TabletUiConfig = TabletUiConfig()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val cfg = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val bundle = controller.activeBundle
    val thumbAccent = com.wfsproject.wetubestream.ui.fx.rememberThumbnailAccent(bundle?.video?.thumbnail)
    val foldState = rememberFoldState()
    val isTabletWatch = !isFullscreen && !isInPip && TabletUiPrefs.resolveIsTabletWatch(
        screenWidthDp = cfg.screenWidthDp,
        screenHeightDp = cfg.screenHeightDp,
        isBookPosture = foldState.posture == DevicePosture.Book,
        cfg = tabletConfig
    )
    var tabletRightPane by remember(bundle?.video?.id) { mutableStateOf("related") }
    var subscribed by remember(bundle?.channelId, bundle?.video?.id) { mutableStateOf(bundle?.isSubscribed ?: false) }
    var notes by remember(bundle?.video?.id) { mutableStateOf<List<VideoNoteDto>>(emptyList()) }
    var showOriginalTitle by remember(bundle?.video?.id) { mutableStateOf(false) }

    var controlsVisible by remember { mutableStateOf(true) }
    var isScrubbing by remember { mutableStateOf(false) }
    var dragFrac by remember(bundle?.video?.id) { mutableFloatStateOf(-1f) }
    var screenLocked by remember { mutableStateOf(false) }
    var unlockHintVisible by remember { mutableStateOf(false) }
    var seekFlashText by remember { mutableStateOf<String?>(null) }
    var seekFlashDirection by remember { mutableIntStateOf(0) }
    var dblTapSide by remember { mutableIntStateOf(0) }
    var dblTapAccumSecs by remember { mutableLongStateOf(0L) }
    var dblTapLastMs by remember { mutableLongStateOf(0L) }
    var hudLabel by remember { mutableStateOf<String?>(null) }
    var seekPreview by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    PlayerGesturePrefs.ensureLoaded(context)
    val gesturesOn = PlayerGesturePrefs.enabled
    var zoomNotice by remember { mutableStateOf<String?>(null) }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showCaptionsDialog by remember { mutableStateOf(false) }
    var showDescriptionSheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showExtrasSheet by remember { mutableStateOf(false) }
    var showAudioFxSheet by remember { mutableStateOf(false) }
    var showTranscriptSheet by remember { mutableStateOf(false) }
    var showLiveChatSheet by remember { mutableStateOf(false) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showStatsOverlay by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var noteTimestampSecs by remember { mutableDoubleStateOf(0.0) }
    var noteDraft by remember { mutableStateOf("") }
    var showFullscreenDrawer by remember { mutableStateOf(false) }
    var fullscreenDrawerTab by remember { mutableIntStateOf(0) } // 0=Chapters, 1=Queue, 2=Comments

    var comments by remember(bundle?.video?.id) { mutableStateOf<List<CommentDto>>(emptyList()) }
    var commentsCont by remember(bundle?.video?.id) { mutableStateOf<String?>(bundle?.commentsToken) }
    var commentsSortTopToken by remember(bundle?.video?.id) { mutableStateOf<String?>(bundle?.commentsSortTop) }
    var commentsSortNewToken by remember(bundle?.video?.id) { mutableStateOf<String?>(bundle?.commentsSortNew) }
    var commentsSortIsNewest by remember(bundle?.video?.id) { mutableStateOf(false) }
    var commentsLoading by remember(bundle?.video?.id) { mutableStateOf(false) }
    var commentsLoadedOnce by remember(bundle?.video?.id) { mutableStateOf(false) }
    var commentsError by remember(bundle?.video?.id) { mutableStateOf<String?>(null) }
    var commentsReqGen by remember(bundle?.video?.id) { mutableIntStateOf(0) }
    var repliesByComment by remember(bundle?.video?.id) { mutableStateOf<Map<String, List<CommentDto>>>(emptyMap()) }
    var loadingRepliesId by remember(bundle?.video?.id) { mutableStateOf<String?>(null) }

    var relatedVideos by remember(bundle?.video?.id) {
        mutableStateOf(bundle?.related.orEmpty().distinctBy { it.id })
    }
    var relatedCont by remember(bundle?.video?.id) { mutableStateOf(bundle?.relatedContinuation) }
    var relatedLoadingMore by remember(bundle?.video?.id) { mutableStateOf(false) }
    var relatedLoadMoreError by remember(bundle?.video?.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(bundle?.video?.id, bundle?.related) {
        val currentBundle = bundle
        if (relatedVideos.isEmpty() && currentBundle != null && currentBundle.related.isNotEmpty()) {
            relatedVideos = currentBundle.related.distinctBy { it.id }
            if (relatedCont == null) {
                relatedCont = currentBundle.relatedContinuation
            }
        }
    }

    fun loadMoreRelated(manualRetry: Boolean = false) {
        val tok = relatedCont ?: return
        val reqVideoId = bundle?.video?.id ?: return
        if (relatedLoadingMore) return
        if (!manualRetry && relatedLoadMoreError != null) return
        relatedLoadMoreError = null
        relatedLoadingMore = true
        scope.launch {
            WeTubeRepository.getRelatedMore(tok).fold(
                onSuccess = { next ->
                    if (controller.activeBundle?.video?.id == reqVideoId) {
                        val existing = relatedVideos.map { it.id }.toHashSet()
                        val added = next.videos.filter { it.id !in existing }
                        relatedVideos = relatedVideos + added
                        relatedCont = if (added.isEmpty() && next.continuation == tok) null else next.continuation
                    }
                },
                onFailure = { e ->
                    if (controller.activeBundle?.video?.id == reqVideoId) {
                        relatedLoadMoreError = e.message ?: tr("common.retry")
                    }
                }
            )
            if (controller.activeBundle?.video?.id == reqVideoId) {
                relatedLoadingMore = false
            }
        }
    }

    LaunchedEffect(bundle?.video?.id) {
        val vid = bundle?.video?.id ?: return@LaunchedEffect
        WeTubeRepository.getNotes(vid).onSuccess { notes = it }
    }

    LaunchedEffect(controlsVisible, controller.isPlaying, isScrubbing, settings.controlsHideMs) {
        if (controlsVisible && controller.isPlaying && !isScrubbing) {
            delay(settings.controlsHideMs.coerceIn(1000L, 15000L))
            controlsVisible = false
        }
    }

    LaunchedEffect(seekFlashText) {
        if (seekFlashText != null) {
            delay(650)
            seekFlashText = null
            seekFlashDirection = 0
        }
    }

    LaunchedEffect(zoomNotice) {
        if (zoomNotice != null) {
            delay(1100)
            zoomNotice = null
        }
    }

    LaunchedEffect(controller.lastSkippedNotice) {
        if (controller.lastSkippedNotice != null) {
            delay(6000)
            controller.dismissSkipNotice()
        }
    }

    LaunchedEffect(isFullscreen) {
        if (!isFullscreen) showFullscreenDrawer = false
    }

    LaunchedEffect(controller.resumedFromSecs) {
        if (controller.resumedFromSecs != null) {
            delay(6000)
            controller.clearResumedHint()
        }
    }

    val exportNotesMarkdown: () -> Unit = {
        val currentBundle = bundle
        if (currentBundle != null && notes.isNotEmpty()) {
            val title = currentBundle.title.ifBlank { currentBundle.video.title }
            val md = YouTubeUrlHelpers.formatNotesMarkdown(currentBundle.video.id, title, notes)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "$title (${tr("watch.notes")})")
                putExtra(Intent.EXTRA_TEXT, md)
            }
            runCatching {
                context.startActivity(Intent.createChooser(sendIntent, tr("watch.share")))
            }
        }
    }

    LaunchedEffect(controlsVisible, screenLocked, isFullscreen) {
        if (!controlsVisible || screenLocked) {
            isScrubbing = false
            dragFrac = -1f
        }
        hudLabel = null
    }

    DisposableEffect(Unit) {
        onDispose {
            hudLabel = null
            isScrubbing = false
            dragFrac = -1f
        }
    }

    LaunchedEffect(unlockHintVisible) {
        if (unlockHintVisible) {
            delay(2500)
            unlockHintVisible = false
        }
    }

    val currentIsFullscreen by rememberUpdatedState(isFullscreen)
    val currentHasNextToAutoplay by rememberUpdatedState(
        (controller.queueIndex in 0 until controller.queue.lastIndex) ||
            (controller.autoplayNext && bundle?.related?.isNotEmpty() == true)
    )
    var lastHandledEndedSeq by remember { mutableIntStateOf(controller.endedEventSeq) }
    LaunchedEffect(controller.endedEventSeq) {
        if (controller.endedEventSeq > lastHandledEndedSeq) {
            lastHandledEndedSeq = controller.endedEventSeq
            if (settings.exitFullscreenAtEnd && currentIsFullscreen && !controller.repeatOne && !currentHasNextToAutoplay) {
                onSetFullscreen(false)
            }
        }
    }
    LaunchedEffect(isFullscreen) {
        if (!isFullscreen) {
            val win = (context as? Activity)?.window
            if (win != null) {
                val lp = win.attributes
                if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    win.attributes = lp
                }
            }
        }
    }

    BackHandler(enabled = screenLocked) {
        unlockHintVisible = true
    }
    BackHandler(enabled = isTabletWatch && tabletRightPane != "related") {
        tabletRightPane = "related"
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.endBoost2x()
            val win = (context as? Activity)?.window
            if (win != null) {
                val lp = win.attributes
                if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    win.attributes = lp
                }
            }
            if (currentIsFullscreen) {
                onSetFullscreen(false)
            }
        }
    }

    fun loadCommentsToken(tok: String) {
        val reqVideoId = bundle?.video?.id ?: return
        val gen = ++commentsReqGen
        commentsLoading = true
        commentsError = null
        scope.launch {
            WeTubeRepository.getComments(tok).fold(
                onSuccess = { page ->
                    if (controller.activeBundle?.video?.id == reqVideoId && gen == commentsReqGen) {
                        comments = page.comments
                        commentsCont = page.continuation
                        if (!page.sortTopToken.isNullOrBlank()) commentsSortTopToken = page.sortTopToken
                        if (!page.sortNewToken.isNullOrBlank()) commentsSortNewToken = page.sortNewToken
                        commentsLoadedOnce = true
                    }
                },
                onFailure = { e ->
                    if (controller.activeBundle?.video?.id == reqVideoId && gen == commentsReqGen) {
                        commentsError = e.message ?: tr("common.retry")
                    }
                }
            )
            if (controller.activeBundle?.video?.id == reqVideoId && gen == commentsReqGen) {
                commentsLoading = false
            }
        }
    }

    fun openComments() {
        if (isTabletWatch) {
            tabletRightPane = if (tabletRightPane == "comments") "related" else "comments"
        } else {
            showCommentsSheet = true
        }
        val tok = bundle?.commentsToken
        if (!commentsLoadedOnce && !tok.isNullOrBlank()) {
            loadCommentsToken(tok)
        }
    }

    @Composable
    fun DescriptionPaneList(
        onDismissAfterSeek: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val b = bundle ?: return
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(b.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(
                        b.channelName.takeIf { it.isNotBlank() },
                        if (!settings.hideViewCounts) b.viewsText.takeIf { it.isNotBlank() } else null,
                        b.dateText.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(modifier = Modifier.padding(top = 10.dp))
            }
            if (!settings.hideChapters && b.chapters.isNotEmpty()) {
                item {
                    Text(tr("watch.chapters"), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        b.chapters.forEach { ch ->
                            OutlinedButton(onClick = {
                                onDismissAfterSeek()
                                controller.seekToMs((ch.startSecs * 1000.0).toLong())
                            }) {
                                Text("${fmtSecs(ch.startSecs.toLong())} ${ch.title}")
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(top = 10.dp))
                }
            }
            if (!settings.hideDescription) {
                item {
                    TimestampLinkText(
                        text = b.description.ifBlank { "-" },
                        style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onBackground),
                        linkColor = MaterialTheme.colorScheme.primary,
                        onSeekSecs = { secs ->
                            onDismissAfterSeek()
                            controller.seekToMs((secs * 1000.0).toLong())
                        }
                    )
                }
            }
        }
    }

    @Composable
    fun CommentsPaneBody(
        showTitle: Boolean,
        onDismissAfterSeek: () -> Unit,
        listModifier: Modifier,
        onCloseInline: (() -> Unit)? = null
    ) {
        var timedCommentsOnly by rememberSaveable(bundle?.video?.id) { mutableStateOf(false) }
        val displayedComments = if (timedCommentsOnly) {
            comments.filter { YouTubeUrlHelpers.extractCommentTimestampsSecs(it.text).isNotEmpty() }
        } else {
            comments
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showTitle) {
                Text(tr("shorts.comments"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                bundle?.commentCountText?.takeIf { it.isNotBlank() }?.let { cnt ->
                    Spacer(Modifier.width(8.dp))
                    Text(cnt, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.weight(1f))
            val topTok = commentsSortTopToken ?: bundle?.commentsSortTop
            val newTok = commentsSortNewToken ?: bundle?.commentsSortNew
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!topTok.isNullOrBlank()) {
                    FilterChip(
                        selected = !commentsSortIsNewest,
                        onClick = {
                            if (commentsSortIsNewest) {
                                commentsSortIsNewest = false
                                loadCommentsToken(topTok)
                            }
                        },
                        label = { Text(tr("mobile.sort_top"), fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
                if (!newTok.isNullOrBlank()) {
                    FilterChip(
                        selected = commentsSortIsNewest,
                        onClick = {
                            if (!commentsSortIsNewest) {
                                commentsSortIsNewest = true
                                loadCommentsToken(newTok)
                            }
                        },
                        label = { Text(tr("mobile.sort_newest"), fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
                FilterChip(
                    selected = timedCommentsOnly,
                    onClick = { timedCommentsOnly = !timedCommentsOnly },
                    label = { Text(tr("mobile.timed_comments"), fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    )
                )
            }
            if (onCloseInline != null) {
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onCloseInline, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider()
        var replyTarget by remember(bundle?.video?.id) { mutableStateOf<CommentDto?>(null) }
        var canComment by remember { mutableStateOf(false) }
        val commentsListState = rememberLazyListState()
        LaunchedEffect(Unit) {
            WeTubeRepository.getAuthStatus().onSuccess { canComment = it.signedIn || (it.webConnected && !it.webExpired) }
        }
        LaunchedEffect(replyTarget?.id) {
            val targetId = replyTarget?.id ?: return@LaunchedEffect
            val idx = displayedComments.indexOfFirst { it.id == targetId }
            if (idx >= 0) {
                runCatching { commentsListState.animateScrollToItem(idx) }
            }
        }
        if (commentsLoading && comments.isEmpty()) {
            Box(listModifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else if (commentsError != null && comments.isEmpty()) {
            Box(listModifier, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(commentsError ?: "", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    bundle?.commentsToken?.takeIf { it.isNotBlank() }?.let { tok ->
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { loadCommentsToken(tok) }) {
                            Text(tr("common.retry"))
                        }
                    }
                }
            }
        } else if (displayedComments.isEmpty() && (timedCommentsOnly && commentsCont.isNullOrBlank() || commentsLoadedOnce && comments.isEmpty() || bundle?.commentsToken.isNullOrBlank())) {
            Box(listModifier, contentAlignment = Alignment.Center) {
                Text(
                    tr("mobile.no_comments"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                state = commentsListState,
                modifier = listModifier,
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(displayedComments, key = { it.id }) { c ->
                    Column {
                        Row(verticalAlignment = Alignment.Top) {
                            ChannelAvatar(name = c.author, avatarUrl = c.authorAvatar, size = 30.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (c.isPinned) {
                                        Icon(
                                            Icons.Default.PushPin,
                                            contentDescription = tr("mobile.pinned"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                    Text(
                                        "${c.author} • ${c.published}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (c.isCreator) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (c.hearted) {
                                        Icon(
                                            Icons.Default.Favorite,
                                            contentDescription = tr("mobile.hearted"),
                                            tint = Color(0xFFFF3366),
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                TimestampLinkText(
                                    text = c.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    linkColor = MaterialTheme.colorScheme.primary,
                                    onSeekSecs = { secs ->
                                        onDismissAfterSeek()
                                        controller.seekToMs((secs * 1000.0).toLong())
                                    }
                                )
                                if (c.likes.isNotBlank() || c.replyCount.isNotBlank() || !c.repliesToken.isNullOrBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (c.likes.isNotBlank()) {
                                            Text(
                                                "👍 ${c.likes}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        val repTok = c.repliesToken
                                        if (!repTok.isNullOrBlank()) {
                                            val repLabel = if (c.replyCount.isNotBlank()) {
                                                "${c.replyCount} ${tr("mobile.replies")}"
                                            } else {
                                                tr("mobile.replies")
                                            }
                                            Text(
                                                text = if (loadingRepliesId == c.id) "..." else repLabel,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.clickable {
                                                    if (repliesByComment.containsKey(c.id)) {
                                                        repliesByComment = repliesByComment - c.id
                                                    } else if (loadingRepliesId == null) {
                                                        val expectedVid = bundle?.video?.id
                                                        loadingRepliesId = c.id
                                                        scope.launch {
                                                            WeTubeRepository.getComments(repTok).onSuccess { rp ->
                                                                if (expectedVid == null || controller.activeBundle?.video?.id == expectedVid) {
                                                                    repliesByComment = repliesByComment + (c.id to rp.comments)
                                                                }
                                                            }
                                                            loadingRepliesId = null
                                                        }
                                                    }
                                                }
                                            )
                                        } else if (c.replyCount.isNotBlank()) {
                                            Text(
                                                c.replyCount,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                if (canComment && !c.pageToken.isNullOrBlank()) {
                                    Text(
                                        tr("mobile.comment_reply"),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 4.dp).clickable {
                                            replyTarget = if (replyTarget?.id == c.id) null else c
                                        }
                                    )
                                }
                            }
                        }
                        if (replyTarget?.id == c.id) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 40.dp, top = 8.dp)
                            ) {
                                CommentComposer(
                                    videoId = bundle?.video?.id.orEmpty(),
                                    commentsToken = bundle?.commentsToken,
                                    replyTo = c,
                                    tr = tr,
                                    onCancelReply = { replyTarget = null },
                                    onPosted = { posted, replyToId ->
                                        val keyId = replyToId ?: c.id
                                        repliesByComment = repliesByComment + (keyId to ((repliesByComment[keyId] ?: emptyList()) + posted))
                                        replyTarget = null
                                    },
                                    autoFocus = true,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        repliesByComment[c.id]?.let { reps ->
                            Column(
                                modifier = Modifier.padding(start = 40.dp, top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                reps.forEach { r ->
                                    Row(verticalAlignment = Alignment.Top) {
                                        ChannelAvatar(name = r.author, avatarUrl = r.authorAvatar, size = 22.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${r.author} • ${r.published}",
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = if (r.isCreator) FontWeight.Bold else FontWeight.Normal
                                            )
                                            TimestampLinkText(
                                                text = r.text,
                                                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onBackground),
                                                linkColor = MaterialTheme.colorScheme.primary,
                                                onSeekSecs = { secs ->
                                                    onDismissAfterSeek()
                                                    controller.seekToMs((secs * 1000.0).toLong())
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                val nextTok = commentsCont
                if (!nextTok.isNullOrBlank()) {
                    item {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            OutlinedButton(onClick = {
                                val reqVideoId = bundle?.video?.id ?: return@OutlinedButton
                                val gen = commentsReqGen
                                if (!commentsLoading) {
                                    commentsLoading = true
                                    scope.launch {
                                        WeTubeRepository.getComments(nextTok).onSuccess { p ->
                                            if (controller.activeBundle?.video?.id == reqVideoId && gen == commentsReqGen) {
                                                val existing = comments.map { it.id }.toHashSet()
                                                comments = comments + p.comments.filter { it.id !in existing }
                                                commentsCont = p.continuation
                                            }
                                        }
                                        if (controller.activeBundle?.video?.id == reqVideoId && gen == commentsReqGen) {
                                            commentsLoading = false
                                        }
                                    }
                                }
                            }) {
                                Text(tr("common.load_more"))
                            }
                        }
                    }
                }
            }
        }
        if (replyTarget == null) {
            HorizontalDivider()
            CommentComposer(
                videoId = bundle?.video?.id.orEmpty(),
                commentsToken = bundle?.commentsToken,
                replyTo = null,
                tr = tr,
                onCancelReply = {},
                onPosted = { posted, _ ->
                    comments = listOf(posted) + comments
                    scope.launch { runCatching { commentsListState.animateScrollToItem(0) } }
                },
                modifier = Modifier.imePadding()
            )
        }
    }

    LaunchedEffect(isInPip) {
        if (isInPip) controller.endBoost2x()
    }

    // Not movableContentOf: moving the PlayerView node between the PiP and normal branches crashed with
    // "Cannot insert LayoutNode ... already has a parent" when leaving PiP.
    val sharedVideoView: @Composable (Boolean) -> Unit = { useZoomFill ->
        run {
            val resizeModeTarget = if (useZoomFill) {
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            } else {
                AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        isClickable = false
                        isFocusable = false
                        subtitleView?.visibility = View.GONE
                        setShutterBackgroundColor(AndroidColor.TRANSPARENT)
                        resizeMode = resizeModeTarget
                        player = controller.exoPlayer
                    }
                },
                update = { pv ->
                    if (pv.subtitleView?.visibility != View.GONE) {
                        pv.subtitleView?.visibility = View.GONE
                    }
                    if (pv.player !== controller.exoPlayer) {
                        pv.player = controller.exoPlayer
                    }
                    if (pv.resizeMode != resizeModeTarget) {
                        pv.resizeMode = resizeModeTarget
                    }
                },
                onRelease = { pv -> pv.player = null },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (isInPip) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            if (controller.audioOnly) {
                val thumb = bundle?.video?.thumbnail?.takeIf { it.isNotBlank() }
                if (thumb != null) {
                    AsyncImage(
                        model = thumb,
                        contentDescription = bundle.video.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                AudioSpectrumVisualizerOverlay(
                    isPlaying = controller.isPlaying,
                    karaokeMode = controller.karaokeMode,
                    compact = true,
                    tr = tr,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (controller.playerReady) {
                sharedVideoView(false)
            }
            val pipSubtitle = controller.activeSubtitleText()
            if (!pipSubtitle.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = Color(0xC4000000),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = pipSubtitle,
                            color = Color.White,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
        return
    }

    val swipeThresholdPx = with(density) { 80.dp.toPx() }

    val playerBox: @Composable (Modifier) -> Unit = { frameWrapper ->
        Box(
            modifier = frameWrapper.onGloballyPositioned { coords ->
                if (!isInPip) {
                    val b = coords.boundsInWindow()
                    if (b.width > 0f && b.height > 0f) {
                        onPlayerBoundsChanged(
                            android.graphics.Rect(
                                b.left.toInt(),
                                b.top.toInt(),
                                b.right.toInt(),
                                b.bottom.toInt()
                            )
                        )
                    }
                }
            }
        ) {
                if (controller.playerReady) {
                    sharedVideoView(controller.zoomToFill && isFullscreen)
                }

                val artThumb = bundle?.video?.thumbnail?.takeIf {
                    it.isNotBlank() && (controller.audioOnly || !controller.hasRenderedFirstFrame)
                }
                if (artThumb != null) {
                    AsyncImage(
                        model = artThumb,
                        contentDescription = bundle?.title.orEmpty(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (controller.audioOnly) {
                    AudioSpectrumVisualizerOverlay(
                        isPlaying = controller.isPlaying,
                        karaokeMode = controller.karaokeMode,
                        compact = false,
                        tr = tr,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Release 2x boost cleanly when all pointers lift
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    if (ev.changes.all { !it.pressed } && controller.isBoost2x) {
                                        controller.endBoost2x()
                                    }
                                }
                            }
                        }
                        .pointerInput(isFullscreen, screenLocked) {
                            if (isFullscreen && !screenLocked) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    var zoomAccum = 1f
                                    var zoomEngaged = false
                                    do {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.count { it.pressed } >= 2) {
                                            val z = ev.calculateZoom()
                                            zoomAccum *= z
                                            if (kotlin.math.abs(zoomAccum - 1f) > 0.04f) {
                                                zoomEngaged = true
                                            }
                                            if (zoomAccum > 1.08f && !controller.zoomToFill) {
                                                controller.updateZoomToFill(true)
                                                zoomNotice = tr("mobile.zoom_fill")
                                            } else if (zoomAccum < 0.92f && controller.zoomToFill) {
                                                controller.updateZoomToFill(false)
                                                zoomNotice = tr("mobile.zoom_fit")
                                            }
                                            if (zoomEngaged) {
                                                ev.changes.forEach { it.consume() }
                                            }
                                        }
                                    } while (ev.changes.any { it.pressed })
                                }
                            }
                        }
                        .then(
                            if (gesturesOn) {
                                Modifier.seekDragGesture(
                                    key = bundle?.video?.id,
                                    canSeek = {
                                        !screenLocked && !controller.isBoost2x && bundle?.isLive != true && controller.durationMs > 0L
                                    },
                                    position = { controller.positionMs },
                                    duration = { controller.durationMs },
                                    onPreview = { target, delta -> seekPreview = target?.let { it to delta } },
                                    onCommit = { controller.seekToMs(it) }
                                )
                            } else Modifier
                        )
                        .pointerInput(isFullscreen, screenLocked, gesturesOn) {
                            if (screenLocked) return@pointerInput
                            var accumY = 0f
                            var startX = 0f
                            var dragMode = 0 // 0=portrait-swipe, 1=brightness, 2=volume, 3=fullscreen-center-exit
                            var volAccum = 0f
                            detectVerticalDragGestures(
                                onDragStart = { startOffset ->
                                    if (controller.isBoost2x) {
                                        dragMode = -1
                                        return@detectVerticalDragGestures
                                    }
                                    accumY = 0f
                                    startX = startOffset.x
                                    volAccum = 0f
                                    dragMode = if (isFullscreen) {
                                        when {
                                            !gesturesOn -> 3
                                            startX < size.width * 0.3f -> 1
                                            startX > size.width * 0.7f -> 2
                                            else -> 3
                                        }
                                    } else {
                                        0
                                    }
                                },
                                onVerticalDrag = { _, dragAmount ->
                                    if (controller.isBoost2x || dragMode < 0) return@detectVerticalDragGestures
                                    if (!isFullscreen || dragMode == 3) {
                                        accumY += dragAmount
                                        return@detectVerticalDragGestures
                                    }
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val deltaFrac = -dragAmount / h
                                    if (dragMode == 1 && activity != null) {
                                        val lp = activity.window.attributes
                                        val cur = if (lp.screenBrightness in 0f..1f) {
                                            lp.screenBrightness
                                        } else {
                                            runCatching {
                                                android.provider.Settings.System.getInt(
                                                    activity.contentResolver,
                                                    android.provider.Settings.System.SCREEN_BRIGHTNESS
                                                ) / 255f
                                            }.getOrDefault(0.5f).coerceIn(0.05f, 1.0f)
                                        }
                                        val next = GestureMath.brightness(cur, deltaFrac)
                                        lp.screenBrightness = next
                                        activity.window.attributes = lp
                                        hudLabel = "${tr("mobile.brightness")} ${(next * 100).roundToInt()}%"
                                    } else if (dragMode == 2 && audioManager != null) {
                                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        volAccum += GestureMath.volumeSteps(deltaFrac, maxVol)
                                        if (kotlin.math.abs(volAccum) >= 1f) {
                                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                            val step = volAccum.toInt()
                                            volAccum -= step
                                            val nextVol = (curVol + step).coerceIn(0, maxVol)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                            hudLabel = "${tr("mobile.volume")} ${((nextVol.toFloat() / maxVol) * 100f).roundToInt()}%"
                                        } else {
                                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                            hudLabel = "${tr("mobile.volume")} ${((curVol.toFloat() / maxVol) * 100f).roundToInt()}%"
                                        }
                                    }
                                },
                                onDragEnd = {
                                    hudLabel = null
                                    if (!isFullscreen) {
                                        if (accumY > swipeThresholdPx) {
                                            onBack()
                                        } else if (accumY < -swipeThresholdPx) {
                                            onSetFullscreen(true)
                                        }
                                    } else if (dragMode == 3 && accumY > swipeThresholdPx) {
                                        onSetFullscreen(false)
                                    }
                                    accumY = 0f
                                },
                                onDragCancel = {
                                    hudLabel = null
                                    accumY = 0f
                                }
                            )
                        }
                        .pointerInput(screenLocked) {
                            detectTapGestures(
                                onTap = {
                                    if (screenLocked) {
                                        unlockHintVisible = !unlockHintVisible
                                    } else {
                                        controlsVisible = !controlsVisible
                                    }
                                },
                                onDoubleTap = { offset ->
                                    if (screenLocked) return@detectTapGestures
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val width = size.width.toFloat().coerceAtLeast(1f)
                                    val stepSecs = settings.seekStep.toLong().coerceIn(3L, 60L)
                                    val stepMs = stepSecs * 1000L
                                    when {
                                        offset.x < width * 0.35f -> {
                                            val nowMs = System.currentTimeMillis()
                                            val nextAccum = if (dblTapSide == -1 && nowMs - dblTapLastMs < 900L) {
                                                dblTapAccumSecs + stepSecs
                                            } else {
                                                stepSecs
                                            }
                                            dblTapSide = -1
                                            dblTapAccumSecs = nextAccum
                                            dblTapLastMs = nowMs
                                            controller.seekByMs(-stepMs)
                                            seekFlashDirection = -1
                                            seekFlashText = "-${nextAccum}s"
                                        }
                                        offset.x > width * 0.65f -> {
                                            val nowMs = System.currentTimeMillis()
                                            val nextAccum = if (dblTapSide == 1 && nowMs - dblTapLastMs < 900L) {
                                                dblTapAccumSecs + stepSecs
                                            } else {
                                                stepSecs
                                            }
                                            dblTapSide = 1
                                            dblTapAccumSecs = nextAccum
                                            dblTapLastMs = nowMs
                                            controller.seekByMs(stepMs)
                                            seekFlashDirection = 1
                                            seekFlashText = "+${nextAccum}s"
                                        }
                                        else -> controller.togglePlayPause()
                                    }
                                },
                                onLongPress = {
                                    if (!screenLocked && !controller.loading && controller.error == null) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        controller.startBoost2x()
                                    }
                                }
                            )
                        }
                )

                if (screenLocked && unlockHintVisible) {
                    Surface(
                        color = Color(0xCC000000),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(if (isFullscreen) Modifier.displayCutoutPadding().navigationBarsPadding() else Modifier)
                            .padding(bottom = 24.dp)
                            .clickable {
                                screenLocked = false
                                unlockHintVisible = false
                                controlsVisible = true
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("mobile.tap_to_unlock"), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (controller.isBoost2x) {
                    Surface(
                        color = Color(0xCC000000),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("2x", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.FastForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        }
                    }
                }

                hudLabel?.let { hud ->
                    Surface(
                        color = Color(0xCC000000),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                if (hud.startsWith(tr("mobile.brightness"))) Icons.Default.BrightnessHigh else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(hud, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                seekPreview?.let { (target, delta) ->
                    SeekPreviewHud(
                        targetMs = target,
                        deltaMs = delta,
                        hint = trx("mobile.gesture_seek_hint"),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                zoomNotice?.let { zn ->
                    Surface(
                        color = Color(0xCC000000),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 44.dp)
                    ) {
                        Text(
                            zn,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .then(if (isFullscreen) Modifier.displayCutoutPadding() else Modifier)
                        .padding(top = 46.dp, start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (showStatsOverlay) {
                        StatsForNerdsOverlay(
                            stats = controller.snapshotStats(),
                            tr = tr,
                            onClose = { showStatsOverlay = false }
                        )
                    }

                    controller.abLoopSummary?.takeIf { !screenLocked }?.let { summary ->
                        Surface(
                            color = Color(0xDD141418),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.clickable { controller.clearAbLoop() }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(Icons.Default.Repeat, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("$summary ×", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    controller.resumedFromSecs?.let { resumed ->
                        Surface(
                            color = Color(0xDD141418),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${tr("mobile.resumed_at")} ${fmtSecs(resumed)}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = tr("mobile.start_over"),
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { controller.restartFromBeginning() }
                                )
                                Spacer(Modifier.width(2.dp))
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clickable { controller.clearResumedHint() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = tr("common.cancel"),
                                        tint = Color(0xAAFFFFFF),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                WatchSubtitleOverlay(
                    controller = controller,
                    settings = settings,
                    isFullscreen = isFullscreen,
                    controlsVisible = controlsVisible,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )

                WatchJumpAheadOverlay(
                    controller = controller,
                    screenLocked = screenLocked,
                    isFullscreen = isFullscreen,
                    controlsVisible = controlsVisible,
                    tr = tr,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )

                seekFlashText?.let { txt ->
                    Surface(
                        color = Color(0xAA000000),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(if (seekFlashDirection < 0) Alignment.CenterStart else Alignment.CenterEnd)
                            .padding(horizontal = 32.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                        ) {
                            Icon(
                                if (seekFlashDirection < 0) Icons.Default.Replay10 else Icons.Default.Forward10,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(txt, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (controller.loading || controller.isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Always-visible razor-thin 2dp progress hairline at bottom when controls are hidden (portrait)
                if (!controlsVisible && !isFullscreen && controller.error == null) {
                    WatchProgressHairline(
                        controller = controller,
                        modifier = Modifier.align(Alignment.BottomStart)
                    )
                }

                // Official YouTube overlay with smooth fade
                androidx.compose.animation.AnimatedVisibility(
                    visible = (controlsVisible && !screenLocked) || controller.error != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0x99000000), Color(0x33000000), Color(0xAA000000))
                                )
                            )
                            .then(if (isFullscreen) Modifier.displayCutoutPadding().navigationBarsPadding() else Modifier)
                    ) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                if (isFullscreen) onSetFullscreen(false) else onBack()
                            }) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = tr("mobile.minimize"), tint = Color.White)
                            }
                            if (isFullscreen && bundle != null) {
                                Text(
                                    text = bundle.title,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            if (bundle != null && bundle.captions.isNotEmpty()) {
                                IconButton(onClick = { showCaptionsDialog = true }) {
                                    Icon(
                                        Icons.Default.ClosedCaption,
                                        contentDescription = tr("player.captions"),
                                        tint = if (controller.activeCaptionLang != null) MaterialTheme.colorScheme.primary else Color.White
                                    )
                                }
                            }
                            if (onOpenCast != null) {
                                IconButton(onClick = onOpenCast) {
                                    Icon(
                                        if (isCastConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                                        contentDescription = tr("mobile.cast_remote"),
                                        tint = if (isCastConnected) MaterialTheme.colorScheme.primary else Color.White
                                    )
                                }
                            }
                            if (isFullscreen && bundle != null) {
                                IconButton(onClick = { showFullscreenDrawer = !showFullscreenDrawer }) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.QueueMusic,
                                        contentDescription = tr("mobile.queue"),
                                        tint = if (showFullscreenDrawer) MaterialTheme.colorScheme.primary else Color.White
                                    )
                                }
                            }
                            IconButton(onClick = { controller.toggleRepeat() }) {
                                Icon(
                                    Icons.Default.RepeatOne,
                                    contentDescription = if (controller.repeatOne) "Repeat: On" else "Repeat: Off",
                                    tint = if (controller.repeatOne) MaterialTheme.colorScheme.primary else Color.White
                                )
                            }
                            IconButton(onClick = { showSettingsSheet = true }) {
                                Icon(Icons.Default.Settings, contentDescription = tr("nav.settings"), tint = Color.White)
                            }
                        }

                        if (controller.error == null && !controller.loading) {
                            val hasNextTrack = controller.queueIndex in 0 until controller.queue.lastIndex ||
                                !bundle?.related.isNullOrEmpty()
                            Row(
                                modifier = Modifier.align(Alignment.Center),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(28.dp)
                            ) {
                                IconButton(
                                    onClick = { controller.playPrevious() },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = tr("mobile.previous"), tint = Color.White, modifier = Modifier.size(30.dp))
                                }
                                Surface(
                                    color = Color(0x77000000),
                                    shape = CircleShape,
                                    modifier = Modifier.size(56.dp).clickable { controller.togglePlayPause() }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            if (controller.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = tr("mobile.play_pause"),
                                            tint = Color.White,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { controller.playNext() },
                                    enabled = hasNextTrack,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        Icons.Default.SkipNext,
                                        contentDescription = tr("mobile.next"),
                                        tint = if (hasNextTrack) Color.White else Color(0x66FFFFFF),
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }

                        // Bottom controls + authentic YouTube thin scrubber
                        WatchScrubberOverlay(
                            controller = controller,
                            bundle = bundle,
                            settings = settings,
                            isFullscreen = isFullscreen,
                            dragFrac = dragFrac,
                            onScrubStart = { isScrubbing = true },
                            onScrubChange = { frac -> dragFrac = frac },
                            onScrubEnd = { frac, totalMs ->
                                isScrubbing = false
                                dragFrac = -1f
                                controller.seekToMs((frac * totalMs).toLong())
                            },
                            onScrubCancel = {
                                isScrubbing = false
                                dragFrac = -1f
                            },
                            onOpenChapters = {
                                if (isFullscreen) {
                                    fullscreenDrawerTab = 0
                                    showFullscreenDrawer = true
                                } else {
                                    showChaptersSheet = true
                                }
                            },
                            onLockScreen = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                screenLocked = true
                                unlockHintVisible = true
                                controlsVisible = false
                            },
                            onEnterPip = onEnterPip,
                            onToggleFullscreen = { onSetFullscreen(!isFullscreen) },
                            tr = tr,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(
                                    start = if (isFullscreen) 16.dp else 10.dp,
                                    end = if (isFullscreen) 16.dp else 10.dp,
                                    bottom = if (isFullscreen) 10.dp else 2.dp
                                )
                        )
                    }
                }

                controller.lastSkippedNotice?.let { skippedCat ->
                    Surface(
                        color = Color(0xDD141418),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .then(if (isFullscreen) Modifier.displayCutoutPadding() else Modifier)
                            .padding(top = 48.dp, end = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("${tr("mobile.skipped_segment")}: $skippedCat", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                tr("mobile.unskip"),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { controller.unskipLastSegment() }
                                    .padding(horizontal = 6.dp, vertical = 8.dp)
                            )
                            if (controller.lastSkippedUuid != null) {
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clickable { controller.voteLastSkippedSegment(true) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.ThumbUp,
                                        contentDescription = tr("mobile.vote_helpful"),
                                        tint = Color(0xCCFFFFFF),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clickable { controller.voteLastSkippedSegment(false) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.ThumbDown,
                                        contentDescription = tr("mobile.vote_wrong"),
                                        tint = Color(0xCCFFFFFF),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(2.dp))
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clickable { controller.dismissSkipNotice() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = tr("common.cancel"),
                                    tint = Color(0xAAFFFFFF),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                BackHandler(enabled = isFullscreen && showFullscreenDrawer) {
                    showFullscreenDrawer = false
                }
                if (isFullscreen && showFullscreenDrawer && bundle != null) {
                    Surface(
                        color = Color(0xEB121216),
                        shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
                        tonalElevation = 8.dp,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .fillMaxWidth(0.84f)
                            .widthIn(max = 340.dp)
                            .displayCutoutPadding()
                            .navigationBarsPadding()
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    listOf(
                                        0 to tr("watch.chapters"),
                                        1 to tr("mobile.queue"),
                                        2 to tr("shorts.comments")
                                    ).forEach { (tabId, tabLabel) ->
                                        FilterChip(
                                            selected = fullscreenDrawerTab == tabId,
                                            onClick = {
                                                fullscreenDrawerTab = tabId
                                                if (tabId == 2 && !commentsLoadedOnce) {
                                                    bundle.commentsToken?.takeIf { it.isNotBlank() }?.let { loadCommentsToken(it) }
                                                }
                                            },
                                            label = { Text(tabLabel, fontSize = 11.sp, maxLines = 1) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                                containerColor = Color(0xFF23242B),
                                                labelColor = Color.White
                                            )
                                        )
                                    }
                                }
                                IconButton(onClick = { showFullscreenDrawer = false }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), tint = Color.White)
                                }
                            }
                            HorizontalDivider(color = Color(0x33FFFFFF), modifier = Modifier.padding(vertical = 6.dp))
                            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                when (fullscreenDrawerTab) {
                                    0 -> {
                                        if (bundle.chapters.isEmpty()) {
                                            item { Text(tr("watch.chapters") + ": —", color = Color(0xAAFFFFFF), fontSize = 12.sp) }
                                        } else {
                                            val drawerPosSecs = controller.positionMs / 1000L
                                            val activeChIdx = bundle.chapters.indexOfLast { it.startSecs.toLong() <= drawerPosSecs }.coerceAtLeast(0)
                                            itemsIndexed(bundle.chapters) { idx, ch ->
                                                val isChActive = idx == activeChIdx
                                                Surface(
                                                    color = if (isChActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color(0x22FFFFFF),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { controller.seekToMs((ch.startSecs * 1000.0).toLong()) }
                                                ) {
                                                    Text(
                                                        "${fmtSecs(ch.startSecs.toLong())} • ${ch.title}",
                                                        color = if (isChActive) MaterialTheme.colorScheme.primary else Color.White,
                                                        fontWeight = if (isChActive) FontWeight.Bold else FontWeight.Normal,
                                                        fontSize = 12.sp,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(10.dp)
                                                    )
                                                }
                                            }
                                            if (bundle.chapters.size > 20) {
                                                item {
                                                    OutlinedButton(
                                                        onClick = { showChaptersSheet = true },
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(tr("common.view_all"), color = Color.White, fontSize = 12.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    1 -> {
                                        if (controller.queue.isEmpty()) {
                                            itemsIndexed(relatedVideos.take(20)) { _, rel ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { onPlayVideo(rel) }
                                                        .padding(vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    AsyncImage(
                                                        model = rel.thumbnail,
                                                        contentDescription = rel.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.size(84.dp, 48.dp).clip(RoundedCornerShape(6.dp))
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(rel.title, color = Color.White, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        } else {
                                            itemsIndexed(controller.queue) { qi, qv ->
                                                val isCur = qi == controller.queueIndex
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(if (isCur) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent, RoundedCornerShape(8.dp))
                                                        .clickable { controller.playQueueAt(qi) }
                                                        .padding(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    AsyncImage(
                                                        model = qv.thumbnail,
                                                        contentDescription = qv.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.size(72.dp, 40.dp).clip(RoundedCornerShape(6.dp))
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(qv.title, color = Color.White, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    }
                                    else -> {
                                        if (commentsLoading && comments.isEmpty()) {
                                            item {
                                                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                                                }
                                            }
                                        } else {
                                            itemsIndexed(comments, key = { idx, cm -> "fsc_${cm.id}_$idx" }) { _, cm ->
                                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                                    Text("${cm.author} • ${cm.published}", color = Color(0xAAFFFFFF), fontSize = 10.sp)
                                                    Text(cm.text, color = Color.White, fontSize = 12.sp, lineHeight = 16.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                controller.error?.let { err ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xD9000000))
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(err, color = Color.White, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = { controller.retryCurrent() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("common.retry"))
                            }
                        }
                    }
                }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        if (isTabletWatch) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .displayCutoutPadding()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.64f)
                        .fillMaxHeight()
                        .padding(start = 16.dp, top = 12.dp, end = 12.dp)
                ) {
                    playerBox(
                        Modifier
                            .fillMaxWidth()
                            .then(
                                if (cfg.screenHeightDp < 520) {
                                    Modifier.heightIn(max = (cfg.screenHeightDp * 0.56f).dp)
                                } else Modifier
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                            .aspectRatio(16f / 9f, matchHeightConstraintsFirst = cfg.screenHeightDp < 520)
                    )
                    if (controller.ambientMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(bottom = 36.dp)
                    ) {
                    if (bundle == null) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(180.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (controller.loading) CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    } else {
                        val activeDownload = downloadManager.findActiveForVideo(bundle.video.id)
                        val completedDownload = downloadManager.findCompletedForVideo(bundle.video.id)
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (!settings.hideDescription) {
                                            Modifier.clickable {
                                                tabletRightPane = if (tabletRightPane == "description") "related" else "description"
                                            }
                                        } else Modifier
                                    )
                                    .accentGlow(thumbAccent, 0.28f)
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(
                                    text = bundle.title,
                                    fontSize = 20.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Spacer(Modifier.height(4.dp))
                                val meta = listOfNotNull(
                                    if (!settings.hideViewCounts) bundle.viewsText.takeIf { it.isNotBlank() } else null,
                                    bundle.dateText.takeIf { it.isNotBlank() },
                                    if (controller.isOfflineMode) tr("mobile.offline_ready") else null,
                                    if (!settings.hideDescription) tr("common.more") else null
                                ).joinToString(" • ")
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(meta, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
                                    if (bundle.dearrowApplied) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.clickable(enabled = !bundle.originalTitle.isNullOrBlank()) {
                                                showOriginalTitle = !showOriginalTitle
                                            }
                                        ) {
                                            Text(
                                                "DeArrow",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (showOriginalTitle && !bundle.originalTitle.isNullOrBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "${tr("mobile.original_title")}: ${bundle.originalTitle}",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = bundle.channelId.isNotBlank()) {
                                        if (bundle.channelId.isNotBlank()) onOpenChannel(bundle.channelId)
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ChannelAvatar(name = bundle.channelName, avatarUrl = bundle.channelAvatar, size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bundle.channelName,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    bundle.subscribersText?.let {
                                        Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (!controller.isOfflineMode && bundle.channelId.isNotBlank()) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                WeTubeRepository.toggleSubscribe(bundle.channelId, bundle.channelName, bundle.channelAvatar)
                                                    .onSuccess {
                                                        subscribed = it.subscribed
                                                        onSubscriptionChanged()
                                                    }
                                            }
                                        },
                                        shape = RoundedCornerShape(20.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                        colors = if (subscribed) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onBackground,
                                            contentColor = MaterialTheme.colorScheme.background
                                        )
                                    ) {
                                        Text(tr(if (subscribed) "chan.subscribed" else "chan.subscribe"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        item {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(vertical = 8.dp)
                            ) {
                                item {
                                    val likes = bundle.likesCount?.let { formatCompactCount(it) }
                                        ?: bundle.likesText?.takeIf { it.isNotBlank() }
                                        ?: tr("watch.like")
                                    val liked = bundle.userRating == 1
                                    val disliked = bundle.userRating == -1
                                    val fxHaptic = com.wfsproject.wetubestream.ui.fx.rememberFxHaptic()
                                    var likeBurstTick by remember { mutableIntStateOf(0) }
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(20.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        if (!liked) {
                                                            likeBurstTick++
                                                            fxHaptic(com.wfsproject.wetubestream.ui.fx.FxHaptic.Confirm)
                                                        }
                                                        controller.updateUserRating(if (liked) 0 else 1)
                                                    }
                                                    .padding(horizontal = 4.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    com.wfsproject.wetubestream.ui.fx.FxLikeBurst(likeBurstTick, size = 44.dp)
                                                    Icon(
                                                        Icons.Default.ThumbUp,
                                                        contentDescription = tr("watch.like"),
                                                        tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                Text(likes, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground)
                                            }
                                            Text("  |  ", color = MaterialTheme.colorScheme.outline)
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { controller.updateUserRating(if (disliked) 0 else -1) }
                                                    .padding(horizontal = 4.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.ThumbDown,
                                                    contentDescription = tr("watch.dislike"),
                                                    tint = if (disliked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                                bundle.dislikes?.let { d ->
                                                    Spacer(Modifier.width(5.dp))
                                                    Text(formatCompactCount(d), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (disliked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (!bundle.liveChatToken.isNullOrBlank()) {
                                    item { ActionPill(Icons.AutoMirrored.Filled.Comment, tr("mobile.live_chat")) { showLiveChatSheet = true } }
                                }
                                if (controller.queue.isNotEmpty()) {
                                    item { ActionPill(Icons.AutoMirrored.Filled.QueueMusic, "${tr("mobile.queue")} (${controller.queue.size})") { showQueueSheet = true } }
                                }
                                if (bundle.captions.isNotEmpty()) {
                                    item {
                                        ActionPill(
                                            Icons.Default.Subtitles,
                                            tr("mobile.transcript"),
                                            highlighted = tabletRightPane == "transcript"
                                        ) {
                                            tabletRightPane = if (tabletRightPane == "transcript") "related" else "transcript"
                                        }
                                    }
                                }
                                item { ActionPill(Icons.Default.Share, tr("watch.share")) { shareVideoLink(context, bundle.video.id, bundle.title) } }
                                if (!controller.isOfflineMode) {
                                    item {
                                        val dlLabel = when {
                                            activeDownload != null -> "${(activeDownload.progress * 100).toInt()}%"
                                            completedDownload != null -> tr("mobile.downloaded")
                                            else -> tr("cards.download")
                                        }
                                        ActionPill(
                                            if (completedDownload != null) Icons.Default.DownloadDone else Icons.Default.Download,
                                            dlLabel,
                                            highlighted = completedDownload != null || activeDownload != null
                                        ) {
                                            if (activeDownload == null) onDownloadVideo(bundle.video)
                                        }
                                    }
                                    item { ActionPill(Icons.AutoMirrored.Filled.PlaylistAdd, tr("watch.save")) { onSavePlaylistVideo(bundle.video) } }
                                }
                                item { ActionPill(Icons.Default.Headphones, tr("player.audio_only"), highlighted = controller.audioOnly) { controller.toggleAudioOnly() } }
                                item {
                                    ActionPill(Icons.Default.BookmarkAdd, tr("watch.notes")) {
                                        noteTimestampSecs = controller.positionMs / 1000.0
                                        showNoteDialog = true
                                    }
                                }
                            }
                        }
                        if (!settings.hideComments && !bundle.commentsToken.isNullOrBlank()) {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { openComments() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text(tr("shorts.comments"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        bundle.commentCountText?.takeIf { it.isNotBlank() }?.let { cnt ->
                                            Spacer(Modifier.width(8.dp))
                                            Text(cnt, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                        }
                                        Spacer(Modifier.weight(1f))
                                        Text(tr("mobile.tap_to_view"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        if (notes.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${tr("watch.notes")} (${notes.size})",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = exportNotesMarkdown, modifier = Modifier.size(48.dp)) {
                                        Icon(
                                            Icons.Default.Share,
                                            contentDescription = tr("mobile.export_notes"),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            items(notes, key = { "tn_${it.id}" }) { n ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { controller.seekToMs((n.timestampSecs * 1000.0).toLong()) }
                                ) {
                                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(fmtSecs(n.timestampSecs.toLong()), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.width(10.dp))
                                        Text(n.note, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                        IconButton(onClick = {
                                            scope.launch {
                                                WeTubeRepository.deleteNote(n.id)
                                                WeTubeRepository.getNotes(bundle.video.id).onSuccess { notes = it }
                                            }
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
                val hasRightPane = bundle != null && (
                    tabletRightPane != "related" ||
                        controller.queue.isNotEmpty() ||
                        (!settings.hideChapters && bundle.chapters.isNotEmpty()) ||
                        (!settings.hideRelated && relatedVideos.isNotEmpty())
                    )
                if (bundle != null && hasRightPane) {
                    if (foldState.posture == DevicePosture.Book) {
                        Spacer(Modifier.width(foldState.hingeSizeDp.dp.coerceAtLeast(12.dp)))
                    }
                    when (tabletRightPane) {
                        "comments" -> Column(
                            modifier = Modifier
                                .weight(0.36f)
                                .fillMaxHeight()
                                .padding(top = 12.dp, end = 16.dp, bottom = 12.dp)
                        ) {
                            CommentsPaneBody(
                                showTitle = true,
                                onDismissAfterSeek = {},
                                listModifier = Modifier.fillMaxWidth().weight(1f),
                                onCloseInline = { tabletRightPane = "related" }
                            )
                        }
                        "description" -> Column(
                            modifier = Modifier
                                .weight(0.36f)
                                .fillMaxHeight()
                                .padding(top = 12.dp, end = 16.dp, bottom = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    tr("common.more"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { tabletRightPane = "related" },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider()
                            DescriptionPaneList(
                                onDismissAfterSeek = {},
                                modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 10.dp)
                            )
                        }
                        "transcript" -> Column(
                            modifier = Modifier
                                .weight(0.36f)
                                .fillMaxHeight()
                                .padding(top = 12.dp, end = 16.dp, bottom = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                            ) {
                                Text(
                                    text = tr("mobile.transcript"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { tabletRightPane = "related" },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider()
                            TranscriptContent(
                                captions = bundle.captions,
                                currentPosSecs = controller.positionMs / 1000.0,
                                tr = tr,
                                onSeek = { secs -> controller.seekToMs((secs * 1000.0).toLong()) },
                                fillHeight = true,
                                modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp)
                            )
                        }
                        else -> {
                            val tabletRelListState = rememberLazyListState()
                            LaunchedEffect(tabletRelListState, relatedCont, relatedLoadingMore, relatedLoadMoreError) {
                                snapshotFlow {
                                    val total = tabletRelListState.layoutInfo.totalItemsCount
                                    val last = tabletRelListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                                    total > 0 && last >= total - 4 && relatedLoadMoreError == null
                                }.distinctUntilChanged().collect { nearEnd ->
                                    if (nearEnd && !relatedCont.isNullOrBlank() && !relatedLoadingMore) {
                                        loadMoreRelated(manualRetry = false)
                                    }
                                }
                            }
                            LazyColumn(
                                state = tabletRelListState,
                                modifier = Modifier.weight(0.36f).fillMaxHeight(),
                                contentPadding = PaddingValues(top = 12.dp, end = 16.dp, bottom = 36.dp)
                            ) {
                            if (controller.queue.isNotEmpty()) {
                                item {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .clickable { showQueueSheet = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "${tr("mobile.queue")} (${controller.queueIndex + 1}/${controller.queue.size})",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(tr("common.view_all"), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                            if (!settings.hideChapters && bundle.chapters.isNotEmpty()) {
                                item {
                                    Text(
                                        tr("watch.chapters"),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        itemsIndexed(bundle.chapters.take(20)) { idx, ch ->
                                            val nextEnd = bundle.chapters.getOrNull(idx + 1)?.startSecs
                                                ?: bundle.durationSecs.toDouble().coerceAtLeast(ch.startSecs + 5.0)
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                OutlinedButton(
                                                    onClick = { controller.seekToMs((ch.startSecs * 1000.0).toLong()) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Text("${fmtSecs(ch.startSecs.toLong())} • ${ch.title}", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                IconButton(
                                                    onClick = { controller.setAbLoopRange(ch.startSecs, nextEnd, ch.title) },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Repeat,
                                                        contentDescription = tr("player.ab_loop"),
                                                        tint = if (controller.abLoopLabel == ch.title) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (bundle.chapters.size > 20) {
                                            item {
                                                OutlinedButton(
                                                    onClick = { showChaptersSheet = true },
                                                    shape = RoundedCornerShape(10.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Text(tr("common.view_all"), fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    }
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                }
                            }
                            if (!settings.hideRelated && relatedVideos.isNotEmpty()) {
                                itemsIndexed(relatedVideos, key = { idx, rel -> "trel_${rel.id}_$idx" }) { _, rel ->
                                    YouTubeHorizontalVideoCard(
                                        video = rel,
                                        tr = tr,
                                        thumbWidth = 152.dp,
                                        isDownloaded = downloadManager.findCompletedForVideo(rel.id) != null,
                                        onClick = { onPlayVideo(rel) },
                                        onChannelClick = rel.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
                                            { onOpenChannel(cid) }
                                        },
                                        onDownloadClick = { onDownloadVideo(rel) },
                                        onSavePlaylistClick = { onSavePlaylistVideo(rel) },
                                        onShareClick = { shareVideoLink(context, rel.id, rel.title) },
                                        onPlayNext = onPlayNext,
                                        onAddToQueue = onAddToQueue,
                                        onBlockChannel = onBlockChannel,
                                        onCastToDesktop = onCastToDesktop,
                                        onQueueOnDesktop = onQueueOnDesktop,
                                        hideViewCounts = settings.hideViewCounts
                                    )
                                }
                                if (!relatedCont.isNullOrBlank()) {
                                    item(key = "trel_more") {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (relatedLoadingMore) {
                                                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.primary)
                                            } else {
                                                OutlinedButton(onClick = { loadMoreRelated(manualRetry = true) }) {
                                                    Text(if (relatedLoadMoreError != null) tr("common.retry") else tr("common.load_more"))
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
        } else {
        val isTabletop = foldState.posture == DevicePosture.Tabletop && !isFullscreen && !isInPip
        Column(modifier = Modifier.fillMaxSize()) {
            if (isTabletop) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.48f)
                        .background(Color.Black)
                        .statusBarsPadding()
                ) {
                    playerBox(Modifier.fillMaxSize())
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            tr("mobile.tabletop_mode"),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(Modifier.height(foldState.hingeSizeDp.dp.coerceAtLeast(8.dp)))
            } else {
                val playerFrameWrapper = when {
                    isFullscreen -> Modifier.fillMaxSize().background(Color.Black)
                    cfg.screenWidthDp > cfg.screenHeightDp -> {
                        Modifier
                            .fillMaxWidth()
                            .background(Color.Black)
                            .statusBarsPadding()
                            .heightIn(max = (cfg.screenHeightDp * 0.45f).dp)
                            .aspectRatio(16f / 9f, matchHeightConstraintsFirst = true)
                    }
                    else -> Modifier.fillMaxWidth().background(Color.Black).statusBarsPadding().aspectRatio(16f / 9f)
                }

                playerBox(playerFrameWrapper)
            }

            if (isFullscreen) {
                return@Column
            }

            if (!isTabletop && controller.ambientMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            if (bundle == null) {
                Box(
                    if (isTabletop) Modifier.fillMaxWidth().weight(0.52f) else Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (controller.loading) CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                return@Column
            }

            val activeDownload = downloadManager.findActiveForVideo(bundle.video.id)
            val completedDownload = downloadManager.findCompletedForVideo(bundle.video.id)
            val phoneWatchListState = rememberLazyListState()
            LaunchedEffect(phoneWatchListState, relatedCont, relatedLoadingMore, relatedLoadMoreError) {
                snapshotFlow {
                    val total = phoneWatchListState.layoutInfo.totalItemsCount
                    val last = phoneWatchListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                    total > 0 && last >= total - 4 && relatedLoadMoreError == null
                }.distinctUntilChanged().collect { nearEnd ->
                    if (nearEnd && !relatedCont.isNullOrBlank() && !relatedLoadingMore) {
                        loadMoreRelated(manualRetry = false)
                    }
                }
            }

            LazyColumn(
                state = phoneWatchListState,
                modifier = (if (isTabletop) Modifier.fillMaxWidth().weight(0.52f) else Modifier.fillMaxSize())
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .accentGlow(thumbAccent, 0.28f)
                            .then(if (!settings.hideDescription) Modifier.clickable { showDescriptionSheet = true } else Modifier)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = bundle.title,
                            fontSize = 18.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(4.dp))
                        val meta = listOfNotNull(
                            if (!settings.hideViewCounts) bundle.viewsText.takeIf { it.isNotBlank() } else null,
                            bundle.dateText.takeIf { it.isNotBlank() },
                            if (controller.isOfflineMode) tr("mobile.offline_ready") else null,
                            if (!settings.hideDescription) tr("common.more") else null
                        ).joinToString(" • ")
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = meta,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (bundle.dearrowApplied) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.clickable(enabled = !bundle.originalTitle.isNullOrBlank()) {
                                        showOriginalTitle = !showOriginalTitle
                                    }
                                ) {
                                    Text(
                                        "DeArrow",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        if (showOriginalTitle && !bundle.originalTitle.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${tr("mobile.original_title")}: ${bundle.originalTitle}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = bundle.channelId.isNotBlank()) {
                                if (bundle.channelId.isNotBlank()) {
                                    onOpenChannel(bundle.channelId)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChannelAvatar(
                            name = bundle.channelName,
                            avatarUrl = bundle.channelAvatar,
                            size = 38.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bundle.channelName,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            bundle.subscribersText?.let {
                                Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (!controller.isOfflineMode && bundle.channelId.isNotBlank()) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        WeTubeRepository.toggleSubscribe(bundle.channelId, bundle.channelName, bundle.channelAvatar)
                                            .onSuccess {
                                                subscribed = it.subscribed
                                                onSubscriptionChanged()
                                            }
                                    }
                                },
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                colors = if (subscribed) {
                                    ButtonDefaults.filledTonalButtonColors()
                                } else {
                                    ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onBackground,
                                        contentColor = MaterialTheme.colorScheme.background
                                    )
                                }
                            ) {
                                Text(tr(if (subscribed) "chan.subscribed" else "chan.subscribe"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        item {
                            val likes = bundle.likesCount?.let { formatCompactCount(it) }
                                ?: bundle.likesText?.takeIf { it.isNotBlank() }
                                ?: tr("watch.like")
                            val liked = bundle.userRating == 1
                            val disliked = bundle.userRating == -1
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { controller.updateUserRating(if (liked) 0 else 1) }
                                            .padding(horizontal = 4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ThumbUp,
                                            contentDescription = tr("watch.like"),
                                            tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            likes,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                    Text("  |  ", color = MaterialTheme.colorScheme.outline)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { controller.updateUserRating(if (disliked) 0 else -1) }
                                            .padding(horizontal = 4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ThumbDown,
                                            contentDescription = tr("watch.dislike"),
                                            tint = if (disliked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        bundle.dislikes?.let { d ->
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                formatCompactCount(d),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (disliked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (!bundle.liveChatToken.isNullOrBlank()) {
                            item {
                                ActionPill(
                                    icon = Icons.AutoMirrored.Filled.Comment,
                                    label = tr("mobile.live_chat"),
                                    onClick = { showLiveChatSheet = true }
                                )
                            }
                        }
                        if (controller.queue.isNotEmpty()) {
                            item {
                                ActionPill(
                                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                                    label = "${tr("mobile.queue")} (${controller.queue.size})",
                                    onClick = { showQueueSheet = true }
                                )
                            }
                        }
                        if (bundle.captions.isNotEmpty()) {
                            item {
                                ActionPill(
                                    icon = Icons.Default.Subtitles,
                                    label = tr("mobile.transcript"),
                                    onClick = { showTranscriptSheet = true }
                                )
                            }
                        }
                        item {
                            ActionPill(
                                icon = Icons.Default.Share,
                                label = tr("watch.share"),
                                onClick = { shareVideoLink(context, bundle.video.id, bundle.title) }
                            )
                        }
                        if (!controller.isOfflineMode) {
                            item {
                                val dlLabel = when {
                                    activeDownload != null -> "${(activeDownload.progress * 100).toInt()}%"
                                    completedDownload != null -> tr("mobile.downloaded")
                                    else -> tr("cards.download")
                                }
                                val dlIcon = if (completedDownload != null) Icons.Default.DownloadDone else Icons.Default.Download
                                ActionPill(
                                    icon = dlIcon,
                                    label = dlLabel,
                                    highlighted = completedDownload != null || activeDownload != null,
                                    onClick = {
                                        if (activeDownload == null) {
                                            onDownloadVideo(bundle.video)
                                        }
                                    }
                                )
                            }
                            item {
                                ActionPill(
                                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                                    label = tr("watch.save"),
                                    onClick = { onSavePlaylistVideo(bundle.video) }
                                )
                            }
                        }
                        item {
                            ActionPill(
                                icon = Icons.Default.Headphones,
                                label = tr("player.audio_only"),
                                highlighted = controller.audioOnly,
                                onClick = { controller.toggleAudioOnly() }
                            )
                        }
                        item {
                            ActionPill(
                                icon = Icons.Default.BookmarkAdd,
                                label = tr("watch.notes"),
                                onClick = {
                                    noteTimestampSecs = controller.positionMs / 1000.0
                                    showNoteDialog = true
                                }
                            )
                        }
                    }
                }

                if (!settings.hideComments && !bundle.commentsToken.isNullOrBlank()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { openComments() }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = tr("shorts.comments"),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                bundle.commentCountText?.takeIf { it.isNotBlank() }?.let { cnt ->
                                    Spacer(Modifier.width(8.dp))
                                    Text(cnt, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                }
                                Spacer(Modifier.weight(1f))
                                Text(tr("mobile.tap_to_view"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (!settings.hideChapters && bundle.chapters.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("watch.chapters"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            itemsIndexed(bundle.chapters.take(20)) { idx, ch ->
                                val nextEnd = bundle.chapters.getOrNull(idx + 1)?.startSecs
                                    ?: bundle.durationSecs.toDouble().coerceAtLeast(ch.startSecs + 5.0)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { controller.seekToMs((ch.startSecs * 1000.0).toLong()) },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text("${fmtSecs(ch.startSecs.toLong())} • ${ch.title}", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(
                                        onClick = { controller.setAbLoopRange(ch.startSecs, nextEnd, ch.title) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Repeat,
                                            contentDescription = tr("player.ab_loop"),
                                            tint = if (controller.abLoopLabel == ch.title) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            if (bundle.chapters.size > 20) {
                                item {
                                    OutlinedButton(
                                        onClick = { showChaptersSheet = true },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(tr("common.view_all"), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }

                if (notes.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${tr("watch.notes")} (${notes.size})",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = exportNotesMarkdown, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = tr("watch.share"),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    items(notes, key = { it.id }) { n ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .clickable { controller.seekToMs((n.timestampSecs * 1000.0).toLong()) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    fmtSecs(n.timestampSecs.toLong()),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(n.note, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = {
                                    scope.launch {
                                        WeTubeRepository.deleteNote(n.id)
                                        WeTubeRepository.getNotes(bundle.video.id).onSuccess { notes = it }
                                    }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = tr("common.delete"), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                if (!settings.hideRelated && relatedVideos.isNotEmpty()) {
                    item {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                    }
                    if (!isTabletop && cfg.screenWidthDp >= 600) {
                        val relatedRows = relatedVideos.chunked(2)
                        itemsIndexed(
                            relatedRows,
                            key = { idx, pair -> "rel_row_${idx}_${pair.first().id}" }
                        ) { _, rowItems ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                rowItems.forEach { rel ->
                                    YouTubeVideoCard(
                                        video = rel,
                                        tr = tr,
                                        modifier = Modifier.weight(1f),
                                        isDownloaded = downloadManager.findCompletedForVideo(rel.id) != null,
                                        roundedCorners = true,
                                        onClick = { onPlayVideo(rel) },
                                        onChannelClick = rel.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
                                            { onOpenChannel(cid) }
                                        },
                                        onDownloadClick = { onDownloadVideo(rel) },
                                        onSavePlaylistClick = { onSavePlaylistVideo(rel) },
                                        onShareClick = { shareVideoLink(context, rel.id, rel.title) },
                                        onPlayNext = onPlayNext,
                                        onAddToQueue = onAddToQueue,
                                        onBlockChannel = onBlockChannel,
                                        onCastToDesktop = onCastToDesktop,
                                        onQueueOnDesktop = onQueueOnDesktop,
                                        hideViewCounts = settings.hideViewCounts
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        itemsIndexed(relatedVideos, key = { idx, rel -> "rel_${rel.id}_$idx" }) { _, rel ->
                            YouTubeVideoCard(
                                video = rel,
                                tr = tr,
                                isDownloaded = downloadManager.findCompletedForVideo(rel.id) != null,
                                onClick = { onPlayVideo(rel) },
                                onChannelClick = rel.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
                                    { onOpenChannel(cid) }
                                },
                                onDownloadClick = { onDownloadVideo(rel) },
                                onSavePlaylistClick = { onSavePlaylistVideo(rel) },
                                onShareClick = { shareVideoLink(context, rel.id, rel.title) },
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onBlockChannel = onBlockChannel,
                                onCastToDesktop = onCastToDesktop,
                                onQueueOnDesktop = onQueueOnDesktop,
                                hideViewCounts = settings.hideViewCounts
                            )
                        }
                    }
                    if (!relatedCont.isNullOrBlank()) {
                        item(key = "rel_more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (relatedLoadingMore) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.primary)
                                } else {
                                    OutlinedButton(onClick = { loadMoreRelated(manualRetry = true) }) {
                                        Text(if (relatedLoadMoreError != null) tr("common.retry") else tr("common.load_more"))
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

    if (showSettingsSheet && bundle != null) {
        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
            ) {
                val qualitySummary = when {
                    controller.audioOnly -> tr("player.audio_only")
                    controller.currentQuality == 0 && controller.activeVideoHeight > 0 ->
                        "${tr("player.quality_auto")} (${controller.activeVideoHeight}p)"
                    controller.currentQuality == 0 -> tr("player.quality_auto")
                    else -> "${controller.currentQuality}p"
                }
                SettingSheetItem(Icons.Default.Tune, tr("player.quality"), qualitySummary) {
                    showSettingsSheet = false
                    showQualityDialog = true
                }
                SettingSheetItem(Icons.Default.Speed, tr("player.speed"), "${controller.speed}x") {
                    showSettingsSheet = false
                    showSpeedDialog = true
                }
                if (bundle.captions.isNotEmpty()) {
                    SettingSheetItem(
                        Icons.Default.ClosedCaption,
                        tr("player.captions"),
                        controller.activeCaptionLang ?: tr("common.off")
                    ) {
                        showSettingsSheet = false
                        showCaptionsDialog = true
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Headphones, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(tr("player.audio_only"), fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Switch(checked = controller.audioOnly, onCheckedChange = { controller.toggleAudioOnly() })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(tr("mobile.autoplay_next"), fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Switch(checked = controller.autoplayNext, onCheckedChange = { controller.toggleAutoplay() })
                }
                SettingSheetItem(
                    Icons.AutoMirrored.Filled.QueueMusic,
                    tr("mobile.queue"),
                    "${controller.queue.size}"
                ) {
                    showSettingsSheet = false
                    showQueueSheet = true
                }
                SettingSheetItem(
                    Icons.Default.Repeat,
                    tr("player.ab_loop"),
                    controller.abLoopSummary ?: tr("common.off")
                ) {
                    showSettingsSheet = false
                    controller.cycleAbLoop()
                }
                SettingSheetItem(
                    Icons.Default.NightsStay,
                    tr("mobile.sleep_timer"),
                    controller.sleepTimerLabel ?: tr("common.off")
                ) {
                    showSettingsSheet = false
                    showSleepSheet = true
                }
                SettingSheetItem(
                    Icons.Default.Tune,
                    trOr(tr, "mobile.playback_extras", "Playback extras"),
                    listOfNotNull(
                        if (com.wfsproject.wetubestream.player.PlaybackExtras.skipSilence) trOr(tr, "mobile.skip_silence", "Skip silence") else null,
                        if (com.wfsproject.wetubestream.player.PlaybackExtras.fadeEnabled) trOr(tr, "mobile.fade_tracks", "Fade between tracks") else null
                    ).joinToString(" · ").ifEmpty { tr("common.off") }
                ) {
                    showSettingsSheet = false
                    showExtrasSheet = true
                }
                val fxSummary = buildString {
                    append(
                        when (controller.audioPreset) {
                            "flat" -> tr("mobile.eq_flat")
                            "bass" -> tr("mobile.eq_bass")
                            "voice" -> tr("mobile.eq_voice")
                            "cinema" -> tr("mobile.eq_cinema")
                            "night" -> tr("mobile.eq_night")
                            "custom" -> tr("mobile.eq_custom")
                            else -> controller.audioPreset.replaceFirstChar { it.uppercaseChar() }
                        }
                    )
                    if (controller.audioBoostMb > 0) {
                        append(" · +${String.format(Locale.US, "%.1f", controller.audioBoostMb / 100f)} dB")
                    }
                    if (controller.karaokeMode != "off") {
                        append(" · ${tr("mobile.karaoke_mode")}")
                    }
                }
                SettingSheetItem(
                    Icons.Default.GraphicEq,
                    tr("mobile.audio_fx"),
                    fxSummary
                ) {
                    showSettingsSheet = false
                    showAudioFxSheet = true
                }
                if (bundle.captions.isNotEmpty()) {
                    SettingSheetItem(
                        Icons.Default.Subtitles,
                        tr("mobile.transcript"),
                        "${bundle.captions.size}"
                    ) {
                        showSettingsSheet = false
                        showTranscriptSheet = true
                    }
                }
                SettingSheetItem(
                    Icons.Default.Lock,
                    tr("mobile.lock_screen"),
                    if (screenLocked) "ON" else tr("common.off")
                ) {
                    showSettingsSheet = false
                    screenLocked = true
                    unlockHintVisible = true
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.LightMode, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(tr("mobile.ambient_mode"), fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = controller.ambientMode,
                        onCheckedChange = { on ->
                            onPatchSettings { put("ambient_mode", on) }
                        }
                    )
                }
                SettingSheetItem(
                    Icons.Default.Info,
                    tr("mobile.stats_for_nerds"),
                    if (showStatsOverlay) "ON" else tr("common.off")
                ) {
                    showSettingsSheet = false
                    showStatsOverlay = !showStatsOverlay
                }
            }
        }
    }

    if (showDescriptionSheet && bundle != null) {
        ModalBottomSheet(onDismissRequest = { showDescriptionSheet = false }) {
            DescriptionPaneList(
                onDismissAfterSeek = { showDescriptionSheet = false },
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp)
            )
        }
    }

    if (showCommentsSheet) {
        val commentsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCommentsSheet = false },
            sheetState = commentsSheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp)
            ) {
                CommentsPaneBody(
                    showTitle = true,
                    onDismissAfterSeek = { showCommentsSheet = false },
                    listModifier = Modifier.fillMaxWidth().heightIn(max = 460.dp)
                )
            }
        }
    }

    if (showQualityDialog && bundle != null) {
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            title = { Text(tr("player.quality")) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    val isAuto = controller.currentQuality == 0
                    val autoTitle = buildString {
                        if (isAuto) append("✓ ")
                        append(tr("player.quality_auto"))
                        if (isAuto && controller.activeVideoHeight > 0) {
                            append(" (${controller.activeVideoHeight}p)")
                        }
                    }
                    TextButton(
                        onClick = {
                            showQualityDialog = false
                            controller.switchQuality(0)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                autoTitle,
                                fontWeight = if (isAuto) FontWeight.Bold else FontWeight.Normal,
                                color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                tr("player.quality_auto_desc"),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    bundle.qualities.forEach { q ->
                        val active = controller.currentQuality == q
                        val label = when {
                            q >= 2160 -> "${q}p 4K"
                            q >= 720 -> "${q}p HD"
                            else -> "${q}p"
                        }
                        TextButton(
                            onClick = {
                                showQualityDialog = false
                                controller.switchQuality(q)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (active) "✓ $label" else label,
                                modifier = Modifier.fillMaxWidth(),
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showQualityDialog = false }) { Text(tr("common.ok")) } }
        )
    }

    if (showSpeedDialog) {
        PlaybackSpeedSheet(
            controller = controller,
            tr = tr,
            onDismiss = { showSpeedDialog = false }
        )
    }

    if (showChaptersSheet && bundle != null && bundle.chapters.isNotEmpty()) {
        ChaptersBottomSheet(
            chapters = bundle.chapters,
            currentPosSecs = controller.positionMs / 1000L,
            tr = tr,
            onSeekTo = { secs -> controller.seekToMs(secs * 1000L) },
            onDismiss = { showChaptersSheet = false }
        )
    }

    if (showCaptionsDialog && bundle != null) {
        AlertDialog(
            onDismissRequest = { showCaptionsDialog = false },
            title = { Text(tr("player.captions")) },
            text = {
                LazyColumn {
                    item {
                        TextButton(onClick = {
                            showCaptionsDialog = false
                            controller.selectCaption(null)
                        }) {
                            Text(if (controller.activeCaptionLang == null) "✓ ${tr("common.off")}" else tr("common.off"))
                        }
                    }
                    items(bundle.captions) { cap ->
                        TextButton(onClick = {
                            showCaptionsDialog = false
                            controller.selectCaption(cap)
                        }) {
                            val active = controller.activeCaptionLang == cap.lang
                            Text(if (active) "✓ ${cap.name}" else cap.name)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCaptionsDialog = false }) { Text(tr("common.ok")) } }
        )
    }

    if (showNoteDialog && bundle != null) {
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("${tr("watch.notes")} @ ${fmtSecs(noteTimestampSecs.toLong())}") },
            text = {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text(tr("watch.notes")) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = noteDraft.trim().isNotEmpty(),
                    onClick = {
                        val text = noteDraft.trim()
                        if (text.isEmpty()) return@Button
                        val capturedSecs = noteTimestampSecs
                        noteDraft = ""
                        showNoteDialog = false
                        scope.launch {
                            WeTubeRepository.addNote(bundle.video, capturedSecs, text)
                            WeTubeRepository.getNotes(bundle.video.id).onSuccess { notes = it }
                        }
                    }
                ) { Text(tr("watch.add")) }
            },
            dismissButton = { TextButton(onClick = { showNoteDialog = false }) { Text(tr("common.cancel")) } }
        )
    }

    if (showQueueSheet) {
        QueueBottomSheet(controller = controller, tr = tr, onDismiss = { showQueueSheet = false })
    }

    if (showSleepSheet) {
        SleepTimerSheet(controller = controller, tr = tr, onDismiss = { showSleepSheet = false })
    }
    if (showExtrasSheet) {
        PlaybackExtrasSheet(controller = controller, tr = tr, onDismiss = { showExtrasSheet = false })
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

    if (showTranscriptSheet && bundle != null) {
        TranscriptSheet(
            captions = bundle.captions,
            currentPosSecs = controller.positionMs / 1000.0,
            tr = tr,
            onSeek = { secs -> controller.seekToMs((secs * 1000.0).toLong()) },
            onDismiss = { showTranscriptSheet = false }
        )
    }

    val chatToken = bundle?.liveChatToken
    if (showLiveChatSheet && bundle != null && !chatToken.isNullOrBlank()) {
        LiveChatSheet(
            liveChatToken = chatToken,
            tr = tr,
            channelId = bundle.channelId,
            videoId = bundle.video.id,
            signedIn = signedIn,
            liveChatAllToken = bundle.liveChatAllToken,
            onDismiss = { showLiveChatSheet = false }
        )
    }
}

@Composable
private fun TimestampLinkText(
    text: String,
    style: TextStyle,
    linkColor: Color,
    onSeekSecs: (Double) -> Unit
) {
    val context = LocalContext.current
    val currentOnSeek by rememberUpdatedState(onSeekSecs)
    val annotated = remember(text, linkColor, context) {
        val tokenRegex = Regex("""(https?://[^\s<>\[\]()"]+)|(?<![\d:])(?:(\d{1,2}):)?(\d{1,2}):(\d{2})(?![\d:])""")
        buildAnnotatedString {
            var last = 0
            for (m in tokenRegex.findAll(text)) {
                if (m.range.first > last) {
                    append(text.substring(last, m.range.first))
                }
                val url = m.groups[1]?.value
                if (!url.isNullOrBlank()) {
                    val cleanUrl = url.trimEnd('.', ',', ';', ':', '!', '?')
                    val suffix = url.substring(cleanUrl.length)
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = cleanUrl,
                            styles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                            linkInteractionListener = {
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(cleanUrl))
                                    )
                                }
                            }
                        )
                    ) {
                        append(cleanUrl)
                    }
                    if (suffix.isNotEmpty()) append(suffix)
                } else {
                    val h = m.groups[2]?.value?.toLongOrNull() ?: 0L
                    val min = m.groups[3]?.value?.toLongOrNull() ?: 0L
                    val sec = m.groups[4]?.value?.toLongOrNull() ?: 0L
                    val totalSecs = (h * 3600L + min * 60L + sec).toDouble()
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = m.value,
                            styles = TextLinkStyles(style = SpanStyle(color = linkColor, fontWeight = FontWeight.SemiBold)),
                            linkInteractionListener = { currentOnSeek(totalSecs) }
                        )
                    ) {
                        append(m.value)
                    }
                }
                last = m.range.last + 1
            }
            if (last < text.length) {
                append(text.substring(last))
            }
        }
    }
    Text(text = annotated, style = style)
}

@Composable
private fun YouTubeSeekBar(
    playedFraction: Float,
    bufferedFraction: Float,
    durationSecs: Double,
    segments: List<SponsorSegmentDto>,
    chapters: List<ChapterDto> = emptyList(),
    heatmap: List<HeatmapPointDto> = emptyList(),
    storyboard: StoryboardDto? = null,
    showHeatmap: Boolean = true,
    showStoryboard: Boolean = true,
    onScrubStart: () -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
    onScrubCancel: () -> Unit = {}
) {
    val density = LocalDensity.current
    var widthPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    var activeFrac by remember { mutableFloatStateOf(playedFraction) }
    if (!dragging) activeFrac = playedFraction
    val currentOnScrubStart by rememberUpdatedState(onScrubStart)
    val currentOnScrubChange by rememberUpdatedState(onScrubChange)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)
    val currentOnScrubCancel by rememberUpdatedState(onScrubCancel)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(activeFrac.coerceIn(0f, 1f), 0f..1f)
                if (durationSecs > 0.0) {
                    stateDescription = "${fmtSecs((activeFrac * durationSecs).toLong())} / ${fmtSecs(durationSecs.toLong())}"
                }
            }
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                    currentOnScrubEnd(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        currentOnScrubStart()
                        val frac = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                        activeFrac = frac
                        currentOnScrubChange(frac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / widthPx.toFloat()).coerceIn(0f, 1f)
                        activeFrac = frac
                        currentOnScrubChange(frac)
                    },
                    onDragEnd = {
                        dragging = false
                        currentOnScrubEnd(activeFrac)
                    },
                    onDragCancel = {
                        dragging = false
                        activeFrac = playedFraction
                        currentOnScrubCancel()
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        if (dragging && durationSecs > 0.0) {
            val hoverSecs = activeFrac * durationSecs
            val chapterTitle = remember(hoverSecs, chapters) {
                chapters.lastOrNull { it.startSecs <= hoverSecs }?.title
            }
            val validStoryboard = storyboard?.takeIf {
                showStoryboard && it.count > 0 && it.cols > 0 && it.rows > 0 && (it.intervalMs > 0 || durationSecs > 0.0)
            }
            val sbValid = validStoryboard != null
            val bubbleW = with(density) { (if (sbValid) 128.dp else 96.dp).roundToPx() }
            val bubbleX = (activeFrac * widthPx).roundToInt().coerceIn(bubbleW / 2, (widthPx - bubbleW / 2).coerceAtLeast(bubbleW / 2))
            val bubbleOffsetY = with(density) { (if (sbValid) (-108).dp else (-48).dp).roundToPx() }
            Surface(
                color = Color(0xEE111111),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(bubbleX - bubbleW / 2, bubbleOffsetY) }
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(6.dp)
                ) {
                    if (validStoryboard != null) {
                        val sb = validStoryboard
                        val frameIdx = if (sb.intervalMs > 0) {
                            ((hoverSecs * 1000.0) / sb.intervalMs).toInt().coerceIn(0, sb.count - 1)
                        } else {
                            ((hoverSecs / durationSecs.coerceAtLeast(1.0)) * sb.count).toInt().coerceIn(0, sb.count - 1)
                        }
                        val perSheet = (sb.cols * sb.rows).coerceAtLeast(1)
                        val sheetIdx = frameIdx / perSheet
                        val cellIdx = frameIdx % perSheet
                        val col = cellIdx % sb.cols
                        val row = cellIdx / sb.cols
                        val sheetUrl = sb.urlTemplate.replace("\$M", sheetIdx.toString())
                        val pw = 112.dp
                        val ph = 63.dp
                        Box(
                            modifier = Modifier
                                .size(pw, ph)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.Black)
                        ) {
                            Box(modifier = Modifier.fillMaxSize().wrapContentSize(Alignment.TopStart, unbounded = true)) {
                                AsyncImage(
                                    model = sheetUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.FillWidth,
                                    alignment = Alignment.TopStart,
                                    modifier = Modifier
                                        .requiredSize(pw * sb.cols, ph * sb.rows)
                                        .offset(x = -pw * col, y = -ph * row)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        text = fmtSecs(hoverSecs.toLong()),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!chapterTitle.isNullOrBlank()) {
                        Text(
                            text = chapterTitle,
                            color = Color(0xCCFFFFFF),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(if (sbValid) 116.dp else 130.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        val accentColor = MaterialTheme.colorScheme.primary
        Canvas(modifier = Modifier.fillMaxWidth().height(22.dp)) {
            val cy = size.height / 2f
            val trackH = 3.dp.toPx()
            val topY = cy - trackH / 2f

            if (showHeatmap && heatmap.isNotEmpty() && durationSecs > 0.0) {
                val peak = heatmap.maxOfOrNull { it.intensity }?.coerceAtLeast(0.01f) ?: 1f
                val maxCurveH = 8.dp.toPx()
                val path = Path().apply {
                    moveTo(0f, topY)
                    for (pt in heatmap) {
                        val x = ((pt.startSecs / durationSecs).toFloat().coerceIn(0f, 1f)) * size.width
                        val h = (pt.intensity / peak).coerceIn(0f, 1f) * maxCurveH
                        lineTo(x, (topY - h).coerceAtLeast(0f))
                    }
                    lineTo(size.width, topY)
                    close()
                }
                drawPath(path, color = Color.White.copy(alpha = 0.24f))
            }

            // Unplayed background track
            drawRect(
                color = Color(0x55FFFFFF),
                topLeft = Offset(0f, topY),
                size = Size(size.width, trackH)
            )
            // Buffered portion
            val bufW = size.width * bufferedFraction.coerceIn(0f, 1f)
            if (bufW > 0f) {
                drawRect(
                    color = Color(0x99FFFFFF),
                    topLeft = Offset(0f, topY),
                    size = Size(bufW, trackH)
                )
            }
            // Played accent track
            val playW = size.width * activeFrac.coerceIn(0f, 1f)
            if (playW > 0f) {
                drawRect(
                    color = accentColor,
                    topLeft = Offset(0f, topY),
                    size = Size(playW, trackH)
                )
            }
            // Chapter divider ticks
            if (chapters.size > 1 && durationSecs > 0.0) {
                for (ch in chapters.drop(1)) {
                    val cx = ((ch.startSecs / durationSecs).toFloat().coerceIn(0f, 1f)) * size.width
                    val tickW = 2.dp.toPx()
                    drawRect(
                        color = Color(0xCC000000),
                        topLeft = Offset((cx - tickW / 2f).coerceAtLeast(0f), topY - 1f),
                        size = Size(tickW, trackH + 2f)
                    )
                }
            }
            // SponsorBlock segment markers
            if (durationSecs > 0.0) {
                for (seg in segments) {
                    val x1 = ((seg.startSecs / durationSecs).toFloat().coerceIn(0f, 1f)) * size.width
                    val x2 = ((seg.endSecs / durationSecs).toFloat().coerceIn(0f, 1f)) * size.width
                    drawRect(
                        color = sponsorColor(seg.category),
                        topLeft = Offset(x1, topY),
                        size = Size((x2 - x1).coerceAtLeast(3f), trackH)
                    )
                }
            }
            // Crisp scrubber dot
            val thumbRadius = if (dragging) 8.dp.toPx() else 6.dp.toPx()
            drawCircle(
                color = accentColor,
                radius = thumbRadius,
                center = Offset(playW.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius)), cy)
            )
        }
    }
}

@Composable
private fun ActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        color = if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun SettingSheetItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        // Title keeps its natural width (never wraps mid-word); the value takes the rest and ellipsizes.
        Text(title, fontSize = 15.sp)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun WatchSubtitleOverlay(
    controller: PlayerController,
    settings: AppSettings,
    isFullscreen: Boolean,
    controlsVisible: Boolean,
    modifier: Modifier = Modifier
) {
    val activeSubtitle = controller.activeSubtitleText()
    if (activeSubtitle.isNullOrBlank()) return
    val captionBottomPad = when {
        isFullscreen && controlsVisible -> 84.dp
        isFullscreen -> 24.dp
        controlsVisible -> 56.dp
        else -> 12.dp
    }
    val scale = settings.captionSize.coerceIn(50, 220) / 100f
    val capFontSize = ((if (isFullscreen) 18f else 13f) * scale).sp
    val capLineHeight = ((if (isFullscreen) 24f else 18f) * scale).sp
    val capFontFamily = when (settings.captionFont) {
        "serif" -> FontFamily.Serif
        "mono" -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }
    val capColor = Color((0xFF000000L or (settings.captionColor and 0xFFFFFFL)).toInt())
    val bgAlpha = (settings.captionBgOpacity.coerceIn(0, 100) / 100f)
    val capShadow = when (settings.captionEdge) {
        "none" -> null
        "shadow", "outline-shadow" -> Shadow(Color.Black, Offset(1.5f, 1.5f), 4f)
        else -> Shadow(Color.Black, Offset(1f, 1f), 2f)
    }
    Box(
        modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = captionBottomPad),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color.Black.copy(alpha = bgAlpha),
            shape = RoundedCornerShape(6.dp)
        ) {
            Text(
                text = activeSubtitle,
                color = capColor,
                fontSize = capFontSize,
                lineHeight = capLineHeight,
                fontFamily = capFontFamily,
                style = TextStyle(shadow = capShadow),
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun WatchProgressHairline(
    controller: PlayerController,
    modifier: Modifier = Modifier
) {
    val totalMs = controller.durationMs.coerceAtLeast(1L)
    val playedFraction = (controller.positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(Color(0x44FFFFFF))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(playedFraction)
                .height(2.dp)
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

@Composable
private fun WatchScrubberOverlay(
    controller: PlayerController,
    bundle: com.wfsproject.wetubestream.core.WatchBundle?,
    settings: AppSettings,
    isFullscreen: Boolean,
    dragFrac: Float,
    onScrubStart: () -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: (Float, Long) -> Unit,
    onScrubCancel: () -> Unit,
    onOpenChapters: () -> Unit,
    onLockScreen: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleFullscreen: () -> Unit,
    tr: (String) -> String,
    modifier: Modifier = Modifier
) {
    val totalMs = controller.durationMs.coerceAtLeast(1L)
    val playedFraction = (controller.positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    val bufferedFraction = (controller.bufferedPositionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    val shownFrac = if (dragFrac >= 0f) dragFrac else playedFraction
    val shownPosMs = (shownFrac * totalMs).toLong()

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (bundle?.isLive == true) {
                Surface(
                    color = YouTubeColors.LiveRed,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .clickable { controller.seekToLive() }
                ) {
                    Text(
                        "● ${tr("mobile.live").uppercase()}",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            } else {
                Text(
                    text = "${fmtSecs(shownPosMs / 1000L)} / ${fmtSecs(totalMs / 1000L)}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
            val currentSecs = shownPosMs / 1000L
            val chapterList = bundle?.chapters.orEmpty()
            val activeChapter = if (!settings.hideChapters && chapterList.isNotEmpty()) {
                chapterList.lastOrNull { it.startSecs.toLong() <= currentSecs }
                    ?: chapterList.first()
            } else null
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                activeChapter?.let { ch ->
                    Surface(
                        color = Color(0x77000000),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable(onClick = onOpenChapters)
                    ) {
                        Text(
                            text = "• ${ch.title} ›",
                            color = Color.White,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            if (isFullscreen) {
                IconButton(
                    onClick = onLockScreen,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = tr("mobile.lock_screen"),
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            if (!isFullscreen) {
                IconButton(onClick = onEnterPip, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.PictureInPictureAlt, contentDescription = tr("mobile.pip"), tint = Color.White, modifier = Modifier.size(19.dp))
                }
            }
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    contentDescription = tr("mobile.fullscreen"),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        YouTubeSeekBar(
            playedFraction = shownFrac,
            bufferedFraction = bufferedFraction,
            durationSecs = totalMs / 1000.0,
            segments = bundle?.sponsorSegments.orEmpty(),
            chapters = bundle?.chapters.orEmpty(),
            heatmap = bundle?.heatmap.orEmpty(),
            storyboard = bundle?.storyboard,
            showHeatmap = settings.showHeatmap,
            showStoryboard = settings.showStoryboard,
            onScrubStart = onScrubStart,
            onScrubChange = onScrubChange,
            onScrubEnd = { frac -> onScrubEnd(frac, totalMs) },
            onScrubCancel = onScrubCancel
        )
    }
}

@Composable
private fun WatchJumpAheadOverlay(
    controller: PlayerController,
    screenLocked: Boolean,
    isFullscreen: Boolean,
    controlsVisible: Boolean,
    tr: (String) -> String,
    modifier: Modifier = Modifier
) {
    val jumpTarget = if (!screenLocked) controller.jumpAheadTargetSecs() else null
    if (jumpTarget != null && controller.error == null && !controller.loading) {
        Surface(
            color = Color(0xDD141418),
            shape = RoundedCornerShape(20.dp),
            modifier = modifier
                .then(if (isFullscreen) Modifier.displayCutoutPadding().navigationBarsPadding() else Modifier)
                .padding(end = 14.dp, bottom = if (controlsVisible) 66.dp else 18.dp)
                .clickable { controller.seekToMs((jumpTarget * 1000.0).toLong()) }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(tr("mobile.jump_ahead"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.FastForward, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun AudioSpectrumVisualizerOverlay(
    isPlaying: Boolean,
    karaokeMode: String,
    compact: Boolean,
    tr: (String) -> String,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "audioSpectrumPhase")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * kotlin.math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "spectrumPhase"
        )
        animated
    } else {
        0.65f
    }
    val pulse = if (isPlaying) {
        (0.5f + 0.5f * kotlin.math.sin(phase * 2.0f)).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xA6070B14),
                    Color(0xC80B1324),
                    Color(0xEB05070D)
                )
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = if (compact) 8.dp else 20.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                val outerHaloSize = if (compact) 58.dp else 94.dp
                val medallionSize = if (compact) 44.dp else 70.dp
                Box(
                    modifier = Modifier
                        .size(outerHaloSize + (if (compact) 4.dp else 8.dp) * pulse)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = if (isPlaying) 0.14f + 0.12f * pulse else 0.10f))
                )
                Surface(
                    shape = CircleShape,
                    color = Color(0xC90E1629),
                    border = BorderStroke(if (compact) 1.25.dp else 1.75.dp, accent.copy(alpha = 0.78f)),
                    modifier = Modifier.size(medallionSize)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = tr("player.audio_only"),
                            tint = Color.White,
                            modifier = Modifier.size(if (compact) 23.dp else 36.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(if (compact) 8.dp else 14.dp))

            val barCount = if (compact) 12 else 24
            Canvas(
                modifier = Modifier
                    .width(if (compact) 104.dp else 236.dp)
                    .height(if (compact) 20.dp else 44.dp)
            ) {
                val slotW = size.width / barCount.toFloat()
                val barW = (slotW * 0.56f).coerceAtLeast(2.dp.toPx())
                val gap = (slotW - barW) * 0.5f
                val corner = CornerRadius(barW * 0.5f, barW * 0.5f)
                val barBrush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF38BDF8), accent, Color(0xFF818CF8))
                )
                for (i in 0 until barCount) {
                    val centerNorm = 1f - (kotlin.math.abs(i - (barCount - 1) * 0.5f) / (barCount * 0.5f))
                    val amp = if (isPlaying) {
                        val w1 = 0.5f + 0.5f * kotlin.math.sin(phase * 2.0f + i * 0.58f)
                        val w2 = 0.5f + 0.5f * kotlin.math.sin(phase * 3.0f - i * 0.37f)
                        val wave = (w1 * 0.62f + w2 * 0.38f)
                        (0.22f + 0.78f * wave * (0.45f + 0.55f * centerNorm)).coerceIn(0.18f, 1f)
                    } else {
                        (0.16f + 0.16f * centerNorm).coerceIn(0.14f, 0.36f)
                    }
                    val barH = size.height * amp
                    val left = i * slotW + gap
                    val top = size.height - barH
                    drawRoundRect(
                        brush = barBrush,
                        topLeft = Offset(left, top),
                        size = Size(barW, barH),
                        cornerRadius = corner
                    )
                }
            }

            if (!compact) {
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color(0xB30F172A),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x40FFFFFF))
                    ) {
                        Text(
                            text = tr("player.audio_only"),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (karaokeMode != "off") {
                        val karLabel = when (karaokeMode) {
                            "remove" -> tr("mobile.karaoke_remove")
                            "classic" -> tr("mobile.karaoke_classic")
                            "vocals" -> tr("mobile.karaoke_vocals")
                            else -> tr("mobile.karaoke_soft")
                        }
                        Surface(
                            color = accent.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = "${tr("mobile.karaoke_mode")}: $karLabel",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
