package com.wfsproject.wetubestream.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.wfsproject.wetubestream.MainActivity
import com.wfsproject.wetubestream.R
import com.wfsproject.wetubestream.WeTubeApplication
import com.wfsproject.wetubestream.player.PlaybackService
import com.wfsproject.wetubestream.player.ResumeLast

/** Quick Settings tile: pause when something is playing, otherwise open the app and resume the last video. */
class ResumeTileService : TileService() {
    override fun onStartListening() = refresh()

    override fun onClick() {
        val playing = PlaybackService.sharedPlayer?.isPlaying == true
        if (playing) {
            (applicationContext as WeTubeApplication).playerController.pause()
            refresh()
            return
        }
        if (ResumeLast.savedVideoId(this) == null && (PlaybackService.sharedPlayer?.mediaItemCount ?: 0) == 0) {
            // Nothing to resume: just open the app.
            launch("wetube-stream://open?tab=home")
            return
        }
        launch("wetube-stream://resume")
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // the Intent overload is the only one below API 34
    private fun launch(uri: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri), this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 4001, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val playing = PlaybackService.sharedPlayer?.isPlaying == true
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_resume_label)
        tile.icon = Icon.createWithResource(this, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play)
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = getString(if (playing) R.string.tile_resume_playing else R.string.tile_resume_idle)
        }
        tile.updateTile()
    }
}
