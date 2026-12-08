package com.wfsproject.wetubestream.downloads

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI

data class LyricLine(
    val timeMs: Long,
    val text: String
)

object LrcParser {
    private val tagRegex = Regex("""\[(\d+):(\d+(?:[.:]\d+)?)]""")
    private val cueTimingRegex = Regex("""^(\d{1,2}:)?\d{2}:\d{2}[.,]\d{3}\s*-->\s*(\d{1,2}:)?\d{2}:\d{2}[.,]\d{3}""")
    private val htmlTagRegex = Regex("""<[^>]+>""")

    fun parse(raw: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val matches = tagRegex.findAll(trimmed).toList()
            if (matches.isEmpty()) continue
            val afterTags = trimmed.substring(matches.last().range.last + 1).trim()
            if (afterTags.isEmpty()) continue
            for (m in matches) {
                val ms = parseTagToMs(m.groupValues[1], m.groupValues[2]) ?: continue
                out.add(LyricLine(ms, afterTags))
            }
        }
        out.sortBy { it.timeMs }
        return out
    }

    fun parseVttOrSrt(raw: String): List<LyricLine> {
        val lines = raw.lines()
        val out = ArrayList<LyricLine>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (cueTimingRegex.containsMatchIn(line)) {
                val arrowIdx = line.indexOf("-->")
                val startToken = if (arrowIdx > 0) line.substring(0, arrowIdx).trim() else ""
                val startMs = parseCueTimestampMs(startToken)
                i++
                val textBuf = ArrayList<String>()
                while (i < lines.size && lines[i].isNotBlank()) {
                    val cleaned = htmlTagRegex.replace(lines[i], "").trim()
                    if (cleaned.isNotEmpty()) textBuf.add(cleaned)
                    i++
                }
                if (startMs != null && textBuf.isNotEmpty()) {
                    out.add(LyricLine(startMs, textBuf.joinToString(" ")))
                }
            } else {
                i++
            }
        }
        out.sortBy { it.timeMs }
        return out
    }

    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        val target = positionMs + 50L
        if (target < lines.first().timeMs) return -1
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= target) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    suspend fun loadForTrack(context: Context, track: LocalAudioTrack): List<LyricLine> =
        withContext(Dispatchers.IO) {
            val candidateFiles = ArrayList<File>()
            if (track.contentUri.startsWith("file://")) {
                runCatching { File(URI(track.contentUri)) }.getOrNull()?.let { f ->
                    val stem = f.nameWithoutExtension
                    f.parentFile?.let { dir ->
                        candidateFiles.add(File(dir, "$stem.lrc"))
                        candidateFiles.add(File(dir, "$stem.vtt"))
                        candidateFiles.add(File(dir, "$stem.srt"))
                    }
                }
            } else if (track.contentUri.startsWith("content://")) {
                resolveMediaStoreDataFile(context, track.contentUri)?.let { f ->
                    val stem = f.nameWithoutExtension
                    f.parentFile?.let { dir ->
                        candidateFiles.add(File(dir, "$stem.lrc"))
                        candidateFiles.add(File(dir, "$stem.vtt"))
                        candidateFiles.add(File(dir, "$stem.srt"))
                    }
                }
            }

            for (f in candidateFiles) {
                if (!f.exists() || !f.isFile || !f.canRead()) continue
                val text = runCatching { f.readText() }.getOrNull() ?: continue
                val parsed = if (f.extension.equals("lrc", ignoreCase = true)) {
                    parse(text)
                } else {
                    parseVttOrSrt(text)
                }
                if (parsed.isNotEmpty()) return@withContext parsed
            }
            emptyList()
        }

    private fun resolveMediaStoreDataFile(context: Context, contentUri: String): File? {
        return runCatching {
            val uri = Uri.parse(contentUri)
            @Suppress("DEPRECATION")
            val col = MediaStore.Audio.Media.DATA
            context.contentResolver.query(uri, arrayOf(col), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(col)
                    if (idx >= 0) {
                        val path = c.getString(idx)
                        if (!path.isNullOrBlank()) return@runCatching File(path)
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun parseTagToMs(minStr: String, secStr: String): Long? {
        val mins = minStr.toLongOrNull() ?: return null
        val norm = secStr.replace(':', '.')
        val dotIdx = norm.indexOf('.')
        val wholeSecs = (if (dotIdx >= 0) norm.substring(0, dotIdx) else norm).toLongOrNull() ?: return null
        if (wholeSecs !in 0..59) return null
        val fracMs = if (dotIdx >= 0) {
            val rawFrac = norm.substring(dotIdx + 1)
            rawFrac.take(3).padEnd(3, '0').toLongOrNull() ?: return null
        } else {
            0L
        }
        return (mins * 60_000L) + (wholeSecs * 1000L) + fracMs
    }

    private fun parseCueTimestampMs(token: String): Long? {
        val parts = token.trim().replace(',', '.').split(':')
        val (h, m, s) = when (parts.size) {
            3 -> Triple(
                parts[0].toLongOrNull() ?: return null,
                parts[1].toLongOrNull() ?: return null,
                parts[2]
            )
            2 -> Triple(0L, parts[0].toLongOrNull() ?: return null, parts[1])
            else -> return null
        }
        val dot = s.indexOf('.')
        val sec = (if (dot >= 0) s.substring(0, dot) else s).toLongOrNull() ?: return null
        val ms = if (dot >= 0) s.substring(dot + 1).take(3).padEnd(3, '0').toLongOrNull() ?: return null else 0L
        return h * 3_600_000L + m * 60_000L + sec * 1000L + ms
    }
}
