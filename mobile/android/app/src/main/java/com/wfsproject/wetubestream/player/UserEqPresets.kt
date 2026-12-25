package com.wfsproject.wetubestream.player

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A named, user-saved EQ setup: the 10 bands plus every tone knob and the preamp. */
@Serializable
data class UserEqPreset(
    val name: String,
    val bands: List<Float>,
    val preampDb: Float = 0f,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    val lowMidDb: Float = 0f,
    val midDb: Float = 0f,
    val presenceDb: Float = 0f,
    val warmthDb: Float = 0f,
    val clarityDb: Float = 0f
)

/** Pure list/JSON logic for user presets (stored as one JSON string in the wetube_audio_fx prefs). */
object UserEqPresets {
    const val PREF_KEY = "eq_user_presets"
    const val MAX_PRESETS = 20
    const val MAX_NAME = 24

    private val json = Json { ignoreUnknownKeys = true }

    fun cleanName(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX_NAME).trim()

    fun fromState(name: String, state: AudioMixerState): UserEqPreset {
        val s = state.normalized()
        return UserEqPreset(
            name = cleanName(name),
            bands = s.bands,
            preampDb = s.preampDb,
            bassDb = s.bassDb,
            trebleDb = s.trebleDb,
            lowMidDb = s.lowMidDb,
            midDb = s.midDb,
            presenceDb = s.presenceDb,
            warmthDb = s.warmthDb,
            clarityDb = s.clarityDb
        )
    }

    /** Applies the preset on top of [base] (keeps boost, pitch, surround, reverb, karaoke). */
    fun toState(p: UserEqPreset, base: AudioMixerState): AudioMixerState = base.copy(
        preset = "custom",
        bands = p.bands,
        preampDb = p.preampDb,
        bassDb = p.bassDb,
        trebleDb = p.trebleDb,
        lowMidDb = p.lowMidDb,
        midDb = p.midDb,
        presenceDb = p.presenceDb,
        warmthDb = p.warmthDb,
        clarityDb = p.clarityDb
    ).normalized()

    /** Result of adding a preset: the new list, or null when the name is empty or the list is full. */
    fun add(list: List<UserEqPreset>, preset: UserEqPreset): List<UserEqPreset>? {
        val name = cleanName(preset.name)
        if (name.isEmpty()) return null
        val clean = preset.copy(name = name)
        val idx = list.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        return when {
            idx >= 0 -> list.toMutableList().also { it[idx] = clean }
            list.size >= MAX_PRESETS -> null
            else -> list + clean
        }
    }

    fun remove(list: List<UserEqPreset>, name: String): List<UserEqPreset> =
        list.filterNot { it.name.equals(name, ignoreCase = true) }

    fun encode(list: List<UserEqPreset>): String = json.encodeToString(list.take(MAX_PRESETS))

    /** Tolerant decode: bad JSON gives an empty list, malformed entries are dropped. */
    fun decode(raw: String?): List<UserEqPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        val parsed = runCatching { json.decodeFromString<List<UserEqPreset>>(raw) }.getOrNull() ?: return emptyList()
        return parsed
            .filter { cleanName(it.name).isNotEmpty() && it.bands.size == AudioEqMath.BAND_COUNT }
            .map { it.copy(name = cleanName(it.name)) }
            .distinctBy { it.name.lowercase() }
            .take(MAX_PRESETS)
    }
}
