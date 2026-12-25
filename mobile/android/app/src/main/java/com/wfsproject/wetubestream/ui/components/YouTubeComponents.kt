package com.wfsproject.wetubestream.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.LocalPlaylistSummary
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.ui.fx.fxEntrance
import com.wfsproject.wetubestream.ui.fx.fxPressScale
import com.wfsproject.wetubestream.ui.fx.fxShimmer
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import java.util.Locale
import kotlin.math.abs

fun formatCompactCount(count: Long): String {
    val safe = count.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000_000L -> {
            val v = safe / 1_000_000_000.0
            if (v >= 10.0) {
                String.format(Locale.US, "%.0fB", v)
            } else {
                val f = String.format(Locale.US, "%.1f", v)
                if (f.endsWith(".0")) "${f.dropLast(2)}B" else "${f}B"
            }
        }
        safe >= 1_000_000L -> {
            val v = safe / 1_000_000.0
            if (v >= 10.0) String.format(Locale.US, "%.0fM", v)
            else {
                val f = String.format(Locale.US, "%.1f", v)
                if (f.endsWith(".0")) "${f.dropLast(2)}M" else "${f}M"
            }
        }
        safe >= 1_000L -> {
            val v = safe / 1_000.0
            if (v >= 10.0) String.format(Locale.US, "%.0fK", v)
            else {
                val f = String.format(Locale.US, "%.1f", v)
                if (f.endsWith(".0")) "${f.dropLast(2)}K" else "${f}K"
            }
        }
        else -> safe.toString()
    }
}

fun shareVideoLink(context: Context, videoId: String, title: String) {
    if (videoId.isBlank()) return
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, "$title\nhttps://youtu.be/$videoId")
    }
    context.startActivity(Intent.createChooser(sendIntent, title))
}

private val DESKTOP_ACCENTS = intArrayOf(
    0xFF0033,
    0xF0307E,
    0xAB47BC,
    0x3EA6FF,
    0x00BFA5,
    0x2BA640,
    0xFFA000
)
private const val BRAND_ACCENT = 0xF0307E

private fun closestIconAccent(accentHex: Long): Int {
    val rgb = (accentHex and 0xFFFFFFL).toInt()
    if (DESKTOP_ACCENTS.contains(rgb)) return rgb
    return DESKTOP_ACCENTS.minByOrNull { preset ->
        val dr = ((preset shr 16) and 0xFF) - ((rgb shr 16) and 0xFF)
        val dg = ((preset shr 8) and 0xFF) - ((rgb shr 8) and 0xFF)
        val db = (preset and 0xFF) - (rgb and 0xFF)
        dr * dr + dg * dg + db * db
    } ?: BRAND_ACCENT
}

private fun rgbToHls(c: Int): Triple<Double, Double, Double> {
    val r = ((c ushr 16) and 0xFF) / 255.0
    val g = ((c ushr 8) and 0xFF) / 255.0
    val b = (c and 0xFF) / 255.0
    val mx = maxOf(r, g, b)
    val mn = minOf(r, g, b)
    val l = (mx + mn) / 2.0
    if (mx == mn) return Triple(0.0, l, 0.0)
    val d = mx - mn
    val s = if (l <= 0.5) d / (mx + mn) else d / (2.0 - mx - mn)
    val rawH = when (mx) {
        r -> (g - b) / d + if (g < b) 6.0 else 0.0
        g -> (b - r) / d + 2.0
        else -> (r - g) / d + 4.0
    }
    return Triple(rawH / 6.0, l, s)
}

private fun hlsToRgb(h: Double, l: Double, s: Double): Int {
    fun hue2rgb(p: Double, q: Double, tIn: Double): Double {
        var t = ((tIn % 1.0) + 1.0) % 1.0
        return when {
            t < 1.0 / 6.0 -> p + (q - p) * 6.0 * t
            t < 0.5 -> q
            t < 2.0 / 3.0 -> p + (q - p) * (2.0 / 3.0 - t) * 6.0
            else -> p
        }
    }
    val (r, g, b) = if (s == 0.0) {
        Triple(l, l, l)
    } else {
        val q = if (l < 0.5) l * (1.0 + s) else l + s - l * s
        val p = 2.0 * l - q
        Triple(
            hue2rgb(p, q, h + 1.0 / 3.0),
            hue2rgb(p, q, h),
            hue2rgb(p, q, h - 1.0 / 3.0)
        )
    }
    fun ch(x: Double): Int = (x.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt().coerceIn(0, 255)
    return (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
}

private fun shiftHls(c: Int, dh: Double, sk: Double, lk: Double): Int {
    val (h, l, s) = rgbToHls(c)
    val nh = (((h + dh / 360.0) % 1.0) + 1.0) % 1.0
    return hlsToRgb(nh, (l * lk).coerceIn(0.0, 1.0), (s * sk).coerceIn(0.0, 1.0))
}

fun weTubeAccentStops(accentHex: Long): List<Color> {
    val icon = closestIconAccent(accentHex)
    val stops = if (icon == BRAND_ACCENT) {
        intArrayOf(0xFF5A5F, 0xF0307E, 0x7A3CF5)
    } else {
        intArrayOf(
            shiftHls(icon, -12.0, 1.0, 1.18),
            icon,
            shiftHls(icon, 32.0, 0.95, 0.72)
        )
    }
    return stops.map { rgb -> Color(0xFF000000L or (rgb.toLong() and 0xFFFFFFL)) }
}

@Composable
fun WeTubeLogoMark(
    accentHex: Long = BRAND_ACCENT.toLong(),
    size: Dp = 32.dp,
    modifier: Modifier = Modifier
) {
    val stops = weTubeAccentStops(accentHex)
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 64f
        val bgPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(2f * s, 2f * s, 62f * s, 62f * s),
                    cornerRadius = CornerRadius(17f * s, 17f * s)
                )
            )
        }
        drawPath(
            path = bgPath,
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to stops[0],
                    0.5f to stops[1],
                    1.0f to stops[2]
                ),
                start = Offset(2f * s, 2f * s),
                end = Offset(62f * s, 62f * s)
            )
        )
        val glossPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(2f * s, 2f * s, 62f * s, 32f * s),
                    cornerRadius = CornerRadius(17f * s, 17f * s)
                )
            )
        }
        clipPath(bgPath) {
            drawPath(
                path = glossPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    startY = 2f * s,
                    endY = 32f * s
                )
            )
        }
        val wPath = Path().apply {
            moveTo(11f * s, 23f * s)
            lineTo(16f * s, 41f * s)
            lineTo(22f * s, 29f * s)
            lineTo(28f * s, 41f * s)
            lineTo(33f * s, 23f * s)
        }
        drawPath(
            path = wPath,
            color = Color.White,
            style = Stroke(
                width = 4.5f * s,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
        val playPath = Path().apply {
            moveTo(41f * s, 23f * s)
            lineTo(52f * s, 32f * s)
            lineTo(41f * s, 41f * s)
            close()
        }
        drawPath(path = playPath, color = Color.White)
        drawPath(
            path = playPath,
            color = Color.White,
            style = Stroke(
                width = 3f * s,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
fun YouTubeBrandLogo(
    modifier: Modifier = Modifier,
    accentHex: Long = BRAND_ACCENT.toLong(),
    compact: Boolean = false
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        WeTubeLogoMark(accentHex = accentHex, size = if (compact) 28.dp else 32.dp)
        Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "WeTube",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (compact) 16.sp else 17.sp,
                    lineHeight = 18.sp,
                    letterSpacing = (-0.3).sp,
                    maxLines = 1,
                    softWrap = false,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Stream",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (compact) 15.sp else 17.sp,
                    lineHeight = 18.sp,
                    letterSpacing = (-0.3).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!compact) {
                Text(
                    text = "by WFS Project",
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun YouTubeCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.inverseSurface else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onBackground
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Tab
                this.selected = selected
            }
            .clickable(onClick = onClick)
    ) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .heightIn(min = 32.dp)
                .clip(RoundedCornerShape(8.dp))
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ChannelAvatar(
    name: String,
    avatarUrl: String?,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
    isLive: Boolean = false
) {
    val fallbackPalette = listOf(
        Color(0xFFD32F2F),
        Color(0xFF1976D2),
        Color(0xFF388E3C),
        Color(0xFF7B1FA2),
        Color(0xFFE64A19),
        Color(0xFF00796B)
    )
    val bgColor = fallbackPalette[(name.hashCode() and 0x7FFFFFFF) % fallbackPalette.size]
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"

    Box(
        modifier = modifier
            .size(size)
            .then(
                if (isLive) {
                    Modifier
                        .border(2.dp, YouTubeColors.LiveRed, CircleShape)
                        .padding(2.dp)
                } else Modifier
            )
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.42f).sp
        )
        if (!avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun YouTubeShortsShelf(
    shorts: List<VideoItem>,
    tr: (String) -> String,
    onPlayShort: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
    hideViewCounts: Boolean = false
) {
    if (shorts.isEmpty()) return
    val shortsLabel = tr("nav.shorts").takeUnless { it == "nav.shorts" } ?: "Shorts"
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 22.dp, height = 26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = shortsLabel,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(shorts, key = { idx, item -> "short_${item.id}_$idx" }) { _, shortItem ->
                Box(
                    modifier = Modifier
                        .width(136.dp)
                        .height(238.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onPlayShort(shortItem) }
                ) {
                    AsyncImage(
                        model = shortItem.thumbnail,
                        contentDescription = shortItem.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(104.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color(0xD9000000))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = shortItem.title,
                            color = Color.White,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val views = if (!hideViewCounts) shortItem.viewsText?.takeIf { it.isNotBlank() } else null
                        if (views != null) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = views,
                                color = Color(0xFFDCDCDC),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun YouTubeVideoSkeletonCard(
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false
) {
    val alpha = if (reducedMotion) {
        0.55f
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton")
        val anim by transition.animateFloat(
            initialValue = 0.38f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeletonAlpha"
        )
        anim
    }
    val shimmerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .fxShimmer()
            .padding(bottom = 18.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(shimmerColor)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(shimmerColor)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerColor)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerColor)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeVideoCard(
    video: VideoItem,
    tr: (String) -> String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onChannelClick: (() -> Unit)? = null,
    onDownloadClick: (() -> Unit)? = null,
    onSavePlaylistClick: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    onPlayNext: ((VideoItem) -> Unit)? = null,
    onAddToQueue: ((VideoItem) -> Unit)? = null,
    onBlockChannel: ((channelId: String, channelName: String) -> Unit)? = null,
    onCastToDesktop: ((VideoItem) -> Unit)? = null,
    onQueueOnDesktop: ((VideoItem) -> Unit)? = null,
    isDownloaded: Boolean = false,
    progressFraction: Float? = null,
    roundedCorners: Boolean = false,
    hideViewCounts: Boolean = false
) {
    var menuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .fxEntrance(video.id)
            .fxPressScale(0.985f)
            .clickable(onClick = onClick)
            .padding(bottom = 16.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .then(if (roundedCorners) Modifier.clip(RoundedCornerShape(12.dp)) else Modifier)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = com.wfsproject.wetubestream.core.DataSaver.thumbnail(video.thumbnail),
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            val badge = when {
                video.isLive -> tr("mobile.live").uppercase()
                !video.durationText.isNullOrBlank() -> video.durationText
                else -> null
            }
            if (badge != null) {
                Surface(
                    color = if (video.isLive) YouTubeColors.LiveRed else Color(0xDE0F0F0F),
                    shape = RoundedCornerShape(if (video.isLive) 4.dp else 6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    if (video.isLive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sensors,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = badge,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Text(
                            text = badge,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (isDownloaded) {
                Surface(
                    color = Color(0xCC000000),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DownloadDone,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .padding(5.dp)
                            .size(14.dp)
                    )
                }
            }
            if (progressFraction != null && progressFraction > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x55FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(if (onChannelClick != null && !video.channelId.isNullOrBlank()) 44.dp else 38.dp)
                    .then(
                        if (onChannelClick != null && !video.channelId.isNullOrBlank()) {
                            Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onChannelClick)
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                ChannelAvatar(
                    name = video.channelName,
                    avatarUrl = video.channelAvatar,
                    size = 38.dp,
                    isLive = video.isLive
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(3.dp))
                val meta = listOfNotNull(
                    video.channelName.takeIf { it.isNotBlank() },
                    if (!hideViewCounts) video.viewsText?.takeIf { it.isNotBlank() } else null,
                    video.publishedText?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                Text(
                    text = meta,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onDownloadClick != null || onSavePlaylistClick != null || onShareClick != null ||
                onChannelClick != null || onPlayNext != null || onAddToQueue != null || onBlockChannel != null ||
                onCastToDesktop != null || onQueueOnDesktop != null
            ) {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = tr("common.more"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    if (menuOpen) {
        VideoActionBottomSheet(
            video = video,
            tr = tr,
            onDismiss = { menuOpen = false },
            onChannelClick = onChannelClick,
            onDownloadClick = onDownloadClick,
            onSavePlaylistClick = onSavePlaylistClick,
            onShareClick = onShareClick,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onBlockChannel = onBlockChannel,
            onCastToDesktop = onCastToDesktop,
            onQueueOnDesktop = onQueueOnDesktop
        )
    }
}

@Composable
fun YouTubeHorizontalVideoCard(
    video: VideoItem,
    tr: (String) -> String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    thumbWidth: Dp = 240.dp,
    onChannelClick: (() -> Unit)? = null,
    onDownloadClick: (() -> Unit)? = null,
    onSavePlaylistClick: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    onPlayNext: ((VideoItem) -> Unit)? = null,
    onAddToQueue: ((VideoItem) -> Unit)? = null,
    onBlockChannel: ((channelId: String, channelName: String) -> Unit)? = null,
    onCastToDesktop: ((VideoItem) -> Unit)? = null,
    onQueueOnDesktop: ((VideoItem) -> Unit)? = null,
    isDownloaded: Boolean = false,
    progressFraction: Float? = null,
    hideViewCounts: Boolean = false
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .width(thumbWidth)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = com.wfsproject.wetubestream.core.DataSaver.thumbnail(video.thumbnail),
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            val badge = when {
                video.isLive -> tr("mobile.live").uppercase()
                !video.durationText.isNullOrBlank() -> video.durationText
                else -> null
            }
            if (badge != null) {
                Surface(
                    color = if (video.isLive) YouTubeColors.LiveRed else Color(0xDE0F0F0F),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = if (video.isLive) "● $badge" else badge,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
            if (isDownloaded) {
                Surface(
                    color = Color(0xCC000000),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DownloadDone,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.padding(4.dp).size(12.dp)
                    )
                }
            }
            if (progressFraction != null && progressFraction > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x55FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(3.dp))
            val subStats = listOfNotNull(
                if (!hideViewCounts) video.viewsText?.takeIf { it.isNotBlank() } else null,
                video.publishedText?.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            if (subStats.isNotBlank()) {
                Text(
                    text = subStats,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (video.channelName.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (onChannelClick != null && !video.channelId.isNullOrBlank()) {
                        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onChannelClick)
                    } else Modifier
                ) {
                    ChannelAvatar(
                        name = video.channelName,
                        avatarUrl = video.channelAvatar,
                        size = 22.dp
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = video.channelName,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (onDownloadClick != null || onSavePlaylistClick != null || onShareClick != null ||
            onChannelClick != null || onPlayNext != null || onAddToQueue != null || onBlockChannel != null ||
            onCastToDesktop != null || onQueueOnDesktop != null
        ) {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = tr("common.more"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (menuOpen) {
        VideoActionBottomSheet(
            video = video,
            tr = tr,
            onDismiss = { menuOpen = false },
            onChannelClick = onChannelClick,
            onDownloadClick = onDownloadClick,
            onSavePlaylistClick = onSavePlaylistClick,
            onShareClick = onShareClick,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onBlockChannel = onBlockChannel,
            onCastToDesktop = onCastToDesktop,
            onQueueOnDesktop = onQueueOnDesktop
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoActionBottomSheet(
    video: VideoItem,
    tr: (String) -> String,
    onDismiss: () -> Unit,
    onChannelClick: (() -> Unit)?,
    onDownloadClick: (() -> Unit)?,
    onSavePlaylistClick: (() -> Unit)?,
    onShareClick: (() -> Unit)?,
    onPlayNext: ((VideoItem) -> Unit)?,
    onAddToQueue: ((VideoItem) -> Unit)?,
    onBlockChannel: ((channelId: String, channelName: String) -> Unit)?,
    onCastToDesktop: ((VideoItem) -> Unit)?,
    onQueueOnDesktop: ((VideoItem) -> Unit)?
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            if (onPlayNext != null) {
                SheetActionRow(
                    icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                    label = tr("mobile.play_next"),
                    onClick = {
                        onDismiss()
                        onPlayNext(video)
                    }
                )
            }
            if (onAddToQueue != null) {
                SheetActionRow(
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    label = tr("mobile.add_to_queue"),
                    onClick = {
                        onDismiss()
                        onAddToQueue(video)
                    }
                )
            }
            if (onCastToDesktop != null) {
                SheetActionRow(
                    icon = Icons.Default.Cast,
                    label = tr("mobile.cast_play_on_desktop"),
                    onClick = {
                        onDismiss()
                        onCastToDesktop(video)
                    }
                )
            }
            if (onQueueOnDesktop != null) {
                SheetActionRow(
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    label = tr("mobile.cast_queue_on_desktop"),
                    onClick = {
                        onDismiss()
                        onQueueOnDesktop(video)
                    }
                )
            }
            if (onSavePlaylistClick != null) {
                SheetActionRow(
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    label = tr("watch.save"),
                    onClick = {
                        onDismiss()
                        onSavePlaylistClick()
                    }
                )
            }
            if (onDownloadClick != null) {
                SheetActionRow(
                    icon = Icons.Default.Download,
                    label = tr("cards.download"),
                    onClick = {
                        onDismiss()
                        onDownloadClick()
                    }
                )
            }
            if (onChannelClick != null && !video.channelId.isNullOrBlank()) {
                SheetActionRow(
                    icon = Icons.Default.AccountCircle,
                    label = tr("mobile.go_to_channel"),
                    onClick = {
                        onDismiss()
                        onChannelClick()
                    }
                )
            }
            if (onBlockChannel != null && !video.channelId.isNullOrBlank()) {
                SheetActionRow(
                    icon = Icons.Default.Block,
                    label = tr("mobile.block_channel"),
                    onClick = {
                        onDismiss()
                        onBlockChannel(video.channelId, video.channelName)
                    }
                )
            }
            if (onShareClick != null) {
                SheetActionRow(
                    icon = Icons.Default.Share,
                    label = tr("watch.share"),
                    onClick = {
                        onDismiss()
                        onShareClick()
                    }
                )
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQualitySheet(
    video: VideoItem,
    defaultQuality: Int,
    tr: (String) -> String,
    onDismiss: () -> Unit,
    onStartDownload: (quality: Int, audioOnly: Boolean, audioFormat: String) -> Unit
) {
    var selectedQuality by remember { mutableIntStateOf(if (defaultQuality in listOf(1080, 720, 480, 360)) defaultQuality else 720) }
    var audioOnly by remember { mutableStateOf(false) }
    var audioFormat by remember { mutableStateOf("mp3") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = tr("cards.download"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = video.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(14.dp))

            val options = listOf(
                Triple(1080, "Full HD (1080p • MP4)", "mp4"),
                Triple(720, "HD (720p • MP4)", "mp4"),
                Triple(480, "Standard (480p • MP4)", "mp4"),
                Triple(360, "Data Saver (360p • MP4)", "mp4"),
                Triple(0, "${tr("player.audio_only")} (MP3)", "mp3"),
                Triple(0, "${tr("player.audio_only")} (M4A)", "m4a")
            )
            options.forEach { (q, title, fmt) ->
                val isAudio = fmt != "mp4"
                val isSelected = if (isAudio) {
                    audioOnly && audioFormat == fmt
                } else {
                    !audioOnly && selectedQuality == q
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            audioOnly = isAudio
                            if (isAudio) {
                                audioFormat = fmt
                            } else {
                                selectedQuality = q
                            }
                        }
                        .padding(vertical = 11.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )
                    if (isAudio) {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(tr("common.cancel"))
                }
                Button(
                    onClick = {
                        onDismiss()
                        onStartDownload(selectedQuality, audioOnly, if (audioOnly) audioFormat else "mp4")
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1.4f)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("cards.download"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveToPlaylistSheet(
    playlists: List<LocalPlaylistSummary>,
    tr: (String) -> String,
    onDismiss: () -> Unit,
    onSelectPlaylist: (LocalPlaylistSummary) -> Unit,
    onCreatePlaylist: (String) -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(tr("watch.save"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = { creating = !creating }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("lib.new_playlist"))
                }
            }
            if (creating) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text(tr("lib.new_playlist")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        val clean = newName.trim()
                        if (clean.isNotEmpty()) {
                            onCreatePlaylist(clean)
                            newName = ""
                            creating = false
                        }
                    }) {
                        Icon(Icons.Default.Check, contentDescription = null)
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            if (playlists.isEmpty()) {
                Text(
                    tr("lib.new_playlist"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                playlists.forEach { pl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPlaylist(pl) }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            pl.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Text("${pl.count}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
