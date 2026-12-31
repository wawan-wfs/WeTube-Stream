package com.wfsproject.wetubestream.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.wfsproject.wetubestream.core.AppSettings
import com.wfsproject.wetubestream.core.CaptionDto
import com.wfsproject.wetubestream.core.Connectivity
import com.wfsproject.wetubestream.core.SponsorSegmentDto
import com.wfsproject.wetubestream.core.TranscriptCueDto
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WatchBundle
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.core.YouTubeUrlHelpers
import com.wfsproject.wetubestream.downloads.DownloadItem
import com.wfsproject.wetubestream.downloads.LocalAudioTrack
import com.wfsproject.wetubestream.downloads.LrcParser
import com.wfsproject.wetubestream.downloads.LyricLine
import com.wfsproject.wetubestream.downloads.MediaStorageExporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.put
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

data class PlayerStats(
    val videoId: String,
    val streamSource: String,
    val resolution: String,
    val fps: String,
    val videoCodec: String,
    val audioCodec: String,
    val bitrateKbps: Int,
    val bufferSecs: Double,
    val speed: Float,
    val isAbrAuto: Boolean
)

@OptIn(UnstableApi::class)
class PlayerController(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(30_000)

    private val localAndHttpDataSourceFactory = DefaultDataSource.Factory(appContext, httpDataSourceFactory)

    private var sessionController: MediaController? = null
    private var lastLocalAudioFxEditMs: Long = 0L
    private var attachedListenerPlayer: ExoPlayer? = null
    private var retryAttempt: Int = 0
    var lastRequestedVideoId: String? by mutableStateOf(null)
        private set
    private var sbNotifyEnabled: Boolean = true
    private val progressReportInFlight = AtomicBoolean(false)
    private var currentIsProgressiveMuxed: Boolean = false
    private var loadJob: Job? = null
    private var loadGeneration: Long = 0L
    private var videoAudioOnlyPref: Boolean = false
    private var lastOfflineItem: DownloadItem? = null

    val exoPlayer: ExoPlayer?
        get() = PlaybackService.sharedPlayer

    var playerReady: Boolean by mutableStateOf(false)
        private set
    var activeBundle: WatchBundle? by mutableStateOf(null)
        private set
    var loading: Boolean by mutableStateOf(false)
        private set
    var isBuffering: Boolean by mutableStateOf(false)
        private set
    var error: String? by mutableStateOf(null)
        private set
    var isPlaying: Boolean by mutableStateOf(false)
        private set
    var positionMs: Long by mutableLongStateOf(0L)
        private set
    var bufferedPositionMs: Long by mutableLongStateOf(0L)
        private set
    var durationMs: Long by mutableLongStateOf(0L)
        private set
    var speed: Float by mutableFloatStateOf(1.0f)
        private set
    var audioOnly: Boolean by mutableStateOf(false)
        private set
    var currentQuality: Int by mutableIntStateOf(0)
        private set
    var activeVideoHeight: Int by mutableIntStateOf(0)
        private set
    var autoplayNext: Boolean by mutableStateOf(true)
        private set
    var repeatOne: Boolean by mutableStateOf(false)
        private set
    var isOfflineMode: Boolean by mutableStateOf(false)
        private set
    var isMuted: Boolean by mutableStateOf(false)
        private set
    private var muteRestoreVolume: Float = 1f
    var hasRenderedFirstFrame: Boolean by mutableStateOf(false)
        private set
    var isPortraitVideo: Boolean by mutableStateOf(false)
        private set
    var activeCaptionLang: String? by mutableStateOf(null)
        private set
    var activeCaptionCues: List<TranscriptCueDto> by mutableStateOf(emptyList())
        private set
    var lastSkippedNotice: String? by mutableStateOf(null)
        private set
    var lastSkippedUuid: String? by mutableStateOf(null)
        private set

    // Queue / Antrean Putar (Wave 1)
    var queue: List<VideoItem> by mutableStateOf(emptyList())
        private set
    var queueIndex: Int by mutableIntStateOf(-1)
        private set

    // Hold-to-2x, Sleep Timer, Pinch-to-Zoom, AudioFX, Ambient, Jump Ahead (Wave 1)
    var isBoost2x: Boolean by mutableStateOf(false)
        private set
    private var savedSpeedBeforeBoost: Float = 1.0f

    var sleepRemainingSecs: Int? by mutableStateOf(null)
        private set
    var sleepEndOfVideo: Boolean by mutableStateOf(false)
        private set
    val sleepTimerLabel: String?
        get() = when {
            sleepEndOfVideo -> "End"
            sleepRemainingSecs != null -> {
                val rem = sleepRemainingSecs ?: 0
                "%02d:%02d".format(rem / 60, rem % 60)
            }
            else -> null
        }

    var zoomToFill: Boolean by mutableStateOf(false)
        private set
    var audioPreset: String by mutableStateOf("flat")
        private set
    var audioBoostMb: Int by mutableIntStateOf(0)
        private set
    var stableVolume: Boolean by mutableStateOf(false)
        private set
    var eqCustomBands: List<Float> by mutableStateOf(List(AudioEqMath.BAND_COUNT) { 0f })
        private set
    var eqPreampDb: Float by mutableFloatStateOf(0f)
        private set
    var eqBassDb: Float by mutableFloatStateOf(0f)
        private set
    var eqTrebleDb: Float by mutableFloatStateOf(0f)
    var eqLowMidDb: Float by mutableFloatStateOf(0f)
    var eqMidDb: Float by mutableFloatStateOf(0f)
    var eqPresenceDb: Float by mutableFloatStateOf(0f)
    var eqWarmthDb: Float by mutableFloatStateOf(0f)
    var eqClarityDb: Float by mutableFloatStateOf(0f)
        private set
    var eqPitchSemitones: Float by mutableFloatStateOf(0f)
        private set
    var eqSurround: Int by mutableIntStateOf(0)
        private set
    var eqReverb: String by mutableStateOf("none")
        private set
    var karaokeMode: String by mutableStateOf(KaraokeAudioProcessor.MODE_OFF)
        private set
    var karaokeStrength: Float by mutableFloatStateOf(1f)
        private set
    var ambientMode: Boolean by mutableStateOf(true)
        private set
    var jumpAheadEnabled: Boolean by mutableStateOf(true)
        private set
    var defaultSpeedSetting: Float by mutableFloatStateOf(1.0f)
        private set
    var rememberSpeedPerChannelSetting: Boolean by mutableStateOf(true)
        private set
    var seekStepMs: Long by mutableLongStateOf(10_000L)
        private set
    var captionsEnabledSetting: Boolean by mutableStateOf(false)
        private set
    var captionsLangSetting: String by mutableStateOf("en")
        private set
    var abLoopStartSecs: Double? by mutableStateOf(null)
        private set
    var abLoopEndSecs: Double? by mutableStateOf(null)
        private set
    var abLoopLabel: String? by mutableStateOf(null)
        private set
    var resumedFromSecs: Long? by mutableStateOf(null)
        private set
    var hasChannelSpeedOverride: Boolean by mutableStateOf(false)
        private set
    var progressRevision: Int by mutableIntStateOf(0)
        private set
    var endedEventSeq: Int by mutableIntStateOf(0)
        private set
    private var offlineQueueMap: Map<String, DownloadItem> = emptyMap()
    private var offlineQueueIds: List<String> = emptyList()
    val abLoopSummary: String?
        get() {
            val a = abLoopStartSecs ?: return null
            val b = abLoopEndSecs
            return when {
                b == null -> "A ${fmtAbTime(a)}…"
                !abLoopLabel.isNullOrBlank() -> "↻ $abLoopLabel"
                else -> "A ${fmtAbTime(a)} → B ${fmtAbTime(b)}"
            }
        }

    // Local Music Gallery mode
    var isLocalMusicMode: Boolean by mutableStateOf(false)
        private set
    var musicQueue: List<LocalAudioTrack> by mutableStateOf(emptyList())
        private set
    var musicQueueIndex: Int by mutableIntStateOf(-1)
        private set
    var musicShuffle: Boolean by mutableStateOf(false)
        private set
    var musicRepeatMode: Int by mutableIntStateOf(0) // 0=Off, 1=All, 2=One
        private set
    var activeMusicLyrics: List<LyricLine> by mutableStateOf(emptyList())
        private set
    val activeMusicTrack: LocalAudioTrack?
        get() = if (isLocalMusicMode) musicQueue.getOrNull(musicQueueIndex) else null

    private val audioFx = AudioFxController()
    private val audioFxPrefs by lazy {
        appContext.getSharedPreferences("wetube_audio_fx", Context.MODE_PRIVATE)
    }
    private val musicGalleryPrefs by lazy {
        appContext.getSharedPreferences("wetube_music_gallery", Context.MODE_PRIVATE)
    }
    private var prefetchedNextId: String? = null
    private var captionJob: Job? = null
    private var lyricsJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var sleepRestoreVolume: Float? = null

    private var lastSkippedBackToSecs: Double by mutableDoubleStateOf(0.0)
    private val skippedUuids = HashSet<String>()
    private var monitorJob: Job? = null
    private var pendingBundle: WatchBundle? = null
    private var pendingResumeSecs: Double = 0.0
    private var pendingOfflineItem: DownloadItem? = null
    private var pendingOfflineResumeMs: Long = 0L
    private var pendingOfflineClearQueue: Boolean = true
    private var pendingLocalTrack: LocalAudioTrack? = null
    private var pendingLocalResumeMs: Long = 0L
    private var activeBundleResolvedAtMs: Long = 0L
    private val recentAutoplayIds = ArrayDeque<String>()
    private var localMusicLibraryCatalog: List<LocalAudioTrack> = emptyList()

    fun updateLocalMusicCatalog(tracks: List<LocalAudioTrack>) {
        if (tracks.isNotEmpty()) {
            localMusicLibraryCatalog = tracks
        }
    }

    private fun recordAutoplaySeen(videoId: String?) {
        val clean = videoId?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("local:") } ?: return
        recentAutoplayIds.remove(clean)
        recentAutoplayIds.addLast(clean)
        while (recentAutoplayIds.size > 24) {
            recentAutoplayIds.removeFirst()
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            val wasPlaying = isPlaying
            isPlaying = playing
            if (wasPlaying && !playing) {
                val b = activeBundle
                if (b != null && !isOfflineMode && !isLocalMusicMode) {
                    val pos = positionMs / 1000.0
                    val dur = (durationMs / 1000.0).coerceAtLeast(b.durationSecs.toDouble())
                    scope.launch {
                        WeTubeRepository.recordProgress(b.video, pos, dur)
                        WeTubeRepository.webReportWatch("progress", b.video.id, pos, dur, false)
                        progressRevision++
                    }
                }
            }
        }

        override fun onRenderedFirstFrame() {
            hasRenderedFirstFrame = true
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                isPortraitVideo = videoSize.height > videoSize.width
            }
            if (videoSize.height > 0) {
                activeVideoHeight = mapQualityClass(videoSize.width, videoSize.height)
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            audioFx.attach(audioSessionId)
            applyAuxAndPitch()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            isBuffering = playbackState == Player.STATE_BUFFERING
            val exo = exoPlayer
            if (exo != null && exo.duration > 0) {
                durationMs = exo.duration
            }
            if (playbackState == Player.STATE_READY) {
                error = null
                retryAttempt = 0
                if (exo != null) {
                    val vs = exo.videoSize
                    if (vs.width > 0 && vs.height > 0) {
                        isPortraitVideo = vs.height > vs.width
                    }
                    audioFx.attach(exo.audioSessionId)
                    applyAuxAndPitch()
                }
                Log.i("WeTubePlayer", "Playback ready: durationMs=$durationMs")
            } else if (playbackState == Player.STATE_ENDED) {
                endedEventSeq++
                if (sleepEndOfVideo) {
                    sleepEndOfVideo = false
                    sleepTimerJob?.cancel()
                    restoreSleepVolume()
                    exo?.pause()
                    return
                }
                if (isLocalMusicMode) {
                    // Gapless multi-item playlist handles ALL/ONE automatically; when repeat=OFF at queue end,
                    // advance to a recommended library track if autoplayNext is enabled.
                    if (exo != null && exo.mediaItemCount <= 1 && musicRepeatMode == 1 && musicQueue.isNotEmpty()) {
                        playLocalMusicAt(0)
                    } else if (musicRepeatMode == 0 && autoplayNext) {
                        playSuggestedLocalMusicNext()
                    }
                    return
                }
                if (repeatOne || suppressAutoplayForShorts) return
                recordAutoplaySeen(activeBundle?.video?.id ?: lastRequestedVideoId)
                if (queueIndex in 0 until queue.lastIndex) {
                    playQueueAt(queueIndex + 1)
                } else if (queueIndex == -1 && queue.isNotEmpty()) {
                    playQueueAt(0)
                } else {
                    val finishedQueueIds = queue.map { it.id }.filter { it.isNotBlank() }.toSet()
                    val finishedOffline = lastOfflineItem
                    queue = emptyList()
                    queueIndex = -1
                    offlineQueueMap = emptyMap()
                    offlineQueueIds = emptyList()
                    if (autoplayNext) {
                        playNextRelated(excludeIds = finishedQueueIds, fallbackOfflineItem = finishedOffline)
                    }
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (!isLocalMusicMode) return
            val exo = exoPlayer ?: return
            val idx = exo.currentMediaItemIndex
            if (idx in musicQueue.indices) {
                val changed = idx != musicQueueIndex
                musicQueueIndex = idx
                val trk = musicQueue[idx]
                durationMs = if (exo.duration > 0) exo.duration else trk.durationMs
                positionMs = exo.currentPosition.coerceAtLeast(0L)
                applyAuxAndPitch()
                if (changed) {
                    if (sleepEndOfVideo && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                        exo.pause()
                        sleepEndOfVideo = false
                        sleepTimerJob?.cancel()
                        restoreSleepVolume()
                        exo.repeatMode = exoRepeatModeForMusic()
                        loadMusicLyricsFor(trk)
                        return
                    }
                    loadMusicLyricsFor(trk)
                }
            }
        }

        override fun onPlayerError(playbackException: PlaybackException) {
            Log.e(
                "WeTubePlayer",
                "Playback error (${playbackException.errorCodeName}): ${playbackException.message}",
                playbackException
            )
            val bundle = activeBundle
            if (isOfflineMode || bundle == null) {
                error = "Playback failed (${playbackException.errorCodeName}): ${playbackException.cause?.message ?: playbackException.message}"
                isBuffering = false
                return
            }

            if (retryAttempt == 0) {
                retryAttempt = 1
                val exo = exoPlayer
                if (!currentIsProgressiveMuxed && !bundle.muxedUrl.isNullOrBlank() && exo != null) {
                    Log.w("WeTubePlayer", "Falling back to progressive muxed stream")
                    attachProgressive(exo, bundle, bundle.muxedUrl, positionMs / 1000.0)
                    return
                }
                Log.w("WeTubePlayer", "Invalidating stream cache and re-resolving ${bundle.video.id}")
                val expectedGen = loadGeneration
                scope.launch {
                    loading = true
                    WeTubeRepository.invalidateStream(bundle.video.id)
                    WeTubeRepository.getWatchBundle(bundle.video.id, currentQuality, audioOnly).fold(
                        onSuccess = { fresh ->
                            if (expectedGen != loadGeneration || isOfflineMode) return@fold
                            loading = false
                            activeBundle = fresh
                            activeBundleResolvedAtMs = SystemClock.elapsedRealtime()
                            currentQuality = fresh.selectedQuality
                            exoPlayer?.let { attachMedia(it, fresh, positionMs / 1000.0) }
                        },
                        onFailure = { e ->
                            if (expectedGen == loadGeneration) {
                                loading = false
                                error = "Playback failed (${playbackException.errorCodeName}): ${e.message}"
                            }
                        }
                    )
                }
            } else {
                isBuffering = false
                error = "Playback failed (${playbackException.errorCodeName}): ${playbackException.cause?.message ?: playbackException.message}"
            }
        }
    }

    private val sessionQueueDelegate = object : PlaybackService.QueueDelegate {
        override fun hasNext(): Boolean = if (isLocalMusicMode) {
            musicQueue.isNotEmpty() && (
                musicQueueIndex < musicQueue.lastIndex ||
                    musicRepeatMode == 1 ||
                    (musicRepeatMode == 0 && autoplayNext && findSuggestedLocalMusicTrack() != null)
                )
        } else {
            (queueIndex in 0 until queue.lastIndex) || (
                autoplayNext && (
                    activeBundle?.related?.isNotEmpty() == true ||
                        (Connectivity.isOnline && (activeBundle?.video?.id ?: lastOfflineItem?.videoId)?.isNotBlank() == true)
                    )
                )
        }

        override fun hasPrevious(): Boolean = if (isLocalMusicMode) {
            musicQueue.isNotEmpty()
        } else {
            queueIndex > 0 || positionMs > 4000L
        }

        override fun seekToNext() {
            if (isLocalMusicMode) playLocalMusicNext(fromAutoAdvance = false) else playNext()
        }

        override fun seekToPrevious() {
            if (isLocalMusicMode) playLocalMusicPrevious() else playPrevious()
        }

        override fun canRecoverPlayback(): Boolean =
            activeBundle != null ||
                lastRequestedVideoId != null ||
                (isLocalMusicMode && activeMusicTrack != null) ||
                (isOfflineMode && lastOfflineItem != null)

        override fun onPlayRequested(): Boolean {
            val exo = exoPlayer
            val needsRecovery = exo == null ||
                error != null ||
                exo.playbackState == Player.STATE_IDLE ||
                exo.playbackState == Player.STATE_ENDED ||
                exo.mediaItemCount == 0 ||
                exo.playerError != null ||
                (!isOfflineMode && !isLocalMusicMode && isStreamLikelyExpired())
            if (!needsRecovery) return false
            resumePlayback()
            return true
        }
    }

    init {
        val savedBands = (audioFxPrefs.getString("eq_custom_bands", "") ?: "")
            .split(',')
            .mapNotNull { it.trim().toFloatOrNull() }
        val loaded = AudioMixerState(
            preset = audioFxPrefs.getString("audio_preset", "flat") ?: "flat",
            boostMb = audioFxPrefs.getInt("audio_boost_mb", 0),
            stableVolume = audioFxPrefs.getBoolean("stable_volume", false),
            bands = savedBands,
            preampDb = audioFxPrefs.getFloat("eq_preamp_db", 0f),
            bassDb = audioFxPrefs.getFloat("eq_bass_db", 0f),
            trebleDb = audioFxPrefs.getFloat("eq_treble_db", 0f),
            lowMidDb = audioFxPrefs.getFloat("eq_low_mid_db", 0f),
            midDb = audioFxPrefs.getFloat("eq_mid_db", 0f),
            presenceDb = audioFxPrefs.getFloat("eq_presence_db", 0f),
            warmthDb = audioFxPrefs.getFloat("eq_warmth_db", 0f),
            clarityDb = audioFxPrefs.getFloat("eq_clarity_db", 0f),
            pitchSemitones = audioFxPrefs.getFloat("eq_pitch_semitones", 0f),
            surround = audioFxPrefs.getInt("eq_surround", 0),
            reverb = audioFxPrefs.getString("eq_reverb", "none") ?: "none",
            karaokeMode = audioFxPrefs.getString("karaoke_mode", KaraokeAudioProcessor.MODE_OFF)
                ?: KaraokeAudioProcessor.MODE_OFF,
            karaokeStrength = audioFxPrefs.getFloat("karaoke_strength", 1f)
        ).normalized()
        setLocalAudioFxState(loaded)
        PlaybackService.karaokeProcessor.setStrength(loaded.karaokeStrength)
        musicShuffle = musicGalleryPrefs.getBoolean("music_shuffle", false)
        musicRepeatMode = musicGalleryPrefs.getInt("music_repeat_mode", 0).coerceIn(0, 2)
        audioFx.apply(loaded)
        PlaybackService.karaokeProcessor.setMode(loaded.karaokeMode)
        PlaybackExtras.ensureInit(appContext)
        PlaybackService.queueDelegate = sessionQueueDelegate
        connectToService()
    }

    @Volatile
    private var connectingService = false
    var suppressAutoplayForShorts by mutableStateOf(false)

    private fun connectToService() {
        if (connectingService) return
        connectingService = true
        PlaybackService.queueDelegate = sessionQueueDelegate
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({
            connectingService = false
            val newController = runCatching { future.get() }.getOrNull()
            if (newController != null && newController !== sessionController) {
                sessionController?.release()
                sessionController = newController
            }
            ensureListenerAttached()
            val exo = exoPlayer
            if (exo != null) {
                playerReady = true
                pendingLocalTrack?.let { trk ->
                    val resumeAtMs = pendingLocalResumeMs
                    pendingLocalTrack = null
                    pendingLocalResumeMs = 0L
                    if (isLocalMusicMode && musicQueue.isNotEmpty()) {
                        val idx = musicQueue.indexOfFirst { it.contentUri == trk.contentUri }
                            .takeIf { it >= 0 }
                            ?: musicQueueIndex.coerceIn(0, musicQueue.lastIndex)
                        attachLocalMusicQueue(exo, idx, startPosMs = resumeAtMs)
                    } else {
                        attachLocalMusicMediaSingle(exo, trk, startPosMs = resumeAtMs)
                    }
                } ?: pendingOfflineItem?.let { item ->
                    val clr = pendingOfflineClearQueue
                    val offResumeMs = pendingOfflineResumeMs
                    pendingOfflineItem = null
                    pendingOfflineResumeMs = 0L
                    pendingOfflineClearQueue = true
                    playOffline(item, clearOfflineQueue = clr, startPosMs = offResumeMs)
                } ?: pendingBundle?.let { b ->
                    val res = pendingResumeSecs
                    pendingBundle = null
                    attachMedia(exo, b, res)
                }
            }
            startMonitor()
        }, ContextCompat.getMainExecutor(appContext))
    }

    private fun ensureServiceConnected() {
        if (PlaybackService.sharedPlayer == null || sessionController?.isConnected != true) {
            playerReady = false
            connectToService()
        }
    }

    private fun ensureListenerAttached() {
        val exo = exoPlayer ?: return
        if (attachedListenerPlayer !== exo) {
            attachedListenerPlayer?.removeListener(playerListener)
            exo.addListener(playerListener)
            attachedListenerPlayer = exo
            exo.audioSessionId.let { if (it > 0) audioFx.attach(it) }
            applyAuxAndPitch()
        }
    }

    fun playVideo(
        videoId: String,
        quality: Int = -1,
        audioOnlyMode: Boolean? = null,
        startSecsOverride: Double? = null
    ) {
        val resolvedAudioOnly = audioOnlyMode ?: if (isLocalMusicMode || isOfflineMode) videoAudioOnlyPref else audioOnly
        if (audioOnlyMode != null) {
            videoAudioOnlyPref = audioOnlyMode
        }
        ensureServiceConnected()
        val prevBundle = activeBundle
        if (prevBundle != null && !isOfflineMode && !isLocalMusicMode) {
            val prevPos = positionMs / 1000.0
            val prevDur = (durationMs / 1000.0).coerceAtLeast(prevBundle.durationSecs.toDouble())
            scope.launch {
                WeTubeRepository.recordProgress(prevBundle.video, prevPos, prevDur)
                WeTubeRepository.webReportWatch("stop", prevBundle.video.id, prevPos, prevDur, false)
                progressRevision++
            }
        }
        // Silence whatever was playing (another video, or local music, which has no bundle)
        if (prevBundle?.video?.id != videoId) {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
            isPlaying = false
            positionMs = 0L
            durationMs = 0L
        }
        offlineQueueMap = emptyMap()
        offlineQueueIds = emptyList()
        isLocalMusicMode = false
        isOfflineMode = false
        lastOfflineItem = null
        prefetchedNextId = null
        resumedFromSecs = null
        hasChannelSpeedOverride = false
        isBoost2x = false
        clearAbLoop()
        lastRequestedVideoId = videoId
        val gen = ++loadGeneration
        loadJob?.cancel()
        loadJob = scope.launch {
            loading = true
            isBuffering = true
            error = null
            retryAttempt = 0
            hasRenderedFirstFrame = false
            isPortraitVideo = false
            activeVideoHeight = 0
            captionJob?.cancel()
            activeCaptionLang = null
            activeCaptionCues = emptyList()
            lastSkippedNotice = null
            lastSkippedUuid = null
            skippedUuids.clear()
            audioOnly = resolvedAudioOnly

            val wakeLock = runCatching {
                val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WeTubeStream:ResolveStreams")?.apply {
                    setReferenceCounted(false)
                    acquire(20_000L)
                }
            }.getOrNull()

            try {
                var result: Result<WatchBundle>? = null
                val delays = longArrayOf(1200L, 2500L)
                for (attempt in 0..2) {
                    val res = WeTubeRepository.getWatchBundle(videoId, quality, resolvedAudioOnly)
                    result = res
                    if (res.isSuccess || attempt == 2) break
                    if (gen != loadGeneration || lastRequestedVideoId != videoId || isLocalMusicMode) return@launch
                    delay(delays[attempt])
                }
                result?.fold(
                    onSuccess = { bundle ->
                        if (gen != loadGeneration || lastRequestedVideoId != videoId || isLocalMusicMode) return@fold
                        activeBundle = bundle
                        activeBundleResolvedAtMs = SystemClock.elapsedRealtime()
                        recordAutoplaySeen(bundle.video.id)
                        currentQuality = bundle.selectedQuality
                        durationMs = bundle.durationSecs * 1000L
                        loading = false
                        // Apply per-channel speed override (if enabled & saved) or global default speed
                        val channelId = bundle.channelId
                        val chSpd = if (rememberSpeedPerChannelSetting && channelId.isNotBlank()) {
                            WeTubeRepository.getChannelSpeed(channelId).getOrNull()
                        } else null
                        if (gen == loadGeneration && activeBundle?.video?.id == bundle.video.id) {
                            hasChannelSpeedOverride = chSpd != null
                            val targetSpd = when {
                                chSpd != null -> chSpd.toFloat()
                                else -> defaultSpeedSetting
                            }.coerceIn(0.25f, 4.0f)
                            speed = targetSpd
                            savedSpeedBeforeBoost = targetSpd
                        }
                        if (captionsEnabledSetting && bundle.captions.isNotEmpty() && activeCaptionLang == null) {
                            val match = bundle.captions.firstOrNull { it.lang.equals(captionsLangSetting, ignoreCase = true) }
                                ?: bundle.captions.firstOrNull { it.lang.startsWith(captionsLangSetting.take(2), ignoreCase = true) }
                                ?: bundle.captions.firstOrNull()
                            if (match != null) {
                                selectCaption(match)
                            }
                        }
                        ensureListenerAttached()
                        val exo = exoPlayer
                        val resumeAt = startSecsOverride ?: bundle.resumeSecs
                        resumedFromSecs = if (startSecsOverride == null && resumeAt >= 10.0) resumeAt.toLong() else null
                        scope.launch {
                            WeTubeRepository.webReportWatch(
                                "start",
                                bundle.video.id,
                                resumeAt,
                                bundle.durationSecs.toDouble(),
                                true
                            )
                        }
                        if (exo != null) {
                            playerReady = true
                            attachMedia(exo, bundle, resumeAt)
                        } else {
                            pendingBundle = bundle
                            pendingResumeSecs = resumeAt
                        }
                    },
                    onFailure = { e ->
                        if (gen != loadGeneration || lastRequestedVideoId != videoId) return@fold
                        loading = false
                        isBuffering = false
                        if (activeBundle?.video?.id != videoId) activeBundle = null
                        error = e.message ?: "Playback error"
                    }
                )
            } finally {
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
            }
        }
    }

    fun playOffline(item: DownloadItem, clearOfflineQueue: Boolean = true, startPosMs: Long = 0L): Boolean {
        if (item.localPlayPath.isBlank() || !MediaStorageExporter.existsUriOrFile(appContext, item.localPlayPath)) {
            error = "Downloaded file not found on device"
            return false
        }
        if (clearOfflineQueue) {
            offlineQueueMap = emptyMap()
            offlineQueueIds = emptyList()
        }
        loadJob?.cancel()
        loadGeneration++
        ensureServiceConnected()
        lastOfflineItem = item
        val videoItem = VideoItem(
            id = item.videoId,
            title = item.title,
            channelName = item.channelName,
            thumbnail = item.localThumbPath?.let { Uri.fromFile(File(it)).toString() } ?: item.thumbnail,
            durationText = item.durationText,
            durationSecs = item.durationSecs
        )
        val offlineCaptions = item.localCaptionPath
            ?.takeIf { it.isNotBlank() && File(it).exists() }
            ?.let { path ->
                listOf(
                    CaptionDto(
                        lang = item.localCaptionLang?.takeIf { it.isNotBlank() } ?: "en",
                        name = item.localCaptionName?.takeIf { it.isNotBlank() } ?: "Captions",
                        url = Uri.fromFile(File(path)).toString()
                    )
                )
            }
            ?: emptyList()
        val offlineBundle = WatchBundle(
            video = videoItem,
            title = item.title,
            channelName = item.channelName,
            durationSecs = item.durationSecs,
            hlsOnly = item.isHlsLocal,
            selectedQuality = item.quality,
            qualities = listOf(item.quality),
            captions = offlineCaptions
        )
        isLocalMusicMode = false
        isOfflineMode = true
        hasChannelSpeedOverride = false
        isBoost2x = false
        speed = defaultSpeedSetting
        savedSpeedBeforeBoost = speed
        hasRenderedFirstFrame = false
        isPortraitVideo = false
        captionJob?.cancel()
        activeCaptionLang = null
        activeCaptionCues = emptyList()
        lastSkippedNotice = null
        lastSkippedUuid = null
        clearAbLoop()
        loading = false
        error = null
        retryAttempt = 0
        audioOnly = item.audioOnly
        activeBundle = offlineBundle
        if (captionsEnabledSetting && offlineCaptions.isNotEmpty()) {
            selectCaption(offlineCaptions.first())
        }
        currentQuality = item.quality
        activeVideoHeight = item.quality
        durationMs = item.durationSecs * 1000L

        ensureListenerAttached()
        val exo = exoPlayer
        if (exo == null) {
            pendingOfflineItem = item
            pendingOfflineResumeMs = startPosMs
            pendingOfflineClearQueue = clearOfflineQueue
            return true
        }
        playerReady = true
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.channelName)
            .build()
        val uri = if (item.localPlayPath.startsWith("content://") || item.localPlayPath.startsWith("file://")) {
            Uri.parse(item.localPlayPath)
        } else {
            Uri.fromFile(File(item.localPlayPath))
        }
        if (item.isHlsLocal) {
            val mediaItem = MediaItem.Builder()
                .setUri(uri)
                .setMimeType(MimeTypes.APPLICATION_M3U8)
                .setMediaMetadata(metadata)
                .build()
            exo.setMediaSource(
                HlsMediaSource.Factory(localAndHttpDataSourceFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(mediaItem)
            )
        } else {
            val mediaItem = MediaItem.Builder()
                .setUri(uri)
                .setMediaMetadata(metadata)
                .build()
            exo.setMediaSource(
                ProgressiveMediaSource.Factory(localAndHttpDataSourceFactory)
                    .createMediaSource(mediaItem)
            )
        }
        applyPlayerOptions(exo)
        exo.seekTo(startPosMs.coerceAtLeast(0L))
        exo.prepare()
        exo.playWhenReady = true
        return true
    }

    fun playOfflineQueue(items: List<DownloadItem>, startIndex: Int = 0, shuffle: Boolean = false): Boolean {
        val valid = items.filter {
            it.videoId.isNotBlank() &&
                it.localPlayPath.isNotBlank() &&
                MediaStorageExporter.existsUriOrFile(appContext, it.localPlayPath)
        }.distinctBy { it.id }
        if (valid.isEmpty()) return false
        val targetId = items.getOrNull(startIndex)?.id
        val list = if (shuffle) valid.shuffled() else valid
        val idx = if (shuffle) {
            0
        } else {
            targetId?.let { tid -> list.indexOfFirst { it.id == tid } }?.takeIf { it >= 0 }
                ?: startIndex.coerceIn(0, list.lastIndex)
        }
        offlineQueueMap = list.associateBy { it.id }
        offlineQueueIds = list.map { it.id }
        queue = list.map { d ->
            VideoItem(
                id = d.videoId,
                title = d.title,
                channelName = d.channelName,
                thumbnail = d.localThumbPath?.let { p -> Uri.fromFile(File(p)).toString() } ?: d.thumbnail,
                durationText = d.durationText,
                durationSecs = d.durationSecs
            )
        }
        queueIndex = idx
        return playOffline(list[idx], clearOfflineQueue = false)
    }

    fun retryCurrent() {
        if (isLocalMusicMode) {
            val resumeAt = positionMs.coerceAtLeast(0L)
            if (musicQueue.isNotEmpty()) {
                val idx = musicQueueIndex.coerceIn(0, musicQueue.lastIndex)
                val exo = exoPlayer
                if (exo == null) {
                    pendingLocalTrack = musicQueue[idx]
                    pendingLocalResumeMs = resumeAt
                    ensureServiceConnected()
                } else {
                    attachLocalMusicQueue(exo, idx, startPosMs = resumeAt)
                }
            } else {
                activeMusicTrack?.let { trk ->
                    val exo = exoPlayer
                    if (exo == null) {
                        pendingLocalTrack = trk
                        pendingLocalResumeMs = resumeAt
                        ensureServiceConnected()
                    } else {
                        attachLocalMusicMediaSingle(exo, trk, startPosMs = resumeAt)
                    }
                }
            }
            return
        }
        if (isOfflineMode) {
            val resumeAt = positionMs.coerceAtLeast(0L)
            lastOfflineItem?.let { playOffline(it, clearOfflineQueue = offlineQueueIds.isEmpty(), startPosMs = resumeAt) }
            return
        }
        val vid = lastRequestedVideoId ?: activeBundle?.video?.id ?: return
        val resumeSecs = (positionMs / 1000.0).takeIf { it > 1.0 }
        retryAttempt = 0
        scope.launch {
            WeTubeRepository.invalidateStream(vid)
            playVideo(vid, currentQuality, audioOnly, startSecsOverride = resumeSecs)
        }
    }

    private fun buildSubtitleConfigs(bundle: WatchBundle): List<MediaItem.SubtitleConfiguration> {
        val lang = activeCaptionLang ?: return emptyList()
        val cap = bundle.captions.firstOrNull { it.lang == lang } ?: return emptyList()
        if (cap.url.isBlank()) return emptyList()
        return listOf(
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(cap.url))
                .setMimeType(MimeTypes.TEXT_VTT)
                .setLanguage(cap.lang)
                .setLabel(cap.name)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        )
    }

    private fun attachMedia(
        exo: ExoPlayer,
        bundle: WatchBundle,
        resumeSecs: Double,
        autoPlay: Boolean = true
    ) {
        val play = autoPlay && restorePausedId != bundle.video.id
        restorePausedId = null
        currentIsProgressiveMuxed = false
        val metadata = MediaMetadata.Builder()
            .setTitle(bundle.title)
            .setArtist(bundle.channelName)
            .setArtworkUri(Uri.parse(bundle.video.thumbnail))
            .build()

        val subs = buildSubtitleConfigs(bundle)
        val isHls = bundle.hlsOnly ||
            (!bundle.hlsUrl.isNullOrBlank() &&
                (bundle.videoUrl.isNullOrBlank() || bundle.hlsUrl.contains("/h/") || bundle.hlsUrl.contains(".m3u8")))

        if (!bundle.videoUrl.isNullOrBlank() && !bundle.audioUrl.isNullOrBlank() && !audioOnly && !bundle.hlsOnly) {
            val vSource = ProgressiveMediaSource.Factory(httpDataSourceFactory)
                .createMediaSource(
                    MediaItem.Builder()
                        .setUri(bundle.videoUrl)
                        .setMediaMetadata(metadata)
                        .setSubtitleConfigurations(subs)
                        .build()
                )
            val aSource = ProgressiveMediaSource.Factory(httpDataSourceFactory)
                .createMediaSource(MediaItem.Builder().setUri(bundle.audioUrl).setMediaMetadata(metadata).build())
            exo.setMediaSource(MergingMediaSource(true, true, vSource, aSource))
        } else if (isHls && !bundle.hlsUrl.isNullOrBlank()) {
            val hlsItem = MediaItem.Builder()
                .setUri(bundle.hlsUrl)
                .setMimeType(MimeTypes.APPLICATION_M3U8)
                .setMediaMetadata(metadata)
                .setSubtitleConfigurations(subs)
                .build()
            val hlsSource = HlsMediaSource.Factory(httpDataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(hlsItem)
            exo.setMediaSource(hlsSource)
        } else {
            val chosenUrl = when {
                audioOnly -> bundle.audioUrl ?: bundle.muxedUrl ?: bundle.hlsUrl
                else -> bundle.muxedUrl ?: bundle.videoUrl ?: bundle.audioUrl ?: bundle.hlsUrl
            }
            if (chosenUrl.isNullOrBlank()) {
                error = "No playable stream URL found"
                isBuffering = false
                return
            }
            if (chosenUrl.contains(".m3u8") || chosenUrl.contains("/h/")) {
                val hlsItem = MediaItem.Builder()
                    .setUri(chosenUrl)
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .setMediaMetadata(metadata)
                    .setSubtitleConfigurations(subs)
                    .build()
                exo.setMediaSource(
                    HlsMediaSource.Factory(httpDataSourceFactory)
                        .setAllowChunklessPreparation(true)
                        .createMediaSource(hlsItem)
                )
            } else {
                attachProgressive(exo, bundle, chosenUrl, resumeSecs, play)
                return
            }
        }

        applyPlayerOptions(exo)
        if (resumeSecs > 1.0) {
            exo.seekTo((resumeSecs * 1000.0).toLong())
        } else {
            exo.seekTo(0L)
        }
        exo.prepare()
        exo.playWhenReady = play
    }

    private fun attachProgressive(
        exo: ExoPlayer,
        bundle: WatchBundle,
        url: String,
        resumeSecs: Double,
        autoPlay: Boolean = true
    ) {
        currentIsProgressiveMuxed = true
        val metadata = MediaMetadata.Builder()
            .setTitle(bundle.title)
            .setArtist(bundle.channelName)
            .setArtworkUri(Uri.parse(bundle.video.thumbnail))
            .build()
        val item = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(metadata)
            .setSubtitleConfigurations(buildSubtitleConfigs(bundle))
            .build()
        exo.setMediaSource(ProgressiveMediaSource.Factory(httpDataSourceFactory).createMediaSource(item))
        applyPlayerOptions(exo)
        if (resumeSecs > 1.0) {
            exo.seekTo((resumeSecs * 1000.0).toLong())
        } else {
            exo.seekTo(0L)
        }
        exo.prepare()
        exo.playWhenReady = autoPlay
    }

    private fun applyPlayerOptions(exo: ExoPlayer) {
        val builder = exo.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, activeCaptionLang == null)
            .setPreferredTextLanguage(activeCaptionLang)
        if (currentQuality == 0 || activeBundle?.videoUrl != null) {
            builder.clearVideoSizeConstraints()
        } else {
            val cap = maxOf(currentQuality * 2, currentQuality)
            builder.setMaxVideoSize(cap, cap)
        }
        exo.trackSelectionParameters = builder.build()
        val effectiveRepeat = if (sleepEndOfVideo) Player.REPEAT_MODE_OFF else if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exo.repeatMode = effectiveRepeat
        applyAuxAndPitch()
    }

    private fun isStreamLikelyExpired(): Boolean {
        val b = activeBundle ?: return false
        if (isOfflineMode || isLocalMusicMode) return false
        val ageMs = if (activeBundleResolvedAtMs > 0L) {
            SystemClock.elapsedRealtime() - activeBundleResolvedAtMs
        } else 0L
        if (ageMs > 2 * 60 * 60 * 1000L) return true
        val sampleUrl = b.audioUrl ?: b.videoUrl ?: b.muxedUrl ?: b.hlsUrl ?: return false
        val expSecs = Regex("[?&/]expire[=/](\\d{9,12})").find(sampleUrl)?.groupValues?.getOrNull(1)?.toLongOrNull()
        if (expSecs != null) {
            val nowSecs = System.currentTimeMillis() / 1000L
            if (nowSecs + 90L >= expSecs) return true
        }
        return false
    }

    fun resumePlayback() {
        val exo = exoPlayer
        if (exo != null && exo.isPlaying) return
        if (isLocalMusicMode) {
            val resumeAt = positionMs.coerceAtLeast(0L)
            val cur = activeMusicTrack ?: musicQueue.firstOrNull()
            if (exo == null) {
                if (cur != null) {
                    pendingLocalTrack = cur
                    pendingLocalResumeMs = resumeAt
                    ensureServiceConnected()
                }
                return
            }
            if (error != null || exo.playerError != null || exo.playbackState == Player.STATE_IDLE || exo.mediaItemCount == 0) {
                error = null
                if (musicQueue.isNotEmpty()) {
                    attachLocalMusicQueue(exo, musicQueueIndex.coerceIn(0, musicQueue.lastIndex), startPosMs = resumeAt)
                } else if (cur != null) {
                    attachLocalMusicMediaSingle(exo, cur, startPosMs = resumeAt)
                }
                return
            }
            if (exo.playbackState == Player.STATE_ENDED) {
                exo.seekTo(0L)
                positionMs = 0L
            }
            if (exo.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                exo.playWhenReady = false
            }
            exo.playWhenReady = true
            exo.play()
            return
        }
        if (isOfflineMode) {
            val resumeAt = positionMs.coerceAtLeast(0L)
            val item = lastOfflineItem
            if (item != null && (exo == null || error != null || exo.playerError != null || exo.playbackState == Player.STATE_IDLE || exo.mediaItemCount == 0)) {
                error = null
                playOffline(item, clearOfflineQueue = offlineQueueIds.isEmpty(), startPosMs = resumeAt)
                return
            }
            if (exo != null) {
                if (exo.playbackState == Player.STATE_ENDED) {
                    exo.seekTo(0L)
                    positionMs = 0L
                }
                if (exo.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                    exo.playWhenReady = false
                }
                exo.playWhenReady = true
                exo.play()
            }
            return
        }
        val b = activeBundle
        val vid = lastRequestedVideoId ?: b?.video?.id
        if (vid != null) {
            val resumeSecs = (positionMs / 1000.0).coerceAtLeast(0.0)
            val staleOrErrored = error != null || exo?.playerError != null || isStreamLikelyExpired() || b == null
            if (staleOrErrored) {
                retryAttempt = 0
                scope.launch {
                    WeTubeRepository.invalidateStream(vid)
                    playVideo(vid, currentQuality, audioOnly, startSecsOverride = resumeSecs.takeIf { it > 1.0 })
                }
                return
            }
            if (exo == null) {
                pendingBundle = b
                pendingResumeSecs = resumeSecs
                ensureServiceConnected()
                return
            }
            if (exo.playbackState == Player.STATE_IDLE || exo.mediaItemCount == 0) {
                attachMedia(exo, b, resumeSecs, autoPlay = true)
                return
            }
            if (exo.playbackState == Player.STATE_ENDED) {
                exo.seekTo(0L)
                positionMs = 0L
            }
            // Reset suppressed state after long external focus loss so AudioFocusManager cleanly re-requests focus.
            if (exo.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                exo.playWhenReady = false
            }
            exo.playWhenReady = true
            exo.play()
            return
        }
        restoreSessionSnapshot(autoPlay = true)
    }

    fun togglePlayPause() {
        val exo = exoPlayer
        if (exo != null && exo.isPlaying) {
            exo.pause()
        } else {
            resumePlayback()
        }
    }

    fun toggleMute(): Boolean {
        val exo = exoPlayer ?: return false
        val nextMuted = !isMuted && exo.volume > 0f
        if (nextMuted) {
            muteRestoreVolume = exo.volume.takeIf { it > 0f } ?: 1f
            exo.volume = 0f
            isMuted = true
        } else {
            exo.volume = muteRestoreVolume.coerceIn(0.05f, 1f)
            isMuted = false
        }
        return true
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun seekToMs(ms: Long) {
        val clamped = ms.coerceAtLeast(0L)
        positionMs = clamped
        exoPlayer?.seekTo(clamped)
    }

    fun seekByMs(deltaMs: Long) {
        val exo = exoPlayer ?: return
        val maxDur = if (durationMs > 0) durationMs else Long.MAX_VALUE
        val target = (exo.currentPosition + deltaMs).coerceIn(0L, maxDur)
        exo.seekTo(target)
        positionMs = target
    }

    fun previewPlaybackSpeed(newSpeed: Float) {
        val clamped = newSpeed.coerceIn(0.25f, 4.0f)
        speed = clamped
        if (!isBoost2x) {
            savedSpeedBeforeBoost = clamped
            exoPlayer?.playbackParameters = PlaybackParameters(clamped, currentPitchFactor())
        }
    }

    fun commitPlaybackSpeed() {
        if (isBoost2x) return
        if (rememberSpeedPerChannelSetting || hasChannelSpeedOverride) {
            val cid = activeBundle?.channelId?.takeIf { it.isNotBlank() }
            if (cid != null) {
                hasChannelSpeedOverride = true
                val target = speed.coerceIn(0.25f, 4.0f)
                scope.launch { WeTubeRepository.setChannelSpeed(cid, target.toDouble()) }
            }
        }
    }

    fun setPlaybackSpeed(newSpeed: Float) {
        previewPlaybackSpeed(newSpeed)
        commitPlaybackSpeed()
    }

    fun setChannelSpeedOverride(enabled: Boolean) {
        val cid = activeBundle?.channelId?.takeIf { it.isNotBlank() } ?: return
        hasChannelSpeedOverride = enabled
        scope.launch {
            if (enabled) {
                WeTubeRepository.setChannelSpeed(cid, speed.toDouble())
            } else {
                WeTubeRepository.setChannelSpeed(cid, 0.0)
            }
        }
    }

    fun clearResumedHint() {
        resumedFromSecs = null
    }

    fun restartFromBeginning() {
        resumedFromSecs = null
        seekToMs(0L)
        val b = activeBundle
        if (b != null && !isOfflineMode && !isLocalMusicMode) {
            val dur = (durationMs / 1000.0).coerceAtLeast(b.durationSecs.toDouble())
            scope.launch {
                WeTubeRepository.recordProgress(b.video, 0.0, dur)
                WeTubeRepository.webReportWatch("progress", b.video.id, 0.0, dur, isPlaying)
                progressRevision++
            }
        }
    }

    fun startBoost2x() {
        if (isBoost2x) return
        savedSpeedBeforeBoost = speed
        isBoost2x = true
        exoPlayer?.playbackParameters = PlaybackParameters(2.0f, currentPitchFactor())
    }

    fun endBoost2x() {
        if (!isBoost2x) return
        isBoost2x = false
        speed = savedSpeedBeforeBoost
        exoPlayer?.playbackParameters = PlaybackParameters(savedSpeedBeforeBoost, currentPitchFactor())
    }

    fun enqueueNext(video: VideoItem) {
        if (video.id.isBlank()) return
        val base = if (queue.isEmpty() || queueIndex !in queue.indices) {
            val cur = activeBundle?.video?.takeIf { it.id.isNotBlank() && it.id != video.id }
            if (cur != null) listOf(cur) else queue
        } else {
            queue
        }
        val hasOfflineSync = offlineQueueIds.size == queue.size && base.size == queue.size
        val paired = if (hasOfflineSync) base.zip(offlineQueueIds) else base.map { it to "" }
        val currentId = base.getOrNull(if (queueIndex in base.indices) queueIndex else 0)?.id
        val cleaned = paired.filterNot { it.first.id == video.id }.toMutableList()
        val curIdx = if (currentId != null) cleaned.indexOfFirst { it.first.id == currentId } else -1
        val insertIdx = if (curIdx >= 0) (curIdx + 1).coerceAtMost(cleaned.size) else 0
        cleaned.add(insertIdx, video to "")
        queue = cleaned.map { it.first }
        if (hasOfflineSync) offlineQueueIds = cleaned.map { it.second }
        if (curIdx >= 0) queueIndex = curIdx
    }

    fun enqueueLast(video: VideoItem) {
        if (video.id.isBlank()) return
        val base = if (queue.isEmpty() || queueIndex !in queue.indices) {
            val cur = activeBundle?.video?.takeIf { it.id.isNotBlank() && it.id != video.id }
            if (cur != null) listOf(cur) else queue
        } else {
            queue
        }
        val hasOfflineSync = offlineQueueIds.size == queue.size && base.size == queue.size
        val paired = if (hasOfflineSync) base.zip(offlineQueueIds) else base.map { it to "" }
        val currentId = base.getOrNull(if (queueIndex in base.indices) queueIndex else 0)?.id
        val cleaned = paired.filterNot { it.first.id == video.id }.toMutableList()
        cleaned.add(video to "")
        queue = cleaned.map { it.first }
        if (hasOfflineSync) offlineQueueIds = cleaned.map { it.second }
        if (currentId != null) {
            queueIndex = cleaned.indexOfFirst { it.first.id == currentId }
        }
    }

    fun shuffleQueue() {
        if (queue.size <= 1) return
        val syncOffline = offlineQueueIds.size == queue.size
        val curIdx = queueIndex
        if (curIdx in queue.indices) {
            val current = queue[curIdx]
            val currentOff = if (syncOffline) offlineQueueIds[curIdx] else ""
            val pairedRest = queue.indices
                .filter { it != curIdx }
                .map { idx -> queue[idx] to (if (syncOffline) offlineQueueIds[idx] else "") }
                .shuffled()
            queue = listOf(current) + pairedRest.map { it.first }
            if (syncOffline) offlineQueueIds = listOf(currentOff) + pairedRest.map { it.second }
            queueIndex = 0
        } else {
            val paired = queue.indices
                .map { idx -> queue[idx] to (if (syncOffline) offlineQueueIds[idx] else "") }
                .shuffled()
            queue = paired.map { it.first }
            if (syncOffline) offlineQueueIds = paired.map { it.second }
            queueIndex = if (queue.isNotEmpty()) 0 else -1
        }
    }

    fun reverseQueue() {
        if (queue.size <= 1) return
        val curIdx = queueIndex
        val syncOffline = offlineQueueIds.size == queue.size
        val reversed = queue.reversed()
        queue = reversed
        if (syncOffline) offlineQueueIds = offlineQueueIds.reversed()
        if (curIdx in reversed.indices) {
            queueIndex = reversed.lastIndex - curIdx
        }
    }

    fun deduplicateQueue(): Int {
        if (queue.size <= 1) return 0
        val currentId = queue.getOrNull(queueIndex)?.id
        val syncOffline = offlineQueueIds.size == queue.size
        val paired = if (syncOffline) queue.zip(offlineQueueIds) else queue.map { it to "" }
        val deduped = paired.distinctBy { it.first.id }
        val removed = queue.size - deduped.size
        if (removed > 0) {
            queue = deduped.map { it.first }
            if (syncOffline) offlineQueueIds = deduped.map { it.second }
            if (currentId != null) {
                queueIndex = deduped.indexOfFirst { it.first.id == currentId }
            }
        }
        return removed
    }

    fun playQueue(videos: List<VideoItem>, startIndex: Int = 0, shuffle: Boolean = false) {
        val targetId = videos.getOrNull(startIndex)?.id
        val distinct = videos.filter { it.id.isNotBlank() }.distinctBy { it.id }
        if (distinct.isEmpty()) return
        val list = if (shuffle) distinct.shuffled() else distinct
        val idx = if (shuffle) {
            0
        } else {
            targetId?.let { tid -> list.indexOfFirst { it.id == tid } }?.takeIf { it >= 0 }
                ?: startIndex.coerceIn(0, list.lastIndex)
        }
        queue = list
        queueIndex = idx
        playVideo(list[idx].id)
    }

    fun playQueueAt(index: Int) {
        if (index !in queue.indices) return
        queueIndex = index
        val vid = queue[index].id
        val offlineId = offlineQueueIds.getOrNull(index)
        val offlineItem = if (isOfflineMode) {
            offlineId?.let { offlineQueueMap[it] } ?: offlineQueueMap.values.firstOrNull { it.videoId == vid }
        } else null
        if (offlineItem != null) {
            playOffline(offlineItem, clearOfflineQueue = false)
        } else {
            playVideo(vid)
        }
    }

    fun removeFromQueue(index: Int) {
        if (index !in queue.indices) return
        val removedActive = index == queueIndex
        val next = queue.toMutableList()
        next.removeAt(index)
        if (index in offlineQueueIds.indices) {
            val nextIds = offlineQueueIds.toMutableList()
            nextIds.removeAt(index)
            offlineQueueIds = nextIds
        }
        queue = next
        queueIndex = when {
            next.isEmpty() -> -1
            index < queueIndex -> queueIndex - 1
            index == queueIndex -> queueIndex.coerceAtMost(next.lastIndex)
            else -> queueIndex
        }
        if (removedActive) {
            if (queueIndex in queue.indices) {
                playQueueAt(queueIndex)
            } else {
                stopAndClear()
            }
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices || from == to) return
        val currentId = queue.getOrNull(queueIndex)?.id
        val next = queue.toMutableList()
        val item = next.removeAt(from)
        next.add(to, item)
        if (from in offlineQueueIds.indices && to in offlineQueueIds.indices) {
            val nextIds = offlineQueueIds.toMutableList()
            val movedId = nextIds.removeAt(from)
            nextIds.add(to, movedId)
            offlineQueueIds = nextIds
        }
        queue = next
        if (currentId != null) {
            queueIndex = next.indexOfFirst { it.id == currentId }
        }
    }

    fun clearQueue() {
        offlineQueueMap = emptyMap()
        offlineQueueIds = emptyList()
        queue = emptyList()
        queueIndex = -1
    }

    fun playPrevious() {
        if (positionMs > 4000L) {
            seekToMs(0L)
            return
        }
        if (queueIndex > 0) {
            playQueueAt(queueIndex - 1)
        } else {
            seekToMs(0L)
        }
    }

    fun playNext() {
        if (queueIndex in 0 until queue.lastIndex) {
            playQueueAt(queueIndex + 1)
        } else if (queueIndex == -1 && queue.isNotEmpty()) {
            playQueueAt(0)
        } else {
            val finishedQueueIds = queue.map { it.id }.filter { it.isNotBlank() }.toSet()
            val curOffline = lastOfflineItem
            queue = emptyList()
            queueIndex = -1
            offlineQueueMap = emptyMap()
            offlineQueueIds = emptyList()
            playNextRelated(excludeIds = finishedQueueIds, fallbackOfflineItem = curOffline)
        }
    }

    private fun restoreSleepVolume() {
        sleepRestoreVolume?.let { base ->
            exoPlayer?.volume = base
        }
        sleepRestoreVolume = null
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        restoreSleepVolume()
        sleepEndOfVideo = false
        val total = (minutes * 60).coerceAtLeast(1)
        sleepRemainingSecs = total
        sleepTimerJob = scope.launch {
            var rem = total
            while (rem > 0) {
                delay(1000)
                rem--
                sleepRemainingSecs = rem
                if (rem in 1..5) {
                    val exo = exoPlayer
                    if (exo != null) {
                        val base = sleepRestoreVolume ?: exo.volume.also { sleepRestoreVolume = it }
                        exo.volume = (base * (rem / 5f)).coerceIn(0f, base)
                    }
                }
            }
            sleepRemainingSecs = null
            pause()
            restoreSleepVolume()
        }
    }

    fun setSleepTimerEndOfVideo() {
        sleepTimerJob?.cancel()
        restoreSleepVolume()
        sleepRemainingSecs = null
        sleepEndOfVideo = true
        exoPlayer?.repeatMode = Player.REPEAT_MODE_OFF
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepRemainingSecs = null
        sleepEndOfVideo = false
        restoreSleepVolume()
        exoPlayer?.let { exo ->
            if (isLocalMusicMode) {
                exo.repeatMode = exoRepeatModeForMusic()
            } else {
                applyPlayerOptions(exo)
            }
        }
    }

    fun updateZoomToFill(fill: Boolean) {
        zoomToFill = fill
    }

    fun currentAudioMixerState(): AudioMixerState = AudioMixerState(
        preset = audioPreset,
        boostMb = audioBoostMb,
        stableVolume = stableVolume,
        bands = eqCustomBands,
        preampDb = eqPreampDb,
        bassDb = eqBassDb,
        trebleDb = eqTrebleDb,
        lowMidDb = eqLowMidDb,
        midDb = eqMidDb,
        presenceDb = eqPresenceDb,
        warmthDb = eqWarmthDb,
        clarityDb = eqClarityDb,
        pitchSemitones = eqPitchSemitones,
        surround = eqSurround,
        reverb = eqReverb,
        karaokeMode = karaokeMode,
        karaokeStrength = karaokeStrength
    ).normalized()

    private fun currentPitchFactor(): Float {
        return if (audioPreset == "custom") {
            AudioEqMath.semitonesToPitchFactor(eqPitchSemitones)
        } else {
            1.0f
        }
    }

    private fun setLocalAudioFxState(state: AudioMixerState) {
        audioPreset = state.preset
        audioBoostMb = state.boostMb
        stableVolume = state.stableVolume
        eqCustomBands = state.bands
        eqPreampDb = state.preampDb
        eqBassDb = state.bassDb
        eqTrebleDb = state.trebleDb
        eqLowMidDb = state.lowMidDb
        eqMidDb = state.midDb
        eqPresenceDb = state.presenceDb
        eqWarmthDb = state.warmthDb
        eqClarityDb = state.clarityDb
        eqPitchSemitones = state.pitchSemitones
        eqSurround = state.surround
        eqReverb = state.reverb
        karaokeMode = state.karaokeMode
        karaokeStrength = state.karaokeStrength
    }

    private fun persistLocalAudioFx(state: AudioMixerState) {
        audioFxPrefs.edit()
            .putString("audio_preset", state.preset)
            .putInt("audio_boost_mb", state.boostMb)
            .putBoolean("stable_volume", state.stableVolume)
            .putString("eq_custom_bands", state.bands.joinToString(","))
            .putFloat("eq_preamp_db", state.preampDb)
            .putFloat("eq_bass_db", state.bassDb)
            .putFloat("eq_treble_db", state.trebleDb)
            .putFloat("eq_low_mid_db", state.lowMidDb)
            .putFloat("eq_mid_db", state.midDb)
            .putFloat("eq_presence_db", state.presenceDb)
            .putFloat("eq_warmth_db", state.warmthDb)
            .putFloat("eq_clarity_db", state.clarityDb)
            .putFloat("eq_pitch_semitones", state.pitchSemitones)
            .putInt("eq_surround", state.surround)
            .putString("eq_reverb", state.reverb)
            .putString("karaoke_mode", state.karaokeMode)
            .putFloat("karaoke_strength", state.karaokeStrength)
            .apply()
    }

    @OptIn(UnstableApi::class)
    private fun applyAuxAndPitch() {
        val exo = exoPlayer ?: return
        runCatching {
            exo.setAuxEffectInfo(
                AuxEffectInfo(audioFx.activeAuxEffectId(), audioFx.activeAuxSendLevel())
            )
        }
        val activeSpeed = if (isBoost2x) 2.0f else speed
        exo.playbackParameters = PlaybackParameters(activeSpeed, currentPitchFactor())
        PlaybackExtras.applyTo(exo)
    }

    fun syncSettings(settings: AppSettings) {
        val state = AudioMixerState(
            preset = settings.audioPreset,
            boostMb = settings.audioBoostMb,
            stableVolume = settings.stableVolume,
            bands = settings.eqCustomBands,
            preampDb = settings.eqPreampDb,
            bassDb = settings.eqBassDb,
            trebleDb = settings.eqTrebleDb,
            // Tone knobs beyond bass/treble live only in local prefs (not in the Rust settings schema).
            lowMidDb = eqLowMidDb,
            midDb = eqMidDb,
            presenceDb = eqPresenceDb,
            warmthDb = eqWarmthDb,
            clarityDb = eqClarityDb,
            pitchSemitones = settings.eqPitchSemitones,
            surround = settings.eqSurround,
            reverb = settings.eqReverb,
            karaokeMode = settings.karaokeMode,
            karaokeStrength = karaokeStrength
        ).normalized()
        val recentlyEditedLocally =
            (android.os.SystemClock.elapsedRealtime() - lastLocalAudioFxEditMs) < 2000L
        if (!recentlyEditedLocally) {
            setLocalAudioFxState(state)
            persistLocalAudioFx(state)
            audioFx.apply(state)
            PlaybackService.karaokeProcessor.setMode(state.karaokeMode)
            applyAuxAndPitch()
        }
        ambientMode = settings.ambientMode
        jumpAheadEnabled = settings.jumpAhead
        autoplayNext = settings.autoplayNext
        sbNotifyEnabled = settings.sbNotify
        defaultSpeedSetting = settings.defaultSpeed.toFloat().coerceIn(0.25f, 4.0f)
        rememberSpeedPerChannelSetting = settings.rememberSpeedPerChannel
        seekStepMs = (settings.seekStep.coerceIn(3.0, 60.0) * 1000.0).toLong()
        captionsEnabledSetting = settings.captionsEnabled
        captionsLangSetting = settings.captionsLang
    }

    fun userEqPresets(): List<UserEqPreset> =
        UserEqPresets.decode(audioFxPrefs.getString(UserEqPresets.PREF_KEY, null))

    /** Persists [presets] (already validated by [UserEqPresets]). */
    fun saveUserEqPresets(presets: List<UserEqPreset>) {
        audioFxPrefs.edit().putString(UserEqPresets.PREF_KEY, UserEqPresets.encode(presets)).apply()
    }

    fun applyAudioFx(state: AudioMixerState) {
        val norm = state.normalized()
        lastLocalAudioFxEditMs = android.os.SystemClock.elapsedRealtime()
        setLocalAudioFxState(norm)
        persistLocalAudioFx(norm)
        PlaybackService.karaokeProcessor.setMode(norm.karaokeMode)
        PlaybackService.karaokeProcessor.setStrength(norm.karaokeStrength)
        val sid = exoPlayer?.audioSessionId ?: 0
        audioFx.attachAndApply(sid, norm)
        applyAuxAndPitch()
    }

    fun snapshotStats(): PlayerStats {
        val exo = exoPlayer
        val b = activeBundle
        val vf = exo?.videoFormat
        val af = exo?.audioFormat
        val res = when {
            vf != null && vf.height > 0 -> "${vf.width}x${vf.height}"
            activeVideoHeight > 0 -> "${activeVideoHeight}p"
            else -> "-"
        }
        val fpsVal = vf?.frameRate?.takeIf { it > 0f }?.let { "${it.toInt()} fps" } ?: "-"
        val bitrate = (((vf?.bitrate ?: 0).coerceAtLeast(0)) + ((af?.bitrate ?: 0).coerceAtLeast(0))) / 1000
        val bufSecs = ((bufferedPositionMs - positionMs).coerceAtLeast(0L)) / 1000.0
        return PlayerStats(
            videoId = b?.video?.id ?: lastRequestedVideoId ?: "-",
            streamSource = b?.streamSource?.ifBlank { if (isOfflineMode) "offline" else "-" } ?: "-",
            resolution = res,
            fps = fpsVal,
            videoCodec = vf?.codecs ?: vf?.sampleMimeType ?: "-",
            audioCodec = af?.codecs ?: af?.sampleMimeType ?: "-",
            bitrateKbps = bitrate,
            bufferSecs = bufSecs,
            speed = if (isBoost2x) 2.0f else speed,
            isAbrAuto = currentQuality == 0 && (activeBundle?.hlsOnly == true)
        )
    }

    fun jumpAheadTargetSecs(): Double? {
        if (!jumpAheadEnabled || isOfflineMode) return null
        val b = activeBundle ?: return null
        val posSecs = positionMs / 1000.0
        for (seg in b.sponsorSegments) {
            if (seg.action != "off" && !skippedUuids.contains(seg.uuid) && posSecs >= (seg.startSecs - 2.0) && posSecs < seg.endSecs - 1.5) {
                return seg.endSecs
            }
        }
        val peak = b.heatmapPeakSecs
        if (peak != null && posSecs > 5.0 && posSecs < peak - 12.0) {
            return peak
        }
        return null
    }

    fun seekToLive() {
        val exo = exoPlayer ?: return
        exo.seekToDefaultPosition()
        exo.play()
    }

    fun updateUserRating(newRating: Int) {
        val b = activeBundle ?: return
        val clamped = newRating.coerceIn(-1, 1)
        val deltaLike = when {
            b.userRating != 1 && clamped == 1 -> 1L
            b.userRating == 1 && clamped != 1 -> -1L
            else -> 0L
        }
        val deltaDislike = when {
            b.userRating != -1 && clamped == -1 -> 1L
            b.userRating == -1 && clamped != -1 -> -1L
            else -> 0L
        }
        activeBundle = b.copy(
            userRating = clamped,
            likesCount = b.likesCount?.let { (it + deltaLike).coerceAtLeast(0L) },
            dislikes = b.dislikes?.let { (it + deltaDislike).coerceAtLeast(0L) }
        )
        scope.launch {
            WeTubeRepository.setVideoRating(b.video.id, clamped).onFailure {
                if (activeBundle?.video?.id == b.video.id) {
                    activeBundle = b
                }
            }
        }
    }

    fun toggleAutoplay() {
        val next = !autoplayNext
        autoplayNext = next
        scope.launch {
            WeTubeRepository.updateSettingsPatch { put("autoplay_next", next) }
        }
    }

    fun flushWatchStopOnBackground() {
        val b = activeBundle
        if (b != null && !isOfflineMode && !isLocalMusicMode) {
            val pos = positionMs / 1000.0
            val dur = (durationMs / 1000.0).coerceAtLeast(b.durationSecs.toDouble())
            scope.launch {
                WeTubeRepository.recordProgress(b.video, pos, dur)
                WeTubeRepository.webReportWatch("flush_stop", b.video.id, pos, dur, false)
            }
        }
    }

    fun toggleRepeat() {
        setLooping(!repeatOne)
    }

    fun setLooping(enabled: Boolean) {
        repeatOne = enabled
        if (enabled) sleepEndOfVideo = false
        exoPlayer?.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    private fun pickRelatedCandidate(
        related: List<VideoItem>,
        currentId: String?,
        excludeIds: Set<String>
    ): VideoItem? {
        if (related.isEmpty()) return null
        val queueIds = queue.map { it.id }.toSet()
        return related.firstOrNull { v ->
            v.id.isNotBlank() &&
                v.id != currentId &&
                !v.isShort &&
                !v.isUpcoming &&
                v.id !in recentAutoplayIds &&
                v.id !in excludeIds &&
                v.id !in queueIds
        } ?: related.firstOrNull { v ->
            v.id.isNotBlank() && v.id != currentId && !v.isShort && !v.isUpcoming && v.id !in excludeIds
        } ?: related.firstOrNull { v ->
            v.id.isNotBlank() && v.id != currentId
        }
    }

    fun playNextRelated(
        excludeIds: Set<String> = emptySet(),
        fallbackOfflineItem: DownloadItem? = lastOfflineItem
    ) {
        val bundle = activeBundle
        val currentId = bundle?.video?.id ?: fallbackOfflineItem?.videoId ?: lastRequestedVideoId
        val next = pickRelatedCandidate(bundle?.related.orEmpty(), currentId, excludeIds)
        if (next != null) {
            playVideo(next.id, currentQuality, audioOnly)
            return
        }
        val seedId = currentId?.takeIf { it.isNotBlank() && !it.startsWith("local:") } ?: return
        if (!Connectivity.isOnline) return
        val expectedGen = loadGeneration
        scope.launch {
            WeTubeRepository.getWatchBundleForDownload(seedId, currentQuality, audioOnly).onSuccess { fetched ->
                if (expectedGen != loadGeneration) return@onSuccess
                val cand = pickRelatedCandidate(fetched.related, seedId, excludeIds) ?: return@onSuccess
                playVideo(cand.id, currentQuality, audioOnly)
            }
        }
    }

    private fun loadActiveCaptions(bundle: WatchBundle?, lang: String?) {
        captionJob?.cancel()
        activeCaptionCues = emptyList()
        if (bundle == null || lang.isNullOrBlank()) return
        val cap = bundle.captions.firstOrNull { it.lang == lang } ?: return
        if (cap.url.isBlank()) return
        val expectedVideoId = bundle.video.id
        captionJob = scope.launch {
            if (cap.url.startsWith("file://")) {
                val cues = withContext(Dispatchers.IO) {
                    runCatching {
                        val path = Uri.parse(cap.url).path.orEmpty()
                        val file = if (path.isNotBlank()) File(path) else null
                        if (file != null && file.exists()) {
                            YouTubeUrlHelpers.parseSimpleVtt(file.readText())
                        } else {
                            emptyList()
                        }
                    }.getOrDefault(emptyList())
                }
                if (activeBundle?.video?.id == expectedVideoId && activeCaptionLang == lang) {
                    activeCaptionCues = cues
                }
            } else {
                WeTubeRepository.getTranscript(cap.url).onSuccess { cues ->
                    if (activeBundle?.video?.id == expectedVideoId && activeCaptionLang == lang) {
                        activeCaptionCues = cues
                    }
                }
            }
        }
    }

    fun activeSubtitleText(): String? {
        if (activeCaptionLang == null || activeCaptionCues.isEmpty()) return null
        val now = positionMs / 1000.0
        val cue = activeCaptionCues.lastOrNull { now >= it.start && now <= it.end + 0.15 }
        return cue?.text?.takeIf { it.isNotBlank() }
    }

    fun selectCaption(caption: CaptionDto?) {
        activeCaptionLang = caption?.lang
        loadActiveCaptions(activeBundle, activeCaptionLang)
        exoPlayer?.let { applyPlayerOptions(it) }
    }

    /** The id of a video that was asked for but hasn't replaced the current one yet. */
    private fun pendingVideoId(): String? =
        lastRequestedVideoId?.takeIf { loading && it != activeBundle?.video?.id }

    fun switchQuality(quality: Int) {
        pendingVideoId()?.let { playVideo(it, quality); return }
        val b = activeBundle ?: return
        if (isOfflineMode) {
            exoPlayer?.let { applyPlayerOptions(it) }
            return
        }
        val wasPlaying = exoPlayer?.playWhenReady ?: isPlaying
        val resume = positionMs / 1000.0
        activeVideoHeight = 0
        val gen = ++loadGeneration
        loadJob?.cancel()
        loadJob = scope.launch {
            loading = true
            WeTubeRepository.getWatchBundleForDownload(b.video.id, quality, audioOnly).onSuccess { nb ->
                if (gen != loadGeneration || isOfflineMode) return@onSuccess
                loading = false
                activeBundle = nb
                activeBundleResolvedAtMs = SystemClock.elapsedRealtime()
                currentQuality = nb.selectedQuality
                exoPlayer?.let { attachMedia(it, nb, resume, autoPlay = wasPlaying) }
            }.onFailure {
                if (gen == loadGeneration) loading = false
            }
        }
    }

    fun toggleAudioOnly() {
        pendingVideoId()?.let { playVideo(it, currentQuality, !audioOnly); return }
        val b = activeBundle ?: return
        if (isOfflineMode && lastOfflineItem?.audioOnly == true && audioOnly) return
        audioOnly = !audioOnly
        videoAudioOnlyPref = audioOnly
        val exo = exoPlayer
        if (b.hlsOnly && exo != null) {
            applyPlayerOptions(exo)
            return
        }
        if (isOfflineMode) {
            exoPlayer?.let { applyPlayerOptions(it) }
            return
        }
        val wasPlaying = exo?.playWhenReady ?: isPlaying
        val resume = positionMs / 1000.0
        val targetAudioOnly = audioOnly
        val gen = ++loadGeneration
        loadJob?.cancel()
        loadJob = scope.launch {
            WeTubeRepository.getWatchBundleForDownload(b.video.id, currentQuality, targetAudioOnly).onSuccess { nb ->
                if (gen != loadGeneration || isOfflineMode) return@onSuccess
                activeBundle = nb
                activeBundleResolvedAtMs = SystemClock.elapsedRealtime()
                exoPlayer?.let { attachMedia(it, nb, resume, autoPlay = wasPlaying) }
            }.onFailure {
                if (gen == loadGeneration) {
                    audioOnly = !targetAudioOnly
                    videoAudioOnlyPref = audioOnly
                }
            }
        }
    }

    fun unskipLastSegment() {
        val targetMs = (lastSkippedBackToSecs * 1000.0).toLong().coerceAtLeast(0L)
        seekToMs(targetMs)
        lastSkippedNotice = null
        lastSkippedUuid = null
    }

    fun cycleAbLoop() {
        val now = (positionMs / 1000.0).coerceAtLeast(0.0)
        val a = abLoopStartSecs
        val b = abLoopEndSecs
        when {
            a == null -> {
                abLoopStartSecs = now
                abLoopEndSecs = null
                abLoopLabel = null
            }
            b == null -> {
                val r = AbLoopMath.range(a, now)
                if (r == null) {
                    clearAbLoop()
                } else {
                    abLoopStartSecs = r.first
                    abLoopEndSecs = r.second
                    abLoopLabel = null
                }
            }
            else -> clearAbLoop()
        }
    }

    fun setAbLoopRange(startSecs: Double, endSecs: Double, label: String? = null) {
        val lo = startSecs.coerceAtLeast(0.0)
        if (endSecs <= lo + 0.4) return
        abLoopStartSecs = lo
        abLoopEndSecs = endSecs
        abLoopLabel = label?.trim()?.takeIf { it.isNotEmpty() }
        seekToMs((lo * 1000.0).toLong())
    }

    fun clearAbLoop() {
        abLoopStartSecs = null
        abLoopEndSecs = null
        abLoopLabel = null
    }

    fun dismissSkipNotice() {
        lastSkippedNotice = null
        lastSkippedUuid = null
    }

    fun voteLastSkippedSegment(upvote: Boolean, onDone: (Boolean) -> Unit = {}) {
        val uuid = lastSkippedUuid ?: return
        lastSkippedNotice = null
        lastSkippedUuid = null
        scope.launch {
            val res = WeTubeRepository.sponsorVote(uuid, upvote)
            onDone(res.isSuccess)
        }
    }

    fun stopAndClear() {
        loadJob?.cancel()
        loadGeneration++
        pendingBundle = null
        pendingOfflineItem = null
        pendingLocalTrack = null
        resumedFromSecs = null
        hasChannelSpeedOverride = false
        clearAbLoop()
        val b = activeBundle
        val pos = positionMs / 1000.0
        val dur = (durationMs / 1000.0).coerceAtLeast(b?.durationSecs?.toDouble() ?: 0.0)
        if (b != null && !isOfflineMode) {
            scope.launch {
                WeTubeRepository.recordProgress(b.video, pos, dur)
                WeTubeRepository.webReportWatch("stop", b.video.id, pos, dur, false)
                progressRevision++
            }
        }
        offlineQueueMap = emptyMap()
        offlineQueueIds = emptyList()
        exoPlayer?.stop()
        runCatching { exoPlayer?.clearAuxEffectInfo() }
        audioFx.disableReverb()
        exoPlayer?.clearMediaItems()
        activeBundle = null
        lastRequestedVideoId = null
        lastSkippedNotice = null
        lastSkippedUuid = null
        error = null
        isOfflineMode = false
        isLocalMusicMode = false
        musicQueueIndex = -1
        lyricsJob?.cancel()
        activeMusicLyrics = emptyList()
        cancelSleepTimer()
        hasRenderedFirstFrame = false
        isPortraitVideo = false
        captionJob?.cancel()
        activeCaptionLang = null
        activeCaptionCues = emptyList()
    }

    private fun exoRepeatModeForMusic(): Int = when (musicRepeatMode) {
        1 -> Player.REPEAT_MODE_ALL
        2 -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }

    private fun loadMusicLyricsFor(track: LocalAudioTrack) {
        lyricsJob?.cancel()
        activeMusicLyrics = emptyList()
        val uri = track.contentUri
        lyricsJob = scope.launch {
            val loaded = LrcParser.loadForTrack(appContext, track)
            if (isLocalMusicMode && activeMusicTrack?.contentUri == uri) {
                activeMusicLyrics = loaded
            }
        }
    }

    private fun buildLocalMusicMediaSource(track: LocalAudioTrack): MediaSource {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
        track.albumArtUri?.let { art ->
            metaBuilder.setArtworkUri(Uri.parse(art))
        }
        val isHls = track.contentUri.endsWith(".m3u8", ignoreCase = true)
        val itemBuilder = MediaItem.Builder()
            .setMediaId(track.contentUri)
            .setUri(Uri.parse(track.contentUri))
            .setMediaMetadata(metaBuilder.build())
        if (isHls) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val item = itemBuilder.build()
        return if (isHls) {
            HlsMediaSource.Factory(localAndHttpDataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(item)
        } else {
            ProgressiveMediaSource.Factory(localAndHttpDataSourceFactory)
                .createMediaSource(item)
        }
    }

    fun playLocalMusicQueue(tracks: List<LocalAudioTrack>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        loadJob?.cancel()
        loadGeneration++
        clearAbLoop()
        musicShuffle = shuffle
        musicGalleryPrefs.edit().putBoolean("music_shuffle", musicShuffle).apply()
        val list = if (shuffle) {
            val target = if (startIndex in tracks.indices) tracks[startIndex] else null
            val rest = if (target != null) tracks.filterNot { it == target }.shuffled() else tracks.shuffled()
            if (target != null) listOf(target) + rest else rest
        } else {
            tracks
        }
        musicQueue = list
        val idx = if (shuffle) 0 else startIndex.coerceIn(0, list.lastIndex)
        val track = musicQueue.getOrNull(idx) ?: return
        musicQueueIndex = idx
        isLocalMusicMode = true
        isOfflineMode = true
        audioOnly = true
        isBoost2x = false
        speed = 1.0f
        savedSpeedBeforeBoost = 1.0f
        activeBundle = null
        lastRequestedVideoId = null
        loading = false
        error = null
        durationMs = track.durationMs
        positionMs = 0L
        loadMusicLyricsFor(track)

        ensureServiceConnected()
        ensureListenerAttached()
        val exo = exoPlayer
        if (exo == null) {
            pendingLocalTrack = track
            return
        }
        playerReady = true
        attachLocalMusicQueue(exo, idx)
    }

    fun playLocalMusicAt(index: Int) {
        val track = musicQueue.getOrNull(index) ?: return
        val wasLocalMusic = isLocalMusicMode
        musicQueueIndex = index
        isLocalMusicMode = true
        isOfflineMode = true
        audioOnly = true
        isBoost2x = false
        speed = 1.0f
        savedSpeedBeforeBoost = 1.0f
        activeBundle = null
        lastRequestedVideoId = null
        loading = false
        error = null
        durationMs = track.durationMs
        positionMs = 0L
        loadMusicLyricsFor(track)

        ensureServiceConnected()
        ensureListenerAttached()
        val exo = exoPlayer
        if (exo == null) {
            pendingLocalTrack = track
            return
        }
        playerReady = true
        if (wasLocalMusic &&
            index in 0 until exo.mediaItemCount &&
            exo.mediaItemCount == musicQueue.size &&
            exo.getMediaItemAt(index).mediaId == track.contentUri
        ) {
            exo.repeatMode = if (sleepEndOfVideo) Player.REPEAT_MODE_OFF else exoRepeatModeForMusic()
            applyAuxAndPitch()
            exo.seekTo(index, 0L)
            if (exo.playbackState == Player.STATE_IDLE) {
                exo.prepare()
            }
            exo.playWhenReady = true
        } else {
            attachLocalMusicQueue(exo, index)
        }
    }

    private fun attachLocalMusicQueue(exo: ExoPlayer, startIndex: Int, startPosMs: Long = 0L) {
        if (musicQueue.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, musicQueue.lastIndex)
        val sources = musicQueue.map { buildLocalMusicMediaSource(it) }
        exo.setMediaSources(sources, safeIdx, startPosMs.coerceAtLeast(0L))
        applyPlayerOptions(exo)
        exo.repeatMode = if (sleepEndOfVideo) Player.REPEAT_MODE_OFF else exoRepeatModeForMusic()
        exo.prepare()
        exo.playWhenReady = true
        loadMusicLyricsFor(musicQueue[safeIdx])
    }

    private fun attachLocalMusicMediaSingle(exo: ExoPlayer, track: LocalAudioTrack, startPosMs: Long = 0L) {
        exo.setMediaSource(buildLocalMusicMediaSource(track))
        applyPlayerOptions(exo)
        exo.repeatMode = if (sleepEndOfVideo) Player.REPEAT_MODE_OFF else exoRepeatModeForMusic()
        exo.seekTo(startPosMs.coerceAtLeast(0L))
        exo.prepare()
        exo.playWhenReady = true
        loadMusicLyricsFor(track)
    }

    fun enqueueLocalMusicNext(track: LocalAudioTrack) {
        val current = activeMusicTrack
        if (isLocalMusicMode && current?.contentUri == track.contentUri) return
        val oldIdx = musicQueue.indexOfFirst { it.contentUri == track.contentUri }
        val exo = if (isLocalMusicMode) exoPlayer else null
        val synced = exo != null && exo.mediaItemCount == musicQueue.size
        val nextList = musicQueue.toMutableList()
        if (oldIdx >= 0) {
            nextList.removeAt(oldIdx)
            if (synced) exo?.removeMediaItem(oldIdx)
        }
        val curIdx = if (current != null) nextList.indexOfFirst { it.contentUri == current.contentUri } else -1
        val insertIdx = if (curIdx >= 0) (curIdx + 1).coerceAtMost(nextList.size) else 0
        nextList.add(insertIdx, track)
        if (synced) {
            exo?.let { p ->
                p.addMediaSource(insertIdx.coerceAtMost(p.mediaItemCount), buildLocalMusicMediaSource(track))
            }
        }
        musicQueue = nextList
        if (curIdx >= 0) musicQueueIndex = curIdx
    }

    fun enqueueLocalMusicLast(track: LocalAudioTrack) {
        val current = activeMusicTrack
        if (isLocalMusicMode && current?.contentUri == track.contentUri) return
        val oldIdx = musicQueue.indexOfFirst { it.contentUri == track.contentUri }
        val exo = if (isLocalMusicMode) exoPlayer else null
        val synced = exo != null && exo.mediaItemCount == musicQueue.size
        val nextList = musicQueue.toMutableList()
        if (oldIdx >= 0) {
            nextList.removeAt(oldIdx)
            if (synced) exo?.removeMediaItem(oldIdx)
        }
        nextList.add(track)
        if (synced) {
            exo?.addMediaSource(buildLocalMusicMediaSource(track))
        }
        musicQueue = nextList
        if (current != null) {
            musicQueueIndex = nextList.indexOfFirst { it.contentUri == current.contentUri }
        }
    }

    fun removeLocalMusicFromQueue(index: Int) {
        if (index !in musicQueue.indices) return
        val exo = if (isLocalMusicMode) exoPlayer else null
        val synced = exo != null && exo.mediaItemCount == musicQueue.size
        val removedActive = index == musicQueueIndex
        val nextList = musicQueue.toMutableList()
        nextList.removeAt(index)
        musicQueue = nextList
        musicQueueIndex = when {
            nextList.isEmpty() -> -1
            index < musicQueueIndex -> musicQueueIndex - 1
            index == musicQueueIndex -> musicQueueIndex.coerceAtMost(nextList.lastIndex)
            else -> musicQueueIndex
        }
        if (removedActive) {
            if (musicQueueIndex in musicQueue.indices) {
                val p = if (synced) exo else null
                if (p != null) {
                    p.removeMediaItem(index)
                    p.seekTo(musicQueueIndex, 0L)
                    applyAuxAndPitch()
                    p.playWhenReady = true
                    loadMusicLyricsFor(musicQueue[musicQueueIndex])
                } else {
                    playLocalMusicAt(musicQueueIndex)
                }
            } else {
                stopAndClear()
            }
        } else if (synced) {
            exo?.removeMediaItem(index)
        }
    }

    fun moveLocalMusicQueueItem(from: Int, to: Int) {
        if (from !in musicQueue.indices || to !in musicQueue.indices || from == to) return
        val cur = activeMusicTrack
        val exo = if (isLocalMusicMode) exoPlayer else null
        val synced = exo != null && exo.mediaItemCount == musicQueue.size
        val nextList = musicQueue.toMutableList()
        val item = nextList.removeAt(from)
        nextList.add(to, item)
        musicQueue = nextList
        if (cur != null) {
            musicQueueIndex = nextList.indexOfFirst { it.contentUri == cur.contentUri }
        }
        if (synced) {
            exo?.moveMediaItem(from, to)
        }
    }

    fun clearLocalMusicQueue() {
        val keep = activeMusicTrack
        val oldIdx = musicQueueIndex
        val exo = if (isLocalMusicMode) exoPlayer else null
        val synced = exo != null && exo.mediaItemCount == musicQueue.size
        if (keep != null) {
            musicQueue = listOf(keep)
            musicQueueIndex = 0
            if (synced) {
                exo?.let { p ->
                    if (oldIdx >= 0 && p.mediaItemCount > 1) {
                        if (oldIdx != 0) p.moveMediaItem(oldIdx, 0)
                        p.removeMediaItems(1, p.mediaItemCount)
                    }
                }
            }
        } else {
            musicQueue = emptyList()
            musicQueueIndex = -1
        }
    }

    fun toggleMusicShuffle() {
        musicShuffle = !musicShuffle
        musicGalleryPrefs.edit().putBoolean("music_shuffle", musicShuffle).apply()
        if (musicShuffle && musicQueue.size > 1) {
            val cur = activeMusicTrack
            val oldIdx = musicQueueIndex
            val exo = if (isLocalMusicMode) exoPlayer else null
            val synced = exo != null && exo.mediaItemCount == musicQueue.size && cur != null && oldIdx >= 0
            val rest = musicQueue.filterIndexed { idx, _ -> idx != oldIdx }.shuffled()
            musicQueue = if (cur != null) listOf(cur) + rest else rest
            musicQueueIndex = if (cur != null) 0 else -1
            if (synced) {
                exo?.let { p ->
                    if (oldIdx != 0) p.moveMediaItem(oldIdx, 0)
                    if (p.mediaItemCount > 1) {
                        p.removeMediaItems(1, p.mediaItemCount)
                    }
                    p.addMediaSources(rest.map { buildLocalMusicMediaSource(it) })
                }
            }
        }
    }

    fun cycleMusicRepeatMode() {
        musicRepeatMode = (musicRepeatMode + 1) % 3
        musicGalleryPrefs.edit().putInt("music_repeat_mode", musicRepeatMode).apply()
        if (musicRepeatMode != 0 && sleepEndOfVideo) {
            cancelSleepTimer()
        }
        if (isLocalMusicMode) {
            exoPlayer?.repeatMode = if (sleepEndOfVideo) Player.REPEAT_MODE_OFF else exoRepeatModeForMusic()
        }
    }

    private fun findSuggestedLocalMusicTrack(): LocalAudioTrack? {
        if (localMusicLibraryCatalog.isEmpty()) return null
        val inQueue = musicQueue.map { it.contentUri }.toSet()
        val cur = activeMusicTrack
        val candidates = localMusicLibraryCatalog.filter { it.contentUri !in inQueue }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull {
            cur != null && cur.artist.isNotBlank() && it.artist.equals(cur.artist, ignoreCase = true)
        } ?: candidates.firstOrNull {
            cur != null && cur.album.isNotBlank() && it.album.equals(cur.album, ignoreCase = true)
        } ?: candidates.first()
    }

    private fun playSuggestedLocalMusicNext(): Boolean {
        val nextTrack = findSuggestedLocalMusicTrack() ?: return false
        val exo = exoPlayer
        val nextList = musicQueue + nextTrack
        val targetIdx = nextList.lastIndex
        musicQueue = nextList
        musicQueueIndex = targetIdx
        isLocalMusicMode = true
        isOfflineMode = true
        audioOnly = true
        durationMs = nextTrack.durationMs
        positionMs = 0L
        loadMusicLyricsFor(nextTrack)
        if (exo == null) {
            pendingLocalTrack = nextTrack
            pendingLocalResumeMs = 0L
            ensureServiceConnected()
            return true
        }
        playerReady = true
        if (exo.mediaItemCount == nextList.size - 1) {
            exo.addMediaSource(buildLocalMusicMediaSource(nextTrack))
            applyPlayerOptions(exo)
            exo.repeatMode = if (sleepEndOfVideo) Player.REPEAT_MODE_OFF else exoRepeatModeForMusic()
            exo.seekTo(targetIdx, 0L)
            exo.prepare()
            exo.playWhenReady = true
        } else {
            attachLocalMusicQueue(exo, targetIdx)
        }
        return true
    }

    fun playLocalMusicNext(fromAutoAdvance: Boolean = false) {
        if (musicQueue.isEmpty()) return
        if (musicQueueIndex in 0 until musicQueue.lastIndex) {
            playLocalMusicAt(musicQueueIndex + 1)
        } else if (musicRepeatMode == 1) {
            playLocalMusicAt(0)
        } else if (autoplayNext && playSuggestedLocalMusicNext()) {
            return
        } else if (!fromAutoAdvance) {
            playLocalMusicAt(0)
        }
    }

    fun playLocalMusicPrevious() {
        if (musicQueue.isEmpty()) return
        if (positionMs > 4000L) {
            seekToMs(0L)
            return
        }
        if (musicQueueIndex > 0) {
            playLocalMusicAt(musicQueueIndex - 1)
        } else if (musicRepeatMode == 1) {
            playLocalMusicAt(musicQueue.lastIndex)
        } else {
            seekToMs(0L)
        }
    }

    private fun startMonitor() {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            var tick = 0
            while (true) {
                delay(if (exoPlayer?.isPlaying == true) 200L else 1200L)
                val exo = exoPlayer
                if (exo == null) {
                    if (playerReady || isPlaying || isBuffering) {
                        playerReady = false
                        isPlaying = false
                        isBuffering = false
                    }
                    continue
                }
                ensureListenerAttached()
                if (!playerReady) playerReady = true
                positionMs = exo.currentPosition.coerceAtLeast(0L)
                bufferedPositionMs = exo.bufferedPosition.coerceAtLeast(0L)
                if (exo.duration > 0) durationMs = exo.duration
                isPlaying = exo.isPlaying
                isBuffering = exo.playbackState == Player.STATE_BUFFERING

                val abA = abLoopStartSecs
                val abB = abLoopEndSecs
                if (exo.isPlaying) {
                    AbLoopMath.wrapTargetMs(positionMs, abA, abB)?.let { exo.seekTo(it) }
                }
                PlaybackExtras.updateFade(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    hasNext = sessionQueueDelegate.hasNext(),
                    suppress = (abA != null && abB != null) || repeatOne || suppressAutoplayForShorts ||
                        (isLocalMusicMode && musicRepeatMode == 2) || exo.isCurrentMediaItemLive
                )

                val bundle = activeBundle
                if (bundle != null && exo.isPlaying && !isOfflineMode) {
                    val posSecs = positionMs / 1000.0
                    checkSponsorBlock(exo, bundle.sponsorSegments, posSecs)
                    if (!isLocalMusicMode && !repeatOne && !sleepEndOfVideo && durationMs > 30_000L) {
                        val remainingMs = durationMs - positionMs
                        if (remainingMs in 1_000L..30_000L) {
                            val nextId = queue.getOrNull(queueIndex + 1)?.id
                                ?: if (autoplayNext) bundle.related.firstOrNull()?.id else null
                            if (!nextId.isNullOrBlank() && nextId != bundle.video.id && nextId != prefetchedNextId) {
                                prefetchedNextId = nextId
                                scope.launch {
                                    runCatching { WeTubeRepository.prefetchVideo(nextId) }
                                }
                            }
                        }
                    }
                    tick++
                    if (tick % 100 == 0) saveSessionSnapshot()
                    if (tick % 25 == 0 && progressReportInFlight.compareAndSet(false, true)) {
                        val durSecs = (durationMs / 1000.0).coerceAtLeast(bundle.durationSecs.toDouble())
                        val reportVideo = bundle.video
                        scope.launch {
                            try {
                                WeTubeRepository.recordProgress(reportVideo, posSecs, durSecs)
                                WeTubeRepository.webReportWatch("progress", reportVideo.id, posSecs, durSecs, true)
                                progressRevision++
                            } finally {
                                progressReportInFlight.set(false)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkSponsorBlock(exo: ExoPlayer, segments: List<SponsorSegmentDto>, nowSecs: Double) {
        for (seg in segments) {
            if (seg.action == "skip" && !skippedUuids.contains(seg.uuid)) {
                if (nowSecs >= seg.startSecs && nowSecs < seg.endSecs - 0.35) {
                    skippedUuids.add(seg.uuid)
                    lastSkippedBackToSecs = seg.startSecs
                    val targetMs = if (durationMs > 0L) {
                        minOf((seg.endSecs * 1000.0).toLong(), (durationMs - 500L).coerceAtLeast(0L))
                    } else {
                        (seg.endSecs * 1000.0).toLong()
                    }
                    exo.seekTo(targetMs)
                    lastSkippedNotice = if (sbNotifyEnabled) seg.categoryName else null
                    lastSkippedUuid = seg.uuid
                    scope.launch { runCatching { WeTubeRepository.sponsorViewed(seg.uuid) } }
                    break
                }
            }
        }
    }

    private val sessionPrefs by lazy { appContext.getSharedPreferences("wetube_session", Context.MODE_PRIVATE) }
    private val sessionJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val sessionQueueSerializer = kotlinx.serialization.builtins.ListSerializer(VideoItem.serializer())

    @Volatile
    private var restorePausedId: String? = null

    /** Persists what is on screen so a system process kill can be undone on next launch (see [restoreSessionSnapshot]). */
    fun saveSessionSnapshot() {
        val b = activeBundle ?: return
        if (isOfflineMode || isLocalMusicMode) return
        runCatching {
            val q = queue.take(100)
            sessionPrefs.edit()
                .putString("video_id", b.video.id)
                .putLong("position_ms", positionMs.coerceAtLeast(0L))
                .putBoolean("audio_only", audioOnly)
                .putInt("queue_index", if (queueIndex in q.indices) queueIndex else -1)
                .putString("queue", if (q.isEmpty()) "" else sessionJson.encodeToString(sessionQueueSerializer, q))
                .apply()
        }
    }

    /** Reloads the last saved video paused at its saved position. Returns false if nothing to restore. */
    fun restoreSessionSnapshot(autoPlay: Boolean = false): Boolean {
        if (activeBundle != null || lastRequestedVideoId != null) return false
        val id = sessionPrefs.getString("video_id", null)?.takeIf { it.isNotBlank() } ?: return false
        val saved = runCatching {
            sessionPrefs.getString("queue", "").orEmpty().takeIf { it.isNotBlank() }
                ?.let { sessionJson.decodeFromString(sessionQueueSerializer, it) }
        }.getOrNull().orEmpty()
        val idx = sessionPrefs.getInt("queue_index", -1)
        if (saved.isNotEmpty() && idx in saved.indices && saved[idx].id == id) {
            queue = saved
            queueIndex = idx
        }
        restorePausedId = if (autoPlay) null else id
        playVideo(
            id,
            audioOnlyMode = sessionPrefs.getBoolean("audio_only", false),
            startSecsOverride = sessionPrefs.getLong("position_ms", 0L) / 1000.0
        )
        return true
    }

    fun release() {
        if (PlaybackService.queueDelegate === sessionQueueDelegate) {
            PlaybackService.queueDelegate = null
        }
        loadJob?.cancel()
        captionJob?.cancel()
        lyricsJob?.cancel()
        monitorJob?.cancel()
        sleepTimerJob?.cancel()
        runCatching { exoPlayer?.clearAuxEffectInfo() }
        audioFx.release()
        attachedListenerPlayer?.removeListener(playerListener)
        attachedListenerPlayer = null
        sessionController?.release()
        sessionController = null
        scope.cancel()
    }

    companion object {
        internal fun mapQualityClass(width: Int, height: Int): Int {
            val ladder = intArrayOf(144, 240, 360, 480, 720, 1080, 1440, 2160)
            val w = width.coerceAtLeast(0)
            val h = height.coerceAtLeast(0)
            val short = minOf(w, h)
            val long = maxOf(w, h)
            val eq = if (w == 0) h else maxOf(short, long * 9 / 16)
            return ladder.minByOrNull { abs(it - eq) } ?: eq
        }

        internal fun fmtAbTime(secs: Double): String {
            val s = secs.toLong().coerceAtLeast(0L)
            val h = s / 3600
            val m = (s % 3600) / 60
            val sec = s % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
        }
    }
}
