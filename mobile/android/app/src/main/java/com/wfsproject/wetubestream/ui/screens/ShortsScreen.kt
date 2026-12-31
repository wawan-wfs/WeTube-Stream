package com.wfsproject.wetubestream.ui.screens

import android.view.View
import android.graphics.Color as AndroidColor
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wfsproject.wetubestream.ui.fx.FxHaptic
import com.wfsproject.wetubestream.ui.fx.FxLikeBurst
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.AppSettings
import com.wfsproject.wetubestream.core.CommentDto
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.ui.components.CommentComposer
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.ui.components.ChannelAvatar
import com.wfsproject.wetubestream.ui.components.formatCompactCount
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun ShortsScreen(
    controller: PlayerController,
    settings: AppSettings = AppSettings(),
    tr: (String) -> String,
    cachedShorts: List<VideoItem>? = null,
    cachedCont: String? = null,
    initialPage: Int = 0,
    onUpdateShortsCache: (List<VideoItem>, String?) -> Unit = { _, _ -> },
    onPageChanged: (Int) -> Unit = {},
    onOpenFullPlayer: (VideoItem) -> Unit,
    onDownloadVideo: (VideoItem) -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit = {},
    onSubscriptionChanged: () -> Unit = {},
    onPatchSettings: (JsonObjectBuilder.() -> Unit) -> Unit = {},
    bottomOverlayPadding: Dp = 0.dp,
    isVisible: Boolean = true,
    refreshEpoch: Int = 0
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val fxHaptic = com.wfsproject.wetubestream.ui.fx.rememberFxHaptic()
    var shorts by remember { mutableStateOf(cachedShorts ?: emptyList()) }
    var continuation by remember { mutableStateOf(cachedCont) }
    var loading by remember { mutableStateOf(cachedShorts.isNullOrEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val ratingByVideo = remember { mutableStateMapOf<String, Int>() }
    val subscribedByChannel = remember { mutableStateMapOf<String, Boolean>() }

    var showCommentsSheet by remember { mutableStateOf(false) }
    var comments by remember { mutableStateOf<List<CommentDto>>(emptyList()) }
    var commentsCont by remember { mutableStateOf<String?>(null) }
    var commentsVideoId by remember { mutableStateOf("") }
    var commentsToken by remember { mutableStateOf<String?>(null) }
    var commentsLoading by remember { mutableStateOf(false) }
    var commentsError by remember { mutableStateOf<String?>(null) }
    var commentsVideoTitle by remember { mutableStateOf("") }
    var handingOffToWatch by remember { mutableStateOf(false) }
    var loadingMoreShorts by remember { mutableStateOf(false) }
    var shortsGen by remember { mutableIntStateOf(0) }
    var commentsGen by remember { mutableIntStateOf(0) }
    var lastRequestedShortId by remember { mutableStateOf<String?>(null) }
    var startPage by remember { mutableIntStateOf(initialPage) }

    fun loadInitial(resetPage: Boolean = false, force: Boolean = false) {
        val gen = ++shortsGen
        if (resetPage) {
            startPage = 0
            onPageChanged(0)
        }
        scope.launch {
            loading = true
            loadingMoreShorts = false
            error = null
            WeTubeRepository.getShortsFeed("", forceRefresh = force || resetPage).fold(
                onSuccess = { feed ->
                    if (gen == shortsGen) {
                        shorts = feed.videos.distinctBy { it.id }
                        continuation = feed.continuation
                        onUpdateShortsCache(shorts, feed.continuation)
                        loading = false
                    }
                },
                onFailure = { e ->
                    if (gen == shortsGen) {
                        error = e.message ?: "Could not load Shorts"
                        loading = false
                    }
                }
            )
        }
    }

    LaunchedEffect(refreshEpoch) {
        if (refreshEpoch > 0) loadInitial(resetPage = true)
    }

    LaunchedEffect(cachedShorts) {
        if (!cachedShorts.isNullOrEmpty() && shorts.isEmpty()) {
            shorts = cachedShorts
            continuation = cachedCont
            loading = false
        }
    }

    LaunchedEffect(isVisible) {
        controller.suppressAutoplayForShorts = isVisible
        if (isVisible) {
            handingOffToWatch = false
        } else {
            controller.endBoost2x()
            controller.setLooping(false)
            val curVid = controller.activeBundle?.video?.id
            if (!handingOffToWatch && curVid != null && shorts.any { it.id == curVid }) {
                controller.exoPlayer?.pause()
            }
        }
    }

    LaunchedEffect(Unit) {
        handingOffToWatch = false
        if (shorts.isEmpty()) {
            loadInitial()
        }
    }

    DisposableEffect(Unit) {
        controller.suppressAutoplayForShorts = true
        onDispose {
            controller.suppressAutoplayForShorts = false
            controller.endBoost2x()
            controller.setLooping(false)
            val curVid = controller.activeBundle?.video?.id
            val reqVid = controller.lastRequestedVideoId
            val ownsActive = (curVid != null && (curVid == lastRequestedShortId || shorts.any { it.id == curVid })) ||
                (lastRequestedShortId != null && (reqVid == lastRequestedShortId || (reqVid == null && controller.loading && curVid == null)))
            if (!handingOffToWatch && ownsActive) {
                controller.stopAndClear()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when {
            loading -> CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
            error != null || shorts.isEmpty() -> Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    error ?: tr("mobile.no_uploads_hint"),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = { loadInitial(force = true) }) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(tr("subs.refresh"))
                }
            }
            else -> {
                val pagerState = rememberPagerState(
                    initialPage = startPage.coerceIn(0, (shorts.size - 1).coerceAtLeast(0)),
                    pageCount = { shorts.size }
                )
                var doubleTapLikeVisible by remember { mutableStateOf(false) }
                var likeBurstTick by remember { mutableIntStateOf(0) }

                LaunchedEffect(doubleTapLikeVisible) {
                    if (doubleTapLikeVisible) {
                        delay(700)
                        doubleTapLikeVisible = false
                    }
                }

                LaunchedEffect(pagerState.currentPage, shorts.size, settings.shortsAutoadvance, isVisible) {
                    if (!isVisible) return@LaunchedEffect
                    onPageChanged(pagerState.currentPage)
                    val current = shorts.getOrNull(pagerState.currentPage)
                    controller.setLooping(!settings.shortsAutoadvance)
                    if (current != null && controller.activeBundle?.video?.id != current.id) {
                        lastRequestedShortId = current.id
                        controller.playVideo(current.id)
                    }
                    if (pagerState.currentPage >= shorts.size - 3 && continuation != null && !loadingMoreShorts) {
                        val tok = continuation ?: return@LaunchedEffect
                        val gen = shortsGen
                        loadingMoreShorts = true
                        scope.launch {
                            try {
                                WeTubeRepository.getShortsFeed(tok).onSuccess { more ->
                                    if (gen == shortsGen) {
                                        val seen = shorts.map { it.id }.toHashSet()
                                        val merged = shorts + more.videos.filter { it.id !in seen }
                                        shorts = merged
                                        continuation = more.continuation
                                        onUpdateShortsCache(merged, more.continuation)
                                    }
                                }
                            } finally {
                                if (gen == shortsGen) {
                                    loadingMoreShorts = false
                                }
                            }
                        }
                    }
                }

                LaunchedEffect(controller.endedEventSeq, isVisible) {
                    if (!isVisible) return@LaunchedEffect
                    val curShortId = shorts.getOrNull(pagerState.currentPage)?.id
                    if (controller.endedEventSeq > 0 &&
                        settings.shortsAutoadvance &&
                        !controller.loading &&
                        curShortId != null &&
                        controller.activeBundle?.video?.id == curShortId &&
                        pagerState.currentPage < shorts.lastIndex
                    ) {
                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                }

                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val shortItem = shorts[page]
                    val isCurrent = page == pagerState.currentPage
                    // Until this Short has loaded the player still holds the previous one:
                    // don't show (or rate) that one's details on this page
                    val activeBundle = if (isCurrent) {
                        controller.activeBundle?.takeIf { it.video.id == shortItem.id }
                    } else null

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        val isLightBg = MaterialTheme.colorScheme.background.luminance() >= 0.5f
                        val isTabletShort = maxWidth >= 600.dp || maxWidth > maxHeight
                        val sideRailOutside = isTabletShort && maxWidth >= 680.dp
                        val isCompactHeight = maxHeight < 480.dp
                        val edgeBottomPad = if (isTabletShort || isLightBg) 12.dp else bottomOverlayPadding
                        val navInsetsMod = if (isTabletShort || isLightBg) Modifier else Modifier.navigationBarsPadding()
                        val statusInsetsMod = if (isTabletShort || isLightBg) Modifier else Modifier.statusBarsPadding()
                        val outerStagePadMod = if (isTabletShort) {
                            Modifier.statusBarsPadding().navigationBarsPadding().padding(bottom = bottomOverlayPadding)
                        } else if (isLightBg) {
                            Modifier
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = bottomOverlayPadding + 8.dp)
                        } else {
                            Modifier
                        }
                        val edgeGuardPx = with(LocalDensity.current) { 48.dp.toPx() }
                        val channelSwipePx = with(LocalDensity.current) { 72.dp.toPx() }
                        val stageModifier = if (sideRailOutside) {
                            Modifier
                                .fillMaxHeight()
                                .then(if (isCompactHeight) Modifier.widthIn(min = 240.dp) else Modifier)
                                .aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF0A0A0A))
                        } else if (isTabletShort) {
                            Modifier
                                .align(Alignment.Center)
                                .fillMaxHeight(if (isCompactHeight) 0.96f else 0.92f)
                                .then(if (isCompactHeight) Modifier.widthIn(min = 240.dp) else Modifier)
                                .aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF0A0A0A))
                        } else if (isLightBg) {
                            Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(22.dp))
                                .background(Color(0xFF0A0A0A))
                        } else {
                            Modifier.fillMaxSize()
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(outerStagePadMod)
                                .pointerInput(isCurrent) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val ev = awaitPointerEvent(PointerEventPass.Final)
                                            val anyDown = ev.changes.any { it.pressed }
                                            if (!anyDown && controller.isBoost2x) {
                                                controller.endBoost2x()
                                            }
                                        }
                                    }
                                }
                                .pointerInput(isCurrent, activeBundle?.channelId, shortItem.channelId, edgeGuardPx, channelSwipePx) {
                                    var dragAccum = 0f
                                    var ignoreDrag = false
                                    detectHorizontalDragGestures(
                                        onDragStart = { startOff ->
                                            dragAccum = 0f
                                            ignoreDrag = startOff.x < edgeGuardPx || startOff.x > size.width - edgeGuardPx
                                        },
                                        onHorizontalDrag = { _, dragAmount ->
                                            if (!ignoreDrag) dragAccum += dragAmount
                                        },
                                        onDragEnd = {
                                            if (!ignoreDrag && isCurrent && dragAccum < -channelSwipePx) {
                                                val cid = activeBundle?.channelId?.takeIf { it.isNotBlank() } ?: shortItem.channelId.orEmpty()
                                                if (cid.isNotBlank()) onOpenChannel(cid)
                                            }
                                            dragAccum = 0f
                                            ignoreDrag = false
                                        },
                                        onDragCancel = {
                                            dragAccum = 0f
                                            ignoreDrag = false
                                        }
                                    )
                                }
                                .pointerInput(isCurrent, shortItem.id, activeBundle?.video?.id) {
                                    detectTapGestures(
                                        onTap = {
                                            if (isCurrent) {
                                                if (controller.error != null) controller.retryCurrent() else controller.togglePlayPause()
                                            }
                                        },
                                        onDoubleTap = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            doubleTapLikeVisible = true
                                            likeBurstTick++
                                            val prevRating = ratingByVideo[shortItem.id]
                                            ratingByVideo[shortItem.id] = 1
                                            if (activeBundle != null && activeBundle.userRating != 1) {
                                                controller.updateUserRating(1)
                                            } else {
                                                scope.launch {
                                                    // roll back when the account refused the like
                                                    WeTubeRepository.setVideoRating(shortItem.id, 1).onFailure {
                                                        if (prevRating == null) ratingByVideo.remove(shortItem.id) else ratingByVideo[shortItem.id] = prevRating
                                                    }
                                                }
                                            }
                                        },
                                        onLongPress = {
                                            if (isCurrent && !controller.loading && controller.error == null) {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                controller.startBoost2x()
                                            }
                                        }
                                    )
                                }
                        ) {
                        val curRating = ratingByVideo[shortItem.id] ?: activeBundle?.userRating ?: 0
                        val likesLabel = activeBundle?.likesCount?.let { formatCompactCount(it) }
                            ?: activeBundle?.likesText?.takeIf { it.isNotBlank() }
                            ?: tr("watch.like")
                        val pColor = MaterialTheme.colorScheme.primary
                        val activeShortTint = if (
                            (0.2126f * pColor.red + 0.7152f * pColor.green + 0.0722f * pColor.blue) < 0.25f
                        ) {
                            Color(0xFFFF4D6D)
                        } else {
                            pColor
                        }

                        val railOnLightBg = sideRailOutside && isLightBg
                        val defaultActionTint = if (railOnLightBg) MaterialTheme.colorScheme.onSurface else Color.White
                        val actionRail: @Composable (Modifier) -> Unit = { railMod ->
                            Column(
                                modifier = railMod
                                    .width(60.dp)
                                    .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 2.dp else 5.dp)
                            ) {
                                ShortActionButton(
                                    icon = Icons.Default.ThumbUp,
                                    label = likesLabel,
                                    tint = if (curRating == 1) activeShortTint else defaultActionTint,
                                    onLightBackground = railOnLightBg,
                                    onClick = {
                                        val next = if (curRating == 1) 0 else 1
                                        if (next == 1) { likeBurstTick++; fxHaptic(FxHaptic.Confirm) }
                                        ratingByVideo[shortItem.id] = next
                                        if (activeBundle != null) {
                                            controller.updateUserRating(next)
                                        } else {
                                            scope.launch {
                                                // roll back when the account refused the rating
                                                WeTubeRepository.setVideoRating(shortItem.id, next).onFailure {
                                                    ratingByVideo[shortItem.id] = curRating
                                                }
                                            }
                                        }
                                    }
                                )
                                ShortActionButton(
                                    icon = Icons.Default.ThumbDown,
                                    label = tr("watch.dislike"),
                                    tint = if (curRating == -1) activeShortTint else defaultActionTint,
                                    onLightBackground = railOnLightBg,
                                    onClick = {
                                        val next = if (curRating == -1) 0 else -1
                                        ratingByVideo[shortItem.id] = next
                                        if (activeBundle != null) {
                                            controller.updateUserRating(next)
                                        } else {
                                            scope.launch {
                                                // roll back when the account refused the rating
                                                WeTubeRepository.setVideoRating(shortItem.id, next).onFailure {
                                                    ratingByVideo[shortItem.id] = curRating
                                                }
                                            }
                                        }
                                    }
                                )
                                ShortActionButton(
                                    icon = Icons.AutoMirrored.Filled.Comment,
                                    label = activeBundle?.commentCountText?.takeIf { it.isNotBlank() } ?: tr("shorts.comments"),
                                    tint = defaultActionTint,
                                    onLightBackground = railOnLightBg,
                                    onClick = {
                                        val gen = ++commentsGen
                                        commentsVideoTitle = activeBundle?.title ?: shortItem.title
                                        commentsVideoId = shortItem.id
                                        commentsToken = activeBundle?.commentsToken
                                        comments = emptyList()
                                        commentsCont = null
                                        commentsError = null
                                        showCommentsSheet = true
                                        commentsLoading = true
                                        scope.launch {
                                            val tok = activeBundle?.commentsToken
                                                ?: WeTubeRepository.getWatchBundleForDownload(shortItem.id).getOrNull()?.commentsToken
                                            if (gen == commentsGen) commentsToken = tok
                                            if (gen == commentsGen && !tok.isNullOrBlank()) {
                                                WeTubeRepository.getComments(tok).fold(
                                                    onSuccess = { pg ->
                                                        if (gen == commentsGen) {
                                                            comments = pg.comments.distinctBy { it.id }
                                                            commentsCont = pg.continuation
                                                        }
                                                    },
                                                    onFailure = { e ->
                                                        if (gen == commentsGen) {
                                                            commentsError = e.message ?: "Failed to load comments"
                                                        }
                                                    }
                                                )
                                            }
                                            if (gen == commentsGen) {
                                                commentsLoading = false
                                            }
                                        }
                                    }
                                )
                                ShortActionButton(
                                    icon = Icons.Default.Share,
                                    label = tr("shorts.share"),
                                    tint = defaultActionTint,
                                    onLightBackground = railOnLightBg,
                                    onClick = {
                                        val resolved = activeBundle?.video ?: shortItem
                                        onShareVideo(resolved)
                                    }
                                )
                                ShortActionButton(
                                    icon = Icons.Default.Download,
                                    label = tr("cards.download"),
                                    tint = defaultActionTint,
                                    onLightBackground = railOnLightBg,
                                    onClick = {
                                        val resolved = activeBundle?.video ?: shortItem
                                        onDownloadVideo(resolved)
                                    }
                                )
                                ShortActionButton(
                                    icon = Icons.Default.Fullscreen,
                                    label = tr("nav.watch"),
                                    tint = defaultActionTint,
                                    onLightBackground = railOnLightBg,
                                    onClick = {
                                        val resolved = activeBundle?.video ?: shortItem
                                        handingOffToWatch = true
                                        controller.setLooping(false)
                                        onOpenFullPlayer(resolved)
                                    }
                                )
                                val captionsAvailable = activeBundle?.captions?.isNotEmpty() == true
                                if (captionsAvailable) {
                                    ShortActionButton(
                                        icon = Icons.Default.ClosedCaption,
                                        label = controller.activeCaptionLang?.uppercase() ?: "CC",
                                        tint = if (controller.activeCaptionLang != null) activeShortTint else defaultActionTint,
                                        onLightBackground = railOnLightBg,
                                        onClick = {
                                            val caps = activeBundle?.captions.orEmpty()
                                            if (controller.activeCaptionLang != null) {
                                                controller.selectCaption(null)
                                            } else {
                                                val chosen = caps.firstOrNull { it.lang.startsWith(settings.captionsLang.take(2), ignoreCase = true) }
                                                    ?: caps.firstOrNull()
                                                controller.selectCaption(chosen)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        val stageContent: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
                        if (isCurrent && isVisible && controller.playerReady) {
                            AndroidView(
                                factory = { ctx ->
                                    PlayerView(ctx).apply {
                                        useController = false
                                        isClickable = false
                                        isFocusable = false
                                        subtitleView?.visibility = View.GONE
                                        setShutterBackgroundColor(AndroidColor.TRANSPARENT)
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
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
                                },
                                onRelease = { pv -> pv.player = null },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Keep thumbnail visible until ExoPlayer actually renders the first video frame
                        if (!isCurrent || !isVisible || !controller.hasRenderedFirstFrame || controller.loading) {
                            AsyncImage(
                                model = shortItem.thumbnail,
                                contentDescription = shortItem.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (isCurrent && controller.loading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        } else if (isCurrent && controller.error != null) {
                            Surface(
                                color = Color(0xCC000000),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 24.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = controller.error ?: "Playback failed",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Button(onClick = { controller.retryCurrent() }) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(tr("subs.refresh"))
                                    }
                                }
                            }
                        } else if (isCurrent && !controller.isPlaying && !controller.isBuffering) {
                            Surface(
                                color = Color(0x88000000),
                                shape = CircleShape,
                                modifier = Modifier.align(Alignment.Center).size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = tr("mobile.play_pause"),
                                        tint = Color.White,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(220.dp + edgeBottomPad)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color(0xCC000000))
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .then(navInsetsMod)
                                .fillMaxWidth()
                                .padding(
                                    start = 14.dp,
                                    end = if (sideRailOutside) 14.dp else 76.dp,
                                    bottom = 28.dp + edgeBottomPad
                                )
                        ) {
                            val chId = activeBundle?.channelId?.takeIf { it.isNotBlank() } ?: shortItem.channelId.orEmpty()
                            val chName = activeBundle?.channelName?.ifBlank { shortItem.channelName } ?: shortItem.channelName
                            val title = activeBundle?.title?.ifBlank { shortItem.title } ?: shortItem.title
                            val isSub = subscribedByChannel[chId] ?: (activeBundle?.isSubscribed ?: false)
                            if (chName.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .clickable(enabled = chId.isNotBlank()) { onOpenChannel(chId) }
                                    ) {
                                        ChannelAvatar(
                                            name = chName,
                                            avatarUrl = activeBundle?.channelAvatar ?: shortItem.channelAvatar,
                                            size = 34.dp
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = "@$chName",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (chId.isNotBlank()) {
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            color = if (isSub) Color(0x99181818) else Color.White,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .heightIn(min = 28.dp)
                                                .clickable {
                                                scope.launch {
                                                    WeTubeRepository.toggleSubscribe(
                                                        chId,
                                                        chName,
                                                        activeBundle?.channelAvatar ?: shortItem.channelAvatar
                                                    ).onSuccess { res ->
                                                        subscribedByChannel[chId] = res.subscribed
                                                        onSubscriptionChanged()
                                                    }
                                                }
                                            }
                                        ) {
                                            Text(
                                                text = tr(if (isSub) "chan.subscribed" else "chan.subscribe"),
                                                color = if (isSub) Color.White else Color.Black,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            if (title.isNotBlank()) {
                                Text(
                                    text = title,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (!sideRailOutside) {
                            actionRail(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .then(statusInsetsMod)
                                    .then(navInsetsMod)
                                    .padding(top = 48.dp, end = 8.dp, bottom = 28.dp + edgeBottomPad)
                            )
                        }

                        if (isCurrent && controller.isBoost2x) {
                            Surface(
                                color = Color(0xCC000000),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.align(Alignment.TopCenter).then(statusInsetsMod).padding(top = 12.dp)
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

                        if (isCurrent) FxLikeBurst(likeBurstTick, Modifier.align(Alignment.Center), 200.dp)
                        AnimatedVisibility(
                            visible = isCurrent && doubleTapLikeVisible,
                            enter = scaleIn() + fadeIn(),
                            exit = scaleOut() + fadeOut(),
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            Surface(
                                color = Color(0x66000000),
                                shape = CircleShape,
                                modifier = Modifier.size(86.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Favorite,
                                        contentDescription = null,
                                        tint = Color(0xFFFF3366),
                                        modifier = Modifier.size(48.dp)
                                    )
                                }
                            }
                        }

                        val activeSub = if (isCurrent) controller.activeSubtitleText() else null
                        if (!activeSub.isNullOrBlank()) {
                            Surface(
                                color = Color(0xC4000000),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .then(navInsetsMod)
                                    .padding(start = 18.dp, end = if (sideRailOutside) 18.dp else 78.dp, bottom = 114.dp + edgeBottomPad)
                            ) {
                                Text(
                                    text = activeSub,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        if (isCurrent && controller.durationMs > 0L) {
                            var barWidthPx by remember { mutableIntStateOf(1) }
                            val frac = (controller.positionMs.toFloat() / controller.durationMs.toFloat()).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .then(navInsetsMod)
                                    .padding(bottom = edgeBottomPad)
                                    .height(36.dp)
                                    .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                                    .pointerInput(Unit) {
                                        detectTapGestures { offset ->
                                            val f = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                            controller.seekToMs((f * controller.durationMs).toLong())
                                        }
                                    }
                                    .pointerInput(Unit) {
                                        detectHorizontalDragGestures { change, _ ->
                                            change.consume()
                                            val f = (change.position.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                            controller.seekToMs((f * controller.durationMs).toLong())
                                        }
                                    },
                                contentAlignment = Alignment.BottomStart
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .background(Color(0x44FFFFFF))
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

                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .then(statusInsetsMod)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = tr("nav.shorts"),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            Surface(
                                color = if (settings.shortsAutoadvance) MaterialTheme.colorScheme.primary.copy(alpha = 0.9f) else Color(0x77000000),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.clickable {
                                    onPatchSettings { put("shorts_autoadvance", !settings.shortsAutoadvance) }
                                }
                            ) {
                                Text(
                                    text = tr("mobile.auto_advance"),
                                    color = if (settings.shortsAutoadvance) MaterialTheme.colorScheme.onPrimary else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        }

                        if (sideRailOutside) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .fillMaxHeight(if (isCompactHeight) 0.96f else 0.92f),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(modifier = stageModifier) {
                                    stageContent()
                                }
                                actionRail(Modifier.padding(bottom = 12.dp))
                            }
                        } else {
                            Box(modifier = stageModifier) {
                                stageContent()
                            }
                        }
                        }
                    }
                }
            }
        }
    }

    if (showCommentsSheet) {
        val sheetMaxH = (LocalConfiguration.current.screenHeightDp * 0.52f).dp.coerceIn(220.dp, 380.dp)
        val commentsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val commentsListState = rememberLazyListState()
        var replyTarget by remember(commentsVideoId) { mutableStateOf<CommentDto?>(null) }
        var repliesByComment by remember(commentsVideoId) { mutableStateOf<Map<String, List<CommentDto>>>(emptyMap()) }
        var canComment by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            WeTubeRepository.getAuthStatus().onSuccess { canComment = it.signedIn || (it.webConnected && !it.webExpired) }
        }
        LaunchedEffect(replyTarget?.id) {
            val targetId = replyTarget?.id ?: return@LaunchedEffect
            val idx = comments.indexOfFirst { it.id == targetId }
            if (idx >= 0) {
                runCatching { commentsListState.animateScrollToItem(idx) }
            }
        }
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
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    "${tr("shorts.comments")} • $commentsVideoTitle",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                if (commentsLoading && comments.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (commentsError != null && comments.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = commentsError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else if (comments.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = tr("mobile.no_results"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    LazyColumn(
                        state = commentsListState,
                        modifier = Modifier.fillMaxWidth().heightIn(max = sheetMaxH),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(comments, key = { it.id }) { c ->
                            Column {
                                Row(verticalAlignment = Alignment.Top) {
                                    ChannelAvatar(name = c.author, avatarUrl = c.authorAvatar, size = 28.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (c.isPinned) {
                                                Icon(Icons.Default.PushPin, contentDescription = tr("mobile.pinned"), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                                            }
                                            Text(
                                                "${c.author} • ${c.published}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = if (c.isCreator) FontWeight.Bold else FontWeight.Normal
                                            )
                                            if (c.hearted) {
                                                Icon(Icons.Default.Favorite, contentDescription = tr("mobile.hearted"), tint = Color(0xFFFF3366), modifier = Modifier.size(12.dp))
                                            }
                                        }
                                        Text(c.text, fontSize = 13.sp)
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
                                            .padding(start = 38.dp, top = 8.dp)
                                    ) {
                                        CommentComposer(
                                            videoId = commentsVideoId,
                                            commentsToken = commentsToken,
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
                                        modifier = Modifier.padding(start = 38.dp, top = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                                    Text(r.text, fontSize = 12.sp)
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
                                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                    commentsError?.let { errMsg ->
                                        Text(
                                            text = errMsg,
                                            color = MaterialTheme.colorScheme.error,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(bottom = 6.dp)
                                        )
                                    }
                                    OutlinedButton(
                                        enabled = !commentsLoading,
                                        onClick = {
                                            if (!commentsLoading) {
                                                val gen = commentsGen
                                                commentsLoading = true
                                                commentsError = null
                                                scope.launch {
                                                    WeTubeRepository.getComments(nextTok).fold(
                                                        onSuccess = { pg ->
                                                            if (gen == commentsGen) {
                                                                val seen = comments.map { it.id }.toHashSet()
                                                                val added = pg.comments.filter { it.id !in seen }.distinctBy { it.id }
                                                                comments = comments + added
                                                                commentsCont = if (added.isEmpty() && pg.continuation == nextTok) null else pg.continuation
                                                            }
                                                        },
                                                        onFailure = { e ->
                                                            if (gen == commentsGen) {
                                                                commentsError = e.message ?: tr("common.retry")
                                                            }
                                                        }
                                                    )
                                                    if (gen == commentsGen) {
                                                        commentsLoading = false
                                                    }
                                                }
                                            }
                                        }
                                    ) {
                                        if (commentsLoading) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(if (commentsError != null) tr("common.retry") else tr("common.load_more"))
                                    }
                                }
                            }
                        }
                    }
                }
                if (replyTarget == null) {
                    HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
                    CommentComposer(
                        videoId = commentsVideoId,
                        commentsToken = commentsToken,
                        replyTo = null,
                        tr = tr,
                        onCancelReply = {},
                        onPosted = { posted, _ ->
                            comments = listOf(posted) + comments
                            scope.launch { runCatching { commentsListState.animateScrollToItem(0) } }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onLightBackground: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 1.dp)
    ) {
        Surface(
            color = if (onLightBackground) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0x59000000),
            shape = CircleShape,
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = if (onLightBackground) MaterialTheme.colorScheme.onBackground else Color.White,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = if (onLightBackground) {
                MaterialTheme.typography.labelSmall
            } else {
                MaterialTheme.typography.labelSmall.copy(
                    shadow = Shadow(
                        color = Color(0xB3000000),
                        offset = Offset(0f, 1f),
                        blurRadius = 3f
                    )
                )
            }
        )
    }
}
