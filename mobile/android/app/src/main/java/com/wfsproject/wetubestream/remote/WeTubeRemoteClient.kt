package com.wfsproject.wetubestream.remote

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wfsproject.wetubestream.core.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.LinkedHashMap

data class ParsedPairUri(
    val host: String,
    val port: Int,
    val pin: String
)

private val MDNS_LOCAL_HOST_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*\\.local$")

internal fun isValidRemoteHost(host: String): Boolean {
    val h = host.trim()
    if (h.isEmpty() || h.length > 253) return false
    if (h.any { it.isWhitespace() || it == '/' || it == '?' || it == '#' || it == '@' || it.isISOControl() }) {
        return false
    }
    val parts = h.split('.')
    if (parts.size == 4 && parts.all { it.isNotEmpty() && it.length <= 3 && it.all(Char::isDigit) }) {
        val octets = parts.mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 0..255 } }
        if (octets.size != 4) return false
        val a = octets[0]
        val b = octets[1]
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }
    return MDNS_LOCAL_HOST_REGEX.matches(h)
}

fun parsePairUri(raw: String): ParsedPairUri? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "wetube" && scheme != "wetube-stream") return null
    val query = uri.rawQuery ?: return null
    val params = LinkedHashMap<String, String>()
    for (part in query.split('&')) {
        if (part.isEmpty()) continue
        val eq = part.indexOf('=')
        val k = if (eq >= 0) part.substring(0, eq) else part
        val v = if (eq >= 0) part.substring(eq + 1) else ""
        val dk = runCatching { URLDecoder.decode(k, "UTF-8") }.getOrDefault(k)
        val dv = runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
        params[dk] = dv
    }
    val host = params["host"]?.trim().orEmpty()
    if (!isValidRemoteHost(host)) return null
    val port = params["port"]?.trim()?.toIntOrNull()?.coerceIn(1, 65535) ?: 38422
    val pin = params["pin"]?.trim().orEmpty()
    return ParsedPairUri(host = host, port = port, pin = pin)
}

@Serializable
data class DiscoveredDesktop(
    val proto: String = "",
    val id: String = "",
    val name: String = "WeTube Desktop",
    val port: Int = 38422,
    val version: String = "",
    @SerialName("pin_required") val pinRequired: Boolean = true,
    @SerialName("local_ips") val localIps: List<String> = emptyList(),
    val host: String = ""
)

@Serializable
data class RemoteQueueItemDto(
    val id: String = "",
    val title: String = "",
    @SerialName("channel_name") val channelName: String = "",
    val thumbnail: String = "",
    @SerialName("duration_text") val durationText: String? = null
)

@Serializable
data class RemoteDesktopState(
    @SerialName("device_name") val deviceName: String = "WeTube Desktop",
    @SerialName("video_id") val videoId: String? = null,
    val title: String = "",
    @SerialName("channel_name") val channelName: String = "",
    val thumbnail: String = "",
    @SerialName("is_playing") val isPlaying: Boolean = false,
    val paused: Boolean = true,
    val loading: Boolean = false,
    @SerialName("time_secs") val timeSecs: Double = 0.0,
    @SerialName("duration_secs") val durationSecs: Double = 0.0,
    val volume: Double = 80.0,
    val muted: Boolean = false,
    val speed: Double = 1.0,
    val quality: Int = 0,
    @SerialName("active_height") val activeHeight: Int = 0,
    @SerialName("loop_video") val loopVideo: Boolean = false,
    @SerialName("audio_only") val audioOnly: Boolean = false,
    @SerialName("queue_pos") val queuePos: Int? = null,
    val queue: List<RemoteQueueItemDto> = emptyList()
)

@Serializable
data class PairResponseDto(
    val ok: Boolean = false,
    val token: String = "",
    val name: String = "",
    val id: String = "",
    val error: String? = null
)

class RemoteController(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs by lazy { appContext.getSharedPreferences("wetube_remote_prefs", Context.MODE_PRIVATE) }
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    var discoveredDevices by mutableStateOf<List<DiscoveredDesktop>>(emptyList())
        private set
    var isScanning by mutableStateOf(false)
        private set
    var connectedDevice by mutableStateOf<DiscoveredDesktop?>(null)
        private set
    var desktopState by mutableStateOf<RemoteDesktopState?>(null)
        private set
    var lastError by mutableStateOf<String?>(null)
        private set

    var savedHost by mutableStateOf(prefs.getString("host", "") ?: "")
        private set
    var savedPort by mutableIntStateOf(prefs.getInt("port", 38422))
        private set
    var savedPin by mutableStateOf("")
        private set
    @Volatile
    private var authToken: String = prefs.getString("token", "") ?: ""

    val isConnected: Boolean
        get() = connectedDevice != null

    private var pollJob: Job? = null

    init {
        tryAutoReconnect()
    }

    fun tryAutoReconnect() {
        if (connectedDevice != null) return
        val host = savedHost.trim()
        val tok = authToken.ifBlank { prefs.getString("token", "").orEmpty() }
        if (!isValidHost(host) || tok.isBlank()) return
        val port = savedPort.coerceIn(1, 65535)
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val info = fetchInfo(host, port, 900) ?: return@withContext null
                if (info.proto != "wetube-cast-v1") return@withContext null
                if (info.pinRequired && !verifyToken(host, port, tok)) return@withContext null
                info.copy(host = host)
            }
            if (outcome != null && connectedDevice == null) {
                connectedDevice = outcome
                startPolling()
            }
        }
    }

    fun pairFromUri(raw: String, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        val parsed = parsePairUri(raw)
        if (parsed != null) {
            pairAndConnect(parsed.host, parsed.port, parsed.pin, onResult)
        } else {
            lastError = "Invalid pairing link"
            onResult(false, lastError)
        }
    }

    fun scanLanDevices() {
        if (isScanning) return
        scope.launch {
            isScanning = true
            lastError = null
            val found = discoverDevicesBlocking()
            discoveredDevices = found
            isScanning = false
        }
    }

    private suspend fun discoverDevicesBlocking(): List<DiscoveredDesktop> = withContext(Dispatchers.IO) {
        val results = LinkedHashMap<String, DiscoveredDesktop>()
        val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val mcastLock = runCatching {
            wifi?.createMulticastLock("wetube_discover")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        try {
            // 1. UDP LAN broadcast discovery (serverless, port 38421)
            runCatching {
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    sock.soTimeout = 350
                    val payload = "WETUBE_DISCOVER_V1".toByteArray(Charsets.UTF_8)
                    val targets = HashSet<InetAddress>()
                    runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
                    runCatching {
                        val ifaces = NetworkInterface.getNetworkInterfaces()
                        while (ifaces != null && ifaces.hasMoreElements()) {
                            val iface = ifaces.nextElement()
                            if (!iface.isUp || iface.isLoopback) continue
                            for (ia in iface.interfaceAddresses) {
                                val bcast = ia.broadcast
                                if (bcast is Inet4Address) {
                                    targets.add(bcast)
                                }
                            }
                        }
                    }
                    for (addr in targets) {
                        runCatching {
                            sock.send(DatagramPacket(payload, payload.size, addr, 38421))
                        }
                    }

                    val deadline = System.currentTimeMillis() + 1400L
                    val buf = ByteArray(2048)
                    while (System.currentTimeMillis() < deadline) {
                        val pkt = DatagramPacket(buf, buf.size)
                        val got = runCatching { sock.receive(pkt) }.isSuccess
                        if (!got) continue
                        val raw = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                        val dev = runCatching { json.decodeFromString<DiscoveredDesktop>(raw) }.getOrNull() ?: continue
                        if (dev.proto == "wetube-cast-v1") {
                            val senderIp = pkt.address?.hostAddress ?: continue
                            val key = dev.id.ifBlank { "$senderIp:${dev.port}" }
                            results[key] = dev.copy(host = senderIp)
                        }
                    }
                }
            }
        } finally {
            runCatching {
                if (mcastLock?.isHeld == true) mcastLock.release()
            }
        }

        // 2. Also probe saved host & Android emulator host gateway (10.0.2.2) directly via HTTP /api/info
        val directCandidates = buildList {
            if (isValidHost(savedHost)) add(savedHost.trim() to savedPort.coerceIn(1, 65535))
            add("10.0.2.2" to 38422)
        }
        for ((host, port) in directCandidates) {
            if (results.values.any { it.host == host && it.port == port }) continue
            val info = fetchInfo(host, port, 450)
            if (info != null && info.proto == "wetube-cast-v1") {
                val key = info.id.ifBlank { "$host:$port" }
                results[key] = info.copy(host = host)
            }
        }

        results.values.toList()
    }

    private fun isValidHost(host: String): Boolean = isValidRemoteHost(host)

    fun probeHostInfo(host: String, port: Int = 38422, onResult: (DiscoveredDesktop?) -> Unit) {
        val cleanHost = host.trim()
        val safePort = port.coerceIn(1, 65535)
        if (!isValidHost(cleanHost)) {
            lastError = "Invalid Desktop IP or hostname"
            onResult(null)
            return
        }
        scope.launch {
            val info = withContext(Dispatchers.IO) { fetchInfo(cleanHost, safePort, 1800) }
            onResult(info?.copy(host = cleanHost))
        }
    }

    fun connect(host: String, port: Int = 38422, pin: String = savedPin, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        pairAndConnect(host, port, pin, onResult)
    }

    fun pairAndConnect(host: String, port: Int = 38422, pin: String = savedPin, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        val cleanHost = host.trim()
        val safePort = port.coerceIn(1, 65535)
        val cleanPin = pin.trim()
        if (!isValidHost(cleanHost)) {
            onResult(false, "Invalid Desktop IP or hostname")
            return
        }
        scope.launch {
            lastError = null
            val outcome = withContext(Dispatchers.IO) {
                val info = fetchInfoResult(cleanHost, safePort, 2500).getOrElse { e ->
                    val detail = e.message?.takeIf { it.isNotBlank() } ?: "Desktop unreachable at $cleanHost:$safePort"
                    return@withContext Result.failure<Pair<DiscoveredDesktop, String>>(
                        IllegalStateException(detail)
                    )
                }
                val tok = if (info.pinRequired) {
                    val savedTok = authToken.ifBlank { prefs.getString("token", "").orEmpty() }
                    if (cleanPin.isEmpty()) {
                        if (savedTok.isNotBlank() && verifyToken(cleanHost, safePort, savedTok)) {
                            savedTok
                        } else {
                            return@withContext Result.failure<Pair<DiscoveredDesktop, String>>(
                                IllegalStateException("Enter the 6-digit PIN shown on Desktop")
                            )
                        }
                    } else {
                        val pairResp = pairWithDesktop(cleanHost, safePort, cleanPin).getOrElse { e ->
                            return@withContext Result.failure<Pair<DiscoveredDesktop, String>>(e)
                        }
                        pairResp.token
                    }
                } else {
                    ""
                }
                Result.success(info.copy(host = cleanHost) to tok)
            }

            outcome.fold(
                onSuccess = { (dev, tok) ->
                    savedHost = cleanHost
                    savedPort = safePort
                    savedPin = ""
                    authToken = tok
                    prefs.edit()
                        .putString("host", cleanHost)
                        .putInt("port", safePort)
                        .remove("pin")
                        .putString("token", tok)
                        .apply()
                    connectedDevice = dev
                    startPolling()
                    onResult(true, null)
                },
                onFailure = { e ->
                    lastError = e.message ?: "Connection failed"
                    onResult(false, lastError)
                }
            )
        }
    }

    fun clearError() {
        lastError = null
    }

    fun disconnect() {
        pollJob?.cancel()
        pollJob = null
        connectedDevice = null
        desktopState = null
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            var failures = 0
            while (connectedDevice != null) {
                val dev = connectedDevice ?: break
                val st = withContext(Dispatchers.IO) { fetchState(dev.host, dev.port) }
                if (st != null) {
                    desktopState = st
                    lastError = null
                    failures = 0
                } else {
                    failures++
                    if (failures >= 4) {
                        lastError = "Lost connection to ${dev.name}"
                    }
                }
                delay(1000L)
            }
        }
    }

    private fun sendCommand(block: JsonObjectBuilder.() -> Unit) {
        val dev = connectedDevice ?: return
        val body: JsonObject = buildJsonObject(block)
        scope.launch(Dispatchers.IO) {
            val ok = postJson(dev.host, dev.port, "/api/command", body.toString(), 2500)
            if (ok) {
                delay(150L)
                fetchState(dev.host, dev.port)?.let { fresh ->
                    withContext(Dispatchers.Main.immediate) {
                        desktopState = fresh
                    }
                }
            }
        }
    }

    fun castVideo(video: VideoItem, startSecs: Double = 0.0) {
        sendCommand {
            put("cmd", "play_video")
            put("video_id", video.id)
            put("title", video.title)
            put("channel_name", video.channelName)
            put("thumbnail", video.thumbnail)
            if (startSecs > 1.0) put("start_secs", startSecs)
        }
    }

    fun queueNext(video: VideoItem) {
        sendCommand {
            put("cmd", "queue_next")
            put("video_id", video.id)
            put("title", video.title)
            put("channel_name", video.channelName)
            put("thumbnail", video.thumbnail)
        }
    }

    fun queueAdd(video: VideoItem) {
        sendCommand {
            put("cmd", "queue_add")
            put("video_id", video.id)
            put("title", video.title)
            put("channel_name", video.channelName)
            put("thumbnail", video.thumbnail)
        }
    }

    fun togglePause() = sendCommand { put("cmd", "toggle_pause") }
    fun stop() = sendCommand { put("cmd", "stop") }
    fun next() = sendCommand { put("cmd", "next") }
    fun prev() = sendCommand { put("cmd", "prev") }
    fun seekTo(secs: Double) {
        val s = secs.coerceAtLeast(0.0)
        desktopState = desktopState?.copy(timeSecs = s)
        sendCommand { put("cmd", "seek_to"); put("secs", s) }
    }
    fun seekBy(delta: Double) = sendCommand { put("cmd", "seek_by"); put("delta", delta) }
    fun setVolume(vol: Double) {
        val v = vol.coerceIn(0.0, 150.0)
        desktopState = desktopState?.copy(volume = v, muted = false)
        sendCommand { put("cmd", "set_volume"); put("volume", v) }
    }
    fun toggleMute() = sendCommand { put("cmd", "toggle_mute") }
    fun setSpeed(speed: Double) = sendCommand { put("cmd", "set_speed"); put("speed", speed) }
    fun toggleLoop() = sendCommand { put("cmd", "toggle_loop") }
    fun toggleAudioOnly() = sendCommand { put("cmd", "toggle_audio_only") }
    fun toggleFullscreen() = sendCommand { put("cmd", "toggle_fullscreen") }
    fun playQueueIndex(idx: Int) = sendCommand { put("cmd", "queue_play_index"); put("index", idx) }
    fun removeQueueIndex(idx: Int) = sendCommand { put("cmd", "queue_remove"); put("index", idx) }
    fun clearQueue() = sendCommand { put("cmd", "queue_clear") }
    fun sendSearch(query: String) {
        val clean = query.trim()
        if (clean.isNotEmpty()) {
            sendCommand { put("cmd", "search"); put("query", clean) }
        }
    }

    private fun fetchInfo(host: String, port: Int, timeoutMs: Int): DiscoveredDesktop? =
        fetchInfoResult(host, port, timeoutMs).getOrNull()

    private fun fetchInfoResult(host: String, port: Int, timeoutMs: Int): Result<DiscoveredDesktop> {
        if (!isValidHost(host)) return Result.failure(IllegalArgumentException("Invalid LAN host"))
        return runCatching {
            val conn = (URL("http://$host:$port/api/info").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                setRequestProperty("Connection", "close")
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val serverMsg = runCatching {
                        json.decodeFromString<PairResponseDto>(raw).error
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                    error(serverMsg ?: "Desktop unreachable at $host:$port (HTTP $code)")
                }
                json.decodeFromString<DiscoveredDesktop>(raw)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun pairWithDesktop(host: String, port: Int, pin: String): Result<PairResponseDto> = runCatching {
        require(isValidHost(host)) { "Invalid LAN host" }
        val bytes = buildJsonObject {
            put("pin", pin)
            put("device_name", Build.MODEL ?: "Android")
        }.toString().toByteArray(Charsets.UTF_8)
        val conn = (URL("http://$host:$port/api/pair").openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 2500
            readTimeout = 2500
            requestMethod = "POST"
            doOutput = true
            setFixedLengthStreamingMode(bytes.size)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Connection", "close")
        }
        try {
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val parsed = json.decodeFromString<PairResponseDto>(raw)
            if (code !in 200..299 || !parsed.ok) {
                error(parsed.error ?: "Invalid PIN (HTTP $code)")
            }
            parsed
        } finally {
            conn.disconnect()
        }
    }

    private fun verifyToken(host: String, port: Int, token: String): Boolean {
        if (!isValidHost(host)) return false
        return runCatching {
            val conn = (URL("http://$host:$port/api/state").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 1800
                readTimeout = 1800
                requestMethod = "GET"
                setRequestProperty("Connection", "close")
                setRequestProperty("X-WeTube-Token", token)
            }
            try {
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    private fun fetchState(host: String, port: Int): RemoteDesktopState? {
        if (!isValidHost(host)) return null
        return runCatching {
            val conn = (URL("http://$host:$port/api/state").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 1800
                readTimeout = 1800
                requestMethod = "GET"
                setRequestProperty("Connection", "close")
                if (authToken.isNotBlank()) {
                    setRequestProperty("X-WeTube-Token", authToken)
                } else if (savedPin.isNotBlank()) {
                    setRequestProperty("X-WeTube-Pin", savedPin)
                }
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                json.decodeFromString<RemoteDesktopState>(raw)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun postJson(host: String, port: Int, path: String, jsonBody: String, timeoutMs: Int): Boolean {
        if (!isValidHost(host)) return false
        return runCatching {
            val bytes = jsonBody.toByteArray(Charsets.UTF_8)
            val conn = (URL("http://$host:$port$path").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "POST"
                doOutput = true
                setFixedLengthStreamingMode(bytes.size)
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Connection", "close")
                if (authToken.isNotBlank()) {
                    setRequestProperty("X-WeTube-Token", authToken)
                } else if (savedPin.isNotBlank()) {
                    setRequestProperty("X-WeTube-Pin", savedPin)
                }
            }
            try {
                conn.outputStream.use { it.write(bytes) }
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    fun release() {
        pollJob?.cancel()
        pollJob = null
        scope.cancel()
    }
}
