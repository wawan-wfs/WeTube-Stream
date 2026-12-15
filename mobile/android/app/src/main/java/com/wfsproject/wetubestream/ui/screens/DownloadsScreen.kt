package com.wfsproject.wetubestream.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.downloads.DownloadItem
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.downloads.DownloadStatus
import com.wfsproject.wetubestream.ui.LocalBottomOverlayPadding
import com.wfsproject.wetubestream.ui.LocalTabletUiConfig
import com.wfsproject.wetubestream.ui.components.YouTubeCategoryChip
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import java.io.File

@Composable
fun DownloadsScreen(
    downloadManager: DownloadManager,
    tr: (String) -> String,
    onPlayOffline: (DownloadItem) -> Unit,
    onPlayOfflineQueue: (items: List<DownloadItem>, startIndex: Int, shuffle: Boolean) -> Unit = { items, i, _ ->
        items.getOrNull(i)?.let(onPlayOffline)
    },
    onOpenMusicGallery: () -> Unit = {},
    onNotify: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var filter by rememberSaveable { mutableIntStateOf(0) } // 0=All, 1=Video, 2=Audio
    var pendingDelete by remember { mutableStateOf<DownloadItem?>(null) }
    var permTick by remember { mutableIntStateOf(0) }

    val mediaPermissions = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    val hasFullMediaAccess = remember(permTick, context) {
        mediaPermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }
    val hasPartialVisualAccess = remember(permTick, context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            !hasFullMediaAccess &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ) == PackageManager.PERMISSION_GRANTED
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permTick++
        downloadManager.rescanPublicMedia()
    }

    val allItems = downloadManager.items
    val filtered = remember(allItems, filter) {
        when (filter) {
            1 -> allItems.filter { !it.audioOnly }
            2 -> allItems.filter { it.audioOnly }
            else -> allItems
        }
    }
    val completedFiltered = remember(filtered) {
        filtered.filter { it.status == DownloadStatus.COMPLETED }
    }
    val completedCount = allItems.count { it.status == DownloadStatus.COMPLETED }
    val totalBytes = downloadManager.totalStorageBytes()

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.DownloadForOffline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("nav.downloads"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "$completedCount • ${DownloadManager.formatBytes(totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (completedFiltered.isNotEmpty()) {
                    Button(
                        onClick = { onPlayOfflineQueue(completedFiltered, 0, false) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("mobile.play_all_offline"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(
                    onClick = {
                        downloadManager.rescanPublicMedia()
                        onNotify("Rescanned saved media")
                    }
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = tr("subs.refresh"))
                }
            }
        }

        if (!hasFullMediaAccess) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (hasPartialVisualAccess) {
                            "Partial media access granted. Allow all media to rediscover saved videos & music."
                        } else {
                            "Grant media access to discover downloads already saved on this device."
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { permLauncher.launch(mediaPermissions) }) {
                        Text(tr("common.allow"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            val chips = listOf(0 to tr("subs.all"), 1 to tr("mobile.videos"), 2 to tr("player.audio_only"))
            items(chips, key = { it.first }) { (idx, label) ->
                YouTubeCategoryChip(
                    label = label,
                    selected = filter == idx,
                    onClick = { filter = idx }
                )
            }
        }

        // Local Music Gallery card
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenMusicGallery)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.LibraryMusic,
                            contentDescription = tr("mobile.music_gallery"),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("mobile.music_gallery"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        tr("mobile.music_gallery_desc"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val listBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp) + navBarBottom
        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 32.dp, end = 32.dp, top = 32.dp, bottom = listBottomPad),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.DownloadForOffline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        tr("mobile.no_downloads"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr("mobile.no_downloads_hint"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val tabletCfg = LocalTabletUiConfig.current
                val cfg = LocalConfiguration.current
                val isTablet = TabletUiPrefs.resolveIsTablet(cfg.screenWidthDp, cfg.screenHeightDp, tabletCfg)
                val cols = if (tabletCfg.layoutMode == "phone") {
                    1
                } else {
                    TabletUiPrefs.resolveFeedColumns(maxWidth.value.toInt(), isTablet, tabletCfg).coerceAtMost(3)
                }
                if (cols > 1) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(cols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = listBottomPad, start = 12.dp, end = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        gridItems(filtered, key = { it.id }) { item ->
                            DownloadRowCard(
                                item = item,
                                tr = tr,
                                onPlay = {
                                    if (item.status == DownloadStatus.COMPLETED) {
                                        onPlayOffline(item)
                                    }
                                },
                                onPause = { downloadManager.pauseDownload(item.id) },
                                onResume = { downloadManager.resumeDownload(item.id) },
                                onCancel = { downloadManager.cancelDownload(item.id) },
                                onRetry = { downloadManager.retryDownload(item.id) },
                                onDelete = { pendingDelete = item }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = listBottomPad, start = 12.dp, end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            DownloadRowCard(
                                item = item,
                                tr = tr,
                                onPlay = {
                                    if (item.status == DownloadStatus.COMPLETED) {
                                        onPlayOffline(item)
                                    }
                                },
                                onPause = { downloadManager.pauseDownload(item.id) },
                                onResume = { downloadManager.resumeDownload(item.id) },
                                onCancel = { downloadManager.cancelDownload(item.id) },
                                onRetry = { downloadManager.retryDownload(item.id) },
                                onDelete = { pendingDelete = item }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        var deleteLocalFile by remember(target.id) { mutableStateOf(false) }
        val hasPublicFile = !target.publicUri.isNullOrBlank() || target.localPlayPath.startsWith("content://")
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(tr("common.delete")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${target.title}\n\n${tr("mobile.delete_download_confirm")}")
                    if (hasPublicFile) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { deleteLocalFile = !deleteLocalFile }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(
                                checked = deleteLocalFile,
                                onCheckedChange = { deleteLocalFile = it }
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tr("mobile.delete_local_file"),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        downloadManager.deleteDownload(target.id, deleteDeviceFile = deleteLocalFile)
                        onNotify(
                            if (deleteLocalFile) {
                                "${target.title} deleted from device"
                            } else {
                                "${target.title} removed from list"
                            }
                        )
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(tr("common.delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(tr("common.cancel"))
                }
            }
        )
    }
}

@Composable
private fun DownloadRowCard(
    item: DownloadItem,
    tr: (String) -> String,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val thumbModel: Any = remember(item.localThumbPath, item.thumbnail) {
        val f = item.localThumbPath?.let { File(it) }
        if (f != null && f.exists()) f else item.thumbnail
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = item.status == DownloadStatus.COMPLETED, onClick = onPlay)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 148.dp, height = 84.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = thumbModel,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                color = Color(0xCC000000),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    if (item.audioOnly) {
                        Icon(Icons.Default.Headphones, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        text = item.qualityLabel,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.channelName,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(5.dp))
            when (item.status) {
                DownloadStatus.QUEUED -> {
                    Text(
                        text = "Queued • ${DownloadManager.formatBytes(item.downloadedBytes)}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().height(3.dp)
                    )
                }
                DownloadStatus.DOWNLOADING -> {
                    val pct = (item.progress * 100).toInt()
                    val segText = if (item.totalSegments > 0) " (${item.downloadedSegments}/${item.totalSegments})" else ""
                    Text(
                        text = "${tr("mobile.downloading")} $pct%$segText • ${DownloadManager.formatBytes(item.downloadedBytes)}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    if (item.progress > 0f) {
                        LinearProgressIndicator(
                            progress = { item.progress.coerceIn(0f, 1f) },
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().height(3.dp)
                        )
                    } else {
                        LinearProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().height(3.dp)
                        )
                    }
                }
                DownloadStatus.PAUSED -> {
                    val pct = (item.progress * 100).toInt()
                    val reasonSuffix = item.errorMessage?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                    Text(
                        text = "${tr("mobile.paused")} $pct% • ${DownloadManager.formatBytes(item.downloadedBytes)}$reasonSuffix",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { item.progress.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().height(3.dp)
                    )
                }
                DownloadStatus.COMPLETED -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.DownloadDone,
                            contentDescription = null,
                            tint = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF2BA640) else Color(0xFF1E7E34),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${tr("mobile.offline_ready")} • ${DownloadManager.formatBytes(item.downloadedBytes)}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    item.publicDisplayPath?.takeIf { it.isNotBlank() }?.let { pubPath ->
                        Text(
                            text = pubPath,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                    Text(
                        text = item.errorMessage ?: tr("common.retry"),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when (item.status) {
                DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> {
                    IconButton(onClick = onPause, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Pause, contentDescription = tr("mobile.pause"), modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(20.dp))
                    }
                }
                DownloadStatus.PAUSED -> {
                    IconButton(onClick = onResume, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.PlayArrow, contentDescription = tr("mobile.resume"), modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(20.dp))
                    }
                }
                DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                    IconButton(onClick = onRetry, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = tr("common.retry"), modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = tr("common.delete"), modifier = Modifier.size(20.dp))
                    }
                }
                DownloadStatus.COMPLETED -> {
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = tr("common.delete"), modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
