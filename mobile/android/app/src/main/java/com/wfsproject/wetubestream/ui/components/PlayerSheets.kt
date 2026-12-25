@file:kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.wfsproject.wetubestream.ui.components

import com.wfsproject.wetubestream.ui.fx.trx
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.CaptionDto
import com.wfsproject.wetubestream.core.ChapterDto
import com.wfsproject.wetubestream.core.LiveChatMessageDto
import com.wfsproject.wetubestream.core.TranscriptCueDto
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.player.AudioEqMath
import com.wfsproject.wetubestream.player.AudioMixerState
import com.wfsproject.wetubestream.player.UserEqPresets
import com.wfsproject.wetubestream.player.PlayerController
import com.wfsproject.wetubestream.player.PlayerStats
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private fun fmtTimestamp(secs: Double): String {
    val s = secs.toLong().coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

internal fun fmtSrtTimestamp(secs: Double): String {
    val msTotal = (secs.coerceAtLeast(0.0) * 1000.0).roundToInt().toLong()
    val ms = msTotal % 1000L
    val secsTotal = msTotal / 1000L
    val h = secsTotal / 3600L
    val m = (secsTotal % 3600L) / 60L
    val sec = secsTotal % 60L
    return "%02d:%02d:%02d,%03d".format(h, m, sec, ms)
}

internal fun formatTranscriptExport(cues: List<TranscriptCueDto>, format: String): String {
    return when (format) {
        "srt" -> buildString {
            cues.forEachIndexed { idx, c ->
                val end = maxOf(c.end, c.start + 0.5)
                append(idx + 1).append('\n')
                append(fmtSrtTimestamp(c.start)).append(" --> ").append(fmtSrtTimestamp(end)).append('\n')
                append(c.text).append("\n\n")
            }
        }
        "md" -> cues.joinToString("\n") { "- **${fmtTimestamp(it.start)}** ${it.text}" }
        else -> cues.joinToString("\n") { "[${fmtTimestamp(it.start)}] ${it.text}" }
    }
}

@Composable
fun QueueBottomSheet(
    controller: PlayerController,
    tr: (String) -> String,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var queueNotice by remember { mutableStateOf<String?>(null) }
    var showSavePlaylistDialog by remember { mutableStateOf(false) }
    var savePlaylistName by remember { mutableStateOf("") }
    var savingPlaylist by remember { mutableStateOf(false) }
    val sheetMaxH = (LocalConfiguration.current.screenHeightDp * 0.55f).dp.coerceIn(220.dp, 420.dp)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text(
                    "${tr("mobile.queue")} (${controller.queue.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (controller.queue.isNotEmpty()) {
                    TextButton(onClick = { controller.clearQueue() }) {
                        Text(tr("mobile.clear_queue"), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (controller.queue.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (controller.queue.size > 1) {
                        AssistChip(
                            onClick = { controller.shuffleQueue() },
                            leadingIcon = { Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(tr("mobile.shuffle_queue"), fontSize = 12.sp) }
                        )
                        AssistChip(
                            onClick = { controller.reverseQueue() },
                            leadingIcon = { Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(tr("mobile.reverse_queue"), fontSize = 12.sp) }
                        )
                        AssistChip(
                            onClick = {
                                val removed = controller.deduplicateQueue()
                                queueNotice = if (removed > 0) "-$removed" else "0"
                            },
                            leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(tr("mobile.dedup_queue"), fontSize = 12.sp) }
                        )
                    }
                    AssistChip(
                        onClick = {
                            savePlaylistName = "${tr("mobile.queue")} (${controller.queue.size})"
                            showSavePlaylistDialog = true
                        },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(tr("mobile.save_queue_playlist"), fontSize = 12.sp) }
                    )
                }
                queueNotice?.let { note ->
                    Text(
                        text = note,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                    )
                }
            }
            HorizontalDivider()
            if (controller.queue.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        tr("mobile.queue_empty"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = sheetMaxH),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    itemsIndexed(controller.queue) { idx, item ->
                        val isCurrent = idx == controller.queueIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    controller.playQueueAt(idx)
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = item.thumbnail,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 96.dp, height = 54.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 13.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    item.channelName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { controller.moveQueueItem(idx, idx - 1) },
                                enabled = idx > 0,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = tr("mobile.queue") + " +", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { controller.moveQueueItem(idx, idx + 1) },
                                enabled = idx < controller.queue.lastIndex,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = tr("mobile.queue") + " -", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { controller.removeFromQueue(idx) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = tr("common.delete"), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    if (showSavePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { if (!savingPlaylist) showSavePlaylistDialog = false },
            title = { Text(tr("mobile.save_queue_playlist")) },
            text = {
                OutlinedTextField(
                    value = savePlaylistName,
                    onValueChange = { savePlaylistName = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = savePlaylistName.trim().isNotEmpty() && !savingPlaylist,
                    onClick = {
                        val cleanName = savePlaylistName.trim()
                        val snapshot = controller.queue.toList()
                        savingPlaylist = true
                        scope.launch {
                            WeTubeRepository.createPlaylist(cleanName).onSuccess { pl ->
                                for (v in snapshot) {
                                    WeTubeRepository.addToPlaylist(pl.id, v)
                                }
                                queueNotice = pl.name
                            }
                            savingPlaylist = false
                            showSavePlaylistDialog = false
                        }
                    }
                ) {
                    Text(tr("watch.save"))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !savingPlaylist,
                    onClick = { showSavePlaylistDialog = false }
                ) {
                    Text(tr("common.cancel"))
                }
            }
        )
    }
}

@Composable
fun SleepTimerSheet(
    controller: PlayerController,
    tr: (String) -> String,
    onDismiss: () -> Unit
) {
    val activeLabel = controller.sleepTimerLabel
    val sheetMaxH = (LocalConfiguration.current.screenHeightDp * 0.55f).dp.coerceIn(220.dp, 420.dp)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = sheetMaxH)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.NightsStay, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Text(
                    tr("mobile.sleep_timer"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                activeLabel?.let { lbl ->
                    Text(lbl, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            SleepRow(
                label = tr("common.off"),
                selected = activeLabel == null
            ) {
                controller.cancelSleepTimer()
                onDismiss()
            }
            listOf(10, 15, 20, 30, 45, 60).forEach { mins ->
                val txt = tr("mobile.sleep_minutes").replace("{n}", mins.toString())
                SleepRow(
                    label = if (txt == "mobile.sleep_minutes" || !txt.contains(mins.toString())) "$mins min" else txt,
                    selected = !controller.sleepEndOfVideo && controller.sleepRemainingSecs != null &&
                        ((controller.sleepRemainingSecs ?: 0) + 59) / 60 == mins
                ) {
                    controller.setSleepTimerMinutes(mins)
                    onDismiss()
                }
            }
            SleepRow(
                label = tr("mobile.sleep_end_of_video"),
                selected = controller.sleepEndOfVideo
            ) {
                controller.setSleepTimerEndOfVideo()
                onDismiss()
            }
        }
    }
}

@Composable
private fun SleepRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}

fun persistAudioMixerPatch(
    state: AudioMixerState,
    onPatchSettings: (JsonObjectBuilder.() -> Unit) -> Unit
) {
    val norm = state.normalized()
    onPatchSettings {
        put("audio_preset", norm.preset)
        put("audio_boost_mb", norm.boostMb)
        put("stable_volume", norm.stableVolume)
        put("eq_custom_bands", JsonArray(norm.bands.map { JsonPrimitive(it) }))
        put("eq_preamp_db", norm.preampDb)
        put("eq_bass_db", norm.bassDb)
        put("eq_treble_db", norm.trebleDb)
        put("eq_pitch_semitones", norm.pitchSemitones)
        put("eq_surround", norm.surround)
        put("eq_reverb", norm.reverb)
        put("karaoke_mode", norm.karaokeMode)
    }
}

private fun eqCurveLabelKey(curveId: String): String = AudioEqMath.curveLabelKey(curveId)

private fun formatSignedDb(value: Float, unit: String = ""): String {
    if (abs(value) < 0.05f) return "0$unit"
    val rounded = (value * 10f).roundToInt() / 10f
    return if (abs(rounded - rounded.roundToInt()) < 0.05f) {
        val i = rounded.roundToInt()
        if (i > 0) "+$i$unit" else "$i$unit"
    } else {
        if (rounded > 0f) "+${String.format(Locale.US, "%.1f", rounded)}$unit"
        else "${String.format(Locale.US, "%.1f", rounded)}$unit"
    }
}

@Composable
fun AudioFxSheet(
    controller: PlayerController,
    tr: (String) -> String,
    onPersistAudio: (AudioMixerState) -> Unit,
    onDismiss: () -> Unit
) {
    val state = controller.currentAudioMixerState()
    val presets = listOf(
        "flat" to tr("mobile.eq_flat"),
        "bass" to tr("mobile.eq_bass"),
        "voice" to tr("mobile.eq_voice"),
        "cinema" to tr("mobile.eq_cinema"),
        "night" to tr("mobile.eq_night"),
        "custom" to tr("mobile.eq_custom")
    )
    val cfg = LocalConfiguration.current
    val isTablet = cfg.screenWidthDp >= 600
    val sheetMaxH = (cfg.screenHeightDp * 0.86f).dp.coerceIn(320.dp, 760.dp)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptics = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary
    val surfaceHighColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val surfaceVariantColor = MaterialTheme.colorScheme.surfaceVariant
    val outlineVariantColor = MaterialTheme.colorScheme.outlineVariant
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariantColor = MaterialTheme.colorScheme.onSurfaceVariant
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = sheetMaxH)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = accent)
                Spacer(Modifier.width(10.dp))
                Text(
                    tr("mobile.audio_fx"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (state.isCustomActive()) {
                    TextButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val reset = state.copy(
                                preset = "custom",
                                bands = List(AudioEqMath.BAND_COUNT) { 0f },
                                preampDb = 0f,
                                bassDb = 0f,
                                trebleDb = 0f,
                                lowMidDb = 0f,
                                midDb = 0f,
                                presenceDb = 0f,
                                warmthDb = 0f,
                                clarityDb = 0f,
                                pitchSemitones = 0f,
                                surround = 0,
                                reverb = "none"
                            )
                            controller.applyAudioFx(reset)
                            onPersistAudio(reset)
                        }
                    ) {
                        Text(tr("mobile.eq_reset"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            HorizontalDivider()
            if (state.isCustomActive()) {
                val effectiveCurve = remember(state.bands, state.preset, state.bassDb, state.trebleDb, state.lowMidDb, state.midDb, state.presenceDb, state.warmthDb, state.clarityDb) {
                    AudioEqMath.effectiveBandGainsDb(state)
                }
                // Pinned compact live frequency response curve preview
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = surfaceHighColor,
                    border = BorderStroke(1.dp, outlineVariantColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        val w = size.width
                        val h = size.height
                        val midY = h * 0.5f

                        drawLine(
                            color = outlineVariantColor.copy(alpha = 0.6f),
                            start = Offset(0f, 0f),
                            end = Offset(w, 0f),
                            strokeWidth = 1.dp.toPx()
                        )
                        drawLine(
                            color = onSurfaceVariantColor.copy(alpha = 0.45f),
                            start = Offset(0f, midY),
                            end = Offset(w, midY),
                            strokeWidth = 1.dp.toPx()
                        )
                        drawLine(
                            color = outlineVariantColor.copy(alpha = 0.6f),
                            start = Offset(0f, h),
                            end = Offset(w, h),
                            strokeWidth = 1.dp.toPx()
                        )

                        val points = (0 until AudioEqMath.BAND_COUNT).map { idx ->
                            val x = w * (idx.toFloat() / (AudioEqMath.BAND_COUNT - 1).toFloat())
                            val g = effectiveCurve.getOrElse(idx) { 0f }.coerceIn(-12f, 12f)
                            val y = ((12f - g) / 24f) * h
                            Offset(x, y)
                        }
                        if (points.size >= 2) {
                            val strokePath = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                for (i in 0 until points.lastIndex) {
                                    val p0 = points[i]
                                    val p1 = points[i + 1]
                                    val cx = (p0.x + p1.x) * 0.5f
                                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(strokePath)
                                lineTo(points.last().x, midY)
                                lineTo(points.first().x, midY)
                                close()
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.04f))
                                )
                            )
                            drawPath(
                                path = strokePath,
                                color = accent,
                                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        points.forEach { pt ->
                            drawCircle(color = onSurfaceColor, radius = 3.2.dp.toPx(), center = pt)
                            drawCircle(color = accent, radius = 1.8.dp.toPx(), center = pt)
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    // Fade the top edge so content scrolling under the pinned graph is not cut off abruptly.
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val fade = 14.dp.toPx()
                        drawRect(
                            brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = fade),
                            size = androidx.compose.ui.geometry.Size(size.width, fade),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    }
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("mobile.stable_volume"), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        tr("mobile.stable_volume_desc"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.stableVolume,
                    onCheckedChange = { enabled ->
                        val next = state.copy(stableVolume = enabled)
                        controller.applyAudioFx(next)
                        onPersistAudio(next)
                    }
                )
            }
            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr("mobile.audio_boost"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "+${String.format(Locale.US, "%.1f", state.boostMb / 100f)} dB",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = state.boostMb.toFloat(),
                    onValueChange = { v ->
                        controller.applyAudioFx(state.copy(boostMb = v.roundToInt()))
                    },
                    onValueChangeFinished = {
                        onPersistAudio(controller.currentAudioMixerState())
                    },
                    valueRange = 0f..1000f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            Text(tr("mobile.eq_preset"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { (key, label) ->
                    val selected = state.preset == key
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val next = state.copy(preset = key)
                            controller.applyAudioFx(next)
                            onPersistAudio(next)
                        },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            // Genre curves: always visible, applied as the "custom" preset so the faders can fine-tune them.
            Text(tr("mobile.eq_curves"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            val activeCurveId = if (state.isCustomActive()) AudioEqMath.curveIdFor(state.bands) else null
            val curveById = remember { AudioEqMath.CURVE_PRESETS.toMap() }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AudioEqMath.CURVE_GROUPS.forEach { (groupKey, ids) ->
                    item(key = groupKey) {
                        Text(
                            tr(groupKey),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, end = 2.dp)
                        )
                    }
                    items(ids, key = { "curve_$it" }) { curveId ->
                        val curveVals = curveById[curveId] ?: return@items
                        FilterChip(
                            selected = activeCurveId == curveId && !state.hasToneAdjustments(),
                            onClick = {
                                val next = state.withoutTone().copy(preset = "custom", bands = curveVals)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            label = { Text(tr(eqCurveLabelKey(curveId)), fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }

            // User-saved presets: tap to load, X to delete, "Save current" stores bands + tone knobs.
            var userPresets by remember { mutableStateOf(controller.userEqPresets()) }
            var showSaveDialog by remember { mutableStateOf(false) }
            var saveName by remember { mutableStateOf("") }
            var saveError by remember { mutableStateOf<String?>(null) }
            Text(trx("mobile.eq_my_presets"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                item(key = "save_current") {
                    AssistChip(
                        onClick = {
                            saveName = ""
                            saveError = null
                            showSaveDialog = true
                        },
                        label = { Text(trx("mobile.eq_save_preset"), fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
                items(userPresets, key = { "user_${it.name.lowercase()}" }) { preset ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            val next = UserEqPresets.toState(preset, state)
                            controller.applyAudioFx(next)
                            onPersistAudio(next)
                        },
                        label = { Text(preset.name, fontSize = 12.sp) },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = trx("mobile.eq_preset_delete"),
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        userPresets = UserEqPresets.remove(userPresets, preset.name)
                                        controller.saveUserEqPresets(userPresets)
                                    }
                            )
                        }
                    )
                }
            }
            if (showSaveDialog) {
                AlertDialog(
                    onDismissRequest = { showSaveDialog = false },
                    title = { Text(trx("mobile.eq_save_preset_title")) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = saveName,
                                onValueChange = { saveName = it.take(UserEqPresets.MAX_NAME); saveError = null },
                                singleLine = true,
                                label = { Text(trx("mobile.eq_preset_name")) },
                                isError = saveError != null
                            )
                            Text(
                                saveError ?: trx("mobile.eq_preset_overwrite_hint"),
                                fontSize = 12.sp,
                                color = if (saveError != null) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = UserEqPresets.cleanName(saveName).isNotEmpty(),
                            onClick = {
                                val added = UserEqPresets.add(
                                    userPresets,
                                    UserEqPresets.fromState(saveName, controller.currentAudioMixerState())
                                )
                                if (added == null) {
                                    saveError = trx("mobile.eq_preset_full")
                                } else {
                                    userPresets = added
                                    controller.saveUserEqPresets(added)
                                    showSaveDialog = false
                                }
                            }
                        ) { Text(trx("mobile.eq_preset_save")) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showSaveDialog = false }) { Text(trx("mobile.eq_preset_cancel")) }
                    }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
            Text(tr("mobile.karaoke_mode"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                tr("mobile.karaoke_desc"),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val karaokeOptions = listOf(
                    "off" to tr("mobile.karaoke_off"),
                    "soft" to tr("mobile.karaoke_soft"),
                    "remove" to tr("mobile.karaoke_remove"),
                    "classic" to tr("mobile.karaoke_classic"),
                    "vocals" to tr("mobile.karaoke_vocals")
                )
                karaokeOptions.forEach { (modeKey, modeLabel) ->
                    FilterChip(
                        selected = state.karaokeMode == modeKey,
                        onClick = {
                            val next = state.copy(karaokeMode = modeKey)
                            controller.applyAudioFx(next)
                            onPersistAudio(next)
                        },
                        label = { Text(modeLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }
            if (state.karaokeMode != "off") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr("mobile.karaoke_strength"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "${(state.karaokeStrength * 100f).roundToInt()}%",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = state.karaokeStrength,
                    onValueChange = { v -> controller.applyAudioFx(state.copy(karaokeStrength = v)) },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            if (state.isCustomActive()) {
                HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                Text(
                    tr("mobile.eq_mixer_title"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                // 10-Band Vertical Mixer Faders
                Text(
                    tr("mobile.eq_bands_hint"),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = surfaceHighColor,
                    border = BorderStroke(1.dp, outlineVariantColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val useScroll = cfg.screenWidthDp < 340
                    val rowModifier = if (useScroll) {
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 12.dp)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                    }
                    val currentState by rememberUpdatedState(state)
                    val currentPersist by rememberUpdatedState(onPersistAudio)
                    Row(
                        modifier = rowModifier,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (idx in 0 until AudioEqMath.BAND_COUNT) {
                            val bandDb = state.bands.getOrElse(idx) { 0f }.coerceIn(-12f, 12f)
                            val colModifier = if (useScroll) {
                                Modifier.width(38.dp)
                            } else {
                                Modifier.weight(1f)
                            }
                            Column(
                                modifier = colModifier,
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val isActiveBand = abs(bandDb) >= 0.05f
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 28.dp)
                                        .padding(horizontal = 1.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isActiveBand) accent.copy(alpha = 0.14f)
                                            else surfaceVariantColor.copy(alpha = 0.65f)
                                        )
                                        .border(
                                            1.dp,
                                            if (isActiveBand) accent.copy(alpha = 0.45f)
                                            else outlineVariantColor.copy(alpha = 0.5f),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val updated = currentState.bands.toMutableList().also { it[idx] = 0f }
                                            val next = currentState.copy(preset = "custom", bands = updated)
                                            controller.applyAudioFx(next)
                                            currentPersist(next)
                                        }
                                        .padding(horizontal = 2.dp, vertical = 3.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = formatSignedDb(bandDb),
                                        fontSize = 9.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (isActiveBand) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isActiveBand) accent else onSurfaceVariantColor,
                                        maxLines = 1
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(146.dp)
                                        .pointerInput(idx, useScroll) {
                                            var lastTapUpMs = 0L
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                val touchSlop = viewConfiguration.touchSlop
                                                val downPos = down.position
                                                var started = false
                                                var moved = false
                                                var latest = currentState
                                                var lastDb = latest.bands.getOrElse(idx) { 0f }

                                                fun dbForY(y: Float): Float {
                                                    val pad = 12.dp.toPx()
                                                    val usable = (size.height.toFloat() - pad * 2f).coerceAtLeast(1f)
                                                    val frac = ((y - pad) / usable).coerceIn(0f, 1f)
                                                    val raw = 12f - frac * 24f
                                                    return ((raw * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                                }

                                                fun applyBandDb(db: Float) {
                                                    if (abs(db - lastDb) >= 0.05f || latest.preset != "custom") {
                                                        if (abs(db) < 0.05f && abs(lastDb) >= 0.05f) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                        val nextBands = latest.bands.toMutableList().also { it[idx] = db }
                                                        latest = latest.copy(preset = "custom", bands = nextBands)
                                                        controller.applyAudioFx(latest)
                                                        lastDb = db
                                                    }
                                                }

                                                if (!useScroll) {
                                                    down.consume()
                                                }
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                    if (!change.pressed) {
                                                        val now = System.currentTimeMillis()
                                                        if (!moved) {
                                                            if (now - lastTapUpMs <= 280L) {
                                                                lastTapUpMs = 0L
                                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                val resetBands = currentState.bands.toMutableList().also { it[idx] = 0f }
                                                                val resetState = currentState.copy(preset = "custom", bands = resetBands)
                                                                controller.applyAudioFx(resetState)
                                                                currentPersist(resetState)
                                                            } else {
                                                                lastTapUpMs = now
                                                                val tapDb = dbForY(change.position.y)
                                                                val tapBands = currentState.bands.toMutableList().also { it[idx] = tapDb }
                                                                val tapState = currentState.copy(preset = "custom", bands = tapBands)
                                                                if (abs(tapDb) < 0.05f) {
                                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                }
                                                                controller.applyAudioFx(tapState)
                                                                currentPersist(tapState)
                                                            }
                                                            change.consume()
                                                        } else {
                                                            change.consume()
                                                            currentPersist(latest)
                                                        }
                                                        break
                                                    }
                                                    val dx = change.position.x - downPos.x
                                                    val dy = change.position.y - downPos.y
                                                    if (!started) {
                                                        if (useScroll && change.isConsumed) break
                                                        if (useScroll && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.2f) {
                                                            break
                                                        }
                                                        if (abs(dy) > touchSlop || (!useScroll && abs(dx) > touchSlop)) {
                                                            started = true
                                                            moved = true
                                                            lastTapUpMs = 0L
                                                            latest = currentState
                                                            lastDb = latest.bands.getOrElse(idx) { 0f }
                                                            change.consume()
                                                            applyBandDb(dbForY(change.position.y))
                                                        }
                                                    } else if (change.positionChanged()) {
                                                        change.consume()
                                                        moved = true
                                                        applyBandDb(dbForY(change.position.y))
                                                    }
                                                }
                                            }
                                        }
                                ) {
                                    Canvas(modifier = Modifier.matchParentSize()) {
                                        val pad = 12.dp.toPx()
                                        val usable = (size.height - pad * 2f).coerceAtLeast(1f)
                                        val cx = size.width * 0.5f
                                        val centerY = pad + usable * 0.5f
                                        val thumbY = pad + ((12f - bandDb) / 24f) * usable

                                        drawLine(
                                            color = outlineVariantColor,
                                            start = Offset(cx - 7.dp.toPx(), centerY),
                                            end = Offset(cx + 7.dp.toPx(), centerY),
                                            strokeWidth = 1.dp.toPx()
                                        )
                                        drawRoundRect(
                                            color = surfaceVariantColor,
                                            topLeft = Offset(cx - 2.5.dp.toPx(), pad),
                                            size = Size(5.dp.toPx(), usable),
                                            cornerRadius = CornerRadius(3.dp.toPx())
                                        )
                                        val barTop = minOf(centerY, thumbY)
                                        val barHeight = abs(thumbY - centerY).coerceAtLeast(2.dp.toPx())
                                        drawRoundRect(
                                            color = accent,
                                            topLeft = Offset(cx - 2.5.dp.toPx(), barTop),
                                            size = Size(5.dp.toPx(), barHeight),
                                            cornerRadius = CornerRadius(3.dp.toPx())
                                        )
                                        drawCircle(
                                            color = accent.copy(alpha = 0.25f),
                                            radius = 10.dp.toPx(),
                                            center = Offset(cx, thumbY)
                                        )
                                        drawCircle(
                                            color = accent,
                                            radius = 6.5.dp.toPx(),
                                            center = Offset(cx, thumbY)
                                        )
                                        drawCircle(
                                            color = onPrimaryColor,
                                            radius = 2.8.dp.toPx(),
                                            center = Offset(cx, thumbY)
                                        )
                                    }
                                }
                                Text(
                                    text = AudioEqMath.BAND_LABELS[idx],
                                    fontSize = 10.sp,
                                    color = onSurfaceVariantColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Tone & Studio FX Sliders (2-column on Tablet, single column on Phone)
                val knobPairs: @Composable (@Composable () -> Unit, @Composable () -> Unit) -> Unit =
                    { first, second ->
                        if (isTablet) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Box(modifier = Modifier.weight(1f)) { first() }
                                Box(modifier = Modifier.weight(1f)) { second() }
                            }
                        } else {
                            first()
                            second()
                        }
                    }

                knobPairs(
                    {
                        MixerSliderControl(
                            title = tr("mobile.eq_preamp"),
                            valueText = formatSignedDb(state.preampDb, " dB"),
                            value = state.preampDb,
                            range = -12f..12f,
                            highlighted = abs(state.preampDb) >= 0.05f,
                            onReset = {
                                val next = state.copy(preset = "custom", preampDb = 0f)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                controller.applyAudioFx(state.copy(preset = "custom", preampDb = snapped))
                            },
                            onValueChangeFinished = {
                                onPersistAudio(controller.currentAudioMixerState())
                            }
                        )
                    },
                    {
                        MixerSliderControl(
                            title = tr("mobile.eq_pitch"),
                            valueText = formatSignedDb(state.pitchSemitones, " st"),
                            value = state.pitchSemitones,
                            range = -12f..12f,
                            highlighted = abs(state.pitchSemitones) >= 0.05f,
                            onReset = {
                                val next = state.copy(preset = "custom", pitchSemitones = 0f)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                controller.applyAudioFx(state.copy(preset = "custom", pitchSemitones = snapped))
                            },
                            onValueChangeFinished = {
                                onPersistAudio(controller.currentAudioMixerState())
                            }
                        )
                    }
                )

                knobPairs(
                    {
                        MixerSliderControl(
                            title = tr("mobile.eq_bass_knob"),
                            valueText = formatSignedDb(state.bassDb, " dB"),
                            value = state.bassDb,
                            range = -12f..12f,
                            highlighted = abs(state.bassDb) >= 0.05f,
                            onReset = {
                                val next = state.copy(preset = "custom", bassDb = 0f)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                controller.applyAudioFx(state.copy(preset = "custom", bassDb = snapped))
                            },
                            onValueChangeFinished = {
                                onPersistAudio(controller.currentAudioMixerState())
                            }
                        )
                    },
                    {
                        MixerSliderControl(
                            title = tr("mobile.eq_treble_knob"),
                            valueText = formatSignedDb(state.trebleDb, " dB"),
                            value = state.trebleDb,
                            range = -12f..12f,
                            highlighted = abs(state.trebleDb) >= 0.05f,
                            onReset = {
                                val next = state.copy(preset = "custom", trebleDb = 0f)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                controller.applyAudioFx(state.copy(preset = "custom", trebleDb = snapped))
                            },
                            onValueChangeFinished = {
                                onPersistAudio(controller.currentAudioMixerState())
                            }
                        )
                    }
                )

                knobPairs(
                    {
                        MixerSliderControl(
                            title = trx("mobile.eq_lowmid_knob"),
                            valueText = formatSignedDb(state.lowMidDb, " dB"),
                            value = state.lowMidDb,
                            range = -12f..12f,
                            highlighted = abs(state.lowMidDb) >= 0.05f,
                            onReset = {
                                val next = state.copy(preset = "custom", lowMidDb = 0f)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                controller.applyAudioFx(state.copy(preset = "custom", lowMidDb = snapped))
                            },
                            onValueChangeFinished = {
                                onPersistAudio(controller.currentAudioMixerState())
                            }
                        )
                    },
                    {
                        MixerSliderControl(
                            title = trx("mobile.eq_mid_knob"),
                            valueText = formatSignedDb(state.midDb, " dB"),
                            value = state.midDb,
                            range = -12f..12f,
                            highlighted = abs(state.midDb) >= 0.05f,
                            onReset = {
                                val next = state.copy(preset = "custom", midDb = 0f)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                controller.applyAudioFx(state.copy(preset = "custom", midDb = snapped))
                            },
                            onValueChangeFinished = {
                                onPersistAudio(controller.currentAudioMixerState())
                            }
                        )
                    }
                )

                knobPairs(
                    {
                        MixerSliderControl(
                            title = trx("mobile.eq_presence_knob"),
                            valueText = formatSignedDb(state.presenceDb, " dB"),
                            value = state.presenceDb,
                            range = -12f..12f,
                            highlighted = abs(state.presenceDb) >= 0.05f,
                            onReset = {
                                val next = state.copy(preset = "custom", presenceDb = 0f)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                controller.applyAudioFx(state.copy(preset = "custom", presenceDb = snapped))
                            },
                            onValueChangeFinished = {
                                onPersistAudio(controller.currentAudioMixerState())
                            }
                        )
                    },
                    {
                        MixerSliderControl(
                            title = trx("mobile.eq_warmth_knob"),
                            valueText = formatSignedDb(state.warmthDb, " dB"),
                            value = state.warmthDb,
                            range = -12f..12f,
                            highlighted = abs(state.warmthDb) >= 0.05f,
                            onReset = {
                                val next = state.copy(preset = "custom", warmthDb = 0f)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                controller.applyAudioFx(state.copy(preset = "custom", warmthDb = snapped))
                            },
                            onValueChangeFinished = {
                                onPersistAudio(controller.currentAudioMixerState())
                            }
                        )
                    }
                )

                knobPairs(
                    {
                        MixerSliderControl(
                            title = trx("mobile.eq_clarity_knob"),
                            valueText = formatSignedDb(state.clarityDb, " dB"),
                            value = state.clarityDb,
                            range = -12f..12f,
                            highlighted = abs(state.clarityDb) >= 0.05f,
                            onReset = {
                                val next = state.copy(preset = "custom", clarityDb = 0f)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            onValueChange = { v ->
                                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                                controller.applyAudioFx(state.copy(preset = "custom", clarityDb = snapped))
                            },
                            onValueChangeFinished = {
                                onPersistAudio(controller.currentAudioMixerState())
                            }
                        )
                    },
                    { Spacer(Modifier.height(0.dp)) }
                )

                MixerSliderControl(
                    title = tr("mobile.eq_surround"),
                    valueText = "${state.surround}%",
                    value = state.surround.toFloat(),
                    range = 0f..100f,
                    highlighted = state.surround > 0,
                    onReset = {
                        val next = state.copy(preset = "custom", surround = 0)
                        controller.applyAudioFx(next)
                        onPersistAudio(next)
                    },
                    onValueChange = { v ->
                        controller.applyAudioFx(state.copy(preset = "custom", surround = v.roundToInt().coerceIn(0, 100)))
                    },
                    onValueChangeFinished = {
                        onPersistAudio(controller.currentAudioMixerState())
                    }
                )

                Text(tr("mobile.eq_reverb"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AudioMixerState.VALID_REVERBS.forEach { mode ->
                        val key = when (mode) {
                            "studio" -> "mobile.eq_reverb_studio"
                            "room" -> "mobile.eq_reverb_room"
                            "hall" -> "mobile.eq_reverb_hall"
                            "stadium" -> "mobile.eq_reverb_stadium"
                            else -> "mobile.eq_reverb_none"
                        }
                        FilterChip(
                            selected = state.reverb == mode,
                            onClick = {
                                val next = state.copy(preset = "custom", reverb = mode)
                                controller.applyAudioFx(next)
                                onPersistAudio(next)
                            },
                            label = { Text(tr(key), fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun MixerSliderControl(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    highlighted: Boolean,
    onReset: () -> Unit,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary
    val inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
    val notchColor = MaterialTheme.colorScheme.outlineVariant
    val isBipolar = range.start < 0f && range.endInclusive > 0f

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (highlighted) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                border = BorderStroke(
                    1.dp,
                    if (highlighted) accent.copy(alpha = 0.5f) else notchColor
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onReset()
                    }
            ) {
                Text(
                    text = valueText,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (highlighted) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        if (isBipolar) {
            Slider(
                value = value,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                valueRange = range,
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = inactiveTrackColor
                ),
                track = { sliderState ->
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    ) {
                        val minV = sliderState.valueRange.start
                        val maxV = sliderState.valueRange.endInclusive
                        val span = (maxV - minV).coerceAtLeast(0.001f)
                        val zeroFrac = ((-minV) / span).coerceIn(0f, 1f)
                        val valFrac = ((sliderState.value - minV) / span).coerceIn(0f, 1f)
                        val zeroX = size.width * zeroFrac
                        val thumbX = size.width * valFrac

                        drawRoundRect(
                            color = inactiveTrackColor,
                            topLeft = Offset.Zero,
                            size = Size(size.width, size.height),
                            cornerRadius = CornerRadius(size.height * 0.5f)
                        )
                        val activeLeft = minOf(zeroX, thumbX)
                        val activeW = abs(thumbX - zeroX)
                        if (activeW > 0.5f) {
                            drawRoundRect(
                                color = accent,
                                topLeft = Offset(activeLeft, 0f),
                                size = Size(activeW, size.height),
                                cornerRadius = CornerRadius(size.height * 0.5f)
                            )
                        }
                        drawLine(
                            color = notchColor,
                            start = Offset(zeroX, -2.dp.toPx()),
                            end = Offset(zeroX, size.height + 2.dp.toPx()),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                }
            )
        } else {
            Slider(
                value = value,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                valueRange = range,
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = inactiveTrackColor
                )
            )
        }
    }
}

@Composable
fun TranscriptSheet(
    captions: List<CaptionDto>,
    currentPosSecs: Double,
    tr: (String) -> String,
    onSeek: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        TranscriptContent(
            captions = captions,
            currentPosSecs = currentPosSecs,
            tr = tr,
            onSeek = onSeek,
            fillHeight = false,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        )
    }
}

@Composable
fun TranscriptContent(
    captions: List<CaptionDto>,
    currentPosSecs: Double,
    tr: (String) -> String,
    onSeek: (Double) -> Unit,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedTrackIdx by remember(captions) {
        mutableIntStateOf(captions.indexOfFirst { !it.auto }.coerceAtLeast(0))
    }
    var cues by remember(captions) { mutableStateOf<List<TranscriptCueDto>>(emptyList()) }
    var loading by remember(captions) { mutableStateOf(false) }
    var errorMsg by remember(captions) { mutableStateOf<String?>(null) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var search by remember(captions) { mutableStateOf("") }
    var autoFollow by remember { mutableStateOf(true) }
    var exportFormat by remember { mutableStateOf("txt") }
    var copied by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val activeTrack = captions.getOrNull(selectedTrackIdx)

    LaunchedEffect(activeTrack?.url, retryNonce) {
        val url = activeTrack?.url ?: return@LaunchedEffect
        cues = emptyList()
        errorMsg = null
        loading = true
        if (url.startsWith("file://")) {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val path = android.net.Uri.parse(url).path.orEmpty()
                    val file = if (path.isNotBlank()) java.io.File(path) else null
                    if (file == null || !file.exists()) error("Local captions file missing")
                    com.wfsproject.wetubestream.core.YouTubeUrlHelpers.parseSimpleVtt(file.readText())
                }
            }
            res.fold(
                onSuccess = { cues = it },
                onFailure = { e -> errorMsg = e.message ?: "Failed to load transcript" }
            )
        } else {
            WeTubeRepository.getTranscript(url).fold(
                onSuccess = { cues = it },
                onFailure = { e -> errorMsg = e.message ?: "Failed to load transcript" }
            )
        }
        loading = false
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val filtered = remember(cues, search) {
        val q = search.trim()
        if (q.isEmpty()) cues else cues.filter { it.text.contains(q, ignoreCase = true) }
    }

    val activeIdx = remember(filtered, currentPosSecs, search) {
        if (search.isNotBlank()) -1 else filtered.indexOfFirst {
            currentPosSecs >= it.start && currentPosSecs <= it.end + 0.5
        }
    }

    LaunchedEffect(activeIdx, autoFollow) {
        if (autoFollow && activeIdx >= 0 && filtered.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(activeIdx) }
        }
    }

    Column(modifier = modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Subtitles, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text(
                    tr("mobile.transcript"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { autoFollow = !autoFollow }) {
                    Icon(
                        Icons.Default.Sync,
                        contentDescription = "Auto-scroll",
                        tint = if (autoFollow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (cues.isNotEmpty()) {
                    IconButton(onClick = {
                        val exported = formatTranscriptExport(cues, exportFormat)
                        clipboard.setText(AnnotatedString(exported))
                        copied = true
                    }) {
                        Icon(
                            if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = tr("common.copy"),
                            tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = {
                        val exported = formatTranscriptExport(cues, exportFormat)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, exported)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(shareIntent, tr("watch.share")))
                        }
                    }) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = tr("watch.share"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (cues.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                ) {
                    listOf("txt" to "TXT", "srt" to "SRT", "md" to "MD").forEach { (fmt, lbl) ->
                        FilterChip(
                            selected = exportFormat == fmt,
                            onClick = { exportFormat = fmt },
                            label = { Text(lbl, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
            if (captions.size > 1) {
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(captions) { idx, cap ->
                        val chipLabel = if (cap.auto && !cap.name.contains("auto", ignoreCase = true)) {
                            "${cap.name} (Auto)"
                        } else {
                            cap.name
                        }
                        FilterChip(
                            selected = idx == selectedTrackIdx,
                            onClick = { selectedTrackIdx = idx },
                            label = { Text(chipLabel, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(tr("mobile.search_transcript")) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            when {
                captions.isEmpty() -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    Text(tr("mobile.no_transcript"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                loading -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                errorMsg != null -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        TextButton(onClick = { retryNonce++ }) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("common.retry"))
                        }
                    }
                }
                filtered.isEmpty() -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    Text(tr("mobile.no_transcript"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = if (fillHeight) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(filtered) { idx, cue ->
                        val isNow = idx == activeIdx || (currentPosSecs >= cue.start && currentPosSecs <= cue.end + 0.5)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isNow) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent
                                )
                                .clickable { onSeek(cue.start) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                fmtTimestamp(cue.start),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                modifier = Modifier.width(56.dp)
                            )
                            Text(
                                cue.text,
                                fontSize = 13.sp,
                                fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
    }
}

@Composable
fun LiveChatSheet(
    liveChatToken: String,
    tr: (String) -> String,
    channelId: String = "",
    videoId: String = "",
    signedIn: Boolean = false,
    liveChatAllToken: String? = null,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var useAllChat by remember(liveChatToken, liveChatAllToken) { mutableStateOf(false) }
    val activeInitialToken = if (useAllChat && !liveChatAllToken.isNullOrBlank()) {
        liveChatAllToken
    } else {
        liveChatToken
    }
    var messages by remember(activeInitialToken) { mutableStateOf<List<LiveChatMessageDto>>(emptyList()) }
    var error by remember(activeInitialToken) { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val nudgePoll = remember { Channel<Unit>(Channel.CONFLATED) }
    val nearBottom by remember {
        derivedStateOf {
            val total = messages.size
            if (total == 0) true
            else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 4
            }
        }
    }

    var retrySeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeInitialToken, retrySeq) {
        error = null
        var currentToken: String? = activeInitialToken
        var failCount = 0
        val backoffs = longArrayOf(4000L, 8000L, 15000L)
        while (!currentToken.isNullOrBlank()) {
            var nextWait = 4000L
            WeTubeRepository.getLiveChat(currentToken).fold(
                onSuccess = { batch ->
                    failCount = 0
                    error = null
                    if (batch.messages.isNotEmpty()) {
                        val existing = messages.map { it.id }.toHashSet()
                        val added = batch.messages.filter { it.id !in existing }
                        messages = (messages + added).takeLast(180)
                    }
                    currentToken = batch.next
                    nextWait = batch.timeoutMs.coerceIn(2500L, 12000L)
                },
                onFailure = { e ->
                    failCount++
                    if (failCount >= 3) {
                        error = e.message ?: "Live chat error"
                        currentToken = null
                    } else {
                        nextWait = backoffs[(failCount - 1).coerceIn(0, backoffs.lastIndex)]
                    }
                }
            )
            if (!currentToken.isNullOrBlank()) {
                withTimeoutOrNull(nextWait) { nudgePoll.receive() }
            }
        }
    }

    LaunchedEffect(messages.lastOrNull()?.id) {
        if (messages.isNotEmpty() && nearBottom) {
            runCatching { listState.animateScrollToItem(messages.lastIndex) }
        }
    }

    val sendChat: () -> Unit = send@{
        val text = draft.trim()
        if (text.isEmpty() || sending) return@send
        scope.launch {
            sending = true
            sendError = null
            WeTubeRepository.authSendLiveChat(channelId, videoId, text).fold(
                onSuccess = {
                    draft = ""
                    nudgePoll.trySend(Unit)
                },
                onFailure = { e ->
                    sendError = e.message ?: "Failed to send message"
                }
            )
            sending = false
        }
    }
    val sheetMaxH = (LocalConfiguration.current.screenHeightDp * 0.55f).dp.coerceIn(220.dp, 420.dp)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    tr("mobile.live_chat"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (!liveChatAllToken.isNullOrBlank()) {
                    FilterChip(
                        selected = !useAllChat,
                        onClick = { useAllChat = false },
                        label = { Text(tr("mobile.top_chat"), fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                    FilterChip(
                        selected = useAllChat,
                        onClick = { useAllChat = true },
                        label = { Text(tr("mobile.live_chat_all"), fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
                Surface(color = YouTubeColors.LiveRed, shape = RoundedCornerShape(4.dp)) {
                    Text(
                        tr("mobile.live"),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            HorizontalDivider()
            if (messages.isEmpty() && error == null) {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (messages.isEmpty() && error != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = error ?: "Live chat unavailable",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = { retrySeq++ }) {
                        Text(tr("common.retry"))
                    }
                }
            } else {
                error?.let { errMsg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { retrySeq++ }) {
                            Text(tr("common.retry"))
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().heightIn(max = sheetMaxH)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(messages, key = { idx, m -> "lc_${m.id.ifBlank { m.author }}_$idx" }) { _, m ->
                            val bg = if (!m.paid.isNullOrBlank()) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                Color.Transparent
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(bg)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                ChannelAvatar(name = m.author, avatarUrl = m.authorPhoto, size = 24.dp)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            m.author,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = when (m.role) {
                                                "owner" -> MaterialTheme.colorScheme.primary
                                                "moderator" -> Color(0xFF3EA6FF)
                                                "member" -> Color(0xFF2BA640)
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                        m.paid?.takeIf { it.isNotBlank() }?.let { amount ->
                                            Spacer(Modifier.width(6.dp))
                                            Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(4.dp)) {
                                                Text(
                                                    amount,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(m.text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                    if (!nearBottom && messages.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(999.dp),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                                .clickable {
                                    scope.launch {
                                        runCatching { listState.animateScrollToItem(messages.lastIndex) }
                                    }
                                }
                        ) {
                            Text(
                                text = tr("mobile.jump_to_latest"),
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
            if (signedIn && channelId.isNotBlank() && videoId.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                sendError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text(tr("mobile.send_chat_placeholder"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendChat() }),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        enabled = !sending && draft.isNotBlank(),
                        onClick = sendChat
                    ) {
                        if (sending) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = tr("mobile.send_chat_placeholder"),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChaptersBottomSheet(
    chapters: List<ChapterDto>,
    currentPosSecs: Long,
    tr: (String) -> String,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val activeIdx = remember(chapters, currentPosSecs) {
        chapters.indexOfLast { it.startSecs.toLong() <= currentPosSecs }.coerceAtLeast(0)
    }
    val chListState = rememberLazyListState()
    val chMaxH = (LocalConfiguration.current.screenHeightDp * 0.55f).dp.coerceIn(220.dp, 380.dp)
    LaunchedEffect(Unit) {
        if (chapters.isNotEmpty()) {
            runCatching { chListState.scrollToItem(activeIdx) }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    tr("watch.chapters"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${chapters.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider()
            LazyColumn(
                state = chListState,
                modifier = Modifier.fillMaxWidth().heightIn(max = chMaxH),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(chapters, key = { idx, c -> "ch_${idx}_${c.startSecs}" }) { idx, ch ->
                    val isCurrent = idx == activeIdx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else Color.Transparent
                            )
                            .clickable {
                                onSeekTo(ch.startSecs.toLong().coerceAtLeast(0L))
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = fmtTimestamp(ch.startSecs),
                                color = if (isCurrent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = ch.title,
                            fontSize = 14.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlaybackSpeedSheet(
    controller: PlayerController,
    tr: (String) -> String,
    onDismiss: () -> Unit
) {
    val presets = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
    val speedLabel = if (kotlin.math.abs(controller.speed - controller.speed.toInt()) < 0.005f) {
        "${controller.speed.toInt()}.0x"
    } else {
        String.format(Locale.US, "%.2f", controller.speed).trimEnd('0').trimEnd('.') + "x"
    }
    val hasChannel = !controller.activeBundle?.channelId.isNullOrBlank()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    tr("player.speed"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = speedLabel,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Slider(
                value = controller.speed.coerceIn(0.25f, 4.0f),
                onValueChange = { raw ->
                    val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(0.25f, 4.0f)
                    controller.previewPlaybackSpeed(snapped)
                },
                onValueChangeFinished = { controller.commitPlaybackSpeed() },
                valueRange = 0.25f..4.0f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                )
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    val selected = kotlin.math.abs(controller.speed - preset) < 0.01f
                    FilterChip(
                        selected = selected,
                        onClick = { controller.setPlaybackSpeed(preset) },
                        label = { Text("${preset}x") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }
            if (hasChannel) {
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Repeat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = tr("mobile.remember_channel_speed"),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = controller.hasChannelSpeedOverride,
                        onCheckedChange = { checked -> controller.setChannelSpeedOverride(checked) }
                    )
                }
            }
        }
    }
}

@Composable
fun StatsForNerdsOverlay(
    stats: PlayerStats,
    tr: (String) -> String,
    modifier: Modifier = Modifier,
    onClose: () -> Unit
) {
    Surface(
        color = Color(0xCC0D0D10),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.padding(8.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr("mobile.stats_for_nerds"),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = tr("common.cancel"),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            val lines = listOf(
                "Video ID: ${stats.videoId}",
                "Source: ${stats.streamSource}",
                "Res: ${stats.resolution} @ ${stats.fps} (${if (stats.isAbrAuto) "ABR" else "Fixed"})",
                "Video: ${stats.videoCodec}",
                "Audio: ${stats.audioCodec}",
                "Bitrate: ${stats.bitrateKbps} kbps | Speed: ${stats.speed}x",
                "Buffer: ${"%.1f".format(stats.bufferSecs)}s"
            )
            lines.forEach { line ->
                Text(
                    line,
                    color = Color(0xFFE0E0E0),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
