package com.wfsproject.wetubestream.ui.screens

import com.wfsproject.wetubestream.ui.fx.trx
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import com.wfsproject.wetubestream.R
import com.wfsproject.wetubestream.core.AndroidUpdateStatus
import com.wfsproject.wetubestream.core.AppSettings
import com.wfsproject.wetubestream.core.AppUpdater
import com.wfsproject.wetubestream.core.AuthStatusDto
import com.wfsproject.wetubestream.core.DbStatsDto
import com.wfsproject.wetubestream.core.LanguageOption
import com.wfsproject.wetubestream.core.LocaleOptionDto
import com.wfsproject.wetubestream.core.LocaleOptionsPayload
import com.wfsproject.wetubestream.core.SponsorStatsDto
import com.wfsproject.wetubestream.core.TabletUiConfig
import com.wfsproject.wetubestream.ui.fx.UiFxConfig
import androidx.compose.material.icons.filled.AutoAwesome
import com.wfsproject.wetubestream.core.TabletUiPrefs
import com.wfsproject.wetubestream.core.AppImageLoader
import com.wfsproject.wetubestream.core.WeTubeRepository
import com.wfsproject.wetubestream.core.YouTubeUrlHelpers
import com.wfsproject.wetubestream.downloads.DownloadManager
import com.wfsproject.wetubestream.ui.LocalBottomOverlayPadding
import com.wfsproject.wetubestream.ui.components.ChannelAvatar
import com.wfsproject.wetubestream.ui.components.WeTubeLogoMark
import com.wfsproject.wetubestream.ui.components.YouTubeCategoryChip
import com.wfsproject.wetubestream.ui.theme.AccentPresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private enum class SettingsCategory(
    val titleKey: String,
    val icon: ImageVector,
    val group: Int
) {
    General("sec.general", Icons.Default.Tune, 0),
    TabletMode("mobile.tablet_mode", Icons.Default.TabletAndroid, 0),
    Effects("mobile.fx_title", Icons.Default.AutoAwesome, 0),
    Playback("sec.player", Icons.Default.PlayCircle, 1),
    Captions("mobile.caption_styling", Icons.Default.ClosedCaption, 1),
    Downloads("sec.downloads", Icons.Default.Download, 1),
    SponsorBlock("sec.sponsorblock", Icons.Default.Shield, 2),
    ContentFilters("mobile.content_filters", Icons.Default.FilterAlt, 2),
    PrivacyData("sec.privacy", Icons.Default.Lock, 2),
    About("sec.about", Icons.Default.Info, 3)
}

@kotlin.OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    languages: List<LanguageOption>,
    downloadManager: DownloadManager,
    appUpdater: AppUpdater,
    dynamicColor: Boolean = false,
    onDynamicColorChange: (Boolean) -> Unit = {},
    tabletConfig: TabletUiConfig = TabletUiConfig(),
    onTabletConfigChange: (TabletUiConfig) -> Unit = {},
    fxConfig: UiFxConfig = UiFxConfig(),
    onFxConfigChange: (UiFxConfig) -> Unit = {},
    tr: (String) -> String,
    onBack: (() -> Unit)? = null,
    onPatchSettings: (JsonObjectBuilder.() -> Unit) -> Unit,
    onSettingsUpdated: (AppSettings) -> Unit = {},
    onSwitchLanguage: (String) -> Unit,
    onOpenCast: (() -> Unit)? = null,
    onOpenAudioFx: (() -> Unit)? = null,
    authStatus: AuthStatusDto = AuthStatusDto(),
    authSyncing: Boolean = false,
    onOpenSignIn: () -> Unit = {},
    onSyncAccount: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onConnectWebHistory: () -> Unit = {},
    onDisconnectWeb: () -> Unit = {},
    onClearCaches: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg = LocalConfiguration.current
    val isTablet = TabletUiPrefs.resolveIsTablet(cfg.screenWidthDp, cfg.screenHeightDp, tabletConfig)
    val useTwoPane = isTablet && cfg.screenWidthDp >= 600

    var selectedTabletCategory by rememberSaveable { mutableStateOf(SettingsCategory.General) }
    var selectedPhoneCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    var showLangDialog by remember { mutableStateOf(false) }
    var localeOptions by remember { mutableStateOf(LocaleOptionsPayload()) }
    var localePickerMode by remember { mutableStateOf<String?>(null) } // "region" | "content_language"
    var localeSearch by remember { mutableStateOf("") }
    var keywordDraft by remember { mutableStateOf("") }
    var dbStats by remember { mutableStateOf(DbStatsDto()) }
    var sbStats by remember { mutableStateOf<SponsorStatsDto?>(null) }
    var sbStatsLoading by remember { mutableStateOf(false) }
    var sbStatsError by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    fun refreshSbStats() {
        sbStatsLoading = true
        sbStatsError = null
        scope.launch {
            WeTubeRepository.getSponsorStats()
                .onSuccess { sbStats = it }
                .onFailure { sbStatsError = it.message }
            sbStatsLoading = false
        }
    }

    LaunchedEffect(selectedTabletCategory, selectedPhoneCategory) {
        statusMessage = null
    }

    LaunchedEffect(Unit) {
        WeTubeRepository.getLocaleOptions().onSuccess { localeOptions = it }
        WeTubeRepository.getDbStats().onSuccess { dbStats = it }
        refreshSbStats()
    }

    BackHandler(enabled = searchQuery.isNotBlank()) { searchQuery = "" }
    if (!useTwoPane && selectedPhoneCategory != null) {
        BackHandler { selectedPhoneCategory = null }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                com.wfsproject.wetubestream.core.BackupManager.exportAll(context).fold(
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
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            YouTubeUrlHelpers.readStreamBounded(stream, 32 * 1024 * 1024)
                                .toString(Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    statusMessage = "Could not read selected file"
                } else {
                    com.wfsproject.wetubestream.core.BackupManager.importAll(context, text).fold(
                        onSuccess = { outcome ->
                            val rep = outcome.report
                            statusMessage = "Imported: ${rep.subscriptions} subs, ${rep.history} history, ${rep.playlists} playlists" +
                                if (outcome.prefsFilesApplied > 0) ". Restart the app to apply appearance settings." else ""
                            WeTubeRepository.getDbStats().onSuccess { dbStats = it }
                            WeTubeRepository.getSettings().onSuccess { onSettingsUpdated(it) }
                        },
                        onFailure = { e -> statusMessage = e.message ?: "Import failed" }
                    )
                }
            }
        }
    }

    fun categorySubtitle(cat: SettingsCategory): String = when (cat) {
        SettingsCategory.General -> {
            val langName = languages.firstOrNull { it.code == settings.uiLanguage }?.name ?: settings.uiLanguage
            "$langName • ${settings.region} • ${settings.theme}"
        }
        SettingsCategory.TabletMode -> {
            val layoutLbl = when (tabletConfig.layoutMode) {
                "tablet" -> tr("mobile.tablet_layout_force_tablet")
                "phone" -> tr("mobile.tablet_layout_force_phone")
                else -> tr("mobile.tablet_layout_auto")
            }
            val navLbl = when (tabletConfig.navStyle) {
                "bottom" -> tr("mobile.tablet_nav_bottom")
                "rail" -> tr("mobile.tablet_nav_rail")
                else -> tr("mobile.tablet_nav_auto")
            }
            "$layoutLbl • $navLbl"
        }
        SettingsCategory.Effects -> if (fxConfig.enabled) "ON" else tr("common.off")
        SettingsCategory.Playback -> {
            val q = if (settings.defaultQuality == 0) tr("player.quality_auto") else "${settings.defaultQuality}p"
            "$q • ${settings.defaultSpeed}x"
        }
        SettingsCategory.Captions -> {
            val state = if (settings.captionsEnabled) settings.captionsLang.uppercase() else tr("common.off")
            "$state • ${settings.captionSize}%"
        }
        SettingsCategory.Downloads -> DownloadManager.formatBytes(downloadManager.totalStorageBytes())
        SettingsCategory.SponsorBlock -> if (settings.sponsorblock) "SponsorBlock ON" else "SponsorBlock OFF"
        SettingsCategory.ContentFilters -> {
            val blocked = settings.blockedKeywords.size + settings.blockedChannels.size
            if (blocked > 0) "$blocked blocked" else tr("mobile.distraction_free")
        }
        SettingsCategory.PrivacyData -> "${if (settings.incognito) tr("privacy.incognito") else tr("mobile.save_history")} • ${dbStats.dbSizeLabel}"
        SettingsCategory.About -> "v${appUpdater.effectiveVersion(settings.version)} (${appUpdater.devicePrimaryAbi})"
    }

    @Composable
    fun renderCategoryContent(cat: SettingsCategory, modifier: Modifier = Modifier) {
        key(cat) {
        val listBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp)
        LazyColumn(
            modifier = modifier.fillMaxHeight(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = listBottomPad),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (cat) {
                SettingsCategory.General -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val acc = authStatus.account
                                    if (authStatus.signedIn && acc != null) {
                                        ChannelAvatar(name = acc.name, avatarUrl = acc.avatar, size = 40.dp)
                                    } else {
                                        Icon(
                                            Icons.Default.AccountCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (authStatus.signedIn && acc != null) acc.name.ifBlank { tr("mobile.account") } else tr("mobile.account"),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (authStatus.signedIn) {
                                                acc?.handle ?: tr("mobile.account_desc")
                                            } else {
                                                tr("mobile.account_desc")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (!authStatus.signedIn) {
                                        Spacer(Modifier.width(8.dp))
                                        Button(onClick = onOpenSignIn) {
                                            Text(tr("topbar.sign_in"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                if (authStatus.signedIn) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = onSyncAccount,
                                            enabled = !authSyncing,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            if (authSyncing) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                            }
                                            Spacer(Modifier.width(6.dp))
                                            Text(tr("mobile.sync_now"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        OutlinedButton(
                                            onClick = onSignOut,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(tr("mobile.sign_out"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                HorizontalDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tr("mobile.web_history"), fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = if (authStatus.webConnected && !authStatus.webAccountName.isNullOrBlank()) {
                                                "${tr("mobile.connected_as")} ${authStatus.webAccountName}"
                                            } else {
                                                tr("mobile.web_history_desc")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (authStatus.webExpired) {
                                            Text(
                                                text = tr("mobile.session_expired"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    if (authStatus.webConnected) {
                                        Column(
                                            horizontalAlignment = Alignment.End,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (authStatus.webExpired) {
                                                OutlinedButton(onClick = onConnectWebHistory) {
                                                    Text(tr("mobile.connect"))
                                                }
                                            }
                                            OutlinedButton(onClick = onDisconnectWeb) {
                                                Text(tr("mobile.disconnect"))
                                            }
                                        }
                                    } else {
                                        OutlinedButton(onClick = onConnectWebHistory) {
                                            Text(tr("mobile.connect"))
                                        }
                                    }
                                }
                            }
                        }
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
                                FilledTonalButton(onClick = { showLangDialog = true }) {
                                    val name = languages.firstOrNull { it.code == settings.uiLanguage }?.name ?: settings.uiLanguage
                                    Text(name, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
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
                                Text("${tr("set.region")}: ${settings.region}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    localeSearch = ""
                                    localePickerMode = "content_language"
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("${tr("set.content_lang")}: ${settings.contentLanguage}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    item {
                        ToggleSettingRow(
                            title = tr("set.continue_watching"),
                            checked = settings.showContinueWatching,
                            subtitle = tr("set.continue_watching_desc")
                        ) { v ->
                            onPatchSettings { put("show_continue_watching", v) }
                        }
                        Spacer(Modifier.height(6.dp))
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
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            ToggleSettingRow(
                                title = tr("mobile.dynamic_color"),
                                checked = dynamicColor,
                                subtitle = if (settings.highContrast) tr("theme.high_contrast") else null
                            ) { enabled ->
                                onDynamicColorChange(enabled)
                            }
                        }
                    }
                    item {
                        val accentOverridden = dynamicColor && !settings.highContrast && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        Column {
                            Text(tr("set.accent"), fontWeight = FontWeight.SemiBold)
                            if (accentOverridden) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = tr("mobile.dynamic_color"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.alpha(if (accentOverridden) 0.42f else 1f)
                            ) {
                                AccentPresets.forEach { (hex, label) ->
                                    val active = settings.accent == hex
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable(enabled = !accentOverridden) { onPatchSettings { put("accent", hex) } },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(Color((0xFF000000L or hex).toInt()))
                                                .then(
                                                    if (active) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
                                                    else Modifier
                                                )
                                                .semantics {
                                                    contentDescription = "${tr("set.accent")}: $label"
                                                    role = Role.RadioButton
                                                    selected = active
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsCategory.TabletMode -> {
                    item {
                        Text(tr("mobile.tablet_layout_mode"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "auto" to tr("mobile.tablet_layout_auto"),
                                "tablet" to tr("mobile.tablet_layout_force_tablet"),
                                "phone" to tr("mobile.tablet_layout_force_phone")
                            ).forEach { (key, label) ->
                                YouTubeCategoryChip(
                                    label = label,
                                    selected = tabletConfig.layoutMode == key,
                                    onClick = {
                                        selectedTabletCategory = SettingsCategory.TabletMode
                                        selectedPhoneCategory = SettingsCategory.TabletMode
                                        onTabletConfigChange(tabletConfig.copy(layoutMode = key))
                                    }
                                )
                            }
                        }
                    }
                    item {
                        val tabletControlsEnabled = tabletConfig.layoutMode != "phone"
                        val tabletDimsAlpha = if (tabletControlsEnabled) 1f else 0.5f
                        Column(modifier = Modifier.alpha(tabletDimsAlpha)) {
                            Text(tr("mobile.tablet_nav_style"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "auto" to tr("mobile.tablet_nav_auto"),
                                    "bottom" to tr("mobile.tablet_nav_bottom"),
                                    "rail" to tr("mobile.tablet_nav_rail")
                                ).forEach { (key, label) ->
                                    YouTubeCategoryChip(
                                        label = label,
                                        selected = tabletConfig.navStyle == key,
                                        onClick = { if (tabletControlsEnabled) onTabletConfigChange(tabletConfig.copy(navStyle = key)) }
                                    )
                                }
                            }
                        }
                    }
                    item {
                        val tabletControlsEnabled = tabletConfig.layoutMode != "phone"
                        val tabletDimsAlpha = if (tabletControlsEnabled) 1f else 0.5f
                        Column(modifier = Modifier.alpha(tabletDimsAlpha)) {
                            Text(tr("mobile.tablet_grid_columns"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    0 to tr("player.quality_auto"),
                                    2 to "2",
                                    3 to "3",
                                    4 to "4"
                                ).forEach { (cols, label) ->
                                    YouTubeCategoryChip(
                                        label = label,
                                        selected = tabletConfig.gridColumns == cols,
                                        onClick = { if (tabletControlsEnabled) onTabletConfigChange(tabletConfig.copy(gridColumns = cols)) }
                                    )
                                }
                            }
                        }
                    }
                    item {
                        val tabletControlsEnabled = tabletConfig.layoutMode != "phone"
                        val tabletDimsAlpha = if (tabletControlsEnabled) 1f else 0.5f
                        Column(modifier = Modifier.alpha(tabletDimsAlpha)) {
                            Text(tr("mobile.tablet_watch_layout"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "auto" to tr("player.quality_auto"),
                                    "two_pane" to tr("mobile.tablet_watch_two_pane"),
                                    "single" to tr("mobile.tablet_watch_single")
                                ).forEach { (key, label) ->
                                    YouTubeCategoryChip(
                                        label = label,
                                        selected = tabletConfig.watchLayout == key,
                                        onClick = { if (tabletControlsEnabled) onTabletConfigChange(tabletConfig.copy(watchLayout = key)) }
                                    )
                                }
                            }
                        }
                    }
                    item {
                        val tabletControlsEnabled = tabletConfig.layoutMode != "phone"
                        val tabletDimsAlpha = if (tabletControlsEnabled) 1f else 0.5f
                        Column(modifier = Modifier.alpha(tabletDimsAlpha)) {
                            Text(tr("mobile.tablet_pip_size"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "compact" to "240dp",
                                    "standard" to "308dp",
                                    "large" to "364dp"
                                ).forEach { (key, label) ->
                                    YouTubeCategoryChip(
                                        label = label,
                                        selected = tabletConfig.pipSize == key,
                                        onClick = { if (tabletControlsEnabled) onTabletConfigChange(tabletConfig.copy(pipSize = key)) }
                                    )
                                }
                            }
                        }
                    }
                    item {
                        val tabletControlsEnabled = tabletConfig.layoutMode != "phone"
                        val tabletDimsAlpha = if (tabletControlsEnabled) 1f else 0.5f
                        Box(modifier = Modifier.alpha(tabletDimsAlpha)) {
                            ToggleSettingRow(
                                title = tr("mobile.tablet_top_search"),
                                checked = tabletConfig.topSearchBar,
                                enabled = tabletControlsEnabled
                            ) { checked ->
                                onTabletConfigChange(tabletConfig.copy(topSearchBar = checked))
                            }
                        }
                    }
                }

                SettingsCategory.Playback -> {
                    item {
                        PlayerGesturePrefs.ensureLoaded(context)
                        ToggleSettingRow(
                            title = trx("mobile.player_gestures"),
                            subtitle = trx("mobile.player_gestures_sub"),
                            checked = PlayerGesturePrefs.enabled,
                            onToggle = { PlayerGesturePrefs.set(context, it) }
                        )
                    }
                    item {
                        Text(tr("player.quality"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                        Spacer(Modifier.height(10.dp))
                        ToggleSettingRow(
                            com.wfsproject.wetubestream.ui.components.trOr(tr, "mobile.data_saver", "Data saver"),
                            com.wfsproject.wetubestream.core.DataSaver.enabled,
                            subtitle = com.wfsproject.wetubestream.ui.components.trOr(
                                tr,
                                "mobile.data_saver_desc",
                                "Caps video at 360p, skips prefetching and loads smaller thumbnails."
                            )
                        ) { v -> com.wfsproject.wetubestream.core.DataSaver.turn(v) }
                        ToggleSettingRow(tr("mobile.bg_play"), settings.backgroundPlay) { v ->
                            onPatchSettings { put("background_play", v) }
                        }
                        BatteryOptimizationRow()
                        ToggleSettingRow(tr("mobile.resume_playback"), settings.resumePlayback) { v ->
                            onPatchSettings { put("resume_playback", v) }
                        }
                        ToggleSettingRow(tr("mobile.ambient_mode"), settings.ambientMode) { v ->
                            onPatchSettings { put("ambient_mode", v) }
                        }
                        ToggleSettingRow(tr("mobile.remember_channel_speed"), settings.rememberSpeedPerChannel) { v ->
                            onPatchSettings { put("remember_speed_per_channel", v) }
                        }
                        com.wfsproject.wetubestream.player.PlaybackExtras.ensureInit(context)
                        ToggleSettingRow(
                            com.wfsproject.wetubestream.ui.components.trOr(tr, "mobile.skip_silence", "Skip silence"),
                            com.wfsproject.wetubestream.player.PlaybackExtras.skipSilence
                        ) { v -> com.wfsproject.wetubestream.player.PlaybackExtras.updateSkipSilence(v) }
                        ToggleSettingRow(
                            com.wfsproject.wetubestream.ui.components.trOr(tr, "mobile.fade_tracks", "Fade between tracks"),
                            com.wfsproject.wetubestream.player.PlaybackExtras.fadeEnabled
                        ) { v -> com.wfsproject.wetubestream.player.PlaybackExtras.updateFadeEnabled(v) }
                        ToggleSettingRow(tr("mobile.jump_ahead"), settings.jumpAhead) { v ->
                            onPatchSettings { put("jump_ahead", v) }
                        }
                        ToggleSettingRow(tr("mobile.show_storyboard"), settings.showStoryboard) { v ->
                            onPatchSettings { put("show_storyboard", v) }
                        }
                        ToggleSettingRow(tr("mobile.heatmap"), settings.showHeatmap) { v ->
                            onPatchSettings { put("show_heatmap", v) }
                        }
                        ToggleSettingRow(tr("mobile.auto_advance"), settings.shortsAutoadvance) { v ->
                            onPatchSettings { put("shorts_autoadvance", v) }
                        }
                        ToggleSettingRow(tr("mobile.autoplay_next"), settings.autoplayNext) { v ->
                            onPatchSettings { put("autoplay_next", v) }
                        }
                        ToggleSettingRow(tr("mobile.exit_fullscreen_at_end"), settings.exitFullscreenAtEnd) { v ->
                            onPatchSettings { put("exit_fullscreen_at_end", v) }
                        }
                        ToggleSettingRow(tr("mobile.original_audio"), settings.originalAudio) { v ->
                            onPatchSettings { put("original_audio", v) }
                        }
                        Spacer(Modifier.height(10.dp))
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
                        Spacer(Modifier.height(10.dp))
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
                        Spacer(Modifier.height(10.dp))
                        Text(tr("mobile.controls_hide_delay"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1500L to "1.5s", 2500L to "2.5s", 3500L to "3.5s", 5000L to "5s", 8000L to "8s").forEach { (ms, lbl) ->
                                YouTubeCategoryChip(
                                    label = lbl,
                                    selected = kotlin.math.abs(settings.controlsHideMs - ms) < 250L,
                                    onClick = { onPatchSettings { put("controls_hide_ms", ms) } }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(tr("mobile.karaoke_mode"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            tr("mobile.karaoke_desc"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "off" to tr("mobile.karaoke_off"),
                                "soft" to tr("mobile.karaoke_soft"),
                                "remove" to tr("mobile.karaoke_remove"),
                                "classic" to tr("mobile.karaoke_classic"),
                                "vocals" to tr("mobile.karaoke_vocals")
                            ).forEach { (modeKey, modeLabel) ->
                                YouTubeCategoryChip(
                                    label = modeLabel,
                                    selected = settings.karaokeMode == modeKey,
                                    onClick = { onPatchSettings { put("karaoke_mode", modeKey) } }
                                )
                            }
                        }
                        if (onOpenAudioFx != null) {
                            Spacer(Modifier.height(14.dp))
                            val presetLabel = when (settings.audioPreset) {
                                "flat" -> tr("mobile.eq_flat")
                                "bass" -> tr("mobile.eq_bass")
                                "voice" -> tr("mobile.eq_voice")
                                "cinema" -> tr("mobile.eq_cinema")
                                "night" -> tr("mobile.eq_night")
                                "custom" -> tr("mobile.eq_custom")
                                else -> settings.audioPreset
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onOpenAudioFx)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.GraphicEq,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tr("mobile.audio_fx"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(
                                            presetLabel + if (settings.audioBoostMb > 0) " · +${settings.audioBoostMb / 100} dB" else "",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalButton(onClick = onOpenAudioFx) {
                                        Text(tr("mobile.eq_custom"), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsCategory.Captions -> {
                    item {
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
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono").forEach { (key, lbl) ->
                                YouTubeCategoryChip(
                                    label = lbl,
                                    selected = settings.captionFont == key,
                                    onClick = { onPatchSettings { put("caption_font", key) } }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(
                                0xFFFFFFL to "White",
                                0xFFE066L to "Yellow",
                                0x80F0FFL to "Cyan",
                                0xA6FF96L to "Green"
                            ).forEach { (col, colorLabel) ->
                                val selected = settings.captionColor == col
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .semantics {
                                            contentDescription = colorLabel
                                            this.selected = selected
                                        }
                                        .clickable { onPatchSettings { put("caption_color", col) } },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color((0xFF000000L or col).toInt()))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                                                shape = CircleShape
                                            )
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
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
                        Spacer(Modifier.height(10.dp))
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
                        Spacer(Modifier.height(10.dp))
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
                }

                SettingsCategory.Downloads -> {
                    item {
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
                        Spacer(Modifier.height(6.dp))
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
                        Spacer(Modifier.height(10.dp))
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
                        statusMessage?.let { msg ->
                            Spacer(Modifier.height(8.dp))
                            Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                SettingsCategory.SponsorBlock -> {
                    item {
                        ToggleSettingRow(tr("mobile.sb_autoskip"), settings.sponsorblock) { v ->
                            onPatchSettings { put("sponsorblock", v) }
                        }
                        ToggleSettingRow(tr("mobile.sb_notify"), settings.sbNotify) { v ->
                            onPatchSettings { put("sb_notify", v) }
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
                            ).forEach { (catKey, label) ->
                                val curAction = settings.sbActions[catKey] ?: "show"
                                val nextAction = when (curAction) {
                                    "skip" -> "show"
                                    "show" -> "off"
                                    else -> "skip"
                                }
                                YouTubeCategoryChip(
                                    label = "$label: ${curAction.uppercase()}",
                                    selected = curAction == "skip",
                                    onClick = {
                                        val updated = settings.sbActions.toMutableMap().apply { put(catKey, nextAction) }
                                        onPatchSettings {
                                            put("sb_actions", buildJsonObject {
                                                updated.forEach { (k, v) -> put(k, v) }
                                            })
                                        }
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(tr("mobile.sb_min_duration"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.0 to "0s", 2.0 to "2s", 5.0 to "5s", 10.0 to "10s").forEach { (secs, lbl) ->
                                YouTubeCategoryChip(
                                    label = lbl,
                                    selected = kotlin.math.abs(settings.sbMinDuration - secs) < 0.25,
                                    onClick = { onPatchSettings { put("sb_min_duration", secs) } }
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        tr("mobile.sb_stats"),
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        enabled = !sbStatsLoading,
                                        onClick = { refreshSbStats() }
                                    ) {
                                        Text(tr("common.retry"), fontSize = 12.sp)
                                    }
                                }
                                val st = sbStats
                                when {
                                    sbStatsLoading && st == null -> {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp
                                        )
                                    }
                                    sbStatsError != null -> {
                                        Text(
                                            sbStatsError ?: "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    st != null && st.configured -> {
                                        val name = st.userName.ifBlank { "SponsorBlock" }
                                        Text(
                                            "$name • ${st.savedFormatted} • ${st.segments} seg • ${st.views} views • ★ ${"%.1f".format(st.reputation)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    else -> {
                                        Text(
                                            "${tr("mobile.vote_helpful")} / ${tr("mobile.vote_wrong")}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsCategory.ContentFilters -> {
                    item {
                        ToggleSettingRow(tr("mobile.hide_shorts"), settings.hideShorts) { v ->
                            onPatchSettings { put("hide_shorts", v) }
                        }
                        ToggleSettingRow(tr("mobile.hide_live"), settings.hideLive) { v ->
                            onPatchSettings { put("hide_live", v) }
                        }
                        ToggleSettingRow(tr("mobile.hide_upcoming"), settings.hideUpcoming) { v ->
                            onPatchSettings { put("hide_upcoming", v) }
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
                        Spacer(Modifier.height(8.dp))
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
                                        put("blocked_keywords", buildJsonArray { nextList.forEach { add(it) } })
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
                                                put("blocked_keywords", buildJsonArray { nextList.forEach { add(it) } })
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
                }

                SettingsCategory.PrivacyData -> {
                    item {
                        ToggleSettingRow(tr("privacy.incognito"), settings.incognito) { v ->
                            onPatchSettings { put("incognito", v) }
                        }
                        ToggleSettingRow(tr("mobile.save_history"), settings.historyEnabled) { v ->
                            onPatchSettings { put("history_enabled", v) }
                        }
                        ToggleSettingRow(tr("mobile.save_search_history"), settings.searchHistoryEnabled) { v ->
                            onPatchSettings { put("search_history_enabled", v) }
                        }
                        ToggleSettingRow(tr("mobile.ipv4_only"), settings.ipv4Only) { v ->
                            onPatchSettings { put("ipv4_only", v) }
                        }
                        Spacer(Modifier.height(10.dp))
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
                                Text(tr("mobile.export_backup"), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { importLauncher.launch(arrayOf("application/json", "text/*", "application/xml", "*/*")) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(tr("mobile.import_backup"), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${tr("mobile.db_size")}: ${dbStats.dbSizeLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        var cacheBytes by remember { mutableStateOf(0L) }
                        LaunchedEffect(Unit) {
                            cacheBytes = withContext(Dispatchers.IO) { AppImageLoader.cacheBytes(context) }
                        }
                        Text(
                            "Cache: ${android.text.format.Formatter.formatShortFileSize(context, cacheBytes)}",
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
                                Text(tr("mobile.trim_history_30d"), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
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
                                Text(tr("mobile.optimize_db"), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        WeTubeRepository.clearFeedCache().onSuccess { res ->
                                            withContext(Dispatchers.IO) { AppImageLoader.clearThumbnails(context) }
                                            cacheBytes = withContext(Dispatchers.IO) { AppImageLoader.cacheBytes(context) }
                                            statusMessage = "${tr("set.clear_feed_cache")}: ${res.removed}"
                                            onClearCaches()
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(tr("set.clear_feed_cache"), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        WeTubeRepository.clearStreamCache().onSuccess { ok ->
                                            if (ok) {
                                                statusMessage = tr("set.clear_stream_cache")
                                            }
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(tr("set.clear_stream_cache"), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                            }
                        }
                        statusMessage?.let { msg ->
                            Spacer(Modifier.height(8.dp))
                            Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                SettingsCategory.Effects -> {
                    item {
                        ToggleSettingRow(
                            title = trx("mobile.fx_master"),
                            subtitle = trx("mobile.fx_master_sub"),
                            checked = fxConfig.enabled,
                            onToggle = { onFxConfigChange(fxConfig.copy(enabled = it)) }
                        )
                    }
                    if (fxConfig.systemReducedMotion) {
                        item {
                            Text(
                                trx("mobile.fx_system_motion"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val subs = listOf(
                        Triple("mobile.fx_haptics", fxConfig.haptics, { c: UiFxConfig, v: Boolean -> c.copy(haptics = v) }),
                        Triple("mobile.fx_press", fxConfig.pressScale, { c: UiFxConfig, v: Boolean -> c.copy(pressScale = v) }),
                        Triple("mobile.fx_entrance", fxConfig.entrance, { c: UiFxConfig, v: Boolean -> c.copy(entrance = v) }),
                        Triple("mobile.fx_shimmer", fxConfig.shimmer, { c: UiFxConfig, v: Boolean -> c.copy(shimmer = v) }),
                        Triple("mobile.fx_like_burst", fxConfig.likeBurst, { c: UiFxConfig, v: Boolean -> c.copy(likeBurst = v) }),
                        Triple("mobile.fx_nav_bounce", fxConfig.navBounce, { c: UiFxConfig, v: Boolean -> c.copy(navBounce = v) }),
                        Triple("mobile.fx_playing_bars", fxConfig.playingBars, { c: UiFxConfig, v: Boolean -> c.copy(playingBars = v) }),
                        Triple("mobile.fx_dynamic_accent", fxConfig.dynamicAccent, { c: UiFxConfig, v: Boolean -> c.copy(dynamicAccent = v) })
                    )
                    items(subs.size) { i ->
                        val (key, value, apply) = subs[i]
                        ToggleSettingRow(
                            title = tr(key),
                            subtitle = tr(key + "_sub"),
                            checked = value,
                            enabled = fxConfig.enabled,
                            onToggle = { onFxConfigChange(apply(fxConfig, it)) }
                        )
                    }
                }

                SettingsCategory.About -> {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            WeTubeLogoMark(accentHex = settings.accent, size = 36.dp)
                            Column {
                                val displayVer = appUpdater.effectiveVersion(settings.version)
                                Text("WeTube Stream Android v$displayVer (${appUpdater.devicePrimaryAbi}) • by WFS Project", style = MaterialTheme.typography.bodyMedium)
                                Text("Shared Rust Core (`wetube-core`) + Jetpack Compose + Media3 ExoPlayer", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        // the lockup is drawn for a white background, in both themes
                        Surface(color = Color.White, shape = RoundedCornerShape(12.dp)) {
                            Image(
                                painter = painterResource(R.drawable.project_by_wfs),
                                contentDescription = "Project by WFS",
                                modifier = Modifier.width(220.dp).padding(4.dp),
                                contentScale = ContentScale.FillWidth
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        val updStatus = appUpdater.status
                        val currentAppVer = appUpdater.effectiveVersion(settings.version)
                        val (updText, isOutdated) = when (updStatus) {
                            AndroidUpdateStatus.Idle -> "v$currentAppVer • ${AppUpdater.REPO}" to false
                            AndroidUpdateStatus.Checking -> "${tr("mobile.check_updates")}…" to false
                            is AndroidUpdateStatus.UpToDate -> {
                                val tag = updStatus.latestTag
                                (if (tag != null) "${tr("mobile.up_to_date")} ($tag)" else "${tr("mobile.up_to_date")} (v$currentAppVer)") to false
                            }
                            is AndroidUpdateStatus.Available -> "${tr("mobile.outdated")}: ${updStatus.release.tag}" to true
                            is AndroidUpdateStatus.Downloading -> if (updStatus.progress < 0f) {
                                "Downloading ${updStatus.release.tag}…" to true
                            } else {
                                "Downloading ${updStatus.release.tag} (${(updStatus.progress * 100f).toInt()}%)" to true
                            }
                            is AndroidUpdateStatus.ReadyToInstall -> "Ready to install ${updStatus.release.tag}" to true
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
                        if (updStatus is AndroidUpdateStatus.Downloading) {
                            Spacer(Modifier.height(10.dp))
                            UpdateDownloadPanel(appUpdater, tr)
                        }
                        Spacer(Modifier.height(6.dp))
                        ToggleSettingRow(tr("mobile.auto_check_updates"), settings.checkUpdates) { v ->
                            onPatchSettings { put("check_updates", v) }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            tr("mobile.auto_download_updates"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            tr("mobile.auto_download_updates_desc"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            YouTubeCategoryChip(
                                label = tr("mobile.update_mode_manual"),
                                selected = !appUpdater.autoDownloadUpdates,
                                onClick = { appUpdater.updateAutoDownloadUpdates(false) }
                            )
                            YouTubeCategoryChip(
                                label = tr("mobile.update_mode_auto"),
                                selected = appUpdater.autoDownloadUpdates,
                                onClick = { appUpdater.updateAutoDownloadUpdates(true) }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                enabled = updStatus !is AndroidUpdateStatus.Checking && updStatus !is AndroidUpdateStatus.Downloading,
                                onClick = { appUpdater.checkForUpdates(appUpdater.effectiveVersion(settings.version), manual = true) }
                            ) {
                                Text(tr("mobile.check_updates"), maxLines = 1)
                            }
                            if (updStatus is AndroidUpdateStatus.Available || updStatus is AndroidUpdateStatus.ReadyToInstall) {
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
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        WeTubeRepository.getDiagnosticReport()
                                            .onSuccess { report ->
                                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cb?.setPrimaryClip(ClipData.newPlainText("WeTube Diagnostic", report))
                                                statusMessage = tr("mobile.diagnostic_report")
                                            }
                                            .onFailure { e ->
                                                statusMessage = e.message
                                            }
                                    }
                                }
                            ) {
                                Text(tr("mobile.diagnostic_report"), maxLines = 1)
                            }
                        }
                        statusMessage?.let { msg ->
                            Spacer(Modifier.height(8.dp))
                            Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
            val activePhoneCat = if (!useTwoPane) selectedPhoneCategory else null
            if (onBack != null || activePhoneCat != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        if (activePhoneCat != null) selectedPhoneCategory = null else onBack?.invoke()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("mobile.back"))
                    }
                    Text(
                        text = if (activePhoneCat != null) tr(activePhoneCat.titleKey) else tr("nav.settings"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                HorizontalDivider()
            }

            if (useTwoPane || activePhoneCat == null) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(tr("set.search_placeholder"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = tr("common.clear"))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            val settingsBottomPad = LocalBottomOverlayPadding.current.coerceAtLeast(24.dp)
            val trimmedSearch = searchQuery.trim()
            if (trimmedSearch.isNotEmpty() && (useTwoPane || activePhoneCat == null)) {
                val searchIndex = listOf(
                    "mobile.account" to SettingsCategory.General,
                    "mobile.web_history" to SettingsCategory.General,
                    "set.ui_lang" to SettingsCategory.General,
                    "set.region" to SettingsCategory.General,
                    "set.content_lang" to SettingsCategory.General,
                    "set.continue_watching" to SettingsCategory.General,
                    "set.theme" to SettingsCategory.General,
                    "theme.oled" to SettingsCategory.General,
                    "theme.high_contrast" to SettingsCategory.General,
                    "mobile.dynamic_color" to SettingsCategory.General,
                    "set.accent" to SettingsCategory.General,
                    "mobile.tablet_mode" to SettingsCategory.TabletMode,
                    "mobile.tablet_layout_mode" to SettingsCategory.TabletMode,
                    "mobile.tablet_nav_style" to SettingsCategory.TabletMode,
                    "mobile.tablet_grid_columns" to SettingsCategory.TabletMode,
                    "mobile.tablet_watch_layout" to SettingsCategory.TabletMode,
                    "mobile.tablet_pip_size" to SettingsCategory.TabletMode,
                    "mobile.tablet_top_search" to SettingsCategory.TabletMode,
                    "player.quality" to SettingsCategory.Playback,
                    "mobile.default_speed" to SettingsCategory.Playback,
                    "mobile.remember_channel_speed" to SettingsCategory.Playback,
                    "mobile.seek_step" to SettingsCategory.Playback,
                    "mobile.audio_fx" to SettingsCategory.Playback,
                    "mobile.stable_volume" to SettingsCategory.Playback,
                    "mobile.audio_boost" to SettingsCategory.Playback,
                    "mobile.eq_preset" to SettingsCategory.Playback,
                    "mobile.eq_custom" to SettingsCategory.Playback,
                    "mobile.karaoke_mode" to SettingsCategory.Playback,
                    "mobile.auto_advance" to SettingsCategory.Playback,
                    "mobile.exit_fullscreen_at_end" to SettingsCategory.Playback,
                    "mobile.resume_playback" to SettingsCategory.Playback,
                    "mobile.bg_play" to SettingsCategory.Playback,
                    "mobile.ambient_mode" to SettingsCategory.Playback,
                    "mobile.jump_ahead" to SettingsCategory.Playback,
                    "mobile.heatmap" to SettingsCategory.Playback,
                    "mobile.show_storyboard" to SettingsCategory.Playback,
                    "mobile.dearrow_titles" to SettingsCategory.SponsorBlock,
                    "mobile.dearrow_thumbnails" to SettingsCategory.SponsorBlock,
                    "mobile.ryd_toggle" to SettingsCategory.SponsorBlock,
                    "player.captions" to SettingsCategory.Captions,
                    "mobile.caption_size" to SettingsCategory.Captions,
                    "mobile.caption_bg_opacity" to SettingsCategory.Captions,
                    "mobile.wifi_only_downloads" to SettingsCategory.Downloads,
                    "mobile.smart_downloads" to SettingsCategory.Downloads,
                    "sec.sponsorblock" to SettingsCategory.SponsorBlock,
                    "mobile.sb_autoskip" to SettingsCategory.SponsorBlock,
                    "mobile.sb_stats" to SettingsCategory.SponsorBlock,
                    "mobile.hide_shorts" to SettingsCategory.ContentFilters,
                    "mobile.hide_live" to SettingsCategory.ContentFilters,
                    "mobile.hide_watched_feed" to SettingsCategory.ContentFilters,
                    "mobile.hide_related" to SettingsCategory.ContentFilters,
                    "mobile.hide_comments" to SettingsCategory.ContentFilters,
                    "mobile.hide_view_counts" to SettingsCategory.ContentFilters,
                    "mobile.blocked_keywords" to SettingsCategory.ContentFilters,
                    "mobile.blocked_channels" to SettingsCategory.ContentFilters,
                    "privacy.incognito" to SettingsCategory.PrivacyData,
                    "mobile.save_history" to SettingsCategory.PrivacyData,
                    "mobile.ipv4_only" to SettingsCategory.PrivacyData,
                    "mobile.backup_restore" to SettingsCategory.PrivacyData,
                    "set.clear_feed_cache" to SettingsCategory.PrivacyData,
                    "set.clear_stream_cache" to SettingsCategory.PrivacyData,
                    "mobile.check_updates" to SettingsCategory.About,
                    "mobile.auto_check_updates" to SettingsCategory.About,
                    "mobile.auto_download_updates" to SettingsCategory.About,
                    "mobile.diagnostic_report" to SettingsCategory.About
                )
                val matches = searchIndex.filter { (key, cat) ->
                    tr(key).contains(trimmedSearch, ignoreCase = true) ||
                        tr(cat.titleKey).contains(trimmedSearch, ignoreCase = true) ||
                        key.contains(trimmedSearch, ignoreCase = true)
                }.distinctBy { it.first }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = settingsBottomPad)
                ) {
                    if (matches.isEmpty()) {
                        item {
                            Text(
                                text = tr("mobile.no_results"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    } else {
                        items(matches, key = { it.first }) { (key, cat) ->
                            SettingsCategoryRow(
                                icon = cat.icon,
                                title = tr(key),
                                subtitle = tr(cat.titleKey),
                                selected = false,
                                onClick = {
                                    searchQuery = ""
                                    selectedTabletCategory = cat
                                    selectedPhoneCategory = cat
                                }
                            )
                        }
                    }
                }
            } else if (useTwoPane) {
                Row(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        modifier = Modifier.weight(0.36f).fillMaxHeight(),
                        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = settingsBottomPad)
                    ) {
                        val categories = SettingsCategory.entries
                        categories.forEachIndexed { idx, cat ->
                            val showGroupHeader = idx == 0 || categories[idx - 1].group != cat.group
                            if (showGroupHeader && cat.group > 0) {
                                item(key = "grp_div_${cat.group}") {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                    )
                                }
                            }
                            item(key = cat.name) {
                                val selected = selectedTabletCategory == cat
                                SettingsCategoryRow(
                                    icon = cat.icon,
                                    title = tr(cat.titleKey),
                                    subtitle = null,
                                    selected = selected,
                                    onClick = {
                                        selectedTabletCategory = cat
                                        selectedPhoneCategory = cat
                                    }
                                )
                            }
                        }
                        if (onOpenCast != null) {
                            item(key = "watch_on_tv") {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                )
                                SettingsCategoryRow(
                                    icon = Icons.Default.Cast,
                                    title = tr("mobile.cast_remote"),
                                    subtitle = null,
                                    selected = false,
                                    onClick = onOpenCast
                                )
                            }
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    renderCategoryContent(
                        cat = selectedTabletCategory,
                        modifier = Modifier.weight(0.64f)
                    )
                }
            } else if (selectedPhoneCategory != null) {
                renderCategoryContent(
                    cat = selectedPhoneCategory!!,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = settingsBottomPad)
                ) {
                    SettingsCategory.entries.forEach { cat ->
                        item(key = cat.name) {
                            SettingsCategoryRow(
                                icon = cat.icon,
                                title = tr(cat.titleKey),
                                subtitle = categorySubtitle(cat),
                                selected = false,
                                onClick = {
                                    selectedPhoneCategory = cat
                                    selectedTabletCategory = cat
                                }
                            )
                        }
                    }
                    if (onOpenCast != null) {
                        item(key = "watch_on_tv") {
                            SettingsCategoryRow(
                                icon = Icons.Default.Cast,
                                title = tr("mobile.cast_remote"),
                                subtitle = null,
                                selected = false,
                                onClick = onOpenCast
                            )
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
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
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
private fun SettingsCategoryRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    enabled: Boolean = true,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onToggle)
    }
}
