package com.wfsproject.wetubestream.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class AndroidReleaseAsset(
    val name: String,
    val url: String,
    val size: Long,
    val sha256: String?,
    val abiLabel: String
)

data class AndroidReleaseInfo(
    val tag: String,
    val name: String,
    val notes: String,
    val pageUrl: String,
    val prerelease: Boolean,
    val asset: AndroidReleaseAsset?
)

sealed interface AndroidUpdateStatus {
    data object Idle : AndroidUpdateStatus
    data object Checking : AndroidUpdateStatus
    data class UpToDate(val latestTag: String?) : AndroidUpdateStatus
    data class Available(val release: AndroidReleaseInfo) : AndroidUpdateStatus
    data class Downloading(val release: AndroidReleaseInfo, val progress: Float) : AndroidUpdateStatus
    data class ReadyToInstall(val release: AndroidReleaseInfo, val apkFile: File) : AndroidUpdateStatus
    data class Error(val message: String, val release: AndroidReleaseInfo? = null) : AndroidUpdateStatus
}

class AppUpdater(private val appContext: Context) {
    companion object {
        const val REPO = "wawan-wfs/WeTube-Stream"
        const val REPO_URL = "https://github.com/$REPO"
        const val RELEASES_URL = "$REPO_URL/releases"
        private const val PREFS = "wetube_updater"
        private const val KEY_SKIPPED_TAG = "skipped_tag"
        private const val KEY_AUTO_DOWNLOAD_UPDATES = "auto_download_updates"

        internal fun compareVersions(a: String, b: String): Int {
            val pa = parseVersion(a)
            val pb = parseVersion(b)
            for (i in pa.indices) {
                val cmp = pa[i].compareTo(pb[i])
                if (cmp != 0) return cmp
            }
            return 0
        }

        private fun parseVersion(raw: String): LongArray {
            val clean = raw.trim().trimStart('v', 'V')
            val dash = clean.indexOf('-')
            val core = if (dash >= 0) clean.substring(0, dash) else clean
            val pre = (if (dash >= 0) clean.substring(dash + 1) else "").lowercase()
            val parts = core.split('.').map { it.toLongOrNull() ?: 0L }
            val major = parts.getOrElse(0) { 0L }
            val minor = parts.getOrElse(1) { 0L }
            val patch = parts.getOrElse(2) { 0L }
            val stage = when {
                pre.isEmpty() -> 9L
                pre.startsWith("rc") -> 3L
                pre.startsWith("beta") -> 2L
                pre.startsWith("alpha") -> 1L
                else -> 0L
            }
            val preNum = pre.filter { it.isDigit() }.toLongOrNull() ?: 0L
            return longArrayOf(major, minor, patch, stage, preNum)
        }

        internal fun selectBestApk(
            parsed: List<AndroidReleaseAsset>,
            supportedAbis: List<String>
        ): AndroidReleaseAsset? {
            for (abi in supportedAbis) {
                parsed.firstOrNull { it.abiLabel == abi }?.let { return it }
            }
            return parsed.firstOrNull { it.abiLabel == "universal" } ?: parsed.firstOrNull()
        }

        internal fun unescapeBasicHtml(raw: String): String =
            raw.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")

        internal fun stripHtmlTags(raw: String): String {
            val withNewlines = raw.replace(Regex("""(?i)<br\s*/?>|</p>|</li>|</h[1-6]>|</tr>"""), "\n")
            return withNewlines
                .replace(Regex("""<[^>]+>"""), "")
                .replace(Regex("""\n{3,}"""), "\n\n")
                .trim()
        }

        internal fun apkAssetFromMeta(
            name: String,
            url: String,
            size: Long,
            sha256: String?
        ): AndroidReleaseAsset? {
            if (!name.endsWith(".apk", ignoreCase = true)) return null
            if (name.contains('/') || name.contains('\\') || name.contains(':') || name.startsWith('.')) {
                return null
            }
            if (!url.startsWith("https://github.com/$REPO/releases/download/")) return null
            val normalizedSha = sha256
                ?.removePrefix("sha256:")
                ?.lowercase()
                ?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
            val lower = name.lowercase()
            val abi = when {
                lower.contains("arm64-v8a") -> "arm64-v8a"
                lower.contains("armeabi-v7a") -> "armeabi-v7a"
                lower.contains("x86_64") -> "x86_64"
                lower.contains("universal") -> "universal"
                else -> "universal"
            }
            return AndroidReleaseAsset(name = name, url = url, size = size, sha256 = normalizedSha, abiLabel = abi)
        }

        internal fun isTrustedDownloadUrl(url: String): Boolean {
            val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true) || uri.userInfo != null) return false
            val host = uri.host?.trimEnd('.')?.lowercase() ?: return false
            return host == "github.com" ||
                host == "githubusercontent.com" ||
                host.endsWith(".githubusercontent.com")
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs by lazy { appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private var autoChecked = false

    var status by mutableStateOf<AndroidUpdateStatus>(AndroidUpdateStatus.Idle)
        private set

    var showUpdateDialog by mutableStateOf(false)
    var pendingApkFile by mutableStateOf<File?>(null)
        private set
    var autoDownloadUpdates by mutableStateOf(prefs.getBoolean(KEY_AUTO_DOWNLOAD_UPDATES, false))
        private set

    fun updateAutoDownloadUpdates(enabled: Boolean) {
        autoDownloadUpdates = enabled
        prefs.edit().putBoolean(KEY_AUTO_DOWNLOAD_UPDATES, enabled).apply()
    }

    val devicePrimaryAbi: String
        get() = Build.SUPPORTED_ABIS.firstOrNull()?.takeIf { it.isNotBlank() } ?: "universal"

    fun autoCheckIfEnabled(currentVersion: String) {
        if (autoChecked) return
        autoChecked = true
        scope.launch {
            delay(5_000L)
            checkForUpdates(currentVersion = currentVersion, manual = false)
        }
    }

    fun checkForUpdates(currentVersion: String, manual: Boolean) {
        if (status is AndroidUpdateStatus.Checking || status is AndroidUpdateStatus.Downloading) return
        status = AndroidUpdateStatus.Checking
        scope.launch {
            val res = withContext(Dispatchers.IO) { fetchLatestRelease(currentVersion) }
            res.fold(
                onSuccess = { (latestTag, release) ->
                    if (release != null) {
                        val skipped = prefs.getString(KEY_SKIPPED_TAG, null)
                        if (!manual && autoDownloadUpdates && skipped != release.tag && release.asset != null) {
                            downloadAndInstall(release, autoLaunchInstaller = false)
                        } else {
                            status = AndroidUpdateStatus.Available(release)
                            if (manual || skipped != release.tag) {
                                showUpdateDialog = true
                            }
                        }
                    } else {
                        status = AndroidUpdateStatus.UpToDate(latestTag)
                    }
                },
                onFailure = { e ->
                    status = if (manual) {
                        AndroidUpdateStatus.Error(e.message ?: "Update check failed")
                    } else {
                        AndroidUpdateStatus.Idle
                    }
                }
            )
        }
    }

    fun skipVersion(tag: String) {
        prefs.edit().putString(KEY_SKIPPED_TAG, tag).apply()
        showUpdateDialog = false
    }

    fun downloadAndInstall(release: AndroidReleaseInfo, autoLaunchInstaller: Boolean = true) {
        if (status is AndroidUpdateStatus.Downloading) return
        val existing = (status as? AndroidUpdateStatus.ReadyToInstall)?.takeIf {
            it.release.tag == release.tag && it.apkFile.exists()
        }
        if (existing != null) {
            launchApkInstaller(existing.apkFile, existing.release)
            return
        }
        val asset = release.asset
        if (asset == null) {
            openPage(release.pageUrl.ifBlank { RELEASES_URL })
            showUpdateDialog = false
            return
        }
        status = AndroidUpdateStatus.Downloading(release, -1f)
        scope.launch {
            val dl = withContext(Dispatchers.IO) {
                downloadVerifiedApk(asset) { p ->
                    scope.launch {
                        if (status is AndroidUpdateStatus.Downloading) {
                            status = AndroidUpdateStatus.Downloading(release, p)
                        }
                    }
                }
            }
            dl.fold(
                onSuccess = { file ->
                    if (!isApkSignatureCompatible(file)) {
                        file.delete()
                        pendingApkFile = null
                        status = AndroidUpdateStatus.Error(
                            message = "Signing key mismatch (migrating from an older debug-signed build). Export backup JSON in Settings, uninstall the old app once, then install ${release.tag} from GitHub Releases. Future updates will install in place.",
                            release = release
                        )
                        return@fold
                    }
                    prefs.edit().remove(KEY_SKIPPED_TAG).apply()
                    pendingApkFile = file
                    status = AndroidUpdateStatus.ReadyToInstall(release, file)
                    if (autoLaunchInstaller) {
                        launchApkInstaller(file, release)
                    } else {
                        showUpdateDialog = true
                    }
                },
                onFailure = { e ->
                    status = AndroidUpdateStatus.Error(
                        message = e.message ?: "Download failed",
                        release = release
                    )
                }
            )
        }
    }

    fun retryPendingInstall() {
        val st = status as? AndroidUpdateStatus.ReadyToInstall
        val file = st?.apkFile ?: pendingApkFile ?: return
        val rel = st?.release ?: return
        if (file.exists()) {
            launchApkInstaller(file, rel)
        } else {
            pendingApkFile = null
            status = AndroidUpdateStatus.Available(rel)
        }
    }

    fun openReleasesPage() {
        openPage(RELEASES_URL)
    }

    private fun openPage(url: String) {
        val safeUrl = if (url == REPO_URL || url.startsWith("$REPO_URL/")) url else RELEASES_URL
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }
    }

    private fun fetchLatestRelease(currentVersion: String): Result<Pair<String?, AndroidReleaseInfo?>> = runCatching {
        val apiUrl = URL("https://api.github.com/repos/$REPO/releases?per_page=15")
        val conn = (apiUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "WeTubeStream-Android/$currentVersion")
        }
        val code: Int
        val body: String
        try {
            code = conn.responseCode
            body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
        } finally {
            conn.disconnect()
        }
        if (code == 403 || code == 429) {
            return@runCatching runCatching { fetchLatestReleaseViaWeb(currentVersion) }.getOrElse {
                error("GitHub API rate limit exceeded (HTTP $code). Tap GitHub Releases to check manually.")
            }
        }
        if (code !in 200..299) {
            error("GitHub HTTP $code")
        }
        val arr = Json.parseToJsonElement(body).jsonArray
        var bestTag: String? = null
        var bestObj: JsonObject? = null
        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            if (obj["draft"]?.jsonPrimitive?.booleanOrNull == true) continue
            val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull ?: continue
            if (bestTag == null || compareVersions(tag, bestTag) > 0) {
                bestTag = tag
                bestObj = obj
            }
        }
        if (bestTag == null || bestObj == null || compareVersions(bestTag, currentVersion) <= 0) {
            return@runCatching bestTag to null
        }
        val name = bestObj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: bestTag
        val notes = bestObj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val page = bestObj["html_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: RELEASES_URL
        val prerelease = bestObj["prerelease"]?.jsonPrimitive?.booleanOrNull == true
        val assets = bestObj["assets"] as? JsonArray ?: JsonArray(emptyList())
        val picked = pickBestApkAsset(assets, Build.SUPPORTED_ABIS.toList())
        bestTag to AndroidReleaseInfo(
            tag = bestTag,
            name = name,
            notes = notes,
            pageUrl = page,
            prerelease = prerelease,
            asset = picked
        )
    }

    private data class AtomReleaseEntry(
        val tag: String,
        val title: String,
        val notes: String
    )

    private fun httpGetText(url: String, userAgent: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", userAgent)
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                error("HTTP $code")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchLatestReleaseViaWeb(currentVersion: String): Pair<String?, AndroidReleaseInfo?> {
        val ua = "WeTubeStream-Android/$currentVersion"
        val atomXml = httpGetText("$REPO_URL/releases.atom", ua)
        val entryRegex = Regex("""<entry>([\s\S]*?)</entry>""")
        val idTagRegex = Regex("""<id>tag:github\.com,2008:Repository/\d+/([^<]+)</id>""")
        val linkTagRegex = Regex("""<link[^>]+href="https://github\.com/${Regex.escape(REPO)}/releases/tag/([^"]+)"""")
        val titleRegex = Regex("""<title>([\s\S]*?)</title>""")
        val contentRegex = Regex("""<content[^>]*>([\s\S]*?)</content>""")

        val entries = entryRegex.findAll(atomXml).mapNotNull { match ->
            val block = match.groupValues[1]
            val tag = (idTagRegex.find(block)?.groupValues?.get(1)
                ?: linkTagRegex.find(block)?.groupValues?.get(1))
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val rawTitle = titleRegex.find(block)?.groupValues?.get(1).orEmpty()
            val title = unescapeBasicHtml(rawTitle).trim()
            val rawContent = contentRegex.find(block)?.groupValues?.get(1).orEmpty()
            val notes = unescapeBasicHtml(stripHtmlTags(unescapeBasicHtml(rawContent)))
            AtomReleaseEntry(tag = tag, title = title, notes = notes)
        }
            .distinctBy { it.tag }
            .sortedWith { a, b -> compareVersions(b.tag, a.tag) }
            .take(5)
            .toList()

        for (entry in entries) {
            val encodedTag = Uri.encode(entry.tag)
            val html = runCatching {
                httpGetText("$REPO_URL/releases/expanded_assets/$encodedTag", ua)
            }.getOrNull() ?: continue
            val hrefRegex = Regex("""href="(/${Regex.escape(REPO)}/releases/download/${Regex.escape(entry.tag)}/([^"/?#]+))"""")
            val filenames = hrefRegex.findAll(html).map { it.groupValues[2] }.distinct().toList()
            if (filenames.isEmpty()) continue

            if (compareVersions(entry.tag, currentVersion) <= 0) {
                return entry.tag to null
            }

            val shaMap = if (filenames.contains("SHA256SUMS.txt")) {
                runCatching {
                    val sumsText = httpGetText("$REPO_URL/releases/download/$encodedTag/SHA256SUMS.txt", ua)
                    val lineRegex = Regex("""^([0-9a-fA-F]{64})\s+\*?(.+)$""")
                    buildMap {
                        for (line in sumsText.lineSequence()) {
                            val m = lineRegex.matchEntire(line.trim()) ?: continue
                            put(m.groupValues[2].trim(), m.groupValues[1].lowercase())
                        }
                    }
                }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }

            val parsed = filenames.mapNotNull { fileName ->
                apkAssetFromMeta(
                    name = fileName,
                    url = "$REPO_URL/releases/download/$encodedTag/$fileName",
                    size = 0L,
                    sha256 = shaMap[fileName]
                )
            }
            val picked = selectBestApk(parsed, Build.SUPPORTED_ABIS.toList())
            return entry.tag to AndroidReleaseInfo(
                tag = entry.tag,
                name = entry.title.ifBlank { entry.tag },
                notes = entry.notes,
                pageUrl = "$REPO_URL/releases/tag/$encodedTag",
                prerelease = entry.tag.contains('-'),
                asset = picked
            )
        }
        return null to null
    }

    internal fun selectBestApk(
        parsed: List<AndroidReleaseAsset>,
        supportedAbis: List<String>
    ): AndroidReleaseAsset? = Companion.selectBestApk(parsed, supportedAbis)

    private fun pickBestApkAsset(assets: JsonArray, supportedAbis: List<String>): AndroidReleaseAsset? {
        val parsed = assets.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url = obj["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val sha = obj["digest"]?.jsonPrimitive?.contentOrNull
            val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L
            apkAssetFromMeta(name = name, url = url, size = size, sha256 = sha)
        }
        return selectBestApk(parsed, supportedAbis)
    }

    private fun openTrustedDownloadConnection(initialUrl: String): HttpURLConnection {
        var cur = initialUrl
        repeat(6) {
            require(isTrustedDownloadUrl(cur)) { "Untrusted update download URL host" }
            val conn = (URL(cur).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "WeTubeStream-Android")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error("Empty redirect location")
                cur = URL(URL(cur), loc).toString()
            } else {
                return conn
            }
        }
        error("Too many redirects while downloading update")
    }

    private fun downloadVerifiedApk(
        asset: AndroidReleaseAsset,
        onProgress: (Float) -> Unit
    ): Result<File> = runCatching {
        val wantSha = asset.sha256
            ?.takeIf { it.length == 64 }
            ?: error("Missing SHA-256 checksum for release asset")
        val dir = File(appContext.cacheDir, "updates")
        if (dir.exists()) {
            dir.listFiles()?.forEach { it.delete() }
        } else {
            dir.mkdirs()
        }
        val outFile = File(dir, asset.name)
        val conn = openTrustedDownloadConnection(asset.url)
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Download HTTP $code")
            }
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: asset.size
            var done = 0L
            var lastPct = -1
            conn.inputStream.use { inp ->
                outFile.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0L) {
                            val pct = ((done * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(done.toFloat() / total.toFloat())
                            }
                        } else if (lastPct != -2) {
                            lastPct = -2
                            onProgress(-1f)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (asset.size > 0L && outFile.length() != asset.size) {
            outFile.delete()
            error("Incomplete download")
        }
        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
        if (actualSha != wantSha) {
            outFile.delete()
            error("Checksum verification failed")
        }
        outFile
    }

    @Suppress("DEPRECATION")
    private fun certDigestsFromPackageInfo(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.let { si ->
                if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            }
        } else {
            info.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { sig ->
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun isApkSignatureCompatible(apkFile: File): Boolean {
        val pm = appContext.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val installedInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(appContext.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(appContext.packageName, flags)
            }
        }.getOrNull()
        val archiveInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            }
        }.getOrNull()
        val installed = certDigestsFromPackageInfo(installedInfo)
        val archive = certDigestsFromPackageInfo(archiveInfo)
        if (installed.isEmpty() || archive.isEmpty()) return false
        return installed.any { it in archive }
    }

    private fun launchApkInstaller(apkFile: File, release: AndroidReleaseInfo) {
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            runCatching {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(permIntent)
            }.onFailure { e ->
                status = AndroidUpdateStatus.Error(
                    message = e.message ?: "Unable to open install permission settings",
                    release = release
                )
            }
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appContext.startActivity(installIntent)
            showUpdateDialog = false
        }.onFailure { e ->
            status = AndroidUpdateStatus.Error(
                message = e.message ?: "Unable to launch package installer",
                release = release
            )
        }
    }

    internal fun compareVersions(a: String, b: String): Int = Companion.compareVersions(a, b)

    fun release() {
        scope.cancel()
    }
}
