@file:kotlin.OptIn(ExperimentalMaterial3Api::class)

package com.wfsproject.wetubestream.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.VideoItem
import com.wfsproject.wetubestream.remote.DiscoveredDesktop
import com.wfsproject.wetubestream.remote.RemoteController
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlin.math.roundToInt

private fun fmtSec(secs: Double): String {
    val s = secs.toLong().coerceAtLeast(0L)
    val h = s / 3600L
    val m = (s % 3600L) / 60L
    val r = s % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
}

@Composable
fun CastConnectSheet(
    remoteController: RemoteController,
    currentPhoneVideo: VideoItem?,
    currentPhonePosSecs: Double,
    tr: (String) -> String,
    onCastPhoneVideo: (VideoItem, Double) -> Unit,
    onOpenRemoteControls: () -> Unit,
    onDismiss: () -> Unit
) {
    var manualHost by remember {
        mutableStateOf(
            if (remoteController.savedHost.isNotBlank()) "${remoteController.savedHost}:${remoteController.savedPort}" else ""
        )
    }
    var selectedTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var pinDraft by remember { mutableStateOf(remoteController.savedPin) }
    var pairUriDraft by remember { mutableStateOf("") }
    var connecting by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        remoteController.scanLanDevices()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (remoteController.isConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                    contentDescription = null,
                    tint = if (remoteController.isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    tr("mobile.cast_remote"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { remoteController.scanLanDevices() }) {
                    if (remoteController.isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = tr("subs.refresh"))
                    }
                }
            }
            HorizontalDivider()

            val connected = remoteController.connectedDevice
            if (connected != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Computer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${tr("mobile.cast_connected")} ${connected.name}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("${connected.host}:${connected.port}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenRemoteControls()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(tr("mobile.cast_remote"), maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { remoteController.disconnect() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(tr("mobile.cast_disconnect"), maxLines = 1)
                            }
                        }
                        if (currentPhoneVideo != null) {
                            OutlinedButton(
                                onClick = {
                                    onCastPhoneVideo(currentPhoneVideo, currentPhonePosSecs)
                                    onDismiss()
                                    onOpenRemoteControls()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${tr("mobile.cast_play_on_desktop")}: ${currentPhoneVideo.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            if (remoteController.isScanning && remoteController.discoveredDevices.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    Text(tr("mobile.cast_scanning"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            remoteController.discoveredDevices.forEach { dev: DiscoveredDesktop ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            remoteController.clearError()
                            if (dev.pinRequired) {
                                selectedTarget = dev.host to dev.port
                            } else {
                                connecting = true
                                remoteController.pairAndConnect(dev.host, dev.port, "") { ok, _ ->
                                    connecting = false
                                    if (ok) {
                                        onDismiss()
                                        onOpenRemoteControls()
                                    }
                                }
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Computer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                "${dev.host}:${dev.port}${if (dev.pinRequired) " • PIN" else ""}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(tr("mobile.cast_connect"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            selectedTarget?.let { (host, port) ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("$host:$port • ${tr("mobile.cast_pin")}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = pinDraft,
                                onValueChange = { if (it.length <= 6) pinDraft = it },
                                placeholder = { Text("123456") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                enabled = !connecting && pinDraft.isNotBlank(),
                                onClick = {
                                    connecting = true
                                    remoteController.pairAndConnect(host, port, pinDraft) { ok, _ ->
                                        connecting = false
                                        if (ok) {
                                            selectedTarget = null
                                            onDismiss()
                                            onOpenRemoteControls()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Text(tr("mobile.cast_connect"))
                            }
                        }
                    }
                }
            }

            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = manualHost,
                    onValueChange = { manualHost = it },
                    placeholder = { Text(tr("mobile.cast_manual_ip"), fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    enabled = manualHost.isNotBlank() && !connecting,
                    onClick = {
                        remoteController.clearError()
                        val clean = manualHost.trim()
                            .removePrefix("http://")
                            .removePrefix("https://")
                            .substringBefore('/')
                        val colonIdx = clean.lastIndexOf(':')
                        val (h, p) = if (colonIdx > 0 && clean.indexOf(']') < colonIdx) {
                            clean.substring(0, colonIdx).trim().trim('[', ']') to
                                (clean.substring(colonIdx + 1).toIntOrNull() ?: 38422).coerceIn(1, 65535)
                        } else {
                            clean.trim('[', ']') to 38422
                        }
                        connecting = true
                        remoteController.probeHostInfo(h, p) { info ->
                            when {
                                info == null -> {
                                    if (remoteController.lastError.isNullOrBlank()) {
                                        remoteController.pairAndConnect(h, p, "") { ok, _ ->
                                            connecting = false
                                            if (ok) {
                                                onDismiss()
                                                onOpenRemoteControls()
                                            }
                                        }
                                    } else {
                                        connecting = false
                                    }
                                }
                                !info.pinRequired -> {
                                    remoteController.pairAndConnect(h, p, "") { ok, _ ->
                                        connecting = false
                                        if (ok) {
                                            onDismiss()
                                            onOpenRemoteControls()
                                        }
                                    }
                                }
                                else -> {
                                    connecting = false
                                    selectedTarget = h to p
                                }
                            }
                        }
                    }
                ) {
                    Text(tr("common.ok"))
                }
            }

            remoteController.lastError?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            HorizontalDivider()
            FilledTonalButton(
                onClick = { showQrScanner = true },
                enabled = !connecting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("mobile.scan_qr"), fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = pairUriDraft,
                    onValueChange = { pairUriDraft = it },
                    placeholder = { Text("wetube://pair?host=...&port=...&pin=...", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    enabled = pairUriDraft.isNotBlank() && !connecting,
                    onClick = {
                        remoteController.clearError()
                        connecting = true
                        remoteController.pairFromUri(pairUriDraft) { ok, _ ->
                            connecting = false
                            if (ok) {
                                pairUriDraft = ""
                                onDismiss()
                                onOpenRemoteControls()
                            }
                        }
                    }
                ) {
                    Text(tr("mobile.qr_pair"), fontSize = 12.sp)
                }
            }
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            tr = tr,
            onQrDetected = { rawUri ->
                showQrScanner = false
                pairUriDraft = rawUri
                remoteController.clearError()
                connecting = true
                remoteController.pairFromUri(rawUri) { ok, _ ->
                    connecting = false
                    if (ok) {
                        pairUriDraft = ""
                        onDismiss()
                        onOpenRemoteControls()
                    }
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }
}

@Composable
fun DesktopRemoteControlSheet(
    remoteController: RemoteController,
    currentPhoneVideo: VideoItem?,
    currentPhonePosSecs: Double,
    tr: (String) -> String,
    onCastPhoneVideo: (VideoItem, Double) -> Unit,
    onDismiss: () -> Unit
) {
    val state = remoteController.desktopState
    val dev = remoteController.connectedDevice
    var searchDraft by remember { mutableStateOf("") }
    var seekDraft by remember(state?.videoId) { mutableFloatStateOf(-1f) }
    var volDraft by remember { mutableFloatStateOf(-1f) }
    val accent = MaterialTheme.colorScheme.primary
    val desktopQueue = state?.queue.orEmpty()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CastConnected, contentDescription = null, tint = accent)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            dev?.name ?: state?.deviceName ?: tr("mobile.cast_remote"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${dev?.host ?: ""}:${dev?.port ?: 38422}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = {
                        remoteController.disconnect()
                        onDismiss()
                    }) {
                        Text(tr("mobile.cast_disconnect"), color = accent)
                    }
                }
            }
            item { HorizontalDivider() }
            remoteController.lastError?.let { err ->
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            item {
                if (state != null && !state.videoId.isNullOrBlank()) {
                    val dur = state.durationSecs.coerceAtLeast(1.0)
                    val cur = if (seekDraft >= 0f) seekDraft.toDouble() else state.timeSecs.coerceIn(0.0, dur)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = state.thumbnail,
                                contentDescription = state.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(state.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(state.channelName, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                Text(
                                    listOfNotNull(
                                        if (state.audioOnly) tr("player.audio_only") else null,
                                        if (state.activeHeight > 0) "${state.activeHeight}p" else null,
                                        "${state.speed}x"
                                    ).joinToString(" • "),
                                    fontSize = 11.sp,
                                    color = accent
                                )
                            }
                        }
                        Slider(
                            value = cur.toFloat(),
                            onValueChange = { seekDraft = it },
                            onValueChangeFinished = {
                                if (seekDraft >= 0f) remoteController.seekTo(seekDraft.toDouble())
                                seekDraft = -1f
                            },
                            valueRange = 0f..dur.toFloat(),
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(fmtSec(cur), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(fmtSec(dur), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    Text(
                        "Nothing playing on Desktop yet",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            }

            if (currentPhoneVideo != null && currentPhoneVideo.id != state?.videoId) {
                item {
                    OutlinedButton(
                        onClick = { onCastPhoneVideo(currentPhoneVideo, currentPhonePosSecs) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${tr("mobile.cast_play_on_desktop")}: ${currentPhoneVideo.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            item {
                // Transport bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { remoteController.seekBy(-10.0) }) {
                        Icon(Icons.Default.Replay10, contentDescription = "-10s")
                    }
                    IconButton(onClick = { remoteController.prev() }) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = tr("mobile.previous"), modifier = Modifier.size(28.dp))
                    }
                    Surface(
                        color = accent,
                        shape = CircleShape,
                        modifier = Modifier.size(54.dp).clip(CircleShape).clickable { remoteController.togglePause() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (state?.isPlaying == true) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = tr("mobile.play_pause"),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    IconButton(onClick = { remoteController.next() }) {
                        Icon(Icons.Default.SkipNext, contentDescription = tr("mobile.next"), modifier = Modifier.size(28.dp))
                    }
                    IconButton(onClick = { remoteController.seekBy(10.0) }) {
                        Icon(Icons.Default.Forward10, contentDescription = "+10s")
                    }
                }
            }

            item {
                // Volume Slider
                val shownVol = if (volDraft >= 0f) volDraft else (state?.volume?.toFloat() ?: 80f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { remoteController.toggleMute() }) {
                        Icon(
                            if (state?.muted == true) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Mute"
                        )
                    }
                    Slider(
                        value = shownVol.coerceIn(0f, 150f),
                        onValueChange = { volDraft = it },
                        onValueChangeFinished = {
                            if (volDraft >= 0f) remoteController.setVolume(volDraft.toDouble())
                            volDraft = -1f
                        },
                        valueRange = 0f..150f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                    )
                    Text("${shownVol.roundToInt()}%", fontSize = 12.sp, modifier = Modifier.width(42.dp))
                }
            }

            item {
                // Quick actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val speeds = listOf(0.5, 1.0, 1.25, 1.5, 2.0)
                    val nextSpeed = speeds[(speeds.indexOfFirst { kotlin.math.abs(it - (state?.speed ?: 1.0)) < 0.05 } + 1) % speeds.size]
                    OutlinedButton(
                        onClick = { remoteController.setSpeed(nextSpeed) },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("${state?.speed ?: 1.0}x", fontSize = 11.sp, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { remoteController.toggleLoop() },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.Repeat,
                            contentDescription = "Loop",
                            tint = if (state?.loopVideo == true) accent else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = { remoteController.toggleAudioOnly() },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.Headphones,
                            contentDescription = tr("player.audio_only"),
                            tint = if (state?.audioOnly == true) accent else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = { remoteController.toggleFullscreen() },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Fullscreen, contentDescription = tr("mobile.fullscreen"), modifier = Modifier.size(16.dp))
                    }
                }
            }

            item {
                // Search on Desktop
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchDraft,
                        onValueChange = { searchDraft = it },
                        placeholder = { Text(tr("mobile.desktop_search"), fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        if (searchDraft.isNotBlank()) {
                            remoteController.sendSearch(searchDraft)
                            searchDraft = ""
                        }
                    }) {
                        Icon(Icons.Default.Search, contentDescription = tr("mobile.desktop_search"), tint = accent)
                    }
                }
            }

            if (desktopQueue.isNotEmpty()) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${tr("mobile.queue")} (${desktopQueue.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { remoteController.clearQueue() }) {
                            Text(tr("mobile.clear_queue"), color = accent, fontSize = 12.sp)
                        }
                    }
                }
                itemsIndexed(desktopQueue, key = { idx, q -> "${idx}_${q.id}" }) { idx, q ->
                    val isCur = state?.queuePos == idx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isCur) accent.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { remoteController.playQueueIndex(idx) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = q.thumbnail,
                            contentDescription = q.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 64.dp, height = 36.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                q.title,
                                fontSize = 12.sp,
                                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCur) accent else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(q.channelName, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        IconButton(onClick = { remoteController.removeQueueIndex(idx) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = tr("common.delete"), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
