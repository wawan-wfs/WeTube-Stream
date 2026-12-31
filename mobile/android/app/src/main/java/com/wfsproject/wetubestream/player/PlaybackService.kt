package com.wfsproject.wetubestream.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.wfsproject.wetubestream.MainActivity
import com.wfsproject.wetubestream.widget.PlayerWidgetBridge

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var mediaSession: MediaLibrarySession? = null
    private var libraryCallback: AutoLibraryCallback? = null
    private var widgetBridge: PlayerWidgetBridge? = null

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val downKbps = PlayerNetworkTuning.downstreamKbps(this)
        val loadControl = PlayerNetworkTuning.loadControl(PlayerNetworkTuning.classify(downKbps))

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(karaokeProcessor, PlaybackExtras.fadeProcessor))
                    .build()
            }
        }

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setBandwidthMeter(PlayerNetworkTuning.bandwidthMeter(this, downKbps))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        sharedPlayer = player

        val sessionPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                val builder = super.getAvailableCommands().buildUpon()
                val d = queueDelegate
                if (d != null) {
                    if (d.hasNext()) {
                        builder.addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    } else {
                        builder.removeAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    }
                    if (d.hasPrevious()) {
                        builder.addAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    } else {
                        builder.removeAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    }
                    if (d.canRecoverPlayback()) {
                        builder.add(Player.COMMAND_PLAY_PAUSE)
                    }
                }
                return builder.build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_PLAY_PAUSE ->
                        (queueDelegate?.canRecoverPlayback() == true) || super.isCommandAvailable(command)
                    Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ->
                        queueDelegate?.hasNext() ?: super.isCommandAvailable(command)
                    Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
                        queueDelegate?.hasPrevious() ?: super.isCommandAvailable(command)
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun play() {
                val d = queueDelegate
                if (d != null && d.onPlayRequested()) return
                super.play()
            }

            override fun setPlayWhenReady(playWhenReady: Boolean) {
                if (playWhenReady) {
                    val d = queueDelegate
                    if (d != null && d.onPlayRequested()) return
                }
                super.setPlayWhenReady(playWhenReady)
            }

            override fun hasNextMediaItem(): Boolean =
                queueDelegate?.hasNext() ?: super.hasNextMediaItem()

            override fun hasPreviousMediaItem(): Boolean =
                queueDelegate?.hasPrevious() ?: super.hasPreviousMediaItem()

            override fun seekToNext() {
                val d = queueDelegate
                if (d != null) d.seekToNext() else super.seekToNext()
            }

            override fun seekToNextMediaItem() {
                val d = queueDelegate
                if (d != null) d.seekToNext() else super.seekToNextMediaItem()
            }

            override fun seekToPrevious() {
                val d = queueDelegate
                if (d != null) d.seekToPrevious() else super.seekToPrevious()
            }

            override fun seekToPreviousMediaItem() {
                val d = queueDelegate
                if (d != null) d.seekToPrevious() else super.seekToPreviousMediaItem()
            }
        }

        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                data = android.net.Uri.parse("wetube-stream://open?tab=watch")
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val callback = AutoLibraryCallback(this)
        libraryCallback = callback
        mediaSession = MediaLibrarySession.Builder(this, sessionPlayer, callback)
            .setSessionActivity(launchIntent)
            .build()

        widgetBridge = PlayerWidgetBridge(this, player).also { it.start() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        val trusted = AutoLibraryCallback.isTrusted(
            controllerInfo.packageName, controllerInfo.uid, Process.myUid(), packageName
        )
        return if (trusted) mediaSession else null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        widgetBridge?.stop()
        widgetBridge = null
        libraryCallback?.release()
        libraryCallback = null
        queueDelegate = null
        sharedPlayer = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    interface QueueDelegate {
        fun hasNext(): Boolean
        fun hasPrevious(): Boolean
        fun seekToNext()
        fun seekToPrevious()
        fun canRecoverPlayback(): Boolean = false
        fun onPlayRequested(): Boolean = false
    }

    companion object {
        @Volatile
        var sharedPlayer: ExoPlayer? = null
            private set

        @Volatile
        var queueDelegate: QueueDelegate? = null

        val karaokeProcessor: KaraokeAudioProcessor = KaraokeAudioProcessor()
    }
}
