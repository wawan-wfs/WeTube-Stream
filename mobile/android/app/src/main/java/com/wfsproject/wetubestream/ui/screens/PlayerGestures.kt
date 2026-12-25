package com.wfsproject.wetubestream.ui.screens

import android.content.Context
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Master switch for the swipe gestures on the video surface (default ON). Persisted next to the fx prefs. */
object PlayerGesturePrefs {
    private const val FILE = "wetube_ui_fx"
    private const val KEY = "player_gestures"
    private var loaded = false

    var enabled by mutableStateOf(true)
        private set

    fun ensureLoaded(context: Context) {
        if (loaded) return
        enabled = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, true)
        loaded = true
    }

    fun set(context: Context, value: Boolean) {
        enabled = value
        loaded = true
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}

object GestureMath {
    /** A full-width swipe covers a quarter of the video, clamped to 1-5 minutes (never more than the video). */
    fun seekRangeMs(durationMs: Long): Long {
        if (durationMs <= 0L) return 0L
        return (durationMs / 4).coerceIn(60_000L, 300_000L).coerceAtMost(durationMs)
    }

    fun seekTarget(startMs: Long, dragPx: Float, widthPx: Float, durationMs: Long): Long {
        if (durationMs <= 0L || widthPx <= 0f) return startMs
        val delta = (dragPx / widthPx * seekRangeMs(durationMs)).toLong()
        return (startMs + delta).coerceIn(0L, durationMs)
    }

    /** deltaFrac = upward drag as a fraction of the surface height. */
    fun brightness(current: Float, deltaFrac: Float): Float = (current + deltaFrac * 1.4f).coerceIn(0.05f, 1.0f)

    fun volumeSteps(deltaFrac: Float, maxVolume: Int): Float = deltaFrac * maxVolume * 1.5f

    fun formatTime(ms: Long): String {
        val total = (ms.coerceAtLeast(0L) / 1000L)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        val l = java.util.Locale.ROOT
        return if (h > 0) String.format(l, "%d:%02d:%02d", h, m, s) else String.format(l, "%d:%02d", m, s)
    }

    fun formatDelta(deltaMs: Long): String {
        val sign = if (deltaMs < 0) "-" else "+"
        return sign + formatTime(kotlin.math.abs(deltaMs))
    }
}

/** Horizontal swipe to scrub. Preview is reported live; the seek happens once on release. */
fun Modifier.seekDragGesture(
    key: Any?,
    canSeek: () -> Boolean,
    position: () -> Long,
    duration: () -> Long,
    onPreview: (targetMs: Long?, deltaMs: Long) -> Unit,
    onCommit: (targetMs: Long) -> Unit
): Modifier = pointerInput(key) {
    var startPos = 0L
    var drag = 0f
    var active = false
    var target = 0L
    detectHorizontalDragGestures(
        onDragStart = {
            active = canSeek()
            startPos = position()
            drag = 0f
            target = startPos
        },
        onHorizontalDrag = { _, amount ->
            if (!active) return@detectHorizontalDragGestures
            drag += amount
            target = GestureMath.seekTarget(startPos, drag, size.width.toFloat(), duration())
            onPreview(target, target - startPos)
        },
        onDragEnd = {
            if (active && drag != 0f) onCommit(target)
            active = false
            onPreview(null, 0L)
        },
        onDragCancel = {
            active = false
            onPreview(null, 0L)
        }
    )
}

@Composable
fun SeekPreviewHud(targetMs: Long, deltaMs: Long, hint: String, modifier: Modifier = Modifier) {
    Surface(color = Color(0xCC000000), shape = RoundedCornerShape(14.dp), modifier = modifier) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text(GestureMath.formatTime(targetMs), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(GestureMath.formatDelta(deltaMs), color = Color(0xCCFFFFFF), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(hint, color = Color(0x99FFFFFF), fontSize = 10.sp)
        }
    }
}
