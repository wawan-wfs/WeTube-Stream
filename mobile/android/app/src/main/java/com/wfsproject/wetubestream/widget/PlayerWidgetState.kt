package com.wfsproject.wetubestream.widget

import android.content.SharedPreferences

/** What the player widget shows. Persisted so it renders correctly while the app process is dead. */
data class PlayerWidgetState(
    val videoId: String = "",
    val title: String = "",
    val channel: String = "",
    val thumbUrl: String = "",
    val durationSecs: Long = 0L,
    val playing: Boolean = false,
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false
) {
    val hasContent: Boolean get() = title.isNotBlank()

    /** "Channel • 3:45", "Channel", "3:45" or "" depending on what is known. */
    val subtitle: String
        get() = listOfNotNull(
            channel.trim().takeIf { it.isNotEmpty() },
            durationSecs.takeIf { it > 0 }?.let { formatClock(it) }
        ).joinToString(" • ")

    fun saveTo(p: SharedPreferences) {
        p.edit()
            .putString("video_id", videoId)
            .putString("title", title)
            .putString("channel", channel)
            .putString("thumb", thumbUrl)
            .putLong("duration", durationSecs)
            .putBoolean("playing", playing)
            .putBoolean("has_prev", hasPrevious)
            .putBoolean("has_next", hasNext)
            .apply()
    }

    companion object {
        const val PREFS = "wetube_player_widget"

        fun loadFrom(p: SharedPreferences) = PlayerWidgetState(
            videoId = p.getString("video_id", "").orEmpty(),
            title = p.getString("title", "").orEmpty(),
            channel = p.getString("channel", "").orEmpty(),
            thumbUrl = p.getString("thumb", "").orEmpty(),
            durationSecs = p.getLong("duration", 0L),
            // A dead process can't be playing; callers that know better overwrite this.
            playing = p.getBoolean("playing", false),
            hasPrevious = p.getBoolean("has_prev", false),
            hasNext = p.getBoolean("has_next", false)
        )

        fun formatClock(totalSecs: Long): String {
            val s = totalSecs.coerceAtLeast(0L)
            val h = s / 3600
            val m = (s % 3600) / 60
            val sec = s % 60
            return if (h > 0) {
                String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, sec)
            } else {
                String.format(java.util.Locale.ROOT, "%d:%02d", m, sec)
            }
        }
    }
}
