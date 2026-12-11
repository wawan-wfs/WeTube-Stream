package com.wfsproject.wetubestream.downloads

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class LocalAudioTrack(
    val id: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtUri: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val folderName: String,
    val dateAdded: Long,
    val isFromDownloads: Boolean = false
)

object LocalMusicLibrary {
    fun requiredAudioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, requiredAudioPermission()) == PackageManager.PERMISSION_GRANTED

    suspend fun scanDeviceMusic(context: Context): List<LocalAudioTrack> = withContext(Dispatchers.IO) {
        if (!hasAudioPermission(context)) return@withContext emptyList()
        val list = ArrayList<LocalAudioTrack>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            relPathCol
        )
        val selection = buildString {
            append("${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                append(" AND ${MediaStore.Audio.Media.IS_PENDING} = 0")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                append(" AND ${MediaStore.Audio.Media.IS_TRASHED} = 0")
            }
        }
        val selectionArgs = arrayOf("5000")
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        runCatching {
            context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val pathIdx = cursor.getColumnIndex(relPathCol)

                val artBase = Uri.parse("content://media/external/audio/albumart")
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val title = cursor.getString(titleIdx)?.trim().orEmpty().ifBlank { "Track #$id" }
                    val rawArtist = cursor.getString(artistIdx)?.trim().orEmpty()
                    val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                    val rawAlbum = cursor.getString(albumIdx)?.trim().orEmpty()
                    val album = if (rawAlbum.isBlank() || rawAlbum == "<unknown>") "Single / Unknown" else rawAlbum
                    val albumId = cursor.getLong(albumIdIdx)
                    val durMs = cursor.getLong(durIdx).coerceAtLeast(0L)
                    val sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val dateAdded = cursor.getLong(dateIdx).coerceAtLeast(0L)
                    val rawPath = if (pathIdx >= 0) cursor.getString(pathIdx).orEmpty() else ""
                    val folder = extractFolderName(rawPath)
                    val uri = ContentUris.withAppendedId(collection, id).toString()
                    val artUri = if (albumId > 0L) ContentUris.withAppendedId(artBase, albumId).toString() else null

                    list.add(
                        LocalAudioTrack(
                            id = id,
                            contentUri = uri,
                            title = title,
                            artist = artist,
                            album = album,
                            albumId = albumId,
                            albumArtUri = artUri,
                            durationMs = durMs,
                            sizeBytes = sizeBytes,
                            folderName = folder,
                            dateAdded = dateAdded,
                            isFromDownloads = false
                        )
                    )
                }
            }
        }
        list
    }

    internal fun extractFolderName(rawPath: String): String {
        val clean = rawPath.trim().trimEnd('/', '\\')
        if (clean.isEmpty()) return "Music"
        return if (clean.contains('/') || clean.contains('\\')) {
            val parts = clean.split('/', '\\').filter { it.isNotBlank() }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                parts.lastOrNull() ?: "Music"
            } else {
                parts.dropLast(1).lastOrNull() ?: "Music"
            }
        } else {
            clean
        }
    }

    fun fromOfflineDownloads(items: List<DownloadItem>): List<LocalAudioTrack> {
        return items.filter {
            it.status == DownloadStatus.COMPLETED &&
                (it.audioOnly || it.audioFormat.equals("mp3", ignoreCase = true) ||
                    it.localPlayPath.endsWith(".m4a", ignoreCase = true) ||
                    it.localPlayPath.endsWith(".mp3", ignoreCase = true)) &&
                it.localPlayPath.isNotBlank() &&
                (it.localPlayPath.startsWith("content://") || File(it.localPlayPath).exists())
        }.map { item ->
            val playUri = if (item.localPlayPath.startsWith("content://") || item.localPlayPath.startsWith("file://")) {
                item.localPlayPath
            } else {
                Uri.fromFile(File(item.localPlayPath)).toString()
            }
            val fileSize = if (item.localPlayPath.startsWith("content://")) {
                item.downloadedBytes
            } else {
                item.downloadedBytes.coerceAtLeast(File(item.localPlayPath).length())
            }
            val art = item.localThumbPath?.let { tp ->
                val tf = File(tp)
                if (tf.exists()) Uri.fromFile(tf).toString() else null
            } ?: item.thumbnail.takeIf { it.isNotBlank() }
            val stableId = -((item.id.hashCode().toLong() and 0x7FFFFFFFL) + 1L)
            LocalAudioTrack(
                id = stableId,
                contentUri = playUri,
                title = item.title.ifBlank { item.videoId.ifBlank { "Audio" } },
                artist = item.channelName.ifBlank { "WeTube Downloads" },
                album = "WeTube Downloads",
                albumId = 0L,
                albumArtUri = art,
                durationMs = (item.durationSecs * 1000L).coerceAtLeast(0L),
                sizeBytes = fileSize,
                folderName = "WeTube Downloads",
                dateAdded = item.createdAt / 1000L,
                isFromDownloads = true
            )
        }
    }

    fun formatDuration(ms: Long): String {
        val totalSecs = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSecs / 3600L
        val m = (totalSecs % 3600L) / 60L
        val s = totalSecs % 60L
        return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
