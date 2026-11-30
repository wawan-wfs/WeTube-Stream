package com.wfsproject.wetubestream.core

import android.content.Context
import android.content.Intent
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
    data class Error(val message: String) : AndroidUpdateStatus
}

class AppUpdater(private val appContext: Context) {
    companion object {
        const val REPO = "wawan-wfs/WeTube-Stream"
        const val REPO_URL = "https://github.com/$REPO"
        const val RELEASES_URL = "$REPO_URL/releases"
        private const val PREFS = "wetube_updater"
        private const val KEY_SKIPPED_TAG = "skipped_tag"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs by lazy { appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private var autoChecked = false

    var status by mutableStateOf<AndroidUpdateStatus>(AndroidUpdateStatus.Idle)
        private set

    var showUpdateDialog by mutableStateOf(false)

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
                        status = AndroidUpdateStatus.Available(release)
                        val skipped = prefs.getString(KEY_SKIPPED_TAG, null)
                        if (manual || skipped != release.tag) {
                            showUpdateDialog = true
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

    fun downloadAndInstall(release: AndroidReleaseInfo) {
        val asset = release.asset
        if (asset == null) {
            openPage(release.pageUrl.ifBlank { RELEASES_URL })
            showUpdateDialog = false
            return
        }
        status = AndroidUpdateStatus.Downloading(release, 0f)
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
                    prefs.edit().remove(KEY_SKIPPED_TAG).apply()
                    status = AndroidUpdateStatus.Available(release)
                    showUpdateDialog = false
                    launchApkInstaller(file)
                },
                onFailure = { e ->
                    status = AndroidUpdateStatus.Error(e.message ?: "Download failed")
                }
            )
        }
    }

    fun openReleasesPage() {
        openPage(RELEASES_URL)
    }

    private fun openPage(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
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
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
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

    private fun pickBestApkAsset(assets: JsonArray, supportedAbis: List<String>): AndroidReleaseAsset? {
        val parsed = assets.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url = obj["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!name.endsWith(".apk", ignoreCase = true)) return@mapNotNull null
            if (name.contains('/') || name.contains('\\') || name.contains(':') || name.startsWith('.')) {
                return@mapNotNull null
            }
            if (!url.startsWith("https://github.com/$REPO/releases/download/")) return@mapNotNull null
            val sha = obj["digest"]?.jsonPrimitive?.contentOrNull
                ?.removePrefix("sha256:")
                ?.lowercase()
                ?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
            val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L
            val lower = name.lowercase()
            val abi = when {
                lower.contains("arm64-v8a") -> "arm64-v8a"
                lower.contains("armeabi-v7a") -> "armeabi-v7a"
                lower.contains("x86_64") -> "x86_64"
                lower.contains("universal") -> "universal"
                else -> "universal"
            }
            AndroidReleaseAsset(name = name, url = url, size = size, sha256 = sha, abiLabel = abi)
        }
        for (abi in supportedAbis) {
            parsed.firstOrNull { it.abiLabel == abi }?.let { return it }
        }
        return parsed.firstOrNull { it.abiLabel == "universal" } ?: parsed.firstOrNull()
    }

    private fun downloadVerifiedApk(
        asset: AndroidReleaseAsset,
        onProgress: (Float) -> Unit
    ): Result<File> = runCatching {
        val dir = File(appContext.cacheDir, "updates")
        if (dir.exists()) {
            dir.listFiles()?.forEach { it.delete() }
        } else {
            dir.mkdirs()
        }
        val outFile = File(dir, asset.name)
        val conn = (URL(asset.url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "WeTubeStream-Android")
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            conn.disconnect()
            error("Download HTTP $code")
        }
        val total = (conn.contentLengthLong.takeIf { it > 0L } ?: asset.size).coerceAtLeast(1L)
        val digest = MessageDigest.getInstance("SHA-256")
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
                    val pct = ((done * 100L) / total).toInt().coerceIn(0, 100)
                    if (pct != lastPct) {
                        lastPct = pct
                        onProgress(done.toFloat() / total.toFloat())
                    }
                }
            }
        }
        conn.disconnect()
        if (asset.size > 0L && outFile.length() != asset.size) {
            outFile.delete()
            error("Incomplete download")
        }
        val wantSha = asset.sha256
        if (wantSha != null) {
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (actualSha != wantSha) {
                outFile.delete()
                error("Checksum verification failed")
            }
        }
        outFile
    }

    private fun launchApkInstaller(apkFile: File) {
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(permIntent)
            return
        }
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
    }

    private fun compareVersions(a: String, b: String): Int {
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

    fun release() {
        scope.cancel()
    }
}
