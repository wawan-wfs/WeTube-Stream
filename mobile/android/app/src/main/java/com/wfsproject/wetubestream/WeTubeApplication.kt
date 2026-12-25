package com.wfsproject.wetubestream

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.wfsproject.wetubestream.core.AppImageLoader
import android.content.ComponentCallbacks2
import android.os.Build
import com.wfsproject.wetubestream.core.AppUpdater
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.remote.RemoteController
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Process-wide holder for long-lived media, download, and LAN remote controllers
 * so Activity recreation and background playback never desync or duplicate jobs.
 */
class WeTubeApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader = AppImageLoader.build(this)

    private val playerControllerLazy = lazy { PlayerController(this) }
    val playerController: PlayerController by playerControllerLazy
    val downloadManager: DownloadManager by lazy { DownloadManager(this) }
    val remoteController: RemoteController by lazy { RemoteController(this) }
    val appUpdater: AppUpdater by lazy { AppUpdater(this) }

    override fun onCreate() {
        super.onCreate()
        installCrashLog()
        com.wfsproject.wetubestream.core.DataSaver.init(this)
        com.wfsproject.wetubestream.core.Connectivity.start(this)
        Thread { logLastProcessExit() }.apply { isDaemon = true }.start()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && playerControllerLazy.isInitialized()) {
            playerController.saveSessionSnapshot()
        }
    }

    private fun crashLogFile() = File(filesDir, "crash.log")

    private fun appendLog(line: String) {
        runCatching {
            val f = crashLogFile()
            if (f.length() > MAX_LOG_BYTES) f.writeText(f.readText().takeLast(MAX_LOG_BYTES / 2))
            f.appendText(line + "\n")
        }
    }

    private fun stamp() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun installCrashLog() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                if (playerControllerLazy.isInitialized()) playerController.saveSessionSnapshot()
            }
            appendLog("[${stamp()}] CRASH thread=${thread.name}\n${error.stackTraceToString()}")
            previous?.uncaughtException(thread, error)
        }
    }

    // Records why the previous process died (low-memory kill, ANR, crash...) to crash.log.
    private fun logLastProcessExit() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            val last = am.getHistoricalProcessExitReasons(packageName, 0, 1).firstOrNull() ?: return
            val prefs = getSharedPreferences("wetube_bootstrap", MODE_PRIVATE)
            if (prefs.getLong("last_exit_ts", 0L) >= last.timestamp) return
            prefs.edit().putLong("last_exit_ts", last.timestamp).apply()
            val reason = when (last.reason) {
                ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
                ApplicationExitInfo.REASON_ANR -> "ANR"
                ApplicationExitInfo.REASON_CRASH -> "CRASH"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
                ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
                ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
                ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
                ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
                ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
                else -> "OTHER(${last.reason})"
            }
            appendLog(
                "[${stamp()}] PREV_EXIT reason=$reason importance=${last.importance} " +
                    "status=${last.status} desc=${last.description}"
            )
        }
    }

    override fun onTerminate() {
        appUpdater.release()
        remoteController.release()
        downloadManager.release()
        playerController.release()
        super.onTerminate()
    }

    private companion object {
        const val MAX_LOG_BYTES = 64 * 1024
    }
}
