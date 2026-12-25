package com.wfsproject.wetubestream.player

/** Media ids of the browse tree shown to Android Auto / Bluetooth / Assistant controllers. */
sealed class AutoMediaId {
    object Root : AutoMediaId()
    object Recent : AutoMediaId()
    object Downloads : AutoMediaId()
    object Playlists : AutoMediaId()
    data class Video(val videoId: String) : AutoMediaId()
    data class Download(val downloadId: String) : AutoMediaId()
    data class Playlist(val playlistId: Long) : AutoMediaId()
    data class PlaylistVideo(val playlistId: Long, val videoId: String) : AutoMediaId()

    val isPlayable: Boolean get() = this is Video || this is Download || this is PlaylistVideo

    fun format(): String = when (this) {
        Root -> "root"
        Recent -> "recent"
        Downloads -> "downloads"
        Playlists -> "playlists"
        is Video -> "video:$videoId"
        is Download -> "dl:$downloadId"
        is Playlist -> "pl:$playlistId"
        is PlaylistVideo -> "plv:$playlistId:$videoId"
    }

    companion object {
        fun parse(raw: String?): AutoMediaId? {
            if (raw.isNullOrEmpty()) return null
            when (raw) {
                "root" -> return Root
                "recent" -> return Recent
                "downloads" -> return Downloads
                "playlists" -> return Playlists
            }
            val kind = raw.substringBefore(':', "")
            val rest = raw.substringAfter(':', "")
            if (rest.isEmpty()) return null
            return when (kind) {
                "video" -> Video(rest)
                "dl" -> Download(rest)
                "pl" -> rest.toLongOrNull()?.let { Playlist(it) }
                "plv" -> {
                    val id = rest.substringBefore(':', "").toLongOrNull()
                    val vid = rest.substringAfter(':', "")
                    if (id != null && vid.isNotEmpty()) PlaylistVideo(id, vid) else null
                }
                else -> null
            }
        }

        /** Controllers allowed to browse and control playback besides this app itself. */
        val TRUSTED_PACKAGES: Set<String> = setOf(
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.projection.gearhead",
            "com.google.android.googlequicksearchbox",
            "com.google.android.carassistant",
            "android"
        )
    }
}
