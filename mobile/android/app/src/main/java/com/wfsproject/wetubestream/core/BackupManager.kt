package com.wfsproject.wetubestream.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

class BackupFormatException(message: String) : Exception(message)

/**
 * Pure (JVM-testable) side of backup. The Rust core already writes `"wetube-stream": 1` with
 * subscriptions/history/playlists/settings (proxy and SponsorBlock id stripped). We add
 * `android_prefs_version` + `android_prefs` next to it; older builds and the desktop app ignore it.
 * Only whitelisted preference files/keys are ever written or read, so tokens, cookies and pairing
 * secrets can never leak in or be injected.
 */
object BackupEnvelope {
    const val CORE_KEY = "wetube-stream"
    const val CORE_VERSION = 1
    const val PREFS_KEY = "android_prefs"
    const val PREFS_VERSION_KEY = "android_prefs_version"
    const val PREFS_VERSION = 1

    private const val MAX_KEYS_PER_FILE = 200
    private const val MAX_STRING = 16 * 1024
    private const val MAX_SET = 256

    val PREF_FILES = listOf("wetube_ui_fx", "wetube_data_saver", "wetube_audio_fx", "wetube_bootstrap", "wetube_watch_stats")

    fun isAllowed(file: String, key: String): Boolean = when (file) {
        "wetube_ui_fx", "wetube_data_saver", "wetube_audio_fx" -> key.length in 1..64
        "wetube_watch_stats" -> key == "enabled" || key == "data"
        "wetube_bootstrap" -> key == "dynamic_color" || (key.startsWith("tablet_") && key.length <= 64)
        else -> false
    }

    class Parsed(val prefs: Map<String, Map<String, Any>>)

    fun encodePrefs(snapshot: Map<String, Map<String, Any?>>): JsonObject = buildJsonObject {
        for (file in PREF_FILES) {
            val entries = snapshot[file] ?: continue
            val obj = buildJsonObject {
                for ((k, v) in entries) {
                    if (!isAllowed(file, k) || v == null) continue
                    encodeValue(v)?.let { put(k, it) }
                }
            }
            if (obj.isNotEmpty()) put(file, obj)
        }
    }

    private fun encodeValue(v: Any): JsonObject? = when (v) {
        is Boolean -> buildJsonObject { put("t", "b"); put("v", v) }
        is Int -> buildJsonObject { put("t", "i"); put("v", v) }
        is Long -> buildJsonObject { put("t", "l"); put("v", v) }
        is Float -> if (v.isFinite()) buildJsonObject { put("t", "f"); put("v", v) } else null
        is String -> if (v.length <= MAX_STRING) buildJsonObject { put("t", "s"); put("v", v) } else null
        is Set<*> -> {
            val items = v.filterIsInstance<String>()
            if (items.size <= MAX_SET && items.all { it.length <= MAX_STRING }) {
                buildJsonObject {
                    put("t", "ss")
                    put("v", JsonArray(items.map { JsonPrimitive(it) }))
                }
            } else null
        }
        else -> null
    }

    /** Core backup JSON + prefs section. */
    fun attach(coreJson: String, snapshot: Map<String, Map<String, Any?>>): String {
        val core = Json.parseToJsonElement(coreJson) as? JsonObject
            ?: throw BackupFormatException("Core backup is not a JSON object")
        val merged = JsonObject(
            core + mapOf(
                PREFS_VERSION_KEY to JsonPrimitive(PREFS_VERSION),
                PREFS_KEY to encodePrefs(snapshot)
            )
        )
        return Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), merged)
    }

    /**
     * Validates before anything is imported. Non-JSON or non-WeTube files (OPML, CSV, FreeTube...)
     * pass through untouched for the core importer. Throws [BackupFormatException] on a WeTube
     * backup we must not touch (future version or malformed prefs section).
     */
    fun parse(text: String): Parsed {
        val trimmed = text.trimStart('\uFEFF').trimStart()
        if (!trimmed.startsWith("{")) return Parsed(emptyMap())
        val root = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull() as? JsonObject
            ?: return Parsed(emptyMap())
        val core = root[CORE_KEY] ?: return Parsed(emptyMap())
        val coreVersion = (core as? JsonPrimitive)?.intOrNull
            ?: throw BackupFormatException("Invalid backup: bad version field")
        if (coreVersion != CORE_VERSION) {
            throw BackupFormatException("Unsupported backup version $coreVersion (this app reads version $CORE_VERSION). Update the app.")
        }
        val prefsEl = root[PREFS_KEY] ?: return Parsed(emptyMap())
        val prefsVersion = (root[PREFS_VERSION_KEY] as? JsonPrimitive)?.intOrNull
            ?: throw BackupFormatException("Invalid backup: missing app settings version")
        if (prefsVersion < 1 || prefsVersion > PREFS_VERSION) {
            throw BackupFormatException("Unsupported app settings version $prefsVersion. Update the app.")
        }
        return Parsed(decodePrefs(prefsEl))
    }

    private fun decodePrefs(el: JsonElement): Map<String, Map<String, Any>> {
        val files = el as? JsonObject ?: throw BackupFormatException("Invalid backup: app settings must be an object")
        val out = LinkedHashMap<String, Map<String, Any>>()
        for ((file, fileEl) in files) {
            if (file !in PREF_FILES) continue // unknown file: ignore, never write
            val entries = fileEl as? JsonObject ?: throw BackupFormatException("Invalid backup: '$file' must be an object")
            if (entries.size > MAX_KEYS_PER_FILE) throw BackupFormatException("Invalid backup: '$file' has too many entries")
            val map = LinkedHashMap<String, Any>()
            for ((key, valEl) in entries) {
                if (!isAllowed(file, key)) continue
                map[key] = decodeValue(file, key, valEl)
            }
            if (map.isNotEmpty()) out[file] = map
        }
        return out
    }

    private fun decodeValue(file: String, key: String, el: JsonElement): Any {
        fun bad(): Nothing = throw BackupFormatException("Invalid backup: bad value for $file.$key")
        val obj = el as? JsonObject ?: bad()
        val type = (obj["t"] as? JsonPrimitive)?.contentOrNull ?: bad()
        val v = obj["v"] ?: bad()
        val p = v as? JsonPrimitive
        return when (type) {
            "b" -> p?.takeIf { !it.isString }?.booleanOrNull ?: bad()
            "i" -> p?.takeIf { !it.isString }?.intOrNull ?: bad()
            "l" -> p?.takeIf { !it.isString }?.longOrNull ?: bad()
            "f" -> p?.takeIf { !it.isString }?.floatOrNull?.takeIf { it.isFinite() } ?: bad()
            "s" -> p?.takeIf { it.isString }?.content?.takeIf { it.length <= MAX_STRING } ?: bad()
            "ss" -> {
                val arr = v as? JsonArray ?: bad()
                if (arr.size > MAX_SET) bad()
                arr.map { item ->
                    (item as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.length <= MAX_STRING } ?: bad()
                }.toSet()
            }
            else -> bad()
        }
    }
}

data class ImportOutcome(val report: ImportReportDto, val prefsFilesApplied: Int)

object BackupManager {
    suspend fun exportAll(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val core = WeTubeRepository.exportBackupJson().getOrThrow()
            BackupEnvelope.attach(core, snapshotPrefs(context))
        }
    }

    suspend fun importAll(context: Context, text: String): Result<ImportOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = BackupEnvelope.parse(text) // reject bad/future files before touching any data
            val report = WeTubeRepository.importBackupText(text).getOrThrow()
            applyPrefs(context, parsed.prefs)
            ImportOutcome(report, parsed.prefs.size)
        }
    }

    private fun snapshotPrefs(context: Context): Map<String, Map<String, Any?>> =
        BackupEnvelope.PREF_FILES.associateWith { file ->
            context.getSharedPreferences(file, Context.MODE_PRIVATE).all
                .filterKeys { BackupEnvelope.isAllowed(file, it) }
        }

    private fun applyPrefs(context: Context, prefs: Map<String, Map<String, Any>>) {
        for ((file, entries) in prefs) {
            val editor = context.getSharedPreferences(file, Context.MODE_PRIVATE).edit()
            for ((k, v) in entries) {
                when (v) {
                    is Boolean -> editor.putBoolean(k, v)
                    is Int -> editor.putInt(k, v)
                    is Long -> editor.putLong(k, v)
                    is Float -> editor.putFloat(k, v)
                    is String -> editor.putString(k, v)
                    is Set<*> -> editor.putStringSet(k, v.filterIsInstance<String>().toSet())
                }
            }
            editor.apply()
        }
        if ("wetube_data_saver" in prefs) DataSaver.init(context)
    }
}
