package com.wfsproject.wetubestream

import android.app.Application
import com.wfsproject.wetubestream.core.AppUpdater
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.remote.RemoteController

/**
 * Process-wide holder for long-lived media, download, and LAN remote controllers
 * so Activity recreation and background playback never desync or duplicate jobs.
 */
class WeTubeApplication : Application() {
    val playerController: PlayerController by lazy { PlayerController(this) }
    val downloadManager: DownloadManager by lazy { DownloadManager(this) }
    val remoteController: RemoteController by lazy { RemoteController(this) }
    val appUpdater: AppUpdater by lazy { AppUpdater(this) }

    override fun onTerminate() {
        appUpdater.release()
        remoteController.release()
        downloadManager.release()
        playerController.release()
        super.onTerminate()
    }
}
