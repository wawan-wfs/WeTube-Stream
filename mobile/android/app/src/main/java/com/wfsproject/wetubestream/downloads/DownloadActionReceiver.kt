package com.wfsproject.wetubestream.downloads

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wfsproject.wetubestream.WeTubeApplication

class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = (context.applicationContext as? WeTubeApplication)?.downloadManager ?: return
        val id = intent.getStringExtra(DownloadService.EXTRA_ID)
        when (intent.action) {
            DownloadService.ACTION_PAUSE_ID -> id?.let { manager.pauseDownload(it) }
            DownloadService.ACTION_RESUME_ID -> id?.let { manager.resumeDownload(it) }
            DownloadService.ACTION_CANCEL_ID -> id?.let { manager.cancelDownload(it) }
            DownloadService.ACTION_PAUSE_ALL -> manager.pauseAllActive()
            DownloadService.ACTION_CANCEL_ALL -> manager.cancelAllActive()
        }
    }
}
