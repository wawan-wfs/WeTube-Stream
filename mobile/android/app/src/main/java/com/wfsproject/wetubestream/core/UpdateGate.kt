package com.wfsproject.wetubestream.core

import java.time.Instant
import java.util.Locale

/** Decides when an outdated build must be blocked. Pure so it can be unit tested. */
object UpdateGate {
    const val MAX_AGE_DAYS = 30L
    const val MAX_AGE_MS = MAX_AGE_DAYS * 24L * 60L * 60L * 1000L

    /**
     * Gate only when a strictly newer release was seen, it has been published for MORE than [maxAgeMs],
     * and this device can actually install it (trusted URL + checksum). Anything doubtful means no gate.
     */
    fun isGated(
        release: AndroidReleaseInfo?,
        installedVersion: String,
        nowMs: Long,
        maxAgeMs: Long = MAX_AGE_MS
    ): Boolean {
        release ?: return false
        if (!AppUpdater.isMobileTag(release.tag)) return false
        if (AppUpdater.compareVersions(release.tag, installedVersion) <= 0) return false
        val published = release.publishedAtMs?.takeIf { it > 0L } ?: return false
        if (nowMs - published <= maxAgeMs) return false
        val asset = release.asset ?: return false
        if (asset.sha256 == null || !AppUpdater.isTrustedDownloadUrl(asset.url)) return false
        return true
    }

    fun daysSince(publishedAtMs: Long?, nowMs: Long): Long? =
        publishedAtMs?.takeIf { it > 0L && nowMs >= it }?.let { (nowMs - it) / 86_400_000L }

    fun parseIsoMs(raw: String?): Long? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
    }
}

object UpdateFormat {
    fun bytes(n: Long): String {
        if (n <= 0L) return "0 MB"
        val mb = n / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb) else String.format(Locale.US, "%d KB", n / 1024L)
    }

    fun speed(bytesPerSec: Long): String = if (bytesPerSec <= 0L) "" else bytes(bytesPerSec) + "/s"

    /** "5s", "1m 20s"; empty when unknown. */
    fun eta(remainingBytes: Long, bytesPerSec: Long): String {
        if (remainingBytes <= 0L || bytesPerSec <= 0L) return ""
        val s = (remainingBytes / bytesPerSec).coerceAtLeast(1L)
        return if (s < 60L) "${s}s" else "${s / 60L}m ${s % 60L}s"
    }
}
