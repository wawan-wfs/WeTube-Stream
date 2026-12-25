package com.wfsproject.wetubestream.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter

/** Sizes ExoPlayer's buffer and starting bitrate guess from what the active network reports. */
@OptIn(UnstableApi::class)
object PlayerNetworkTuning {
    enum class Link { SLOW, NORMAL, FAST }

    private const val SLOW_BELOW_KBPS = 3_000
    private const val FAST_FROM_KBPS = 20_000

    fun downstreamKbps(context: Context): Int = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return 0
        caps.linkDownstreamBandwidthKbps
    }.getOrDefault(0)

    /** Unknown (0) counts as NORMAL: the platform estimate is unreliable on emulators and some VPNs. */
    fun classify(kbps: Int): Link = when {
        kbps in 1 until SLOW_BELOW_KBPS -> Link.SLOW
        kbps >= FAST_FROM_KBPS -> Link.FAST
        else -> Link.NORMAL
    }

    /** minBuffer, maxBuffer, bufferForPlayback, bufferForPlaybackAfterRebuffer (ms). */
    fun bufferMs(link: Link): IntArray = when (link) {
        // buffer far ahead and wait longer after a stall so one rebuffer is not followed by another
        Link.SLOW -> intArrayOf(30_000, 90_000, 2_500, 5_000)
        Link.NORMAL -> intArrayOf(20_000, 60_000, 1_500, 3_000)
        // fast links refill instantly, so start sooner
        Link.FAST -> intArrayOf(15_000, 50_000, 1_000, 2_000)
    }

    fun loadControl(link: Link): DefaultLoadControl {
        val b = bufferMs(link)
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(b[0], b[1], b[2], b[3])
            .setBackBuffer(20_000, true)
            .build()
    }

    /** Half the advertised downlink, clamped, as the first ABR guess; the meter then learns the real rate. */
    fun initialBitrateBps(kbps: Int): Long? =
        if (kbps <= 0) null else (kbps.toLong() / 2).coerceIn(1_000L, 30_000L) * 1_000L

    fun bandwidthMeter(context: Context, kbps: Int): DefaultBandwidthMeter {
        val builder = DefaultBandwidthMeter.Builder(context)
        initialBitrateBps(kbps)?.let { builder.setInitialBitrateEstimate(it) }
        return builder.build()
    }
}
