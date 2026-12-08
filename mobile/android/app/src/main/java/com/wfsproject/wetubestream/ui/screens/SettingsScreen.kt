package com.wfsproject.wetubestream.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wfsproject.wetubestream.core.AndroidUpdateStatus
import com.wfsproject.wetubestream.core.AppSettings
import com.wfsproject.wetubestream.core.AppUpdater
import com.wfsproject.wetubestream.core.DbStatsDto
import com.wfsproject.wetubestream.core.LanguageOption
import com.wfsproject.wetubestream.core.LocaleOptionDto
import com.wfsproject.wetubestream.core.LocaleOptionsPayload
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.ui.components.WeTubeLogoMark
import com.wfsproject.wetubestream.ui.components.YouTubeCategoryChip
import com.wfsproject.wetubestream.ui.theme.AccentPresets
import com.wfsproject.wetubestream.ui.theme.YouTubeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@kotlin.OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    languages: List<LanguageOption>,
    downloadManager: DownloadManager,
    appUpdater: AppUpdater,
    tr: (String) -> String,
    onBack: (() -> Unit)? = null,
    onPatchSettings: (JsonObjectBuilder.() -> Unit) -> Unit,
    onSettingsUpdated: (AppSettings) -> Unit = {},
    onSwitchLanguage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLangDialog by remember { mutableStateOf(false) }
    var localeOptions by remember { mutableStateOf(LocaleOptionsPayload()) }
    var localePickerMode by remember { mutableStateOf<String?>(null) } // "region" | "content_language"
    var localeSearch by remember { mutableStateOf("") }
    var keywordDraft by remember { mutableStateOf("") }
    var dbStats by remember { mutableStateOf(DbStatsDto()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        WeTubeRepository.getLocaleOptions().onSuccess { localeOptions = it }
        WeTubeRepository.getDbStats().onSuccess { dbStats = it }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                WeTubeRepository.exportBackupJson().fold(
                    onSuccess = { jsonText ->
                        val wrote = withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openOutputStream(uri)?.use { out ->
                                    out.write(jsonText.toByteArray(Charsets.UTF_8))
                                }
                            }.isSuccess
                        }
                        statusMessage = if (wrote) "Backup exported (${jsonText.length} bytes)" else "Failed to write backup file"
                    },
                    onFailure = { e -> statusMessage = e.message ?: "Export failed" }
                )
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    statusMessage = "Could not read selected file"
                } else {
                    WeTubeRepository.importBackupText(text).fold(
                        onSuccess = { rep ->
                            statusMessage = "Imported: ${rep.subscriptions} subs, ${rep.history} history, ${rep.playlists} playlists"
                            WeTubeRepository.getDbStats().onSuccess { dbStats = it }
                            WeTubeRepository.getSettings().onSuccess { onSettingsUpdated(it) }
                        },
                        onFailure = { e -> statusMessage = e.message ?: "Import failed" }
                    )
                }
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            if (onBack != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        tr("nav.settings"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                HorizontalDivider()
            }

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                item {
                    Text(tr("sec.general"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }

                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().clickable { showLangDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(tr("set.ui_lang"), fontWeight = FontWeight.SemiBold)
                                Text(tr("set.ui_lang_desc"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(onClick = { showLangDialog = true }) {
                                val name = languages.firstOrNull { it.code == settings.uiLanguage }?.name ?: settings.uiLanguage
                                Text(name)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                localeSearch = ""
                                localePickerMode = "region"
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("${tr("set.region")}: ${settings.region}")
                        }
                        OutlinedButton(
                            onClick = {
                                localeSearch = ""
                                localePickerMode = "content_language"
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("${tr("set.content_lang")}: ${settings.contentLanguage}")
                        }
                    }
                }

                item {
                    Column {
                        Text(tr("set.theme"), fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("dark" to tr("theme.dark"), "light" to tr("theme.light"), "system" to tr("theme.system")).forEach { (key, label) ->
                                YouTubeCategoryChip(
                                    label = label,
                                    selected = settings.theme == key,
                                    onClick = { onPatchSettings { put("theme", key) } }
                                )
                            }
                        }
                    }
                }

                item {
                    ToggleSettingRow(tr("theme.oled"), settings.oledBlack) { v ->
                        onPatchSettings { put("oled_black", v) }
                    }
                    ToggleSettingRow(tr("theme.high_contrast"), settings.highContrast) { v ->
                        onPatchSettings { put("high_contrast", v) }
                    }
                }

                item {
                    Column {
                        Text(tr("set.accent"), fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AccentPresets.forEach { (hex, _) ->
                                val active = settings.accent == hex
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color((0xFF000000L or hex).toInt()))
                                        .then(
                                            if (active) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
                                            else Modifier
                                        )
                                        .clickable { onPatchSettings { put("accent", hex) } }
                                )
                            }
                        }
                    }
                }

                item { HorizontalDivider() }

                item {
                    Text(tr("sec.player"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            0 to tr("player.quality_auto"),
                            2160 to "4K",
                            1440 to "1440p",
                            1080 to "1080p",
                            720 to "720p",
                            480 to "480p",
                            360 to "360p",
                            240 to "240p",
                            144 to "144p"
                        ).forEach { (q, lbl) ->
                            YouTubeCategoryChip(
                                label = lbl,
                                selected = settings.defaultQuality == q,
                                onClick = { onPatchSettings { put("default_quality", q) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    ToggleSettingRow(tr("mobile.bg_play"), settings.backgroundPlay) { v ->
                        onPatchSettings { put("background_play", v) }
                    }
                    ToggleSettingRow(tr("mobile.resume_playback"), settings.resumePlayback) { v ->
                        onPatchSettings { put("resume_playback", v) }
                    }
                    ToggleSettingRow(tr("mobile.ipv4_only"), settings.ipv4Only) { v ->
                        onPatchSettings { put("ipv4_only", v) }
                    }
                    ToggleSettingRow(tr("mobile.remember_channel_speed"), settings.rememberSpeedPerChannel) { v ->
                        onPatchSettings { put("remember_speed_per_channel", v) }
                    }
                    ToggleSettingRow(tr("mobile.jump_ahead"), settings.jumpAhead) { v ->
                        onPatchSettings { put("jump_ahead", v) }
                    }
                    ToggleSettingRow(tr("mobile.show_storyboard"), settings.showStoryboard) { v ->
                        onPatchSettings { put("show_storyboard", v) }
                    }
                    ToggleSettingRow(tr("mobile.heatmap"), settings.showHeatmap) { v ->
                        onPatchSettings { put("show_heatmap", v) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr("mobile.default_speed"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0).forEach { spd ->
                            YouTubeCategoryChip(
                                label = "${spd}x",
                                selected = kotlin.math.abs(settings.defaultSpeed - spd) < 0.05,
                                onClick = { onPatchSettings { put("default_speed", spd) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr("mobile.seek_step"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(5.0 to "5s", 10.0 to "10s", 15.0 to "15s", 30.0 to "30s").forEach { (sec, lbl) ->
                            YouTubeCategoryChip(
                                label = lbl,
                                selected = kotlin.math.abs(settings.seekStep - sec) < 0.5,
                                onClick = { onPatchSettings { put("seek_step", sec) } }
                            )
                        }
                    }
                }

                item { HorizontalDivider() }

                item {
                    Text(tr("mobile.caption_styling"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    ToggleSettingRow(tr("player.captions"), settings.captionsEnabled) { v ->
                        onPatchSettings { put("captions_enabled", v) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("${tr("mobile.caption_size")}: ${settings.captionSize}%", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(75, 100, 125, 150, 200).forEach { sz ->
                            YouTubeCategoryChip(
                                label = "${sz}%",
                                selected = settings.captionSize == sz,
                                onClick = { onPatchSettings { put("caption_size", sz) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono").forEach { (key, lbl) ->
                            YouTubeCategoryChip(
                                label = lbl,
                                selected = settings.captionFont == key,
                                onClick = { onPatchSettings { put("caption_font", key) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0xFFFFFFL, 0xFFE066L, 0x80F0FFL, 0xA6FF96L).forEach { col ->
                            val selected = settings.captionColor == col
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color((0xFF000000L or col).toInt()))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .clickable { onPatchSettings { put("caption_color", col) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("${tr("mobile.caption_bg_opacity")}: ${settings.captionBgOpacity}%", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 50, 75, 100).forEach { op ->
                            YouTubeCategoryChip(
                                label = "${op}%",
                                selected = settings.captionBgOpacity == op,
                                onClick = { onPatchSettings { put("caption_bg_opacity", op) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "outline-shadow" to "Outline + Shadow",
                            "outline" to "Outline",
                            "shadow" to "Shadow",
                            "none" to "Plain"
                        ).forEach { (edge, lbl) ->
                            YouTubeCategoryChip(
                                label = lbl,
                                selected = settings.captionEdge == edge,
                                onClick = { onPatchSettings { put("caption_edge", edge) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("en" to "EN", "id" to "ID", "ja" to "JA", "ko" to "KO", "zh" to "ZH", "es" to "ES").forEach { (langCode, lbl) ->
                            YouTubeCategoryChip(
                                label = lbl,
                                selected = settings.captionsLang.equals(langCode, ignoreCase = true),
                                onClick = { onPatchSettings { put("captions_lang", langCode) } }
                            )
                        }
                    }
                }

                item { HorizontalDivider() }

                item {
                    Text(tr("sec.downloads"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${tr("nav.downloads")}: ${DownloadManager.formatBytes(downloadManager.totalStorageBytes())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    ToggleSettingRow(tr("mobile.wifi_only_downloads"), downloadManager.wifiOnlyDownloads) { v ->
                        downloadManager.updateWifiOnly(v)
                    }
                    ToggleSettingRow(tr("mobile.smart_downloads"), downloadManager.smartDownloadsEnabled) { v ->
                        downloadManager.updateSmartDownloads(v)
                    }
                    Text(
                        tr("mobile.smart_downloads_limit"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(512 to "512 MB", 1024 to "1 GB", 2048 to "2 GB", 4096 to "4 GB").forEach { (mb, lbl) ->
                            YouTubeCategoryChip(
                                label = lbl,
                                selected = downloadManager.smartDownloadsLimitMb == mb,
                                onClick = { downloadManager.updateSmartDownloadsLimitMb(mb) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        scope.launch {
                            val subVideos = WeTubeRepository.getSubscriptionsFeed(false).getOrDefault(emptyList())
                            val candidates = if (subVideos.isNotEmpty()) {
                                subVideos
                            } else {
                                WeTubeRepository.getHomeFeed(0).getOrNull()?.videos.orEmpty()
                            }
                            if (!downloadManager.smartDownloadsEnabled) {
                                downloadManager.updateSmartDownloads(true)
                            }
                            val queued = downloadManager.runSmartDownloads(candidates, 720)
                            statusMessage = if (downloadManager.wifiOnlyDownloads && !downloadManager.isOnWifi()) {
                                "Connect to Wi-Fi to run Smart Downloads"
                            } else {
                                "Smart Downloads queued $queued video(s)"
                            }
                        }
                    }) {
                        Text(tr("mobile.run_smart_downloads"))
                    }
                }

                item { HorizontalDivider() }

                item {
                    Text(tr("mobile.content_filters"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    ToggleSettingRow(tr("mobile.hide_shorts"), settings.hideShorts) { v ->
                        onPatchSettings { put("hide_shorts", v) }
                    }
                    ToggleSettingRow(tr("mobile.hide_live"), settings.hideLive) { v ->
                        onPatchSettings { put("hide_live", v) }
                    }
                    ToggleSettingRow(tr("mobile.hide_watched_feed"), settings.hideWatchedInFeed) { v ->
                        onPatchSettings { put("hide_watched_in_feed", v) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr("mobile.distraction_free"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    ToggleSettingRow(tr("mobile.hide_related"), settings.hideRelated) { v ->
                        onPatchSettings { put("hide_related", v) }
                    }
                    ToggleSettingRow(tr("mobile.hide_comments"), settings.hideComments) { v ->
                        onPatchSettings { put("hide_comments", v) }
                    }
                    ToggleSettingRow(tr("mobile.hide_view_counts"), settings.hideViewCounts) { v ->
                        onPatchSettings { put("hide_view_counts", v) }
                    }
                    ToggleSettingRow(tr("mobile.hide_description"), settings.hideDescription) { v ->
                        onPatchSettings { put("hide_description", v) }
                    }
                    ToggleSettingRow(tr("mobile.hide_chapters"), settings.hideChapters) { v ->
                        onPatchSettings { put("hide_chapters", v) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(tr("mobile.blocked_keywords"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = keywordDraft,
                            onValueChange = { keywordDraft = it },
                            placeholder = { Text(tr("mobile.blocked_keywords")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            val kw = keywordDraft.trim()
                            keywordDraft = ""
                            if (kw.isNotEmpty() && settings.blockedKeywords.none { it.equals(kw, ignoreCase = true) }) {
                                val nextList = settings.blockedKeywords + kw
                                onPatchSettings {
                                    put(
                                        "blocked_keywords",
                                        buildJsonArray { nextList.forEach { add(it) } }
                                    )
                                }
                            }
                        }) {
                            Text(tr("watch.add"))
                        }
                    }
                    if (settings.blockedKeywords.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            settings.blockedKeywords.forEach { kw ->
                                InputChip(
                                    selected = false,
                                    onClick = {
                                        val nextList = settings.blockedKeywords.filterNot { it == kw }
                                        onPatchSettings {
                                            put(
                                                "blocked_keywords",
                                                buildJsonArray { nextList.forEach { add(it) } }
                                            )
                                        }
                                    },
                                    label = { Text(kw) },
                                    trailingIcon = { Icon(Icons.Default.Close, contentDescription = tr("common.delete"), modifier = Modifier.size(16.dp)) }
                                )
                            }
                        }
                    }
                    if (settings.blockedChannels.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(tr("mobile.blocked_channels"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        settings.blockedChannels.forEach { ch ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(ch.name, modifier = Modifier.weight(1f), fontSize = 13.sp)
                                TextButton(onClick = {
                                    scope.launch {
                                        WeTubeRepository.unblockChannel(ch.id).onSuccess { updated ->
                                            onSettingsUpdated(updated)
                                        }
                                    }
                                }) {
                                    Text(tr("common.delete"), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                item { HorizontalDivider() }

                item {
                    Text(tr("mobile.backup_restore"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { exportLauncher.launch("wetube-backup.json") },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                tr("mobile.export_backup"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp
                            )
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json", "text/*", "application/xml", "*/*")) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                tr("mobile.import_backup"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${tr("mobile.db_size")}: ${dbStats.dbSizeLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    WeTubeRepository.trimOldHistory(30L).onSuccess { rem ->
                                        statusMessage = "Trimmed ${rem.removed} old history items"
                                        WeTubeRepository.getDbStats().onSuccess { dbStats = it }
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                tr("mobile.trim_history_30d"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    WeTubeRepository.optimizeDatabase().onSuccess { msg ->
                                        statusMessage = msg
                                        WeTubeRepository.getDbStats().onSuccess { dbStats = it }
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                tr("mobile.optimize_db"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp
                            )
                        }
                    }
                    statusMessage?.let { msg ->
                        Spacer(Modifier.height(6.dp))
                        Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                    }
                }

                item { HorizontalDivider() }

                item {
                    Text(tr("sec.sponsorblock"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    ToggleSettingRow(tr("mobile.sb_autoskip"), settings.sponsorblock) { v ->
                        onPatchSettings { put("sponsorblock", v) }
                    }
                    ToggleSettingRow(tr("mobile.dearrow_titles"), settings.dearrowTitles) { v ->
                        onPatchSettings { put("dearrow_titles", v) }
                    }
                    ToggleSettingRow(tr("mobile.dearrow_thumbnails"), settings.dearrowThumbnails) { v ->
                        onPatchSettings { put("dearrow_thumbnails", v) }
                    }
                    ToggleSettingRow(tr("mobile.ryd_toggle"), settings.ryd) { v ->
                        onPatchSettings { put("ryd", v) }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "sponsor" to "Sponsor",
                            "selfpromo" to "Self Promo",
                            "interaction" to "Interaction",
                            "intro" to "Intro",
                            "outro" to "Outro",
                            "music_offtopic" to "Off-Topic",
                            "poi_highlight" to "Highlight"
                        ).forEach { (cat, label) ->
                            val curAction = settings.sbActions[cat] ?: "show"
                            val nextAction = when (curAction) {
                                "skip" -> "show"
                                "show" -> "off"
                                else -> "skip"
                            }
                            YouTubeCategoryChip(
                                label = "$label: ${curAction.uppercase()}",
                                selected = curAction == "skip",
                                onClick = {
                                    val updated = settings.sbActions.toMutableMap().apply { put(cat, nextAction) }
                                    onPatchSettings {
                                        put("sb_actions", buildJsonObject {
                                            updated.forEach { (k, v) -> put(k, v) }
                                        })
                                    }
                                }
                            )
                        }
                    }
                }

                item { HorizontalDivider() }

                item {
                    Text(tr("sec.privacy"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    ToggleSettingRow(tr("privacy.incognito"), settings.incognito) { v ->
                        onPatchSettings { put("incognito", v) }
                    }
                    ToggleSettingRow(tr("mobile.save_history"), settings.historyEnabled) { v ->
                        onPatchSettings { put("history_enabled", v) }
                    }
                }

                item { HorizontalDivider() }

                item {
                    Text(tr("sec.about"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        WeTubeLogoMark(accentHex = settings.accent, size = 36.dp)
                        Column {
                            Text("WeTube Stream Android v${settings.version} (${appUpdater.devicePrimaryAbi}) • by WFS Project", style = MaterialTheme.typography.bodyMedium)
                            Text("Shared Rust Core (`wetube-core`) + Jetpack Compose + Media3 ExoPlayer", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val updStatus = appUpdater.status
                    val (updText, isOutdated) = when (updStatus) {
                        AndroidUpdateStatus.Idle -> "v${settings.version} • ${AppUpdater.REPO}" to false
                        AndroidUpdateStatus.Checking -> "${tr("mobile.check_updates")}…" to false
                        is AndroidUpdateStatus.UpToDate -> {
                            val tag = updStatus.latestTag
                            (if (tag != null) "${tr("mobile.up_to_date")} ($tag)" else "${tr("mobile.up_to_date")} (v${settings.version})") to false
                        }
                        is AndroidUpdateStatus.Available -> "${tr("mobile.outdated")}: ${updStatus.release.tag}" to true
                        is AndroidUpdateStatus.Downloading -> "Downloading ${updStatus.release.tag} (${(updStatus.progress * 100f).toInt()}%)" to true
                        is AndroidUpdateStatus.Error -> updStatus.message to false
                    }
                    Surface(
                        color = if (isOutdated) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = updText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (isOutdated) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    ToggleSettingRow(tr("mobile.auto_check_updates"), settings.checkUpdates) { v ->
                        onPatchSettings { put("check_updates", v) }
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = updStatus !is AndroidUpdateStatus.Checking && updStatus !is AndroidUpdateStatus.Downloading,
                            onClick = { appUpdater.checkForUpdates(settings.version, manual = true) }
                        ) {
                            Text(tr("mobile.check_updates"), maxLines = 1)
                        }
                        if (updStatus is AndroidUpdateStatus.Available) {
                            Button(
                                onClick = { appUpdater.showUpdateDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Text(tr("mobile.update_now"), maxLines = 1)
                            }
                        }
                        OutlinedButton(onClick = { appUpdater.openReleasesPage() }) {
                            Text("GitHub Releases", maxLines = 1)
                        }
                    }
                }
            }
            }
        }
    }

    if (showLangDialog) {
        AlertDialog(
            onDismissRequest = { showLangDialog = false },
            title = { Text(tr("set.ui_lang")) },
            text = {
                LazyColumn {
                    items(languages.size) { idx ->
                        val lang = languages[idx]
                        TextButton(
                            onClick = {
                                showLangDialog = false
                                onSwitchLanguage(lang.code)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (lang.code == settings.uiLanguage) "✓ ${lang.name}" else lang.name,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLangDialog = false }) { Text(tr("common.ok")) } }
        )
    }

    localePickerMode?.let { mode ->
        val options: List<LocaleOptionDto> = if (mode == "region") localeOptions.regions else localeOptions.languages
        val filteredOpts = remember(options, localeSearch) {
            val q = localeSearch.trim()
            if (q.isEmpty()) options
            else options.filter { it.name.contains(q, ignoreCase = true) || it.code.contains(q, ignoreCase = true) }
        }
        ModalBottomSheet(onDismissRequest = { localePickerMode = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    if (mode == "region") tr("set.region") else tr("set.content_lang"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = localeSearch,
                    onValueChange = { localeSearch = it },
                    placeholder = { Text(tr("topbar.search_placeholder")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                    items(filteredOpts, key = { it.code }) { opt ->
                        val active = if (mode == "region") settings.region == opt.code else settings.contentLanguage == opt.code
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPatchSettings { put(mode, opt.code) }
                                    localePickerMode = null
                                }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${opt.name} (${opt.code})",
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(title: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, modifier = Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}
