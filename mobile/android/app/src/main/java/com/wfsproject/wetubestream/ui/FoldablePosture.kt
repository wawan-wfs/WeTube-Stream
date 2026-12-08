package com.wfsproject.wetubestream.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

enum class DevicePosture {
    Normal,
    Tabletop,
    Book
}

data class FoldState(
    val posture: DevicePosture = DevicePosture.Normal,
    val hingeSizeDp: Int = 0,
    val topBoundPx: Int = 0
)

fun classifyPosture(
    isHalfOpened: Boolean,
    isHorizontal: Boolean,
    hingeSizeDp: Int,
    topBoundPx: Int
): FoldState {
    if (!isHalfOpened) return FoldState()
    return FoldState(
        posture = if (isHorizontal) DevicePosture.Tabletop else DevicePosture.Book,
        hingeSizeDp = hingeSizeDp.coerceAtLeast(0),
        topBoundPx = topBoundPx.coerceAtLeast(0)
    )
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

@Composable
fun rememberFoldState(): FoldState {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivityOrNull() }
    val density = LocalDensity.current
    var state by remember { mutableStateOf(FoldState()) }

    LaunchedEffect(activity) {
        if (activity == null) {
            state = FoldState()
            return@LaunchedEffect
        }
        try {
            WindowInfoTracker.getOrCreate(activity)
                .windowLayoutInfo(activity)
                .collect { layoutInfo ->
                    val feature = layoutInfo.displayFeatures
                        .filterIsInstance<FoldingFeature>()
                        .firstOrNull()
                    state = if (feature != null) {
                        val isHoriz = feature.orientation == FoldingFeature.Orientation.HORIZONTAL
                        val hingePx = if (isHoriz) feature.bounds.height() else feature.bounds.width()
                        val hingeDp = with(density) { hingePx.toDp().value.toInt() }
                        classifyPosture(
                            isHalfOpened = feature.state == FoldingFeature.State.HALF_OPENED,
                            isHorizontal = isHoriz,
                            hingeSizeDp = hingeDp,
                            topBoundPx = feature.bounds.top
                        )
                    } else {
                        FoldState()
                    }
                }
        } catch (_: Throwable) {
            state = FoldState()
        }
    }

    return state
}
