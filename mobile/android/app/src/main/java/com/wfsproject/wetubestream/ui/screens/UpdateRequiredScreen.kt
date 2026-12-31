package com.wfsproject.wetubestream.ui.screens

import com.wfsproject.wetubestream.ui.fx.trx
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wfsproject.wetubestream.core.AndroidReleaseInfo
import com.wfsproject.wetubestream.core.AndroidUpdateStatus
import com.wfsproject.wetubestream.core.AppUpdater
import com.wfsproject.wetubestream.core.UpdateFormat
import com.wfsproject.wetubestream.core.UpdateGate
import com.wfsproject.wetubestream.ui.ReleaseNotesContent

enum class UpdatePanelMode { DownloadOnly, Full }

/**
 * Download state shared by the update dialog, Settings > About and the forced-update screen.
 * [UpdatePanelMode.DownloadOnly] only draws while a download is running; [UpdatePanelMode.Full]
 * also draws ready/failed states with their own action buttons.
 */
@Composable
fun UpdateDownloadPanel(
    updater: AppUpdater,
    tr: (String) -> String,
    modifier: Modifier = Modifier,
    mode: UpdatePanelMode = UpdatePanelMode.DownloadOnly
) {
    val st = updater.status
    val downloading = st as? AndroidUpdateStatus.Downloading
    val view = LocalView.current
    DisposableEffect(downloading != null) {
        if (downloading != null) view.keepScreenOn = true
        onDispose { if (downloading != null) view.keepScreenOn = false }
    }
    when {
        downloading != null -> DownloadingCard(downloading, updater, tr, modifier)
        mode == UpdatePanelMode.Full && st is AndroidUpdateStatus.ReadyToInstall -> {
            StateCard(modifier) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    Text(trx("mobile.upd_state_ready"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Button(
                    onClick = { updater.retryPendingInstall() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) { Text(tr("mobile.install"), fontSize = 16.sp) }
            }
        }
        mode == UpdatePanelMode.Full && st is AndroidUpdateStatus.Error && st.release != null -> {
            val rel = st.release
            StateCard(modifier, container = MaterialTheme.colorScheme.errorContainer) {
                Text(
                    trx("mobile.upd_state_failed"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(st.message, fontSize = 13.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                Button(
                    onClick = { updater.downloadAndInstall(rel) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) { Text(tr("common.retry"), fontSize = 16.sp) }
            }
        }
    }
}

@Composable
private fun StateCard(
    modifier: Modifier,
    container: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceVariant,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Surface(color = container, shape = RoundedCornerShape(18.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun DownloadingCard(
    st: AndroidUpdateStatus.Downloading,
    updater: AppUpdater,
    tr: (String) -> String,
    modifier: Modifier
) {
    val d = st.detail
    val determinate = st.progress >= 0f
    val pct = (st.progress * 100f).toInt().coerceIn(0, 100)
    val label = when {
        d.verifying -> trx("mobile.upd_state_verifying")
        !determinate && d.doneBytes == 0L -> trx("mobile.upd_state_preparing")
        else -> trx("mobile.upd_state_downloading")
    }
    StateCard(modifier) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (determinate) {
            Text(
                "$pct%",
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            LinearProgressIndicator(
                progress = { st.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant
            )
        }
        val sizeText = if (d.totalBytes > 0L) {
            "${UpdateFormat.bytes(d.doneBytes)} / ${UpdateFormat.bytes(d.totalBytes)}"
        } else if (d.doneBytes > 0L) {
            UpdateFormat.bytes(d.doneBytes)
        } else {
            ""
        }
        val eta = if (d.verifying) "" else UpdateFormat.eta(d.totalBytes - d.doneBytes, d.speedBps)
        val line = listOf(
            sizeText,
            if (d.verifying) "" else UpdateFormat.speed(d.speedBps),
            if (eta.isNotEmpty()) "$eta ${trx("mobile.upd_left")}" else ""
        ).filter { it.isNotEmpty() }.joinToString(" • ")
        if (line.isNotEmpty()) {
            Text(line, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(
            enabled = !d.verifying,
            onClick = { updater.cancelDownload() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text(tr("common.cancel")) }
    }
}

/** Blocks the whole app until the user installs the newer release. Back leaves to the launcher. */
@Composable
fun UpdateRequiredScreen(
    release: AndroidReleaseInfo,
    updater: AppUpdater,
    installedVersion: String,
    tr: (String) -> String
) {
    val context = LocalContext.current
    BackHandler { (context as? Activity)?.moveTaskToBack(true) }
    val st = updater.status
    val busy = st is AndroidUpdateStatus.Downloading
    val ready = st is AndroidUpdateStatus.ReadyToInstall
    val failed = st is AndroidUpdateStatus.Error && st.release != null
    val days = remember(release.publishedAtMs) {
        UpdateGate.daysSince(release.publishedAtMs, System.currentTimeMillis())
    }
    // Material Surface blocks pointer input behind it, so nothing underneath is reachable.
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(18.dp)
            ) {
                Icon(
                    Icons.Default.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(44.dp)
                )
            }
            Text(
                trx("mobile.upd_required_title"),
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                "v${AppUpdater.stripReleasePrefix(installedVersion)}  →  ${release.tag}" +
                    (release.asset?.abiLabel?.let { "  ($it)" } ?: ""),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                trx("mobile.upd_required_body"),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp
            )
            if (days != null) {
                Text(
                    "${trx("mobile.upd_released")} $days ${trx("mobile.upd_days_ago")}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            UpdateDownloadPanel(updater, tr, mode = UpdatePanelMode.Full)

            if (!busy && !ready && !failed) {
                if (release.asset != null) {
                    Button(
                        onClick = { updater.downloadAndInstall(release) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    ) { Text(tr("mobile.update_now"), fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                } else {
                    Text(
                        trx("mobile.upd_no_apk"),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!busy) {
                if (updater.gateChecking) {
                    Text(trx("mobile.upd_checking"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    OutlinedButton(
                        onClick = { updater.silentCheck(force = true) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) { Text(tr("common.retry")) }
                }
                updater.gateError?.let {
                    Text(
                        trx("mobile.upd_offline_hint"),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedButton(
                    onClick = { updater.openReleasesPage() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text(tr("mobile.releases_page")) }
            }

            if (release.notes.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    trx("mobile.upd_notes"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Box(Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                    ReleaseNotesContent(release.notes)
                }
            }
        }
    }
}
