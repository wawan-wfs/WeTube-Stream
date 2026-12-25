package com.wfsproject.wetubestream.ui.screens

import com.wfsproject.wetubestream.ui.fx.trx
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wfsproject.wetubestream.core.WatchStats
import com.wfsproject.wetubestream.core.WatchStatsMath
import com.wfsproject.wetubestream.core.WatchSummary
import com.wfsproject.wetubestream.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TICK_MS = 5_000L

/** Adds playing time to the weekly stats. Skips incognito and local-music playback. */
@Composable
fun WatchStatsRecorder(controller: PlayerController, incognito: Boolean) {
    val ctx = LocalContext.current.applicationContext
    LaunchedEffect(controller, incognito) {
        if (incognito) return@LaunchedEffect
        while (true) {
            delay(TICK_MS)
            val b = controller.activeBundle ?: continue
            if (!controller.isPlaying || controller.isLocalMusicMode) continue
            val id = b.channelId.ifBlank { b.video.channelId.orEmpty() }
            val name = b.channelName.ifBlank { b.video.channelName }
            withContext(Dispatchers.Default) { WatchStats.record(ctx, id, name, TICK_MS) }
        }
    }
}

@android.annotation.SuppressLint("ProduceStateDoesNotAssignValue")
@Composable
fun RewindCard(tr: (String) -> String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var recording by remember { mutableStateOf(WatchStats.isEnabled(ctx)) }
    val summary by produceState<WatchSummary?>(initialValue = null, refresh) {
        value = withContext(Dispatchers.IO) { WatchStats.summary(ctx) }
    }
    val s = summary
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(trx("mobile.rewind_title"), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (s == null || s.weekMs <= 0L) {
                Text(
                    tr(if (recording) "mobile.rewind_empty" else "mobile.rewind_paused"),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(WatchStatsMath.formatDuration(s.weekMs), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        trx("mobile.rewind_hours"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                if (s.streak > 1) {
                    Spacer(Modifier.height(2.dp))
                    Text("${s.streak} ${trx("mobile.rewind_streak")}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
                DayBars(s.perDayMs)
                if (s.top.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(trx("mobile.rewind_top"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    s.top.forEach { (_, name, ms) ->
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(WatchStatsMath.formatDuration(ms), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(trx("mobile.rewind_record"), fontSize = 13.sp)
                    Text(trx("mobile.rewind_record_sub"), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = recording, onCheckedChange = {
                    recording = it
                    WatchStats.setEnabled(ctx, it)
                })
            }
            TextButton(onClick = {
                WatchStats.clear(ctx)
                refresh++
            }) { Text(trx("mobile.rewind_clear")) }
        }
    }
}

@Composable
private fun DayBars(perDay: List<Long>) {
    val max = (perDay.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val fmt = remember { SimpleDateFormat("EEEEE", Locale.getDefault()) }
    val now = remember { System.currentTimeMillis() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        perDay.forEachIndexed { i, ms ->
            val isToday = i == perDay.lastIndex
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height((6 + 44 * (ms.toFloat() / max)).dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isToday) 1f else if (ms > 0) 0.55f else 0.18f))
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    fmt.format(Date(now - (perDay.lastIndex - i) * 86_400_000L)),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
