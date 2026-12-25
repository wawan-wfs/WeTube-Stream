package com.wfsproject.wetubestream.core

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.TimeZone

/** Local-only watch time. d = ms per epoch-day, c = ms per channel for the recent days, n = channel names. */
@Serializable
data class WatchStatsData(
    val d: Map<Long, Long> = emptyMap(),
    val c: Map<Long, Map<String, Long>> = emptyMap(),
    val n: Map<String, String> = emptyMap()
)

data class WatchSummary(
    val weekMs: Long,
    val perDayMs: List<Long>, // 7 entries, oldest first, last = today
    val streak: Int,
    val top: List<Triple<String, String, Long>> // id, name, ms
)

object WatchStatsMath {
    const val KEEP_DAYS = 60L
    const val CHANNEL_DAYS = 8L
    const val MAX_CHANNELS_PER_DAY = 20
    const val MAX_ID_LEN = 40
    const val MAX_NAME_LEN = 60

    fun epochDay(nowMs: Long, tzOffsetMs: Long): Long = Math.floorDiv(nowMs + tzOffsetMs, 86_400_000L)

    fun formatDuration(ms: Long): String {
        val mins = ms.coerceAtLeast(0L) / 60_000L
        return if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
    }

    fun add(data: WatchStatsData, today: Long, channelId: String, channelName: String, deltaMs: Long): WatchStatsData {
        if (deltaMs <= 0L) return data
        val d = data.d.toMutableMap()
        d[today] = (d[today] ?: 0L) + deltaMs
        val c = data.c.toMutableMap()
        val n = data.n.toMutableMap()
        if (channelId.isNotBlank() && channelId.length <= MAX_ID_LEN) {
            val day = (c[today] ?: emptyMap()).toMutableMap()
            day[channelId] = (day[channelId] ?: 0L) + deltaMs
            c[today] = if (day.size > MAX_CHANNELS_PER_DAY) {
                day.entries.sortedByDescending { it.value }.take(MAX_CHANNELS_PER_DAY).associate { it.key to it.value }
            } else day
            n[channelId] = channelName.take(MAX_NAME_LEN)
        }
        return prune(WatchStatsData(d, c, n), today)
    }

    fun prune(data: WatchStatsData, today: Long): WatchStatsData {
        val d = data.d.filterKeys { it in (today - KEEP_DAYS + 1)..today }
        val c = data.c.filterKeys { it in (today - CHANNEL_DAYS + 1)..today }
        val used = c.values.flatMap { it.keys }.toSet()
        return WatchStatsData(d, c, data.n.filterKeys { it in used })
    }

    fun streak(days: Set<Long>, today: Long): Int {
        var day = if (today in days) today else today - 1
        var n = 0
        while (day in days) { n++; day-- }
        return n
    }

    fun summarize(data: WatchStatsData, today: Long, topN: Int = 3): WatchSummary {
        val per = (6 downTo 0).map { data.d[today - it] ?: 0L }
        val totals = HashMap<String, Long>()
        for (off in 0..6) data.c[today - off]?.forEach { (id, ms) -> totals[id] = (totals[id] ?: 0L) + ms }
        val top = totals.entries.sortedByDescending { it.value }.take(topN)
            .map { Triple(it.key, data.n[it.key] ?: it.key, it.value) }
        val active = data.d.filterValues { it > 0L }.keys
        return WatchSummary(per.sum(), per, streak(active, today), top)
    }
}

object WatchStats {
    const val FILE = "wetube_watch_stats"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DATA = "data"
    private val json = Json { ignoreUnknownKeys = true }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_ENABLED, true)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    private fun today(nowMs: Long): Long =
        WatchStatsMath.epochDay(nowMs, TimeZone.getDefault().getOffset(nowMs).toLong())

    private fun load(ctx: Context): WatchStatsData {
        val raw = prefs(ctx).getString(KEY_DATA, null) ?: return WatchStatsData()
        return runCatching { json.decodeFromString(WatchStatsData.serializer(), raw) }.getOrDefault(WatchStatsData())
    }

    @Synchronized
    fun record(ctx: Context, channelId: String, channelName: String, deltaMs: Long, nowMs: Long = System.currentTimeMillis()) {
        if (!isEnabled(ctx)) return
        val next = WatchStatsMath.add(load(ctx), today(nowMs), channelId, channelName, deltaMs)
        prefs(ctx).edit().putString(KEY_DATA, json.encodeToString(WatchStatsData.serializer(), next)).apply()
    }

    @Synchronized
    fun summary(ctx: Context, nowMs: Long = System.currentTimeMillis()): WatchSummary =
        WatchStatsMath.summarize(load(ctx), today(nowMs))

    @Synchronized
    fun clear(ctx: Context) {
        prefs(ctx).edit().remove(KEY_DATA).apply()
    }
}
