package com.wfsproject.wetubestream.downloads

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.core.WatchBundle
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.core.YouTubeUrlHelpers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

@Serializable
enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

@Serializable
data class DownloadItem(
    val id: String = "",
    val videoId: String = "",
    val title: String = "",
    val channelName: String = "",
    val thumbnail: String = "",
    val localThumbPath: String? = null,
    val durationText: String? = null,
    val durationSecs: Long = 0,
    val quality: Int = 720,
    val qualityLabel: String = "720p",
    val audioOnly: Boolean = false,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalSegments: Int = 0,
    val downloadedSegments: Int = 0,
    val localDir: String = "",
    val localPlayPath: String = "",
    val isHlsLocal: Boolean = false,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val localCaptionPath: String? = null,
    val localCaptionLang: String? = null,
    val localCaptionName: String? = null
)

class DownloadManager(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val rootDir: File by lazy {
        val base = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appContext.filesDir
        File(base, "WeTubeStream").apply {
            mkdirs()
            runCatching {
                val nm = File(this, ".nomedia")
                if (!nm.exists()) nm.createNewFile()
            }
        }
    }
    private val indexFile: File by lazy { File(appContext.filesDir, "wetube_downloads.json") }
    private val prefs by lazy { appContext.getSharedPreferences("wetube_download_prefs", Context.MODE_PRIVATE) }
    private val jobs = ConcurrentHashMap<String, Job>()
    private val pausedIds = ConcurrentHashMap.newKeySet<String>()
    private val lastNotifyMs = ConcurrentHashMap<String, Long>()
    private val downloadSemaphore = Semaphore(permits = 2)
    private val stateLock = Any()
    private val indexWriteMutex = Mutex()
    private var backingItems: List<DownloadItem> = emptyList()
    @Volatile
    private var lastIndexWriteMs: Long = 0L
    @Volatile
    private var lastServiceSyncMs: Long = 0L
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null

    var items by mutableStateOf<List<DownloadItem>>(emptyList())
        private set

    var completedByVideoId by mutableStateOf<Map<String, DownloadItem>>(emptyMap())
        private set

    var cachedStorageBytes by mutableLongStateOf(0L)
        private set

    var wifiOnlyDownloads by mutableStateOf(prefs.getBoolean("wifi_only", false))
        private set
    var smartDownloadsEnabled by mutableStateOf(prefs.getBoolean("smart_enabled", false))
        private set
    var smartDownloadsLimitMb by mutableIntStateOf(prefs.getInt("smart_limit_mb", 1024))
        private set

    init {
        createNotificationChannel()
        loadIndex()
        refreshStorageBytes()
        registerWifiReconnectCallback()
    }

    private fun registerWifiReconnectCallback() {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build()
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val waiting = snapshotItems().filter {
                        (it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED) &&
                            it.errorMessage?.contains("Wi-Fi", ignoreCase = true) == true
                    }
                    if (waiting.isNotEmpty()) {
                        scope.launch(Dispatchers.Main.immediate) {
                            waiting.forEach { resumeDownload(it.id) }
                        }
                    }
                }
            }
            wifiCallback = cb
            cm.registerNetworkCallback(req, cb)
        }
    }

    private fun createNotificationChannel() {
        runCatching {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Video and audio download progress"
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun syncForegroundService() {
        val hasActive = snapshotItems().any {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }
        DownloadService.sync(appContext, hasActive)
    }

    private fun openDownloadsPendingIntent(reqCode: Int): PendingIntent =
        PendingIntent.getActivity(
            appContext,
            reqCode,
            Intent(appContext, com.wfsproject.wetubestream.MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse("wetube-stream://open?tab=downloads")
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun serviceActionPendingIntent(reqCode: Int, action: String, id: String): PendingIntent =
        PendingIntent.getBroadcast(
            appContext,
            reqCode,
            Intent(appContext, DownloadActionReceiver::class.java).setAction(action).putExtra(DownloadService.EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun postDownloadNotification(item: DownloadItem, finished: Boolean = false, failed: Boolean = false) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val isPaused = item.status == DownloadStatus.PAUSED
        val now = System.currentTimeMillis()
        if (!finished && !failed && !isPaused) {
            val prev = lastNotifyMs[item.id] ?: 0L
            if (now - prev < 500L) return
            lastNotifyMs[item.id] = now
            if (now - lastServiceSyncMs >= 1000L) {
                lastServiceSyncMs = now
                syncForegroundService()
            }
        } else {
            lastNotifyMs.remove(item.id)
        }
        try {
            val notifId = item.id.hashCode()
            val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(
                    when {
                        finished -> android.R.drawable.stat_sys_download_done
                        failed -> android.R.drawable.stat_notify_error
                        isPaused -> android.R.drawable.ic_media_pause
                        else -> android.R.drawable.stat_sys_download
                    }
                )
                .setContentTitle(item.title.ifBlank { item.videoId })
                .setContentIntent(openDownloadsPendingIntent(notifId))
                .setOnlyAlertOnce(true)
                .setOngoing(!finished && !failed && !isPaused)

            when {
                finished -> {
                    builder.setContentText("${item.qualityLabel} • Download complete")
                        .setProgress(0, 0, false)
                        .setAutoCancel(true)
                }
                failed -> {
                    builder.setContentText(item.errorMessage ?: "Download failed")
                        .setProgress(0, 0, false)
                        .setAutoCancel(true)
                }
                isPaused -> {
                    val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
                    builder.setContentText("${item.qualityLabel} • Paused ($pct%)")
                        .setProgress(100, pct, false)
                        .addAction(
                            android.R.drawable.ic_media_play,
                            "Resume",
                            serviceActionPendingIntent(notifId + 1, DownloadService.ACTION_RESUME_ID, item.id)
                        )
                        .addAction(
                            android.R.drawable.ic_menu_close_clear_cancel,
                            "Cancel",
                            serviceActionPendingIntent(notifId + 2, DownloadService.ACTION_CANCEL_ID, item.id)
                        )
                }
                else -> {
                    val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
                    builder.setContentText("${item.qualityLabel} • $pct%")
                        .setProgress(100, pct, pct == 0)
                        .addAction(
                            android.R.drawable.ic_media_pause,
                            "Pause",
                            serviceActionPendingIntent(notifId + 1, DownloadService.ACTION_PAUSE_ID, item.id)
                        )
                        .addAction(
                            android.R.drawable.ic_menu_close_clear_cancel,
                            "Cancel",
                            serviceActionPendingIntent(notifId + 2, DownloadService.ACTION_CANCEL_ID, item.id)
                        )
                }
            }
            NotificationManagerCompat.from(appContext).notify(notifId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked concurrently
        } catch (_: Throwable) {
            // Ignore transient notification errors
        }
    }

    fun updateWifiOnly(enabled: Boolean) {
        wifiOnlyDownloads = enabled
        prefs.edit().putBoolean("wifi_only", enabled).apply()
    }

    fun updateSmartDownloads(enabled: Boolean) {
        smartDownloadsEnabled = enabled
        prefs.edit().putBoolean("smart_enabled", enabled).apply()
    }

    fun updateSmartDownloadsLimitMb(limitMb: Int) {
        val clamped = limitMb.coerceIn(256, 16384)
        smartDownloadsLimitMb = clamped
        prefs.edit().putInt("smart_limit_mb", clamped).apply()
    }

    fun isOnWifi(): Boolean {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }.getOrDefault(false)
    }

    fun enqueueDownload(video: VideoItem, quality: Int = 720, audioOnly: Boolean = false) {
        startDownload(video, quality, audioOnly)
    }

    fun runSmartDownloads(candidates: List<VideoItem>, quality: Int = 720): Int {
        if (!smartDownloadsEnabled) return 0
        if (wifiOnlyDownloads && !isOnWifi()) return 0
        val limitBytes = smartDownloadsLimitMb.toLong() * 1024L * 1024L
        var projectedBytes = totalStorageBytes()
        val estPerVideoBytes = 120L * 1024L * 1024L
        var queued = 0
        for (v in candidates) {
            if (queued >= 3) break
            if (v.id.isBlank() || v.isLive || v.isUpcoming) continue
            if (findCompletedForVideo(v.id) != null || findActiveForVideo(v.id) != null) continue
            if (projectedBytes + estPerVideoBytes > limitBytes) break
            startDownload(v, quality, false)
            projectedBytes += estPerVideoBytes
            queued++
        }
        return queued
    }

    private fun snapshotItems(): List<DownloadItem> = synchronized(stateLock) { backingItems }

    private fun publishItems(snapshot: List<DownloadItem>) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            items = snapshot
        } else {
            scope.launch(Dispatchers.Main.immediate) {
                items = snapshot
            }
        }
    }

    private fun scheduleSaveIndex(snapshot: List<DownloadItem>) {
        scope.launch {
            indexWriteMutex.withLock {
                saveIndexDisk(snapshot)
            }
        }
    }

    private fun loadIndex() {
        if (!indexFile.exists()) {
            synchronized(stateLock) { backingItems = emptyList() }
            publishItems(emptyList())
            return
        }
        val loaded = runCatching {
            json.decodeFromString<List<DownloadItem>>(indexFile.readText())
        }.getOrDefault(emptyList())
        var changed = false
        val normalized = loaded.map { item ->
            if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                changed = true
                item.copy(
                    status = DownloadStatus.PAUSED,
                    errorMessage = null
                )
            } else {
                item
            }
        }
        val sorted = normalized.sortedByDescending { it.createdAt }
        synchronized(stateLock) { backingItems = sorted }
        publishItems(sorted)
        if (changed) saveIndexDisk(sorted)
    }

    private fun updateItem(id: String, persistImmediately: Boolean = true, transform: (DownloadItem) -> DownloadItem) {
        val updated = synchronized(stateLock) {
            val next = backingItems.map { if (it.id == id) transform(it) else it }
            backingItems = next
            next
        }
        publishItems(updated)
        val now = System.currentTimeMillis()
        if (persistImmediately || now - lastIndexWriteMs >= 2000L) {
            lastIndexWriteMs = now
            scheduleSaveIndex(updated)
            if (persistImmediately) refreshStorageBytes()
        }
    }

    private fun insertOrReplace(item: DownloadItem) {
        val updated = synchronized(stateLock) {
            val next = (listOf(item) + backingItems.filterNot { it.id == item.id }).sortedByDescending { it.createdAt }
            backingItems = next
            next
        }
        publishItems(updated)
        lastIndexWriteMs = System.currentTimeMillis()
        scheduleSaveIndex(updated)
        refreshStorageBytes()
    }

    private fun removeFromIndex(id: String) {
        val updated = synchronized(stateLock) {
            val next = backingItems.filterNot { it.id == id }
            backingItems = next
            next
        }
        publishItems(updated)
        lastIndexWriteMs = System.currentTimeMillis()
        scheduleSaveIndex(updated)
        refreshStorageBytes()
    }

    private fun saveIndexDisk(list: List<DownloadItem>) {
        runCatching {
            val tmp = File(indexFile.parentFile, "${indexFile.name}.tmp")
            tmp.writeText(json.encodeToString(list))
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun findCompletedForVideo(videoId: String): DownloadItem? =
        completedByVideoId[videoId]

    fun findActiveForVideo(videoId: String): DownloadItem? =
        snapshotItems().firstOrNull {
            it.videoId == videoId &&
                (it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PAUSED)
        }

    fun refreshStorageBytes() {
        val snapshot = snapshotItems().filter { it.status == DownloadStatus.COMPLETED }
        scope.launch {
            val total = snapshot.sumOf { dirSize(File(it.localDir)) }
            val verifiedMap = buildMap {
                snapshot.forEach { item ->
                    if (item.localPlayPath.isNotBlank() && File(item.localPlayPath).exists()) {
                        putIfAbsent(item.videoId, item)
                    }
                }
            }
            withContext(Dispatchers.Main.immediate) {
                cachedStorageBytes = total
                completedByVideoId = verifiedMap
            }
        }
    }

    fun totalStorageBytes(): Long = cachedStorageBytes

    private fun dirSize(f: File): Long {
        if (!f.exists()) return 0L
        if (f.isFile) return f.length()
        return f.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }

    fun startDownload(video: VideoItem, quality: Int, audioOnly: Boolean) {
        if (video.id.isBlank()) return
        val existingActive = findActiveForVideo(video.id)
        if (existingActive != null) return

        val safeVid = video.id.replace(Regex("[^A-Za-z0-9_-]"), "").take(32).ifBlank { "video" }
        val label = if (audioOnly) "Audio" else "${if (quality > 0) quality else 720}p"
        val id = "${safeVid}_${UUID.randomUUID().toString().take(8)}"
        val candidateDir = File(rootDir, id)
        val safeDir = runCatching {
            val rootCanon = rootDir.canonicalFile.path
            val candCanon = candidateDir.canonicalFile.path
            if (candCanon.startsWith(rootCanon + File.separator)) candidateDir else File(rootDir, "dl_${UUID.randomUUID().toString().take(8)}")
        }.getOrElse { File(rootDir, "dl_${UUID.randomUUID().toString().take(8)}") }.apply { mkdirs() }
        if (wifiOnlyDownloads && !isOnWifi()) {
            val waitingItem = DownloadItem(
                id = id,
                videoId = video.id,
                title = video.title.ifBlank { video.id },
                channelName = video.channelName,
                thumbnail = video.thumbnail,
                durationText = video.durationText,
                durationSecs = video.durationSecs ?: 0L,
                quality = if (quality > 0) quality else 720,
                qualityLabel = label,
                audioOnly = audioOnly,
                status = DownloadStatus.PAUSED,
                progress = 0f,
                localDir = safeDir.absolutePath,
                errorMessage = "Waiting for Wi-Fi (Wi-Fi Only enabled)"
            )
            insertOrReplace(waitingItem)
            postDownloadNotification(waitingItem)
            return
        }
        val newItem = DownloadItem(
            id = id,
            videoId = video.id,
            title = video.title.ifBlank { video.id },
            channelName = video.channelName,
            thumbnail = video.thumbnail,
            durationText = video.durationText,
            durationSecs = video.durationSecs ?: 0L,
            quality = if (quality > 0) quality else 720,
            qualityLabel = label,
            audioOnly = audioOnly,
            status = DownloadStatus.QUEUED,
            progress = 0f,
            localDir = safeDir.absolutePath
        )
        insertOrReplace(newItem)
        launchDownloadJob(newItem)
        syncForegroundService()
    }

    fun pauseDownload(id: String) {
        val target = items.firstOrNull { it.id == id } ?: return
        if (target.status != DownloadStatus.DOWNLOADING && target.status != DownloadStatus.QUEUED) return
        pausedIds.add(id)
        jobs.remove(id)?.cancel()
        updateItem(id) {
            val paused = it.copy(status = DownloadStatus.PAUSED, errorMessage = null)
            postDownloadNotification(paused)
            paused
        }
        syncForegroundService()
    }

    fun resumeDownload(id: String) {
        val item = items.firstOrNull { it.id == id } ?: return
        if (item.status != DownloadStatus.PAUSED && item.status != DownloadStatus.FAILED) return
        pausedIds.remove(id)
        jobs.remove(id)?.cancel()
        if (wifiOnlyDownloads && !isOnWifi()) {
            updateItem(id) {
                val blocked = it.copy(
                    status = DownloadStatus.PAUSED,
                    errorMessage = "Waiting for Wi-Fi (Wi-Fi Only enabled)"
                )
                postDownloadNotification(blocked)
                blocked
            }
            syncForegroundService()
            return
        }
        val queued = item.copy(status = DownloadStatus.QUEUED, errorMessage = null)
        insertOrReplace(queued)
        launchDownloadJob(queued)
        syncForegroundService()
    }

    fun pauseAllActive() {
        val ids = items.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }.map { it.id }
        ids.forEach { pauseDownload(it) }
    }

    fun cancelAllActive() {
        val ids = items.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.PAUSED }.map { it.id }
        ids.forEach { cancelDownload(it) }
    }

    fun retryDownload(id: String) {
        val item = items.firstOrNull { it.id == id } ?: return
        pausedIds.remove(id)
        jobs.remove(id)?.cancel()
        if (wifiOnlyDownloads && !isOnWifi()) {
            updateItem(id) {
                val blocked = it.copy(
                    status = DownloadStatus.PAUSED,
                    errorMessage = "Waiting for Wi-Fi (Wi-Fi Only enabled)"
                )
                postDownloadNotification(blocked)
                blocked
            }
            syncForegroundService()
            return
        }
        val dir = File(item.localDir).apply { mkdirs() }
        // Preserve already-downloaded segments (seg_*.ts/.m4s) and .part files for resume, removing partial manifests
        dir.listFiles()?.forEach { f ->
            if (f.name == "master.m3u8" || f.name == "video.m3u8" || f.name == "audio.m3u8" || f.name == "media.m3u8" || f.name == "index.m3u8" || f.name.endsWith(".tmp")) {
                runCatching { f.delete() }
            }
        }
        val resetItem = item.copy(
            status = DownloadStatus.QUEUED,
            progress = 0f,
            downloadedBytes = 0L,
            downloadedSegments = 0,
            totalSegments = 0,
            errorMessage = null,
            localDir = dir.absolutePath,
            localPlayPath = ""
        )
        insertOrReplace(resetItem)
        launchDownloadJob(resetItem)
        syncForegroundService()
    }

    fun cancelDownload(id: String) {
        pausedIds.remove(id)
        val runningJob = jobs.remove(id)
        runningJob?.cancel()
        runCatching { NotificationManagerCompat.from(appContext).cancel(id.hashCode()) }
        val target = items.firstOrNull { it.id == id }
        updateItem(id) {
            it.copy(status = DownloadStatus.CANCELLED, errorMessage = "Cancelled")
        }
        if (target != null && target.status != DownloadStatus.COMPLETED && target.localDir.isNotBlank()) {
            scope.launch {
                if (runningJob != null) {
                    withTimeoutOrNull(1500L) { runningJob.join() }
                }
                runCatching { File(target.localDir).deleteRecursively() }
                refreshStorageBytes()
            }
        }
        syncForegroundService()
    }

    fun deleteDownload(id: String) {
        pausedIds.remove(id)
        val runningJob = jobs.remove(id)
        runningJob?.cancel()
        runCatching { NotificationManagerCompat.from(appContext).cancel(id.hashCode()) }
        val item = snapshotItems().firstOrNull { it.id == id }
        removeFromIndex(id)
        if (item != null && item.localDir.isNotBlank()) {
            scope.launch {
                if (runningJob != null) {
                    withTimeoutOrNull(1500L) { runningJob.join() }
                }
                runCatching { File(item.localDir).deleteRecursively() }
                refreshStorageBytes()
            }
        }
        syncForegroundService()
    }

    fun release() {
        wifiCallback?.let { cb ->
            runCatching {
                val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.unregisterNetworkCallback(cb)
            }
        }
        wifiCallback = null
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        scope.cancel()
    }

    private fun launchDownloadJob(initial: DownloadItem) {
        val job = scope.launch {
            val id = initial.id
            val dir = File(initial.localDir).apply { mkdirs() }
            try {
                downloadSemaphore.withPermit {
                    coroutineContext.ensureActive()
                    updateItem(id) { it.copy(status = DownloadStatus.DOWNLOADING, errorMessage = null) }
                    val bundle = WeTubeRepository.getWatchBundleForDownload(
                        videoId = initial.videoId,
                        quality = initial.quality,
                        audioOnly = initial.audioOnly
                    ).getOrThrow()

                    coroutineContext.ensureActive()

                    // Cache thumbnail locally for full offline rendering
                    var thumbFile: File? = null
                    if (bundle.video.thumbnail.isNotBlank()) {
                        val dst = File(dir, "thumb.jpg")
                        if (runCatching { downloadSingleFile(bundle.video.thumbnail, dst, null) }.isSuccess && dst.length() > 0) {
                            thumbFile = dst
                        }
                    }

                    // Cache preferred closed-captions as WebVTT for offline playback
                    var captionFile: File? = null
                    var captionLang: String? = null
                    var captionName: String? = null
                    if (bundle.captions.isNotEmpty()) {
                        runCatching {
                            val prefLang = WeTubeRepository.getSettings().getOrNull()?.captionsLang
                            val chosenCap = prefLang?.takeIf { it.isNotBlank() }?.let { pref ->
                                bundle.captions.firstOrNull { it.lang.equals(pref, ignoreCase = true) }
                                    ?: bundle.captions.firstOrNull { it.lang.startsWith(pref, ignoreCase = true) }
                            } ?: bundle.captions.firstOrNull { it.lang.startsWith("en", ignoreCase = true) }
                                ?: bundle.captions.first()
                            val cues = WeTubeRepository.getTranscript(chosenCap.url).getOrNull().orEmpty()
                            if (cues.isNotEmpty()) {
                                val dstCap = File(dir, "captions.vtt")
                                dstCap.writeText(YouTubeUrlHelpers.formatCuesToVtt(cues))
                                if (dstCap.length() > 0) {
                                    captionFile = dstCap
                                    captionLang = chosenCap.lang
                                    captionName = chosenCap.name
                                }
                            }
                        }
                    }

                    updateItem(id) {
                        it.copy(
                            title = bundle.title.ifBlank { it.title },
                            channelName = bundle.channelName.ifBlank { it.channelName },
                            durationSecs = bundle.durationSecs.coerceAtLeast(it.durationSecs),
                            localThumbPath = thumbFile?.absolutePath,
                            localCaptionPath = captionFile?.absolutePath,
                            localCaptionLang = captionLang,
                            localCaptionName = captionName
                        )
                    }

                    val muxedH = bundle.muxedHeight ?: 360
                    val preferHls = !bundle.hlsUrl.isNullOrBlank() &&
                        (bundle.hlsOnly || bundle.muxedUrl.isNullOrBlank() || (!initial.audioOnly && initial.quality > muxedH))

                    if (preferHls) {
                        downloadHls(id, bundle, dir, initial.audioOnly, initial.quality)
                    } else {
                        downloadProgressive(id, bundle, dir, initial.audioOnly, initial.quality)
                    }
                    snapshotItems().firstOrNull { it.id == id }?.let { doneItem ->
                        postDownloadNotification(doneItem, finished = true)
                    }
                }
            } catch (ce: CancellationException) {
                if (pausedIds.remove(id)) {
                    updateItem(id) { it.copy(status = DownloadStatus.PAUSED, errorMessage = null) }
                }
                throw ce
            } catch (e: Throwable) {
                if (pausedIds.remove(id)) {
                    updateItem(id) { it.copy(status = DownloadStatus.PAUSED, errorMessage = null) }
                } else {
                    updateItem(id) {
                        val failedItem = it.copy(
                            status = DownloadStatus.FAILED,
                            errorMessage = e.message ?: "Download failed"
                        )
                        postDownloadNotification(failedItem, failed = true)
                        failedItem
                    }
                }
            } finally {
                val curJob = coroutineContext[Job]
                if (curJob != null) jobs.remove(id, curJob) else jobs.remove(id)
                syncForegroundService()
            }
        }
        jobs[initial.id] = job
    }

    private suspend fun downloadProgressive(id: String, bundle: WatchBundle, dir: File, audioOnly: Boolean, requestedQuality: Int) {
        val url = when {
            audioOnly -> bundle.audioUrl ?: bundle.muxedUrl
            else -> bundle.muxedUrl
        } ?: error("No downloadable muxed stream URL available")

        val actualQuality = if (!audioOnly && url == bundle.muxedUrl) {
            bundle.muxedHeight ?: 360
        } else {
            requestedQuality
        }
        val actualLabel = if (audioOnly) "Audio" else "${actualQuality}p"

        val ext = if (audioOnly) "m4a" else "mp4"
        val outFile = File(dir, "media.$ext")
        downloadSingleFile(
            url = url,
            target = outFile,
            onBytes = { downloaded, total ->
                val p = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                updateItem(id, persistImmediately = false) {
                    val updated = it.copy(downloadedBytes = downloaded, progress = p, quality = actualQuality, qualityLabel = actualLabel)
                    postDownloadNotification(updated)
                    updated
                }
            },
            preservePartOnCancel = { pausedIds.contains(id) }
        )
        updateItem(id) {
            it.copy(
                status = DownloadStatus.COMPLETED,
                progress = 1f,
                quality = actualQuality,
                qualityLabel = actualLabel,
                downloadedBytes = outFile.length(),
                localPlayPath = outFile.absolutePath,
                isHlsLocal = false,
                errorMessage = null
            )
        }
    }

    private fun parseHlsHeightClass(streamInfLine: String): Int {
        val res = extractAttr(streamInfLine, "RESOLUTION") ?: return 0
        val parts = res.split('x', 'X')
        if (parts.size != 2) return 0
        val w = parts[0].toIntOrNull() ?: return 0
        val h = parts[1].toIntOrNull() ?: return 0
        return minOf(w, h)
    }

    private suspend fun downloadHls(id: String, bundle: WatchBundle, dir: File, audioOnly: Boolean, targetQuality: Int) {
        val masterUrl = bundle.hlsUrl ?: error("Missing HLS manifest")
        val masterText = fetchTextWithRetry(masterUrl)
        val masterLines = masterText.lines().map { it.trim() }.filter { it.isNotEmpty() }

        if (masterText.contains("#EXT-X-STREAM-INF")) {
            val audioEntries = mutableListOf<Triple<String, String?, Boolean>>() // (line, groupId, isDefault)
            val variants = mutableListOf<Triple<String, String, Int>>() // (infLine, url, heightClass)

            var i = 0
            while (i < masterLines.size) {
                val line = masterLines[i]
                if (line.startsWith("#EXT-X-MEDIA") && line.contains("TYPE=AUDIO")) {
                    val uri = extractAttr(line, "URI")
                    if (!uri.isNullOrBlank()) {
                        val gid = extractAttr(line, "GROUP-ID")
                        val isDef = line.contains("DEFAULT=YES", ignoreCase = true)
                        audioEntries.add(Triple(line, gid, isDef))
                    }
                } else if (line.startsWith("#EXT-X-STREAM-INF") && i + 1 < masterLines.size) {
                    val next = masterLines[i + 1]
                    if (!next.startsWith("#")) {
                        variants.add(Triple(line, resolveRelativeUrl(masterUrl, next), parseHlsHeightClass(line)))
                        i++
                    }
                }
                i++
            }

            val chosen = if (targetQuality > 0) {
                val fits = variants.filter { it.third in 1..targetQuality }
                fits.maxByOrNull { it.third } ?: variants.minByOrNull { if (it.third > 0) it.third else Int.MAX_VALUE }
            } else {
                variants.maxByOrNull { it.third }
            }
            val videoStreamInf = chosen?.first
            val videoPlaylistUrl = chosen?.second
            val wantedGroup = videoStreamInf?.let { extractAttr(it, "AUDIO") }
            val pickedAudio = audioEntries.firstOrNull { !wantedGroup.isNullOrBlank() && it.second == wantedGroup }
                ?: audioEntries.firstOrNull { it.third }
                ?: audioEntries.firstOrNull()
            val audioMediaLine = pickedAudio?.first
            val audioPlaylistUrl = audioMediaLine?.let { extractAttr(it, "URI") }?.let { resolveRelativeUrl(masterUrl, it) }

            if (audioOnly && !audioPlaylistUrl.isNullOrBlank()) {
                val audioPlText = fetchTextWithRetry(audioPlaylistUrl)
                val (localAudioLines, segTasks) = rewriteMediaPlaylist(audioPlText, audioPlaylistUrl, "a")
                executeSegmentTasks(id, dir, segTasks)
                val audioM3u8 = File(dir, "audio.m3u8")
                audioM3u8.writeText(localAudioLines.joinToString("\n") + "\n")
                updateItem(id) {
                    it.copy(
                        status = DownloadStatus.COMPLETED,
                        progress = 1f,
                        localPlayPath = audioM3u8.absolutePath,
                        isHlsLocal = true,
                        errorMessage = null
                    )
                }
                return
            }

            val vidUrl = videoPlaylistUrl ?: error("No video variant in HLS playlist")
            val chosenHeight = chosen?.third?.takeIf { it > 0 } ?: targetQuality
            val videoPlText = fetchTextWithRetry(vidUrl)
            val (localVideoLines, videoTasks) = rewriteMediaPlaylist(videoPlText, vidUrl, "v")

            val audioPair = audioPlaylistUrl?.let { aUrl ->
                val aText = fetchTextWithRetry(aUrl)
                rewriteMediaPlaylist(aText, aUrl, "a")
            }

            val allTasks = videoTasks + (audioPair?.second ?: emptyList())
            executeSegmentTasks(id, dir, allTasks)

            File(dir, "video.m3u8").writeText(localVideoLines.joinToString("\n") + "\n")

            val masterOut = StringBuilder()
            masterOut.append("#EXTM3U\n")
            masterLines.filter {
                it.startsWith("#EXT-X-VERSION") || it.startsWith("#EXT-X-INDEPENDENT-SEGMENTS")
            }.forEach { masterOut.append(it).append('\n') }

            if (audioPair != null) {
                File(dir, "audio.m3u8").writeText(audioPair.first.joinToString("\n") + "\n")
                val replacedAudioLine = replaceAttr(audioMediaLine.orEmpty(), "URI", "audio.m3u8")
                masterOut.append(replacedAudioLine).append('\n')
            }
            masterOut.append(videoStreamInf ?: "#EXT-X-STREAM-INF:BANDWIDTH=1500000").append('\n')
            masterOut.append("video.m3u8\n")

            val masterFile = File(dir, "master.m3u8")
            masterFile.writeText(masterOut.toString())

            updateItem(id) {
                it.copy(
                    status = DownloadStatus.COMPLETED,
                    progress = 1f,
                    quality = chosenHeight,
                    qualityLabel = "${chosenHeight}p",
                    localPlayPath = masterFile.absolutePath,
                    isHlsLocal = true,
                    errorMessage = null
                )
            }
        } else {
            val (localLines, tasks) = rewriteMediaPlaylist(masterText, masterUrl, "m")
            executeSegmentTasks(id, dir, tasks)
            val plFile = File(dir, "media.m3u8")
            plFile.writeText(localLines.joinToString("\n") + "\n")
            updateItem(id) {
                it.copy(
                    status = DownloadStatus.COMPLETED,
                    progress = 1f,
                    localPlayPath = plFile.absolutePath,
                    isHlsLocal = true,
                    errorMessage = null
                )
            }
        }
    }

    private data class SegmentTask(val url: String, val filename: String)

    private fun rewriteMediaPlaylist(
        text: String,
        baseUrl: String,
        prefix: String
    ): Pair<List<String>, List<SegmentTask>> {
        val out = ArrayList<String>()
        val tasks = ArrayList<SegmentTask>()
        var segIdx = 0
        var initIdx = 0
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (!line.startsWith("#")) {
                val fname = "${prefix}_seg_%05d.ts".format(segIdx++)
                tasks.add(SegmentTask(resolveRelativeUrl(baseUrl, line), fname))
                out.add(fname)
            } else if (line.startsWith("#EXT-X-MAP") && line.contains("URI=\"")) {
                val uri = extractAttr(line, "URI")
                if (!uri.isNullOrBlank()) {
                    val fname = "${prefix}_init_${initIdx++}.mp4"
                    tasks.add(SegmentTask(resolveRelativeUrl(baseUrl, uri), fname))
                    out.add(replaceAttr(line, "URI", fname))
                } else {
                    out.add(line)
                }
            } else {
                out.add(line)
            }
        }
        return out to tasks
    }

    private suspend fun executeSegmentTasks(id: String, dir: File, tasks: List<SegmentTask>) {
        if (tasks.isEmpty()) error("Playlist contained zero downloadable segments")
        val total = tasks.size
        val doneCounter = AtomicInteger(0)
        val totalBytes = AtomicLong(0L)
        val segSemaphore = Semaphore(permits = 4)
        updateItem(id, persistImmediately = false) {
            it.copy(totalSegments = total, downloadedSegments = 0, progress = 0f)
        }

        coroutineScope {
            tasks.map { task ->
                async(Dispatchers.IO) {
                    segSemaphore.withPermit {
                        coroutineContext.ensureActive()
                        val out = File(dir, task.filename)
                        if (!out.exists() || out.length() == 0L) {
                            downloadSingleFile(
                                url = task.url,
                                target = out,
                                preservePartOnCancel = { pausedIds.contains(id) },
                                onBytes = null
                            )
                        }
                        val sz = out.length()
                        val currentBytes = totalBytes.addAndGet(sz)
                        val doneCount = doneCounter.incrementAndGet()
                        if (doneCount % 3 == 0 || doneCount == total) {
                            updateItem(id, persistImmediately = (doneCount == total)) {
                                val updated = it.copy(
                                    downloadedSegments = doneCount,
                                    totalSegments = total,
                                    downloadedBytes = currentBytes,
                                    progress = (doneCount.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                )
                                postDownloadNotification(updated)
                                updated
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun openValidatedConnection(
        initialUrl: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        rangeHeader: String? = null
    ): HttpURLConnection {
        var cur = initialUrl
        repeat(6) {
            require(isSafeDownloadUrl(cur)) { "Unsafe URL scheme or host for download" }
            val conn = (URL(cur).openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                if (!rangeHeader.isNullOrBlank()) {
                    setRequestProperty("Range", rangeHeader)
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error("Empty redirect location")
                cur = URI(cur).resolve(loc).toString()
            } else {
                return conn
            }
        }
        error("Too many redirects during download")
    }

    private suspend fun fetchTextWithRetry(url: String): String = withContext(Dispatchers.IO) {
        require(isSafeDownloadUrl(url)) { "Unsafe URL scheme or host for download" }
        var lastErr: Throwable? = null
        repeat(3) { attempt ->
            coroutineContext.ensureActive()
            val result = try {
                val conn = openValidatedConnection(url, connectTimeoutMs = 15_000, readTimeoutMs = 30_000)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) error("HTTP $code")
                    val text = conn.inputStream.use { inp ->
                        YouTubeUrlHelpers.readStreamBounded(inp, 8 * 1024 * 1024).toString(Charsets.UTF_8)
                    }
                    Result.success(text)
                } finally {
                    conn.disconnect()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
            if (result.isSuccess) return@withContext result.getOrThrow()
            lastErr = result.exceptionOrNull()
            delay(400L * (attempt + 1))
        }
        throw lastErr ?: IllegalStateException("Failed to fetch playlist")
    }

    private suspend fun downloadSingleFile(
        url: String,
        target: File,
        onBytes: ((Long, Long) -> Unit)? = null,
        preservePartOnCancel: () -> Boolean = { false }
    ) = withContext(Dispatchers.IO) {
        require(isSafeDownloadUrl(url)) { "Unsafe URL scheme or host for download" }
        var lastErr: Throwable? = null
        repeat(3) { attempt ->
            coroutineContext.ensureActive()
            val tmp = File(target.parentFile, "${target.name}.part")
            val existingBytes = if (tmp.exists()) tmp.length() else 0L
            val result = try {
                val range = if (existingBytes > 0L) "bytes=$existingBytes-" else null
                val conn = openValidatedConnection(
                    url,
                    connectTimeoutMs = 15_000,
                    readTimeoutMs = 45_000,
                    rangeHeader = range
                )
                try {
                    val code = conn.responseCode
                    if (code !in 200..299 && code != 206) error("HTTP $code")
                    val contentRange = conn.getHeaderField("Content-Range")
                    val rangeStartMatches = contentRange?.let { cr ->
                        Regex("""bytes\s+(\d+)-""").find(cr)?.groupValues?.getOrNull(1)?.toLongOrNull() == existingBytes
                    } ?: false
                    val append = (code == 206 && existingBytes > 0L && rangeStartMatches)
                    if (!append && tmp.exists()) {
                        runCatching { tmp.delete() }
                    }
                    val baseOffset = if (append) existingBytes else 0L
                    val remainingLen = conn.contentLengthLong
                    val crTotal = contentRange?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: -1L
                    val totalLen = when {
                        crTotal > 0L -> crTotal
                        remainingLen > 0L -> baseOffset + remainingLen
                        else -> -1L
                    }
                    var copied = baseOffset
                    var lastReport = copied
                    val buf = ByteArray(32 * 1024)
                    conn.inputStream.use { input ->
                        FileOutputStream(tmp, append).use { output ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                copied += n
                                if (onBytes != null && (copied - lastReport >= 128 * 1024 || copied == totalLen)) {
                                    lastReport = copied
                                    onBytes(copied, totalLen)
                                }
                            }
                        }
                    }
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    Result.success(Unit)
                } finally {
                    conn.disconnect()
                }
            } catch (ce: CancellationException) {
                if (!preservePartOnCancel()) {
                    runCatching { tmp.delete() }
                }
                throw ce
            } catch (t: Throwable) {
                if (t.message?.startsWith("HTTP 4") == true) {
                    runCatching { tmp.delete() }
                }
                Result.failure(t)
            }
            if (result.isSuccess) return@withContext
            lastErr = result.exceptionOrNull()
            delay(400L * (attempt + 1))
        }
        throw lastErr ?: IllegalStateException("Download failed")
    }

    private fun extractAttr(line: String, key: String): String? {
        val pattern = Regex("""(?:^|[,:])$key=("([^"]*)"|([^,\s]*))""")
        val m = pattern.find(line) ?: return null
        return m.groups[2]?.value ?: m.groups[3]?.value
    }

    private fun replaceAttr(line: String, key: String, newValue: String): String {
        val quoted = Regex("""($key=")[^"]*(")""")
        if (quoted.containsMatchIn(line)) {
            return quoted.replaceFirst(line, "$1$newValue$2")
        }
        return line
    }

    private fun resolveRelativeUrl(baseUrl: String, ref: String): String {
        if (ref.startsWith("http://") || ref.startsWith("https://")) return ref
        return runCatching { URI(baseUrl).resolve(ref).toString() }.getOrDefault(ref)
    }

    companion object {
        private const val CHANNEL_ID = "wetube_downloads"
        private val ALLOWED_HTTPS_DOMAINS = listOf(
            "googlevideo.com",
            "youtube.com",
            "ytimg.com",
            "ggpht.com",
            "googleusercontent.com"
        )

        internal fun isSafeDownloadUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
            if (uri.userInfo != null) return false
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.trimEnd('.')?.lowercase() ?: return false
            if (scheme == "http") {
                return host == "127.0.0.1" && uri.port in 1..65535
            }
            if (scheme == "https") {
                return ALLOWED_HTTPS_DOMAINS.any { domain ->
                    host == domain || host.endsWith(".$domain")
                }
            }
            return false
        }

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024) return "%.1f KB".format(kb)
            val mb = kb / 1024.0
            if (mb < 1024) return "%.1f MB".format(mb)
            return "%.2f GB".format(mb / 1024.0)
        }
    }
}
