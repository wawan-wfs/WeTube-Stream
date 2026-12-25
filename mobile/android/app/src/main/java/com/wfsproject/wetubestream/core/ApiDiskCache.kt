package com.wfsproject.wetubestream.core

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Pure freshness rules so they can be unit-tested without Android. */
object CachePolicy {
    /** Bump when the cached JSON shape changes; old directories are wiped on init. */
    const val VERSION = 1

    /** Fresh = serve from disk and skip the network entirely. A negative age (clock moved back) is never fresh. */
    fun isFresh(ageMs: Long, ttlMs: Long): Boolean = ageMs in 0 until ttlMs

    /** Servable = old enough to revalidate in the background, still young enough to show instantly. */
    fun isServable(ageMs: Long, maxStaleMs: Long): Boolean = ageMs in 0..maxStaleMs

    /** Only successful native envelopes are cached; serde_json emits keys sorted, so `ok` sits at either end. */
    fun isOkEnvelope(raw: String): Boolean =
        raw.startsWith("{\"ok\":true") || raw.endsWith("\"ok\":true}")

    fun feedKey(name: String, vararg parts: Any?): String =
        buildString {
            append(name)
            parts.forEach { append('|').append(it ?: "") }
        }
}

/** Per-endpoint freshness: [ttlMs] before a silent refresh, [maxStaleMs] before the cache is ignored. */
data class CacheSpec(val ttlMs: Long, val maxStaleMs: Long)

/** Tiny file-per-key store. mtime is the save time. Oldest entries are evicted past [maxBytes]. */
class ApiDiskCache(
    private val dir: File,
    private val maxBytes: Long,
    private val now: () -> Long = System::currentTimeMillis
) {
    class Entry(val raw: String, val ageMs: Long)

    @Synchronized
    fun get(key: String): Entry? = runCatching {
        val f = file(key)
        if (!f.isFile) return null
        Entry(f.readText(), now() - f.lastModified())
    }.getOrNull()

    @Synchronized
    fun put(key: String, raw: String) {
        runCatching {
            dir.mkdirs()
            val dst = file(key)
            val tmp = File(dir, dst.name + ".tmp")
            tmp.writeText(raw)
            Files.move(tmp.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
            dst.setLastModified(now())
            trim()
        }
    }

    @Synchronized
    fun remove(key: String) {
        runCatching { file(key).delete() }
    }

    @Synchronized
    fun clear(): Int {
        val files = dir.listFiles().orEmpty()
        return files.count { it.delete() }
    }

    @Synchronized
    fun sizeBytes(): Long = dir.listFiles().orEmpty().sumOf { it.length() }

    private fun trim() {
        val files = dir.listFiles().orEmpty().filter { it.isFile }
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        val target = maxBytes * 4 / 5
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= target) break
            total -= f.length()
            f.delete()
        }
    }

    private fun file(key: String) = File(dir, sha1(key))

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        /** Opens `<root>/api_cache_v<N>/<name>` and deletes caches left by other versions. */
        fun open(root: File, name: String, maxBytes: Long): ApiDiskCache {
            val current = "api_cache_v${CachePolicy.VERSION}"
            root.listFiles().orEmpty()
                .filter { it.isDirectory && it.name.startsWith("api_cache_v") && it.name != current }
                .forEach { runCatching { it.deleteRecursively() } }
            return ApiDiskCache(File(File(root, current), name), maxBytes)
        }
    }
}
