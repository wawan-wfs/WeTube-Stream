package com.wfsproject.wetubestream.ui.fx

import android.content.Context
import android.content.SharedPreferences
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/** User-controlled visual flourishes. Everything is off when [enabled] is false. */
data class UiFxConfig(
    val enabled: Boolean = true,
    val haptics: Boolean = true,
    val pressScale: Boolean = true,
    val entrance: Boolean = true,
    val shimmer: Boolean = true,
    val likeBurst: Boolean = true,
    val navBounce: Boolean = true,
    val playingBars: Boolean = true,
    val dynamicAccent: Boolean = true,
    /** Set from the system "remove animations" setting; never persisted. */
    val systemReducedMotion: Boolean = false
) {
    val motion get() = enabled && !systemReducedMotion
    val canHaptic get() = enabled && haptics
}

object UiFxPrefs {
    const val FILE = "wetube_ui_fx"
    fun load(p: SharedPreferences) = UiFxConfig(
        enabled = p.getBoolean("enabled", true),
        haptics = p.getBoolean("haptics", true),
        pressScale = p.getBoolean("press_scale", true),
        entrance = p.getBoolean("entrance", true),
        shimmer = p.getBoolean("shimmer", true),
        likeBurst = p.getBoolean("like_burst", true),
        navBounce = p.getBoolean("nav_bounce", true),
        playingBars = p.getBoolean("playing_bars", true),
        dynamicAccent = p.getBoolean("dynamic_accent", true)
    )

    fun save(p: SharedPreferences, c: UiFxConfig) {
        p.edit()
            .putBoolean("enabled", c.enabled)
            .putBoolean("haptics", c.haptics)
            .putBoolean("press_scale", c.pressScale)
            .putBoolean("entrance", c.entrance)
            .putBoolean("shimmer", c.shimmer)
            .putBoolean("like_burst", c.likeBurst)
            .putBoolean("nav_bounce", c.navBounce)
            .putBoolean("playing_bars", c.playingBars)
            .putBoolean("dynamic_accent", c.dynamicAccent)
            .apply()
    }

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

val LocalUiFx = compositionLocalOf { UiFxConfig() }

enum class FxHaptic { Tick, Confirm, Heavy }

@Composable
fun rememberFxHaptic(): (FxHaptic) -> Unit {
    val view = LocalView.current
    val cfg = LocalUiFx.current
    return remember(view, cfg.canHaptic) {
        { kind: FxHaptic ->
            if (cfg.canHaptic) {
                val c = when (kind) {
                    FxHaptic.Tick -> HapticFeedbackConstants.CLOCK_TICK
                    FxHaptic.Confirm -> if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
                    FxHaptic.Heavy -> HapticFeedbackConstants.LONG_PRESS
                }
                view.performHapticFeedback(c)
            }
        }
    }
}

/** Springy shrink while a finger is down. Does not consume touches. */
fun Modifier.fxPressScale(pressed: Float = 0.97f): Modifier = composed2 {
    val cfg = LocalUiFx.current
    if (!(cfg.motion && cfg.pressScale)) return@composed2 this
    var down by remember { mutableStateOf(false) }
    val s by animateFloatAsState(
        if (down) pressed else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "fxPress"
    )
    this
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                down = true
                waitForUpOrCancellation()
                down = false
            }
        }
        .graphicsLayer { scaleX = s; scaleY = s }
}

/** Fade + rise on first appearance of an item; replays never (state survives scrolling). */
fun Modifier.fxEntrance(key: Any, index: Int = 0): Modifier = composed2 {
    val cfg = LocalUiFx.current
    if (!(cfg.motion && cfg.entrance)) return@composed2 this
    var seen by rememberSaveable(key) { mutableStateOf(false) }
    val a = remember { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!seen) {
            delay((index.coerceIn(0, 7) * 45).toLong())
            a.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            seen = true
        }
    }
    this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * 36.dp.toPx()
    }
}

/** Diagonal highlight sweep for skeleton placeholders. */
fun Modifier.fxShimmer(): Modifier = composed2 {
    val cfg = LocalUiFx.current
    if (!(cfg.motion && cfg.shimmer)) return@composed2 this
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(
        -1f, 2f,
        infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerX"
    )
    this.drawWithContent {
        drawContent()
        val w = size.width
        val start = x * w
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.28f), Color.Transparent),
                start = Offset(start, 0f),
                end = Offset(start + w * 0.5f, size.height)
            )
        )
    }
}

/** Particle burst; bump [trigger] to fire. */
@Composable
fun FxLikeBurst(trigger: Int, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val cfg = LocalUiFx.current
    if (!(cfg.motion && cfg.likeBurst)) return
    val p = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            p.snapTo(0f)
            p.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
        }
    }
    if (p.value >= 1f) return
    val colors = remember {
        listOf(Color(0xFFFF2D55), Color(0xFFFF9500), Color(0xFFFFCC00), Color(0xFF5AC8FA), Color(0xFFAF52DE))
    }
    Canvas(modifier.size(size)) {
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val r = this.size.minDimension / 2 * (0.25f + 0.75f * p.value)
        for (i in 0 until 12) {
            val ang = i * (Math.PI * 2 / 12)
            val rr = r * (if (i % 2 == 0) 1f else 0.72f)
            drawCircle(
                colors[i % colors.size].copy(alpha = 1f - p.value),
                radius = (this.size.minDimension / 14f) * (1f - p.value * 0.6f),
                center = Offset(c.x + (cos(ang) * rr).toFloat(), c.y + (sin(ang) * rr).toFloat())
            )
        }
    }
}

/** Three bouncing bars shown next to the item that is playing. */
@Composable
fun FxPlayingBars(modifier: Modifier = Modifier, color: Color = Color.White, height: Dp = 14.dp, animate: Boolean = true) {
    val cfg = LocalUiFx.current
    if (!(cfg.enabled && cfg.playingBars)) return
    val t = rememberInfiniteTransition(label = "bars")
    Row(modifier.height(height), verticalAlignment = Alignment.Bottom) {
        val periods = intArrayOf(520, 680, 600)
        for (i in 0..2) {
            val h by t.animateFloat(
                0.25f, 1f,
                infiniteRepeatable(tween(periods[i], easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "bar$i"
            )
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight(if (animate && cfg.motion) h else 0.6f)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color)
            )
            if (i < 2) Box(Modifier.width(2.dp))
        }
    }
}

// ponytail: thin wrapper so Modifier extensions can read composition locals; migrate to Modifier.Node if profiling shows cost.
private fun Modifier.composed2(block: @Composable Modifier.() -> Modifier): Modifier =
    this.composed { block() }
