package com.wfsproject.wetubestream.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.wfsproject.wetubestream.core.AuthStatusDto
import com.wfsproject.wetubestream.core.DeviceCodeDto
import com.wfsproject.wetubestream.core.LanguageOption
import com.wfsproject.wetubestream.core.WeTubeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val YOUTUBE_WEB_SIGN_IN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Ddesktop%26next%3Dhttps%253A%252F%252Fwww.youtube.com%252F"

@Composable
fun GoogleDeviceLoginDialog(
    tr: (String) -> String,
    onDismiss: () -> Unit,
    onSignedIn: (AuthStatusDto) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var attempt by remember { mutableIntStateOf(0) }
    var deviceCode by remember { mutableStateOf<DeviceCodeDto?>(null) }
    var loadingCode by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    LaunchedEffect(attempt) {
        loadingCode = true
        errorMsg = null
        deviceCode = null
        val dc = WeTubeRepository.authStartLogin().getOrElse { e ->
            loadingCode = false
            errorMsg = e.message ?: "Failed to start sign-in"
            return@LaunchedEffect
        }
        deviceCode = dc
        loadingCode = false

        val deadlineMs = System.currentTimeMillis() + dc.expiresIn.coerceAtLeast(60L) * 1000L
        var intervalSecs = dc.interval.coerceAtLeast(3L)
        var transientErrors = 0
        while (true) {
            delay(intervalSecs * 1000L)
            if (System.currentTimeMillis() > deadlineMs) {
                errorMsg = "The code expired. Try again."
                return@LaunchedEffect
            }
            WeTubeRepository.authPollLogin(dc).fold(
                onSuccess = { res ->
                    transientErrors = 0
                    when (res.status) {
                        "slow_down" -> intervalSecs += 2L
                        "done" -> {
                            syncing = true
                            WeTubeRepository.authSyncNow()
                            val updated = WeTubeRepository.getAuthStatus().getOrDefault(
                                AuthStatusDto(signedIn = true, account = res.account)
                            )
                            syncing = false
                            onSignedIn(updated)
                            return@LaunchedEffect
                        }
                    }
                },
                onFailure = { e ->
                    val msg = e.message ?: "Sign-in failed"
                    val fatal = msg.contains("expired", ignoreCase = true) ||
                        msg.contains("cancelled", ignoreCase = true) ||
                        msg.contains("denied", ignoreCase = true)
                    transientErrors++
                    if (fatal || transientErrors >= 4) {
                        errorMsg = msg
                        return@LaunchedEffect
                    }
                }
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("topbar.sign_in")) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    loadingCode -> {
                        Spacer(Modifier.height(8.dp))
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                    }
                    syncing -> {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(tr("mobile.sync_now"), style = MaterialTheme.typography.bodyMedium)
                    }
                    errorMsg != null -> {
                        Text(
                            errorMsg!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        OutlinedButton(onClick = { attempt++ }) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("common.retry"))
                        }
                    }
                    deviceCode != null -> {
                        val dc = deviceCode!!
                        Text(
                            tr("mobile.enter_code_at"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = dc.userCode,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp,
                                    letterSpacing = 2.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center
                                )
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(dc.userCode))
                                        copied = true
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                        contentDescription = tr("common.copy"),
                                        tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(dc.userCode))
                                copied = true
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(dc.verificationUrl))
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("mobile.open_browser"))
                        }
                        Text(
                            tr("mobile.account_desc"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr("common.cancel")) }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebWatchHistoryLoginSheet(
    tr: (String) -> String,
    onDismiss: () -> Unit,
    onConnected: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tabIdx by remember { mutableIntStateOf(0) }
    var verifying by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val cookiesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                verifying = true
                errorMsg = null
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val bytes = com.wfsproject.wetubestream.core.YouTubeUrlHelpers
                                .readStreamBounded(stream, 4 * 1024 * 1024)
                            bytes.toString(Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    verifying = false
                    errorMsg = "Could not read cookies file"
                    return@launch
                }
                WeTubeRepository.webImportCookiesTxt(text).fold(
                    onSuccess = { res ->
                        verifying = false
                        onConnected(res.accountName)
                    },
                    onFailure = { e ->
                        verifying = false
                        errorMsg = e.message ?: "Import failed"
                    }
                )
            }
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (tabIdx == 0) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            var currentWebView by remember { mutableStateOf<WebView?>(null) }
            val webHeight = (LocalConfiguration.current.screenHeightDp * 0.52f).dp.coerceIn(200.dp, 420.dp)
            BackHandler(enabled = tabIdx == 0 && currentWebView?.canGoBack() == true) {
                currentWebView?.goBack()
            }
            fun tryVerifyCookies(cm: CookieManager, requireFeedback: Boolean) {
                if (verifying) return
                runCatching { cm.flush() }
                val merged = com.wfsproject.wetubestream.core.YouTubeUrlHelpers.mergeCookieHeaders(
                    cm.getCookie("https://www.youtube.com").orEmpty(),
                    cm.getCookie("https://m.youtube.com").orEmpty()
                )
                val hasAuth = com.wfsproject.wetubestream.core.YouTubeUrlHelpers
                    .hasRequiredYouTubeWebCookies(merged, requireLoginInfo = !requireFeedback)
                if (!hasAuth) {
                    if (requireFeedback) {
                        errorMsg = tr("mobile.web_history_desc")
                    }
                    return
                }
                verifying = true
                errorMsg = null
                scope.launch {
                    WeTubeRepository.webConnectCookies(merged).fold(
                        onSuccess = { res ->
                            runCatching {
                                cm.removeAllCookies(null)
                                cm.flush()
                            }
                            verifying = false
                            onConnected(res.accountName)
                        },
                        onFailure = { e ->
                            verifying = false
                            errorMsg = e.message ?: "Session rejected"
                        }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    tr("mobile.web_history"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = tr("common.cancel"))
                }
            }
            Text(
                tr("mobile.web_history_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PrimaryTabRow(selectedTabIndex = tabIdx) {
                Tab(
                    selected = tabIdx == 0,
                    onClick = { tabIdx = 0; errorMsg = null },
                    text = { Text(tr("mobile.open_browser"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
                Tab(
                    selected = tabIdx == 1,
                    onClick = { tabIdx = 1; errorMsg = null },
                    text = { Text(tr("mobile.import_cookies"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
            errorMsg?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (tabIdx == 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(webHeight)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                currentWebView = this
                                isNestedScrollingEnabled = true
                                setOnTouchListener { v, _ ->
                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                    false
                                }
                                val cm = CookieManager.getInstance()
                                cm.setAcceptCookie(true)
                                cm.setAcceptThirdPartyCookies(this, true)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.userAgentString = com.wfsproject.wetubestream.core.YouTubeUrlHelpers
                                    .sanitizeWebViewUserAgent(settings.userAgentString)
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: android.webkit.WebResourceRequest?
                                    ): Boolean {
                                        val uri = request?.url ?: return true
                                        if (!uri.scheme.equals("https", ignoreCase = true)) return true
                                        return !com.wfsproject.wetubestream.core.YouTubeUrlHelpers
                                            .isAllowedGoogleAuthHost(uri.host)
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        val host = Uri.parse(url ?: "").host
                                        if (com.wfsproject.wetubestream.core.YouTubeUrlHelpers.isYouTubeWebHost(host)) {
                                            tryVerifyCookies(cm, requireFeedback = false)
                                        }
                                    }
                                }
                                loadUrl(YOUTUBE_WEB_SIGN_IN_URL)
                            }
                        },
                        onRelease = { wv ->
                            if (currentWebView === wv) currentWebView = null
                            wv.stopLoading()
                            wv.destroy()
                        },
                        modifier = Modifier.fillMaxWidth().height(webHeight)
                    )
                    if (verifying) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                OutlinedButton(
                    onClick = { tryVerifyCookies(CookieManager.getInstance(), requireFeedback = true) },
                    enabled = !verifying,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(tr("mobile.verify_connect"))
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Default.FileOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            tr("mobile.web_history_desc"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { cookiesLauncher.launch(arrayOf("text/*", "*/*")) },
                            enabled = !verifying,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (verifying) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(tr("mobile.import_cookies"))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountQuickSheet(
    authStatus: AuthStatusDto,
    tr: (String) -> String,
    syncing: Boolean,
    onDismiss: () -> Unit,
    onSignInGoogle: () -> Unit,
    onSyncNow: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onConnectWeb: () -> Unit,
    onDisconnectWeb: () -> Unit,
    languages: List<LanguageOption> = emptyList(),
    currentLang: String = "en",
    onSwitchLanguage: ((String) -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val acc = authStatus.account
                if (authStatus.signedIn && acc != null) {
                    ChannelAvatar(name = acc.name, avatarUrl = acc.avatar, size = 46.dp)
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(30.dp))
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (authStatus.signedIn) {
                            authStatus.account?.name?.ifBlank { tr("mobile.account") } ?: tr("mobile.account")
                        } else {
                            tr("mobile.account")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (authStatus.signedIn) {
                            authStatus.account?.handle ?: tr("mobile.account_desc")
                        } else {
                            tr("mobile.account_desc")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (authStatus.signedIn) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onSyncNow,
                        enabled = !syncing,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (syncing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(tr("mobile.sync_now"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onSignOutGoogle,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("mobile.sign_out"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                Button(
                    onClick = {
                        onDismiss()
                        onSignInGoogle()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("topbar.sign_in"))
                }
            }
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("mobile.web_history"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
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
                    OutlinedButton(onClick = onDisconnectWeb) {
                        Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("mobile.disconnect"))
                    }
                } else {
                    OutlinedButton(onClick = {
                        onDismiss()
                        onConnectWeb()
                    }) {
                        Text(tr("mobile.connect"))
                    }
                }
            }
            if ((languages.isNotEmpty() && onSwitchLanguage != null) || onOpenSettings != null) {
                var langDropdownOpen by remember { mutableStateOf(false) }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (languages.isNotEmpty() && onSwitchLanguage != null) {
                        Box(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { langDropdownOpen = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("set.ui_lang"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            DropdownMenu(expanded = langDropdownOpen, onDismissRequest = { langDropdownOpen = false }) {
                                languages.forEach { lang ->
                                    DropdownMenuItem(
                                        text = { Text(if (lang.code == currentLang) "✓ ${lang.name}" else lang.name) },
                                        onClick = {
                                            langDropdownOpen = false
                                            onSwitchLanguage(lang.code)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    if (onOpenSettings != null) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenSettings()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("nav.settings"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
