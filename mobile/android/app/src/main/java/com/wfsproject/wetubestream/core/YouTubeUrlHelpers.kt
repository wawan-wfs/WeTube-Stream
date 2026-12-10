package com.wfsproject.wetubestream.core

import java.net.URI
import java.util.Locale

object YouTubeUrlHelpers {
    private val YT_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val GOOGLE_REGIONAL_HOST = Regex("^(?:[a-z0-9-]+\\.)*google\\.[a-z.]{2,6}$")
    private val ALLOWED_AUTH_SUFFIXES = listOf(
        "youtube.com",
        "gstatic.com",
        "googleapis.com",
        "googleusercontent.com",
        "g.co"
    )

    fun extractVideoId(input: String, depth: Int = 0): String? {
        if (depth > 1) return null
        val clean = input.trim()
        if (YT_ID_REGEX.matches(clean)) return clean
        val lower = clean.lowercase(Locale.US)
        if (!lower.contains("youtube.com") && !lower.contains("youtu.be") && !lower.startsWith("wetube-stream://")) {
            return null
        }
        return runCatching {
            val normalized = if (clean.contains("://")) clean else "https://$clean"
            val uri = URI(normalized)
            val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
            if (scheme == "wetube-stream" && depth == 0) {
                val params = parseQueryParams(uri.rawQuery)
                val inner = params["url"] ?: params["v"]
                if (!inner.isNullOrBlank()) return extractVideoId(inner, depth + 1)
            }
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            if (host != "youtu.be" && !host.endsWith(".youtube.com") && host != "youtube.com") {
                return null
            }
            val params = parseQueryParams(uri.rawQuery)
            params["v"]?.takeIf { YT_ID_REGEX.matches(it) }?.let { return it }
            val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
            if (host == "youtu.be") {
                return segments.firstOrNull()?.takeIf { YT_ID_REGEX.matches(it) }
            }
            val idx = segments.indexOfFirst { it == "shorts" || it == "live" || it == "embed" }
            if (idx >= 0 && idx + 1 < segments.size) {
                segments[idx + 1].takeIf { YT_ID_REGEX.matches(it) }
            } else {
                null
            }
        }.getOrNull()
    }

    fun extractPlaylistId(input: String): String? {
        val clean = input.trim()
        val lower = clean.lowercase(Locale.US)
        if (!lower.contains("youtube.com") && !lower.contains("youtu.be")) return null
        return runCatching {
            val uri = URI(if (clean.contains("://")) clean else "https://$clean")
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            if (host != "youtu.be" && !host.endsWith(".youtube.com") && host != "youtube.com") {
                return null
            }
            parseQueryParams(uri.rawQuery)["list"]?.takeIf {
                it.length >= 2 && it.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' }
            }
        }.getOrNull()
    }

    fun isLikelyYouTubeUrl(input: String): Boolean {
        val clean = input.trim().lowercase(Locale.US)
        if (clean.startsWith("@") && !clean.contains(' ') && clean.length >= 2) return true
        return clean.startsWith("http://") || clean.startsWith("https://") ||
            clean.contains("youtube.com/") || clean.contains("youtu.be/")
    }

    fun isAllowedGoogleAuthHost(hostRaw: String?): Boolean {
        val host = hostRaw.orEmpty().trim().lowercase(Locale.US)
        if (host.isEmpty() || host.contains('\\') || host.startsWith('.')) return false
        if (GOOGLE_REGIONAL_HOST.matches(host)) return true
        return ALLOWED_AUTH_SUFFIXES.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
    }

    fun isYouTubeWebHost(hostRaw: String?): Boolean {
        val host = hostRaw.orEmpty().trim().lowercase(Locale.US)
        return host == "www.youtube.com" || host == "m.youtube.com" || host == "youtube.com"
    }

    fun hasRequiredYouTubeWebCookies(rawCookieHeader: String?, requireLoginInfo: Boolean = true): Boolean {
        val raw = rawCookieHeader.orEmpty()
        if (raw.isBlank()) return false
        val hasApiSid = raw.contains("SAPISID=") || raw.contains("__Secure-3PAPISID=") || raw.contains("__Secure-1PAPISID=")
        val hasSid = raw.contains("SID=") || raw.contains("__Secure-3PSID=") || raw.contains("__Secure-1PSID=")
        val hasLoginInfo = !requireLoginInfo || raw.contains("LOGIN_INFO=")
        return hasApiSid && hasSid && hasLoginInfo
    }

    fun sanitizeWebViewUserAgent(ua: String?): String {
        return ua.orEmpty()
            .replace("; wv", "")
            .replace(Regex("""Version/\d+\.\d+\s*"""), "")
            .trim()
    }

    fun mergeCookieHeaders(vararg headers: String?): String {
        val map = LinkedHashMap<String, String>()
        for (hdr in headers) {
            if (hdr.isNullOrBlank()) continue
            for (part in hdr.split(';')) {
                val kv = part.trim()
                val eq = kv.indexOf('=')
                if (eq > 0) {
                    val k = kv.substring(0, eq).trim()
                    val v = kv.substring(eq + 1).trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) {
                        map[k] = v
                    }
                }
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun formatTimestampSecs(totalSecs: Long): String {
        val safe = totalSecs.coerceAtLeast(0L)
        val h = safe / 3600L
        val m = (safe % 3600L) / 60L
        val s = safe % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun formatNotesMarkdown(videoId: String, title: String, notes: List<VideoNoteDto>): String {
        return buildString {
            val heading = title.trim().ifBlank { videoId }
            appendLine("# $heading")
            appendLine()
            notes.forEach { n ->
                val sec = n.timestampSecs.toLong().coerceAtLeast(0L)
                val targetVid = n.videoId.ifBlank { videoId }
                appendLine("- [${formatTimestampSecs(sec)}](https://youtu.be/$targetVid?t=$sec) — ${n.note}")
            }
        }
    }

    fun formatAllNotesMarkdown(notes: List<VideoNoteDto>): String {
        if (notes.isEmpty()) return ""
        return buildString {
            notes.groupBy { it.videoId }.forEach { (vid, list) ->
                val title = list.firstOrNull()?.videoTitle?.ifBlank { vid } ?: vid
                appendLine("## $title")
                list.sortedBy { it.timestampSecs }.forEach { n ->
                    val sec = n.timestampSecs.toLong().coerceAtLeast(0L)
                    appendLine("- [${formatTimestampSecs(sec)}](https://youtu.be/$vid?t=$sec) — ${n.note}")
                }
                appendLine()
            }
        }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val key = pair.substring(0, eq)
                val value = java.net.URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                out[key] = value
            }
        }
        return out
    }
}
