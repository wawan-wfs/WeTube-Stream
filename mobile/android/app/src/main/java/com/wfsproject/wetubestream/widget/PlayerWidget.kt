package com.wfsproject.wetubestream.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.Player
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.wfsproject.wetubestream.MainActivity
import com.wfsproject.wetubestream.R
import com.wfsproject.wetubestream.WeTubeApplication
import com.wfsproject.wetubestream.player.PlaybackService
import com.wfsproject.wetubestream.player.ResumeLast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Renders the interactive player widget from [PlayerWidgetState]; safe to call with the app process freshly started. */
object PlayerWidget {
    const val ACTION_TOGGLE = "com.wfsproject.wetubestream.widget.TOGGLE"
    const val ACTION_PREVIOUS = "com.wfsproject.wetubestream.widget.PREVIOUS"
    const val ACTION_NEXT = "com.wfsproject.wetubestream.widget.NEXT"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var thumbUrl: String = ""

    @Volatile
    private var thumbBitmap: Bitmap? = null

    private fun ids(context: Context): IntArray {
        val mgr = AppWidgetManager.getInstance(context)
        return mgr.getAppWidgetIds(ComponentName(context, WeTubePlayerWidgetProvider::class.java))
    }

    /** Renders the persisted state, correcting `playing` when this process has no live player. */
    fun update(context: Context, ids: IntArray = ids(context)) {
        if (ids.isEmpty()) return
        val app = context.applicationContext
        var state = PlayerWidgetState.loadFrom(app.getSharedPreferences(PlayerWidgetState.PREFS, Context.MODE_PRIVATE))
        if (PlaybackService.sharedPlayer?.isPlaying != true) state = state.copy(playing = false)
        render(app, ids, state)
        if (state.thumbUrl.isNotBlank() && state.thumbUrl != thumbUrl) {
            val url = state.thumbUrl
            scope.launch {
                val bmp = withTimeoutOrNull(6_000) { loadThumb(app, url) }
                if (bmp != null) {
                    thumbUrl = url
                    thumbBitmap = bmp
                    render(app, ids, state)
                }
            }
        }
    }

    /** Called by the player listener while the service is alive. */
    fun syncFromPlayer(context: Context, player: Player) {
        val app = context.applicationContext as WeTubeApplication
        val pc = app.playerController
        val bundle = pc.activeBundle
        val md = player.mediaMetadata
        val delegate = PlaybackService.queueDelegate
        val prefs = app.getSharedPreferences(PlayerWidgetState.PREFS, Context.MODE_PRIVATE)
        val old = PlayerWidgetState.loadFrom(prefs)
        val title = bundle?.title?.takeIf { it.isNotBlank() } ?: md.title?.toString().orEmpty()
        val fresh = PlayerWidgetState(
            videoId = bundle?.video?.id.orEmpty(),
            title = title,
            channel = bundle?.channelName?.takeIf { it.isNotBlank() } ?: md.artist?.toString().orEmpty(),
            thumbUrl = bundle?.video?.thumbnail?.takeIf { it.isNotBlank() } ?: md.artworkUri?.toString().orEmpty(),
            durationSecs = bundle?.durationSecs ?: 0L,
            playing = player.isPlaying,
            hasPrevious = delegate?.hasPrevious() ?: player.hasPreviousMediaItem(),
            hasNext = delegate?.hasNext() ?: player.hasNextMediaItem()
        )
        // Between items the player briefly has no metadata; keep showing the last known track.
        val next = if (fresh.hasContent) fresh else old.copy(playing = fresh.playing)
        next.saveTo(prefs)
        update(app)
    }

    /** The service is going away: nothing is playing any more. */
    fun markStopped(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PlayerWidgetState.PREFS, Context.MODE_PRIVATE)
        PlayerWidgetState.loadFrom(prefs).copy(playing = false).saveTo(prefs)
        update(app)
    }

    private fun render(context: Context, ids: IntArray, state: PlayerWidgetState) {
        val mgr = AppWidgetManager.getInstance(context)
        for (id in ids) {
            val v = RemoteViews(context.packageName, R.layout.widget_wetube_player)
            v.setTextViewText(
                R.id.widget_player_title,
                if (state.hasContent) state.title else context.getString(R.string.widget_nothing_playing)
            )
            v.setTextViewText(R.id.widget_player_subtitle, state.subtitle)
            v.setImageViewResource(
                R.id.widget_player_play,
                if (state.playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play
            )
            val bmp = thumbBitmap
            if (bmp != null && thumbUrl == state.thumbUrl && state.thumbUrl.isNotBlank()) {
                v.setImageViewBitmap(R.id.widget_player_thumb, bmp)
            } else {
                v.setImageViewResource(R.id.widget_player_thumb, R.drawable.ic_launcher_brand)
            }
            v.setOnClickPendingIntent(R.id.widget_player_prev, control(context, ACTION_PREVIOUS, 3001))
            v.setOnClickPendingIntent(R.id.widget_player_play, control(context, ACTION_TOGGLE, 3002))
            v.setOnClickPendingIntent(R.id.widget_player_next, control(context, ACTION_NEXT, 3003))
            v.setOnClickPendingIntent(R.id.widget_player_open, openApp(context))
            mgr.updateAppWidget(id, v)
        }
    }

    private suspend fun loadThumb(context: Context, url: String): Bitmap? {
        val req = ImageRequest.Builder(context).data(url).size(168, 168).allowHardware(false).build()
        val res = Coil.imageLoader(context).execute(req)
        return (res as? SuccessResult)?.drawable?.toBitmap(168, 168)
    }

    private fun control(context: Context, action: String, req: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, req,
            Intent(context, WidgetControlReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 3004,
            Intent(Intent.ACTION_VIEW, Uri.parse("wetube-stream://open?tab=watch"), context, MainActivity::class.java)
                .apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}

class WeTubePlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        PlayerWidget.update(context, appWidgetIds)
    }

    override fun onEnabled(context: Context) {
        PlayerWidget.update(context)
    }
}

/** Not exported: only the widget's own PendingIntents reach it. */
class WidgetControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext as WeTubeApplication
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            try {
                withTimeoutOrNull(8_000) { handle(app, action) }
            } finally {
                runCatching { pending.finish() }
                PlayerWidget.update(app)
            }
        }
    }

    private suspend fun handle(app: WeTubeApplication, action: String) {
        val pc = app.playerController
        val loaded = pc.activeBundle != null || pc.lastRequestedVideoId != null ||
            (PlaybackService.sharedPlayer?.mediaItemCount ?: 0) > 0
        when (action) {
            PlayerWidget.ACTION_TOGGLE -> {
                if (loaded) {
                    pc.togglePlayPause()
                } else if (!ResumeLast.resume(app)) {
                    openApp(app)
                }
            }
            PlayerWidget.ACTION_NEXT -> PlaybackService.queueDelegate?.takeIf { it.hasNext() }?.seekToNext()
            PlayerWidget.ACTION_PREVIOUS -> PlaybackService.queueDelegate?.takeIf { it.hasPrevious() }?.seekToPrevious()
        }
    }

    private fun openApp(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("wetube-stream://open?tab=home"), context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }
}

/** Keeps the widget in step with the session player; one instance per service. */
class PlayerWidgetBridge(private val context: Context, private val player: Player) {
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = Runnable { PlayerWidget.syncFromPlayer(context, player) }
    private val listener = object : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED
                )
            ) {
                handler.removeCallbacks(refresh)
                handler.postDelayed(refresh, 250)
            }
        }
    }

    fun start() = player.addListener(listener)

    fun stop() {
        handler.removeCallbacks(refresh)
        player.removeListener(listener)
        PlayerWidget.markStopped(context)
    }
}
