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
import kotlinx.coroutines.isActive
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
    val audioFormat: String = "m4a",
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalSegments: Int = 0,
    val downloadedSegments: Int = 0,
    val localDir: String = "",
    val localPlayPath: String = "",
    val publicUri: String? = null,
    val publicDisplayPath: String? = null,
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
    private val pausedJobs = ConcurrentHashMap.newKeySet<Job>()
    private val cancellingJobs = ConcurrentHashMap.newKeySet<Job>()
    private val activeConnections = ConcurrentHashMap<String, MutableSet<HttpURLConnection>>()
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
        scope.launch {
            loadIndex()
            refreshStorageBytes()
        }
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
                    resumeWaitingForWifi()
                }

                // "Wi-Fi only" also covers downloads already running when Wi-Fi drops
                override fun onLost(network: Network) {
                    if (!wifiOnlyDownloads) return
                    scope.launch(Dispatchers.Main.immediate) {
                        delay(1500L) // let a hand-over to another Wi-Fi network finish
                        if (wifiOnlyDownloads && !isOnWifi()) holdActiveUntilWifi()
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
        if (!enabled) {
            resumeWaitingForWifi()
        } else if (!isOnWifi()) {
            holdActiveUntilWifi()
        }
    }

    private fun resumeWaitingForWifi() {
        val waiting = snapshotItems().filter {
            (it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED) &&
                it.errorMessage == WAITING_FOR_WIFI
        }
        if (waiting.isNotEmpty()) {
            scope.launch(Dispatchers.Main.immediate) {
                waiting.forEach { resumeDownload(it.id) }
            }
        }
    }

    private fun holdActiveUntilWifi() {
        snapshotItems()
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            .forEach { active ->
                pauseDownload(active.id)
                updateItem(active.id) {
                    val held = it.copy(errorMessage = WAITING_FOR_WIFI)
                    postDownloadNotification(held)
                    held
                }
            }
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

    fun enqueueDownload(video: VideoItem, quality: Int = 720, audioOnly: Boolean = false, audioFormat: String = "m4a") {
        startDownload(video, quality, audioOnly, audioFormat)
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

    private fun closeJobConnections(downloadId: String) {
        if (downloadId.isBlank()) return
        activeConnections.remove(downloadId)?.forEach { conn ->
            runCatching { conn.disconnect() }
        }
    }

    private fun ensureJobStillActive(id: String, job: Job?) {
        if (pausedIds.contains(id) || (job != null && (job.isCancelled || pausedJobs.contains(job) || cancellingJobs.contains(job)))) {
            throw CancellationException("Download paused or cancelled")
        }
    }

    private fun loadDismissedPublicKeys(): Set<String> =
        prefs.getStringSet("dismissed_public_uris", emptySet()) ?: emptySet()

    private fun addDismissedPublicKeys(keys: List<String>) {
        if (keys.isEmpty()) return
        val next = loadDismissedPublicKeys().toMutableSet()
        next.addAll(keys.filter { it.isNotBlank() })
        prefs.edit().putStringSet("dismissed_public_uris", next).apply()
    }

    fun rescanPublicMedia() {
        prefs.edit().remove("dismissed_public_uris").apply()
        mergeDiscoveredPublicMedia()
    }

    private fun loadIndex() {
        if (!indexFile.exists()) {
            synchronized(stateLock) { backingItems = emptyList() }
            publishItems(emptyList())
            mergeDiscoveredPublicMedia()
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
        mergeDiscoveredPublicMedia()
    }

    private fun mergeDiscoveredPublicMedia() {
        scope.launch {
            val discovered = MediaStorageExporter.discoverPublicWeTubeMedia(appContext)
            if (discovered.isEmpty()) return@launch
            val dismissed = loadDismissedPublicKeys()
            val merged = synchronized(stateLock) {
                val existingPaths = backingItems.flatMapTo(HashSet()) { item ->
                    listOfNotNull(
                        item.publicUri?.takeIf { it.isNotBlank() },
                        item.localPlayPath.takeIf { it.isNotBlank() },
                        item.publicDisplayPath?.takeIf { it.isNotBlank() }
                    )
                }
                val blocked = existingPaths + dismissed
                val additions = discovered.filter { pub ->
                    pub.localPlayPath !in blocked &&
                        (pub.publicUri == null || pub.publicUri !in blocked) &&
                        (pub.publicDisplayPath == null || pub.publicDisplayPath !in blocked)
                }
                if (additions.isEmpty()) return@synchronized null
                val next = (backingItems + additions).sortedByDescending { it.createdAt }
                backingItems = next
                next
            }
            if (merged != null) {
                publishItems(merged)
                scheduleSaveIndex(merged)
                refreshStorageBytes()
            }
        }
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

    fun activeItemsSnapshot(): List<DownloadItem> =
        snapshotItems().filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }

    fun findCompletedForVideo(videoId: String): DownloadItem? =
        completedByVideoId[videoId]

    fun findActiveForVideo(videoId: String): DownloadItem? =
        items.firstOrNull {
            it.videoId == videoId &&
                (it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PAUSED)
        }

    private fun findActiveVariant(videoId: String, audioOnly: Boolean, quality: Int, audioFormat: String): DownloadItem? {
        val normAudio = if (audioFormat.equals("mp3", ignoreCase = true)) "mp3" else "m4a"
        val normQ = if (quality > 0) quality else 720
        return snapshotItems().firstOrNull {
            val sameStatus = it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PAUSED
            if (!sameStatus || it.videoId != videoId || it.audioOnly != audioOnly) return@firstOrNull false
            if (audioOnly) {
                it.audioFormat.equals(normAudio, ignoreCase = true)
            } else {
                it.quality == normQ
            }
        }
    }

    fun refreshStorageBytes() {
        val snapshot = snapshotItems().filter { it.status == DownloadStatus.COMPLETED }
        scope.launch {
            val total = snapshot.sumOf { item ->
                val priv = if (item.localDir.isNotBlank()) dirSize(File(item.localDir)) else 0L
                val pub = item.publicUri?.takeIf { it.isNotBlank() }?.let {
                    MediaStorageExporter.querySizeUriOrFile(appContext, it)
                } ?: 0L
                priv + pub
            }
            val verifiedMap = buildMap {
                snapshot.forEach { item ->
                    if (item.localPlayPath.isNotBlank() && MediaStorageExporter.existsUriOrFile(appContext, item.localPlayPath)) {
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

    fun startDownload(video: VideoItem, quality: Int, audioOnly: Boolean, audioFormat: String = "m4a") {
        if (video.id.isBlank()) return
        val existingActive = findActiveVariant(video.id, audioOnly, quality, audioFormat)
        if (existingActive != null) {
            // asking again for a paused download continues it
            if (existingActive.status == DownloadStatus.PAUSED) resumeDownload(existingActive.id)
            return
        }

        val normAudioFmt = if (audioFormat.equals("mp3", ignoreCase = true)) "mp3" else "m4a"
        val safeVid = video.id.replace(Regex("[^A-Za-z0-9_-]"), "").take(32).ifBlank { "video" }
        val label = if (audioOnly) normAudioFmt.uppercase() else "${if (quality > 0) quality else 720}p"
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
                audioFormat = if (audioOnly) normAudioFmt else "mp4",
                status = DownloadStatus.PAUSED,
                progress = 0f,
                localDir = safeDir.absolutePath,
                errorMessage = WAITING_FOR_WIFI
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
            audioFormat = if (audioOnly) normAudioFmt else "mp4",
            status = DownloadStatus.QUEUED,
            progress = 0f,
            localDir = safeDir.absolutePath
        )
        insertOrReplace(newItem)
        launchDownloadJob(newItem)
        syncForegroundService()
    }

    fun pauseDownload(id: String) {
        val target = snapshotItems().firstOrNull { it.id == id } ?: return
        if (target.status != DownloadStatus.DOWNLOADING && target.status != DownloadStatus.QUEUED) return
        pausedIds.add(id)
        jobs.remove(id)?.let { job ->
            pausedJobs.add(job)
            job.cancel()
        }
        closeJobConnections(id)
        updateItem(id) {
            val paused = it.copy(status = DownloadStatus.PAUSED, errorMessage = null)
            postDownloadNotification(paused)
            paused
        }
        syncForegroundService()
    }

    fun resumeDownload(id: String) {
        val item = snapshotItems().firstOrNull { it.id == id } ?: return
        if (item.status != DownloadStatus.PAUSED && item.status != DownloadStatus.FAILED) return
        pausedIds.remove(id)
        val oldJob = jobs.remove(id)
        oldJob?.cancel()
        if (wifiOnlyDownloads && !isOnWifi()) {
            updateItem(id) {
                val blocked = it.copy(
                    status = DownloadStatus.PAUSED,
                    errorMessage = WAITING_FOR_WIFI
                )
                postDownloadNotification(blocked)
                blocked
            }
            syncForegroundService()
            return
        }
        val queued = item.copy(status = DownloadStatus.QUEUED, errorMessage = null)
        insertOrReplace(queued)
        launchDownloadJob(queued, awaitJob = oldJob)
        syncForegroundService()
    }

    fun pauseAllActive() {
        val ids = snapshotItems()
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            .map { it.id }
        ids.forEach { pauseDownload(it) }
    }

    fun cancelAllActive() {
        val ids = snapshotItems()
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.PAUSED }
            .map { it.id }
        ids.forEach { cancelDownload(it) }
    }

    fun retryDownload(id: String) {
        val item = snapshotItems().firstOrNull { it.id == id } ?: return
        if (item.status == DownloadStatus.COMPLETED) return
        pausedIds.remove(id)
        val oldJob = jobs.remove(id)
        oldJob?.cancel()
        if (wifiOnlyDownloads && !isOnWifi()) {
            updateItem(id) {
                val blocked = it.copy(
                    status = DownloadStatus.PAUSED,
                    errorMessage = WAITING_FOR_WIFI
                )
                postDownloadNotification(blocked)
                blocked
            }
            syncForegroundService()
            return
        }
        val dir = File(item.localDir).apply { mkdirs() }
        // Preserve already-downloaded segments (seg_*.ts/.m4s), .part files, and completed dash_*.tmp for resume
        dir.listFiles()?.forEach { f ->
            if (f.name == "master.m3u8" || f.name == "video.m3u8" || f.name == "audio.m3u8" || f.name == "media.m3u8" || f.name == "index.m3u8" || (f.name.endsWith(".tmp") && !f.name.startsWith("dash_"))) {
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
        launchDownloadJob(resetItem, awaitJob = oldJob)
        syncForegroundService()
    }

    fun cancelDownload(id: String) {
        val target = snapshotItems().firstOrNull { it.id == id } ?: return
        if (target.status == DownloadStatus.COMPLETED) return
        pausedIds.remove(id)
        val runningJob = jobs.remove(id)
        if (runningJob != null) {
            cancellingJobs.add(runningJob)
            runningJob.cancel()
        }
        closeJobConnections(id)
        runCatching { NotificationManagerCompat.from(appContext).cancel(id.hashCode()) }
        updateItem(id) {
            it.copy(status = DownloadStatus.CANCELLED, errorMessage = "Cancelled")
        }
        if (target.localDir.isNotBlank()) {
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

    fun deleteDownload(id: String, deleteDeviceFile: Boolean = false) {
        pausedIds.remove(id)
        val runningJob = jobs.remove(id)
        if (runningJob != null) {
            cancellingJobs.add(runningJob)
            runningJob.cancel()
        }
        closeJobConnections(id)
        runCatching { NotificationManagerCompat.from(appContext).cancel(id.hashCode()) }
        val item = snapshotItems().firstOrNull { it.id == id }
        removeFromIndex(id)
        if (item != null) {
            if (!deleteDeviceFile) {
                addDismissedPublicKeys(
                    listOfNotNull(item.publicUri, item.localPlayPath.takeIf { it.startsWith("content://") }, item.publicDisplayPath)
                )
            }
            scope.launch {
                if (runningJob != null) {
                    withTimeoutOrNull(1500L) { runningJob.join() }
                }
                if (item.localDir.isNotBlank()) {
                    runCatching { File(item.localDir).deleteRecursively() }
                }
                if (deleteDeviceFile) {
                    val pub = item.publicUri?.takeIf { it.isNotBlank() }
                        ?: item.localPlayPath.takeIf { it.startsWith("content://") }
                    val deleted = if (!pub.isNullOrBlank()) {
                        MediaStorageExporter.deletePublicUri(appContext, pub)
                    } else true
                    if (!deleted) {
                        addDismissedPublicKeys(
                            listOfNotNull(pub, item.publicDisplayPath)
                        )
                    }
                }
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
        jobs.forEach { (id, job) ->
            cancellingJobs.add(job)
            closeJobConnections(id)
            job.cancel()
        }
        jobs.clear()
        scope.cancel()
    }

    private fun launchDownloadJob(initial: DownloadItem, awaitJob: Job? = null) {
        val job = scope.launch {
            if (awaitJob != null) {
                withTimeoutOrNull(2000L) { awaitJob.join() }
            }
            val myJob = coroutineContext[Job]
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

                    if (initial.audioOnly) {
                        downloadAudioWithExport(initial, bundle, dir)
                    } else {
                        val muxedH = bundle.muxedHeight ?: 360
                        val canDashMux = !bundle.videoUrl.isNullOrBlank() &&
                            !bundle.audioUrl.isNullOrBlank() &&
                            (bundle.muxedUrl.isNullOrBlank() || initial.quality > muxedH)
                        val dashOk = if (canDashMux) {
                            downloadDashMuxToMp4(id, bundle, dir, initial.quality)
                        } else {
                            false
                        }
                        if (!dashOk) {
                            val preferHls = !bundle.hlsUrl.isNullOrBlank() &&
                                (bundle.hlsOnly || bundle.muxedUrl.isNullOrBlank() || initial.quality > muxedH)
                            if (preferHls) {
                                downloadHls(id, bundle, dir, false, initial.quality)
                            } else {
                                downloadProgressive(id, bundle, dir, false, initial.quality)
                            }
                        }
                    }
                    snapshotItems().firstOrNull { it.id == id }?.let { doneItem ->
                        postDownloadNotification(doneItem, finished = true)
                    }
                }
            } catch (ce: CancellationException) {
                if (pausedIds.remove(id)) {
                    updateItem(id) {
                        it.copy(status = DownloadStatus.PAUSED, errorMessage = it.errorMessage?.takeIf { m -> m == WAITING_FOR_WIFI })
                    }
                }
                throw ce
            } catch (e: Throwable) {
                val curJob = coroutineContext[Job]
                if (curJob != null && (cancellingJobs.contains(curJob) || curJob.isCancelled)) {
                    return@launch
                }
                if (pausedIds.remove(id)) {
                    updateItem(id) {
                        it.copy(status = DownloadStatus.PAUSED, errorMessage = it.errorMessage?.takeIf { m -> m == WAITING_FOR_WIFI })
                    }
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
                if (curJob == null || jobs[id] == null || jobs[id] == curJob) {
                    closeJobConnections(id)
                }
                if (curJob != null) {
                    pausedJobs.remove(curJob)
                    cancellingJobs.remove(curJob)
                    jobs.remove(id, curJob)
                } else {
                    jobs.remove(id)
                }
                syncForegroundService()
            }
        }
        jobs[initial.id] = job
    }

    private suspend fun exportCompletedMedia(
        id: String,
        dir: File,
        mediaFile: File,
        ext: String,
        mimeType: String,
        audioOnly: Boolean,
        actualQuality: Int,
        qualityLabel: String
    ) {
        val myJob = coroutineContext[Job]
        ensureJobStillActive(id, myJob)
        val snap = snapshotItems().firstOrNull { it.id == id }
        val title = snap?.title.orEmpty().ifBlank { id }
        val artist = snap?.channelName.orEmpty().ifBlank { MediaStorageExporter.SUBDIR_NAME }
        val durMs = (snap?.durationSecs ?: 0L) * 1000L
        val vidId = snap?.videoId.orEmpty().ifBlank { id }
        val displayName = MediaStorageExporter.buildPublicDisplayName(
            title = title,
            videoId = vidId,
            ext = ext,
            audioOnly = audioOnly,
            quality = actualQuality
        )
        val exported = withContext(Dispatchers.IO) {
            MediaStorageExporter.exportToPublicStorage(
                context = appContext,
                sourceFile = mediaFile,
                displayName = displayName,
                mimeType = mimeType,
                isAudio = audioOnly,
                title = title,
                artist = artist,
                durationMs = durMs
            )
        }
        val finalSize = mediaFile.length()
        if (exported != null) {
            val (pubUri, pubDisplay) = exported
            runCatching { mediaFile.delete() }
            updateItem(id) {
                it.copy(
                    status = DownloadStatus.COMPLETED,
                    progress = 1f,
                    quality = actualQuality,
                    qualityLabel = qualityLabel,
                    audioFormat = ext,
                    downloadedBytes = finalSize,
                    localPlayPath = pubUri,
                    publicUri = pubUri,
                    publicDisplayPath = pubDisplay,
                    isHlsLocal = false,
                    errorMessage = null
                )
            }
        } else {
            updateItem(id) {
                it.copy(
                    status = DownloadStatus.COMPLETED,
                    progress = 1f,
                    quality = actualQuality,
                    qualityLabel = qualityLabel,
                    audioFormat = ext,
                    downloadedBytes = finalSize,
                    localPlayPath = mediaFile.absolutePath,
                    isHlsLocal = false,
                    errorMessage = null
                )
            }
        }
    }

    private suspend fun downloadDashMuxToMp4(id: String, bundle: WatchBundle, dir: File, targetQuality: Int): Boolean {
        val vUrl = bundle.videoUrl ?: return false
        val aUrl = bundle.audioUrl ?: return false
        val vTmp = File(dir, "dash_video.tmp")
        val aTmp = File(dir, "dash_audio.tmp")
        val mp4Out = File(dir, "media.mp4")
        return try {
            val myJob = coroutineContext[Job]
            if (!vTmp.exists() || vTmp.length() == 0L) {
                downloadSingleFile(
                    url = vUrl,
                    target = vTmp,
                    downloadId = id,
                    onBytes = { downloaded, total ->
                        val p = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) * 0.65f else 0.1f
                        updateItem(id, persistImmediately = false) {
                            val updated = it.copy(downloadedBytes = downloaded, progress = p, quality = targetQuality, qualityLabel = "${targetQuality}p MP4")
                            postDownloadNotification(updated)
                            updated
                        }
                    },
                    preservePartOnCancel = { pausedIds.contains(id) || (myJob != null && pausedJobs.contains(myJob)) }
                )
            }
            downloadSingleFile(
                url = aUrl,
                target = aTmp,
                downloadId = id,
                onBytes = { downloaded, total ->
                    val p = 0.65f + (if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) * 0.25f else 0.1f)
                    updateItem(id, persistImmediately = false) {
                        val updated = it.copy(downloadedBytes = vTmp.length() + downloaded, progress = p)
                        postDownloadNotification(updated)
                        updated
                    }
                },
                preservePartOnCancel = { pausedIds.contains(id) || (myJob != null && pausedJobs.contains(myJob)) }
            )
            updateItem(id, persistImmediately = false) {
                it.copy(progress = 0.94f, qualityLabel = "${targetQuality}p MP4")
            }
            val muxed = withContext(Dispatchers.IO) {
                MediaStorageExporter.remuxToMp4(vTmp, aTmp, mp4Out)
            }
            ensureJobStillActive(id, myJob)
            if (muxed) {
                runCatching { vTmp.delete() }
                runCatching { aTmp.delete() }
                exportCompletedMedia(
                    id = id,
                    dir = dir,
                    mediaFile = mp4Out,
                    ext = "mp4",
                    mimeType = "video/mp4",
                    audioOnly = false,
                    actualQuality = targetQuality,
                    qualityLabel = "${targetQuality}p MP4"
                )
                true
            } else {
                runCatching { vTmp.delete() }
                runCatching { aTmp.delete() }
                runCatching { mp4Out.delete() }
                false
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            runCatching { mp4Out.delete() }
            false
        }
    }

    private suspend fun downloadAudioWithExport(initial: DownloadItem, bundle: WatchBundle, dir: File) {
        val id = initial.id
        val myJob = coroutineContext[Job]
        val wantMp3 = initial.audioFormat.equals("mp3", ignoreCase = true)
        val rawSource = File(dir, "raw_audio.tmp")
        val assembledM4aFile = File(dir, "raw_assembled.m4a")
        var assembledM4a: File? = null
        val directUrl = bundle.audioUrl ?: bundle.muxedUrl
        if (directUrl != null) {
            val scale = if (wantMp3) 0.72f else 0.90f
            downloadSingleFile(
                url = directUrl,
                target = rawSource,
                downloadId = id,
                onBytes = { downloaded, total ->
                    val p = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) * scale else 0.1f
                    updateItem(id, persistImmediately = false) {
                        val updated = it.copy(downloadedBytes = downloaded, progress = p)
                        postDownloadNotification(updated)
                        updated
                    }
                },
                preservePartOnCancel = { pausedIds.contains(id) || (myJob != null && pausedJobs.contains(myJob)) }
            )
        } else {
            // Fallback to HLS audio stream assembly when direct progressive audio isn't exposed
            val masterUrl = bundle.hlsUrl ?: error("No downloadable audio stream URL available")
            val masterText = fetchTextWithRetry(masterUrl, id)
            val lines = masterText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val audioEntry = lines.firstOrNull { it.startsWith("#EXT-X-MEDIA") && it.contains("TYPE=AUDIO") }
            var audioUri = audioEntry?.let { extractAttr(it, "URI") }?.let { resolveRelativeUrl(masterUrl, it) }
            if (audioUri == null && lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
                var bestBw = Long.MAX_VALUE
                var i = 0
                while (i < lines.size) {
                    if (lines[i].startsWith("#EXT-X-STREAM-INF")) {
                        val bw = extractAttr(lines[i], "BANDWIDTH")?.toLongOrNull() ?: Long.MAX_VALUE
                        val nextUrlLine = lines.drop(i + 1).firstOrNull { !it.startsWith("#") }
                        if (nextUrlLine != null && bw < bestBw) {
                            bestBw = bw
                            audioUri = resolveRelativeUrl(masterUrl, nextUrlLine)
                        }
                    }
                    i++
                }
            }
            val resolvedPlUrl = audioUri ?: masterUrl
            val plText = if (resolvedPlUrl == masterUrl) masterText else fetchTextWithRetry(resolvedPlUrl, id)
            val (localLines, segTasks) = rewriteMediaPlaylist(plText, resolvedPlUrl, "a")
            executeSegmentTasks(id, dir, segTasks)
            val myJob = coroutineContext[Job]
            val remuxedFull = withContext(Dispatchers.IO) {
                MediaStorageExporter.remuxHlsSegmentsToM4a(
                    dir = dir,
                    localPlaylistLines = localLines,
                    outM4a = assembledM4aFile,
                    shouldCancel = { !coroutineContext.isActive || (myJob != null && myJob.isCancelled) }
                )
            }
            if (remuxedFull) {
                assembledM4a = assembledM4aFile
            } else {
                val hasInitMap = localLines.any { it.trim().startsWith("#EXT-X-MAP") }
                if (hasInitMap) error("Failed to remux fMP4 HLS audio segments")
                val okConcat = withContext(Dispatchers.IO) {
                    MediaStorageExporter.concatSegmentsToFile(dir, localLines, rawSource)
                }
                if (!okConcat) error("Failed to assemble HLS audio segments")
            }
        }

        val decodeSource = assembledM4a ?: rawSource
        val snap = snapshotItems().firstOrNull { it.id == id }
        val title = snap?.title.orEmpty().ifBlank { bundle.title }
        val artist = snap?.channelName.orEmpty().ifBlank { bundle.channelName }

        var finalFile: File? = null
        var finalExt = "m4a"
        var finalMime = "audio/mp4"

        if (wantMp3) {
            updateItem(id, persistImmediately = false) {
                it.copy(progress = 0.80f, qualityLabel = "MP3...")
            }
            val mp3Out = File(dir, "media.mp3")
            val mp3Job = coroutineContext[Job]
            val okMp3 = withContext(Dispatchers.IO) {
                MediaStorageExporter.transcodeAudioToMp3(
                    sourceFile = decodeSource,
                    outMp3 = mp3Out,
                    title = title,
                    artist = artist,
                    shouldCancel = { !coroutineContext.isActive || (mp3Job != null && mp3Job.isCancelled) }
                )
            }
            ensureJobStillActive(id, mp3Job)
            if (okMp3) {
                finalFile = mp3Out
                finalExt = "mp3"
                finalMime = "audio/mpeg"
            }
        }

        if (finalFile == null) {
            val m4aOut = File(dir, "media.m4a")
            val ready = assembledM4a != null && (assembledM4a.renameTo(m4aOut) || run {
                assembledM4a.copyTo(m4aOut, overwrite = true)
                true
            })
            if (!ready) {
                val remuxedM4a = withContext(Dispatchers.IO) {
                    MediaStorageExporter.remuxToM4a(decodeSource, m4aOut)
                }
                if (!remuxedM4a) {
                    if (!decodeSource.renameTo(m4aOut)) {
                        decodeSource.copyTo(m4aOut, overwrite = true)
                    }
                }
            }
            finalFile = m4aOut
            finalExt = "m4a"
            finalMime = "audio/mp4"
        }

        runCatching { rawSource.delete() }
        runCatching { assembledM4aFile.delete() }
        dir.listFiles()?.filter {
            it.name.startsWith("a_seg_") || it.name.startsWith("a_init_") || it.name.endsWith(".part")
        }?.forEach { runCatching { it.delete() } }

        exportCompletedMedia(
            id = id,
            dir = dir,
            mediaFile = finalFile,
            ext = finalExt,
            mimeType = finalMime,
            audioOnly = true,
            actualQuality = 0,
            qualityLabel = finalExt.uppercase()
        )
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
        val actualLabel = if (audioOnly) "M4A" else "${actualQuality}p MP4"

        val myJob = coroutineContext[Job]
        val ext = if (audioOnly) "m4a" else "mp4"
        val mime = if (audioOnly) "audio/mp4" else "video/mp4"
        val outFile = File(dir, "media.$ext")
        downloadSingleFile(
            url = url,
            target = outFile,
            downloadId = id,
            onBytes = { downloaded, total ->
                val p = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                updateItem(id, persistImmediately = false) {
                    val updated = it.copy(downloadedBytes = downloaded, progress = p, quality = actualQuality, qualityLabel = actualLabel)
                    postDownloadNotification(updated)
                    updated
                }
            },
            preservePartOnCancel = { pausedIds.contains(id) || (myJob != null && pausedJobs.contains(myJob)) }
        )
        exportCompletedMedia(
            id = id,
            dir = dir,
            mediaFile = outFile,
            ext = ext,
            mimeType = mime,
            audioOnly = audioOnly,
            actualQuality = actualQuality,
            qualityLabel = actualLabel
        )
    }

    private suspend fun downloadHls(id: String, bundle: WatchBundle, dir: File, audioOnly: Boolean, targetQuality: Int) {
        val masterUrl = bundle.hlsUrl ?: error("Missing HLS manifest")
        val masterText = fetchTextWithRetry(masterUrl, id)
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
                val audioPlText = fetchTextWithRetry(audioPlaylistUrl, id)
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
            val videoPlText = fetchTextWithRetry(vidUrl, id)
            val (localVideoLines, videoTasks) = rewriteMediaPlaylist(videoPlText, vidUrl, "v")

            val audioPair = audioPlaylistUrl?.let { aUrl ->
                val aText = fetchTextWithRetry(aUrl, id)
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

            val vRaw = File(dir, "hls_v.tmp")
            val aRaw = if (audioPair != null) File(dir, "hls_a.tmp") else null
            val mp4Out = File(dir, "media.mp4")
            val hlsJob = coroutineContext[Job]
            val hasInitMap = localVideoLines.any { it.trim().startsWith("#EXT-X-MAP") } ||
                (audioPair?.first?.any { it.trim().startsWith("#EXT-X-MAP") } == true)
            val remuxed = withContext(Dispatchers.IO) {
                MediaStorageExporter.remuxHlsTracksToMp4(
                    dir = dir,
                    localVideoLines = localVideoLines,
                    localAudioLines = audioPair?.first,
                    outMp4 = mp4Out,
                    shouldCancel = { !coroutineContext.isActive || (hlsJob != null && hlsJob.isCancelled) }
                ) || (!hasInitMap && run {
                    val okV = MediaStorageExporter.concatSegmentsToFile(dir, localVideoLines, vRaw)
                    val okA = if (audioPair != null && aRaw != null) {
                        MediaStorageExporter.concatSegmentsToFile(dir, audioPair.first, aRaw)
                    } else true
                    okV && okA && MediaStorageExporter.remuxToMp4(vRaw, aRaw, mp4Out)
                })
            }
            runCatching { vRaw.delete() }
            if (aRaw != null) runCatching { aRaw.delete() }
            ensureJobStillActive(id, hlsJob)
            if (remuxed) {
                dir.listFiles()?.forEach { f ->
                    if (f.name.endsWith(".ts") || f.name.endsWith(".m3u8") || f.name.startsWith("v_init_") || f.name.startsWith("a_init_")) {
                        runCatching { f.delete() }
                    }
                }
                exportCompletedMedia(
                    id = id,
                    dir = dir,
                    mediaFile = mp4Out,
                    ext = "mp4",
                    mimeType = "video/mp4",
                    audioOnly = false,
                    actualQuality = chosenHeight,
                    qualityLabel = "${chosenHeight}p MP4"
                )
            } else {
                runCatching { mp4Out.delete() }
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
            }
        } else {
            val (localLines, tasks) = rewriteMediaPlaylist(masterText, masterUrl, "m")
            executeSegmentTasks(id, dir, tasks)
            val plFile = File(dir, "media.m3u8")
            plFile.writeText(localLines.joinToString("\n") + "\n")
            val chosenHeight = if (targetQuality > 0) targetQuality else 720
            val mRaw = File(dir, "hls_m.tmp")
            val mp4Out = File(dir, "media.mp4")
            val hlsJob = coroutineContext[Job]
            val hasInitMap = localLines.any { it.trim().startsWith("#EXT-X-MAP") }
            val remuxed = withContext(Dispatchers.IO) {
                MediaStorageExporter.remuxHlsTracksToMp4(
                    dir = dir,
                    localVideoLines = localLines,
                    localAudioLines = null,
                    outMp4 = mp4Out,
                    shouldCancel = { !coroutineContext.isActive || (hlsJob != null && hlsJob.isCancelled) }
                ) || (!hasInitMap && run {
                    val okV = MediaStorageExporter.concatSegmentsToFile(dir, localLines, mRaw)
                    okV && MediaStorageExporter.remuxToMp4(mRaw, null, mp4Out)
                })
            }
            runCatching { mRaw.delete() }
            ensureJobStillActive(id, hlsJob)
            if (remuxed) {
                dir.listFiles()?.forEach { f ->
                    if (f.name.endsWith(".ts") || f.name.endsWith(".m3u8") || f.name.startsWith("m_init_")) {
                        runCatching { f.delete() }
                    }
                }
                exportCompletedMedia(
                    id = id,
                    dir = dir,
                    mediaFile = mp4Out,
                    ext = "mp4",
                    mimeType = "video/mp4",
                    audioOnly = false,
                    actualQuality = chosenHeight,
                    qualityLabel = "${chosenHeight}p MP4"
                )
            } else {
                runCatching { mp4Out.delete() }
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
    }

    internal data class SegmentTask(val url: String, val filename: String)

    internal fun rewriteMediaPlaylist(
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
        val parentJob = coroutineContext[Job]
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
                                downloadId = id,
                                preservePartOnCancel = {
                                    pausedIds.contains(id) || (parentJob != null && pausedJobs.contains(parentJob))
                                },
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
        rangeHeader: String? = null,
        ownerJob: Job? = null,
        downloadId: String? = null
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
                if (!downloadId.isNullOrBlank()) {
                    activeConnections.computeIfAbsent(downloadId) { ConcurrentHashMap.newKeySet() }.add(conn)
                    if (ownerJob?.isCancelled == true || pausedIds.contains(downloadId) || (ownerJob != null && cancellingJobs.contains(ownerJob))) {
                        activeConnections[downloadId]?.remove(conn)
                        conn.disconnect()
                        throw CancellationException("Download cancelled")
                    }
                }
                return conn
            }
        }
        error("Too many redirects during download")
    }

    private suspend fun fetchTextWithRetry(url: String, downloadId: String? = null): String = withContext(Dispatchers.IO) {
        val ownerJob = coroutineContext[Job]
        require(isSafeDownloadUrl(url)) { "Unsafe URL scheme or host for download" }
        var lastErr: Throwable? = null
        repeat(3) { attempt ->
            coroutineContext.ensureActive()
            val result = try {
                val conn = openValidatedConnection(
                    url,
                    connectTimeoutMs = 15_000,
                    readTimeoutMs = 30_000,
                    ownerJob = ownerJob,
                    downloadId = downloadId
                )
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) error("HTTP $code")
                    val text = conn.inputStream.use { inp ->
                        YouTubeUrlHelpers.readStreamBounded(inp, 8 * 1024 * 1024).toString(Charsets.UTF_8)
                    }
                    Result.success(text)
                } finally {
                    if (!downloadId.isNullOrBlank()) activeConnections[downloadId]?.remove(conn)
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
        downloadId: String? = null,
        onBytes: ((Long, Long) -> Unit)? = null,
        preservePartOnCancel: () -> Boolean = { false }
    ) = withContext(Dispatchers.IO) {
        val ownerJob = coroutineContext[Job]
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
                    rangeHeader = range,
                    ownerJob = ownerJob,
                    downloadId = downloadId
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
                    if (totalLen > 0L && copied < totalLen) {
                        error("Incomplete stream ($copied/$totalLen bytes)")
                    }
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    Result.success(Unit)
                } finally {
                    if (!downloadId.isNullOrBlank()) activeConnections[downloadId]?.remove(conn)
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

    companion object {
        const val WAITING_FOR_WIFI = "Waiting for Wi-Fi (Wi-Fi Only enabled)"
        private const val CHANNEL_ID = "wetube_downloads"
        private val ALLOWED_HTTPS_DOMAINS = listOf(
            "googlevideo.com",
            "youtube.com",
            "ytimg.com",
            "ggpht.com",
            "googleusercontent.com"
        )

        internal fun parseHlsHeightClass(streamInfLine: String): Int {
            val res = extractAttr(streamInfLine, "RESOLUTION") ?: return 0
            val parts = res.split('x', 'X')
            if (parts.size != 2) return 0
            val w = parts[0].toIntOrNull() ?: return 0
            val h = parts[1].toIntOrNull() ?: return 0
            return minOf(w, h)
        }

        internal fun extractAttr(line: String, key: String): String? {
            val pattern = Regex("""(?:^|[,:])$key=("([^"]*)"|([^,\s]*))""")
            val m = pattern.find(line) ?: return null
            return m.groups[2]?.value ?: m.groups[3]?.value
        }

        internal fun replaceAttr(line: String, key: String, newValue: String): String {
            val quoted = Regex("""($key=")[^"]*(")""")
            if (quoted.containsMatchIn(line)) {
                return quoted.replaceFirst(line, "$1$newValue$2")
            }
            return line
        }

        internal fun resolveRelativeUrl(baseUrl: String, ref: String): String {
            if (ref.startsWith("http://") || ref.startsWith("https://")) return ref
            return runCatching { URI(baseUrl).resolve(ref).toString() }.getOrDefault(ref)
        }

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
