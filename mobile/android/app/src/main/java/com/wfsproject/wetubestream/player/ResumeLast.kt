package com.wfsproject.wetubestream.player

import android.content.Context
import com.wfsproject.wetubestream.WeTubeApplication
import com.wfsproject.wetubestream.core.WeTubeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Entry points (Android Auto, widget, QS tile, shortcuts, headset button) can wake the process without
 * the activity, so the native core and player settings must be set up here too.
 */
object HeadlessCore {
    private val mutex = Mutex()

    @Volatile
    private var ready = false

    suspend fun ensure(app: WeTubeApplication): Boolean {
        if (ready) return true
        return mutex.withLock {
            if (ready) return@withLock true
            val payload = WeTubeRepository.initCore(app.filesDir.absolutePath).getOrNull()
                ?: return@withLock false
            withContext(Dispatchers.Main.immediate) { app.playerController.syncSettings(payload.settings) }
            ready = true
            true
        }
    }
}

object ResumeLast {
    fun savedVideoId(context: Context): String? =
        context.getSharedPreferences("wetube_session", Context.MODE_PRIVATE)
            .getString("video_id", null)?.takeIf { it.isNotBlank() }

    /** Starts (or continues) playback of whatever was last on screen. False when there is nothing to resume. */
    suspend fun resume(app: WeTubeApplication): Boolean {
        if (!HeadlessCore.ensure(app)) return false
        return withContext(Dispatchers.Main.immediate) {
            val pc = app.playerController
            if (pc.activeBundle != null || pc.lastRequestedVideoId != null) {
                if (!pc.isPlaying) pc.togglePlayPause()
                true
            } else {
                pc.restoreSessionSnapshot(autoPlay = true)
            }
        }
    }
}
