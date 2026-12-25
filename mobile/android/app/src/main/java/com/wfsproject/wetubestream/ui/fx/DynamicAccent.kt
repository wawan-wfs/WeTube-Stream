package com.wfsproject.wetubestream.ui.fx

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.Coil
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object AccentMath {
    /**
     * Saturation-weighted mean of opaque, non-black, non-white pixels (ARGB ints).
     * Returns null when the image is effectively greyscale so callers can skip tinting.
     */
    fun dominant(pixels: IntArray): Int? {
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var wSum = 0.0
        for (p in pixels) {
            if ((p ushr 24) < 200) continue
            val pr = (p shr 16) and 0xFF
            val pg = (p shr 8) and 0xFF
            val pb = p and 0xFF
            val mx = max(pr, max(pg, pb))
            val mn = min(pr, min(pg, pb))
            if (mx < 40 || mn > 225) continue
            val sat = (mx - mn) / mx.toDouble()
            val w = sat * sat + 0.02
            r += pr * w
            g += pg * w
            b += pb * w
            wSum += w
        }
        if (wSum <= 0.0) return null
        val rr = (r / wSum).roundToInt().coerceIn(0, 255)
        val gg = (g / wSum).roundToInt().coerceIn(0, 255)
        val bb = (b / wSum).roundToInt().coerceIn(0, 255)
        val mx = max(rr, max(gg, bb))
        val mn = min(rr, min(gg, bb))
        if (mx == 0 || (mx - mn) / mx.toFloat() < 0.12f) return null
        return (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
    }
}

/** Dominant thumbnail colour, or [Color.Transparent] while loading / when disabled. Animated. */
@android.annotation.SuppressLint("ProduceStateDoesNotAssignValue")
@Composable
fun rememberThumbnailAccent(url: String?): Color {
    val ctx = LocalContext.current
    val cfg = LocalUiFx.current
    val on = cfg.enabled && cfg.dynamicAccent && !url.isNullOrBlank()
    val target by produceState(Color.Transparent, url, on) {
        if (!on) {
            value = Color.Transparent
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(ctx).data(url).size(32, 32).allowHardware(false).build()
                val bmp = (Coil.imageLoader(ctx).execute(req).drawable as? BitmapDrawable)?.bitmap
                if (bmp == null) {
                    Color.Transparent
                } else {
                    val px = IntArray(bmp.width * bmp.height)
                    bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                    AccentMath.dominant(px)?.let { Color(it) } ?: Color.Transparent
                }
            }.getOrDefault(Color.Transparent)
        }
    }
    val animated by animateColorAsState(target, tween(600), label = "thumbAccent")
    return animated
}

/** Soft top-to-bottom wash behind a block; no-op when [color] is fully transparent. */
fun Modifier.accentGlow(color: Color, strength: Float): Modifier =
    if (color.alpha <= 0.01f) this else drawBehind {
        drawRect(Brush.verticalGradient(listOf(color.copy(alpha = color.alpha * strength), Color.Transparent)))
    }
