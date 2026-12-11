package com.wfsproject.wetubestream.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.wfsproject.wetubestream.MainActivity
import com.wfsproject.wetubestream.WeTubeApplication

class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as? WeTubeApplication)?.downloadManager?.pauseAllActive()
        isRunning = false
        lastRunning = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        isRunning = false
        lastRunning = false
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val manager = (application as? WeTubeApplication)?.downloadManager
        val active = manager?.activeItemsSnapshot().orEmpty()
        val notif = buildSummaryNotification(this, active)

        // Always enter foreground first to guarantee startForegroundService() contract on API 31–35.
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, FOREGROUND_NOTIFICATION_ID, notif, fgsType)
            isRunning = true
        }

        if (manager != null) {
            when (intent?.action) {
                ACTION_PAUSE_ID -> intent.getStringExtra(EXTRA_ID)?.let { manager.pauseDownload(it) }
                ACTION_RESUME_ID -> intent.getStringExtra(EXTRA_ID)?.let { manager.resumeDownload(it) }
                ACTION_CANCEL_ID -> intent.getStringExtra(EXTRA_ID)?.let { manager.cancelDownload(it) }
                ACTION_PAUSE_ALL -> manager.pauseAllActive()
                ACTION_CANCEL_ALL -> manager.cancelAllActive()
            }
        }

        val stillActive = manager?.activeItemsSnapshot()?.isNotEmpty() == true
        if (!stillActive) {
            isRunning = false
            lastRunning = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                SUMMARY_CHANNEL_ID,
                "Active Downloads Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background download progress service"
            }
            nm.createNotificationChannel(ch)
        }
    }

    companion object {
        private const val SUMMARY_CHANNEL_ID = "wetube_downloads_fg"
        private const val FOREGROUND_NOTIFICATION_ID = 41001

        const val ACTION_SYNC = "com.wfsproject.wetubestream.downloads.SYNC"
        const val ACTION_PAUSE_ID = "com.wfsproject.wetubestream.downloads.PAUSE_ID"
        const val ACTION_RESUME_ID = "com.wfsproject.wetubestream.downloads.RESUME_ID"
        const val ACTION_CANCEL_ID = "com.wfsproject.wetubestream.downloads.CANCEL_ID"
        const val ACTION_PAUSE_ALL = "com.wfsproject.wetubestream.downloads.PAUSE_ALL"
        const val ACTION_CANCEL_ALL = "com.wfsproject.wetubestream.downloads.CANCEL_ALL"
        const val EXTRA_ID = "download_id"

        @Volatile
        private var lastRunning = false
        @Volatile
        private var isRunning = false

        internal fun buildSummaryNotification(context: Context, active: List<DownloadItem>): android.app.Notification {
            val avgPct = if (active.isEmpty()) 0 else (active.map { it.progress }.average() * 100.0).toInt().coerceIn(0, 100)
            val openDownloads = PendingIntent.getActivity(
                context,
                900,
                Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = Uri.parse("wetube-stream://open?tab=downloads")
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val pauseAllIntent = PendingIntent.getBroadcast(
                context,
                901,
                Intent(context, DownloadActionReceiver::class.java).setAction(ACTION_PAUSE_ALL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val cancelAllIntent = PendingIntent.getBroadcast(
                context,
                902,
                Intent(context, DownloadActionReceiver::class.java).setAction(ACTION_CANCEL_ALL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val headTitle = active.firstOrNull { it.status == DownloadStatus.DOWNLOADING }?.title
                ?: active.firstOrNull()?.title
                ?: "Preparing download…"
            val summaryText = when {
                active.isEmpty() -> "Finishing downloads…"
                active.size == 1 -> "$headTitle • $avgPct%"
                else -> "${active.size} active • $avgPct%"
            }

            return NotificationCompat.Builder(context, SUMMARY_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("WeTube Downloads")
                .setContentText(summaryText)
                .setProgress(100, avgPct, active.isEmpty() || avgPct == 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openDownloads)
                .addAction(android.R.drawable.ic_media_pause, "Pause", pauseAllIntent)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelAllIntent)
                .build()
        }

        fun sync(context: Context, hasActive: Boolean) {
            if (!hasActive && !lastRunning && !isRunning) return
            lastRunning = hasActive
            val intent = Intent(context, DownloadService::class.java).setAction(ACTION_SYNC)
            runCatching {
                if (hasActive) {
                    if (isRunning) {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            androidx.core.content.ContextCompat.checkSelfPermission(
                                context,
                                android.Manifest.permission.POST_NOTIFICATIONS
                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            val active = (context.applicationContext as? WeTubeApplication)
                                ?.downloadManager
                                ?.activeItemsSnapshot()
                                .orEmpty()
                            NotificationManagerCompat.from(context)
                                .notify(FOREGROUND_NOTIFICATION_ID, buildSummaryNotification(context, active))
                        }
                    } else {
                        ContextCompat.startForegroundService(context, intent)
                    }
                } else {
                    isRunning = false
                    context.stopService(Intent(context, DownloadService::class.java))
                }
            }
        }
    }
}
