package com.wfsproject.wetubestream.player

import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.os.Build
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Snapshot of all audio FX & custom studio mixer controls shared between UI, PlayerController,
 * and AudioFxController.
 */
data class AudioMixerState(
    val preset: String = "flat",
    val boostMb: Int = 0,
    val stableVolume: Boolean = false,
    val bands: List<Float> = List(AudioEqMath.BAND_COUNT) { 0f },
    val preampDb: Float = 0f,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    val lowMidDb: Float = 0f,
    val midDb: Float = 0f,
    val presenceDb: Float = 0f,
    val warmthDb: Float = 0f,
    val clarityDb: Float = 0f,
    val pitchSemitones: Float = 0f,
    val surround: Int = 0,
    val reverb: String = "none",
    val karaokeMode: String = KaraokeAudioProcessor.MODE_OFF,
    val karaokeStrength: Float = 1f
) {
    fun normalized(): AudioMixerState {
        val normPreset = if (preset in VALID_PRESETS) preset else "flat"
        val normBands = List(AudioEqMath.BAND_COUNT) { idx ->
            val v = bands.getOrNull(idx) ?: 0f
            if (v.isFinite()) v.coerceIn(-12f, 12f) else 0f
        }
        val normRev = if (reverb in VALID_REVERBS) reverb else "none"
        val normKaraoke = KaraokeAudioProcessor.normalizeMode(karaokeMode)
        return AudioMixerState(
            preset = normPreset,
            boostMb = boostMb.coerceIn(0, 1000),
            stableVolume = stableVolume,
            bands = normBands,
            preampDb = if (preampDb.isFinite()) preampDb.coerceIn(-12f, 12f) else 0f,
            bassDb = if (bassDb.isFinite()) bassDb.coerceIn(-12f, 12f) else 0f,
            trebleDb = if (trebleDb.isFinite()) trebleDb.coerceIn(-12f, 12f) else 0f,
            lowMidDb = AudioEqMath.clampTone(lowMidDb),
            midDb = AudioEqMath.clampTone(midDb),
            presenceDb = AudioEqMath.clampTone(presenceDb),
            warmthDb = AudioEqMath.clampTone(warmthDb),
            clarityDb = AudioEqMath.clampTone(clarityDb),
            pitchSemitones = if (pitchSemitones.isFinite()) pitchSemitones.coerceIn(-12f, 12f) else 0f,
            surround = surround.coerceIn(0, 100),
            reverb = normRev,
            karaokeMode = normKaraoke,
            karaokeStrength = if (karaokeStrength.isFinite()) karaokeStrength.coerceIn(0f, 1f) else 1f
        )
    }

    fun isCustomActive(): Boolean = preset == "custom"

    /** True when any tone knob (bass..clarity) is off 0 dB. */
    fun hasToneAdjustments(): Boolean = abs(bassDb) >= 0.05f || abs(trebleDb) >= 0.05f ||
        abs(lowMidDb) >= 0.05f || abs(midDb) >= 0.05f || abs(presenceDb) >= 0.05f ||
        abs(warmthDb) >= 0.05f || abs(clarityDb) >= 0.05f

    /** Same state with every tone knob back at 0 dB. */
    fun withoutTone(): AudioMixerState = copy(
        bassDb = 0f, trebleDb = 0f, lowMidDb = 0f, midDb = 0f, presenceDb = 0f, warmthDb = 0f, clarityDb = 0f
    )

    fun hasActiveDsp(): Boolean {
        val s = normalized()
        if (s.preset != "flat") return true
        return s.boostMb > 0 || s.stableVolume || s.karaokeMode != KaraokeAudioProcessor.MODE_OFF
    }

    companion object {
        val VALID_PRESETS = setOf("flat", "bass", "voice", "cinema", "night", "custom")
        val VALID_REVERBS = listOf("none", "studio", "room", "hall", "stadium")
        val VALID_KARAOKE_MODES = setOf(
            KaraokeAudioProcessor.MODE_OFF,
            KaraokeAudioProcessor.MODE_SOFT,
            KaraokeAudioProcessor.MODE_REMOVE,
            KaraokeAudioProcessor.MODE_CLASSIC,
            KaraokeAudioProcessor.MODE_VOCALS
        )
    }
}

/**
 * Pure-Kotlin 10-band EQ math helpers (shared between DSP rendering, visual frequency response
 * curve, and JVM unit tests without any Android framework dependency).
 */
object AudioEqMath {
    const val BAND_COUNT = 10
    val BAND_FREQS_HZ = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val BAND_CUTOFFS_HZ = floatArrayOf(44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 20000f)
    val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    private val BASS_SHELF_WEIGHTS = floatArrayOf(1.0f, 0.72f, 0.35f, 0.1f, 0f, 0f, 0f, 0f, 0f, 0f)
    private val TREBLE_SHELF_WEIGHTS = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.15f, 0.45f, 0.8f, 1.0f)

    // Tone knobs spread over the 10 bands (31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k).
    val LOW_MID_WEIGHTS = floatArrayOf(0f, 0f, 0.1f, 0.8f, 1.0f, 0.25f, 0f, 0f, 0f, 0f) // 250-500 Hz
    val MID_WEIGHTS = floatArrayOf(0f, 0f, 0f, 0f, 0.3f, 1.0f, 0.3f, 0f, 0f, 0f) // ~1 kHz
    val PRESENCE_WEIGHTS = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0.2f, 1.0f, 1.0f, 0.2f, 0f) // 2-4 kHz
    val WARMTH_WEIGHTS = floatArrayOf(0f, 0.15f, 0.8f, 1.0f, 0.3f, 0f, 0f, 0f, 0f, 0f) // 125-250 Hz
    val CLARITY_WEIGHTS = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.2f, 0.7f, 1.0f, 0.4f) // 4-8 kHz

    fun clampTone(v: Float): Float = if (v.isFinite()) v.coerceIn(-12f, 12f) else 0f

    /** Per-band dB added by the tone knobs of [s] (bass, treble, low-mid, mid, presence, warmth, clarity). */
    fun toneGainsDb(s: AudioMixerState): FloatArray = FloatArray(BAND_COUNT) { i ->
        s.bassDb * BASS_SHELF_WEIGHTS[i] + s.trebleDb * TREBLE_SHELF_WEIGHTS[i] +
            s.lowMidDb * LOW_MID_WEIGHTS[i] + s.midDb * MID_WEIGHTS[i] +
            s.presenceDb * PRESENCE_WEIGHTS[i] + s.warmthDb * WARMTH_WEIGHTS[i] +
            s.clarityDb * CLARITY_WEIGHTS[i]
    }

    fun curveLabelKey(curveId: String): String =
        if (curveId == "flat") "mobile.eq_flat" else "mobile.eq_curve_$curveId"

    // 10-band curves (31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz); applied as the "custom" preset so
    // they persist/sync as plain band values. List order = chip order, grouped by CURVE_GROUPS.
    val CURVE_PRESETS: List<Pair<String, List<Float>>> = listOf(
        "flat" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        // Genres
        "pop" to listOf(-1.5f, 1.5f, 4.0f, 4.5f, 2.5f, 0.0f, -1.5f, -1.5f, 1.0f, 2.5f),
        "rock" to listOf(4.5f, 3.5f, 2.0f, 0.5f, -1.5f, -1.0f, 1.5f, 3.5f, 4.5f, 4.0f),
        "metal" to listOf(5.0f, 4.0f, 1.0f, -2.0f, -3.0f, -1.0f, 2.5f, 4.5f, 5.0f, 4.0f),
        "jazz" to listOf(2.5f, 2.0f, 1.0f, 2.0f, -1.5f, -1.5f, 0.0f, 1.5f, 2.5f, 3.0f),
        "blues" to listOf(2.5f, 2.0f, 1.5f, 1.5f, 0.5f, 0.0f, 1.0f, 1.5f, 0.5f, -0.5f),
        "classical" to listOf(3.5f, 2.5f, 1.5f, 1.0f, -0.5f, -0.5f, 0.0f, 1.5f, 2.5f, 3.0f),
        "piano" to listOf(-1.0f, 0.0f, 1.0f, 1.5f, 1.5f, 1.0f, 1.5f, 2.5f, 2.5f, 1.5f),
        "country" to listOf(2.0f, 1.5f, 1.0f, 1.0f, 1.5f, 1.5f, 2.5f, 3.5f, 3.0f, 2.0f),
        "reggae" to listOf(5.0f, 4.5f, 2.5f, -1.5f, -1.5f, 0.5f, 1.5f, 1.5f, 1.0f, 0.5f),
        "latin" to listOf(3.5f, 3.0f, 1.5f, 0.5f, -0.5f, 0.0f, 1.5f, 2.5f, 3.0f, 2.5f),
        "rnb" to listOf(5.0f, 4.5f, 3.0f, 1.0f, -0.5f, -0.5f, 0.5f, 1.0f, 1.5f, 1.5f),
        "hiphop" to listOf(5.5f, 5.0f, 3.0f, 2.5f, 0.5f, -0.5f, 0.5f, 0.5f, 2.0f, 2.5f),
        "edm" to listOf(6.0f, 5.0f, 3.0f, 0.5f, -1.5f, 0.5f, 2.5f, 3.5f, 4.5f, 5.0f),
        "dance" to listOf(5.5f, 6.0f, 4.0f, 0.5f, 0.0f, -0.5f, 1.0f, 2.5f, 3.0f, 2.5f),
        "club" to listOf(6.5f, 6.0f, 3.5f, 1.0f, 0.0f, -0.5f, 1.0f, 2.5f, 3.5f, 3.5f),
        "kpop" to listOf(3.0f, 3.0f, 2.0f, 0.5f, 0.0f, 0.5f, 2.0f, 3.0f, 3.5f, 3.0f),
        "dangdut" to listOf(4.5f, 5.0f, 3.5f, 1.5f, 0.5f, 1.5f, 2.5f, 2.5f, 2.0f, 1.5f),
        "indie" to listOf(1.0f, 1.0f, 1.0f, 1.0f, 0.5f, 0.0f, 1.0f, 2.0f, 2.5f, 2.0f),
        "lofi" to listOf(3.0f, 2.5f, 1.5f, 1.0f, 0.0f, -1.0f, -2.0f, -3.5f, -5.0f, -7.0f),
        "acoustic" to listOf(3.0f, 2.5f, 1.5f, 0.5f, 1.0f, 1.5f, 2.5f, 3.0f, 2.5f, 1.5f),
        "live" to listOf(-1.5f, 0.0f, 1.5f, 2.5f, 2.5f, 2.5f, 2.5f, 2.0f, 1.5f, 1.0f),
        "lounge" to listOf(2.0f, 1.5f, 0.5f, -0.5f, -1.0f, 0.0f, 1.5f, 1.5f, 0.5f, 0.0f),
        // Voice
        "vocal" to listOf(-2.5f, -1.5f, 0.5f, 2.5f, 4.5f, 4.5f, 3.0f, 1.5f, 0.5f, -1.0f),
        "vocal_booster" to listOf(-3.0f, -2.0f, -0.5f, 1.0f, 3.0f, 5.0f, 4.5f, 3.0f, 1.0f, 0.0f),
        "podcast" to listOf(-8.0f, -6.0f, -3.0f, 0.0f, 1.5f, 2.5f, 3.5f, 2.5f, 0.0f, -3.0f),
        "audiobook" to listOf(-6.0f, -4.0f, -1.0f, 1.0f, 2.5f, 3.0f, 2.0f, 1.0f, -1.0f, -3.0f),
        // Tone shaping
        "deep_bass" to listOf(7.5f, 6.0f, 4.0f, 1.5f, 0.0f, -0.5f, 0.0f, 1.0f, 1.5f, 1.5f),
        "bass_reducer" to listOf(-7.0f, -6.0f, -4.0f, -2.0f, -0.5f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f),
        "treble" to listOf(-1.0f, -0.5f, 0.0f, 0.0f, 0.0f, 0.5f, 2.0f, 4.0f, 5.5f, 6.0f),
        "bright" to listOf(-1.0f, -0.5f, 0.0f, 0.5f, 1.0f, 2.0f, 3.5f, 5.0f, 6.0f, 6.5f),
        "warm" to listOf(3.0f, 3.0f, 2.5f, 2.0f, 1.0f, 0.0f, -1.0f, -2.0f, -2.5f, -3.0f),
        "soft" to listOf(1.5f, 1.0f, 0.5f, 0.5f, 0.0f, -0.5f, -1.0f, -1.5f, -2.0f, -2.5f),
        "v_shape" to listOf(5.0f, 4.0f, 2.0f, -1.0f, -3.0f, -3.0f, -1.0f, 2.0f, 4.0f, 5.0f),
        "loudness" to listOf(5.0f, 4.0f, 2.0f, 0.0f, -0.5f, -0.5f, 0.0f, 1.5f, 3.5f, 4.5f),
        "loudness_plus" to listOf(6.0f, 5.0f, 3.0f, 0.5f, -0.5f, -0.5f, 0.5f, 2.5f, 4.5f, 5.5f),
        // Scenes & devices
        "movie" to listOf(4.5f, 4.0f, 2.0f, 0.5f, -0.5f, 1.5f, 2.0f, 2.5f, 3.5f, 3.0f),
        "gaming" to listOf(-2.0f, -1.0f, 0.0f, 0.0f, 0.5f, 1.5f, 3.0f, 4.5f, 3.0f, 1.0f),
        "headphones" to listOf(2.5f, 1.5f, 0.5f, 0.0f, 0.0f, -0.5f, 0.5f, 1.5f, 2.0f, 1.5f),
        "small_speakers" to listOf(-6.0f, -4.0f, 2.0f, 4.5f, 3.5f, 1.5f, 0.5f, 0.5f, 1.0f, 1.0f)
    )

    /** Chip groups in [CURVE_PRESETS] order: (group label key, curve ids). */
    val CURVE_GROUPS: List<Pair<String, List<String>>> = listOf(
        "mobile.eq_group_genres" to listOf(
            "pop", "rock", "metal", "jazz", "blues", "classical", "piano", "country", "reggae", "latin", "rnb",
            "hiphop", "edm", "dance", "club", "kpop", "dangdut", "indie", "lofi", "acoustic", "live", "lounge"
        ),
        "mobile.eq_group_voice" to listOf("vocal", "vocal_booster", "podcast", "audiobook"),
        "mobile.eq_group_tone" to listOf(
            "deep_bass", "bass_reducer", "treble", "bright", "warm", "soft", "v_shape", "loudness", "loudness_plus"
        ),
        "mobile.eq_group_scenes" to listOf("movie", "gaming", "headphones", "small_speakers")
    )

    /** Id of the curve preset whose bands equal [bands] (within 0.15 dB), or null. */
    fun curveIdFor(bands: List<Float>): String? = CURVE_PRESETS.firstOrNull { (_, v) ->
        bands.size == v.size && bands.zip(v).all { (a, b) -> abs(a - b) < 0.15f }
    }?.first

    /** Negative input gain (dB) that keeps boosted curves from clipping; the limiter catches the rest. */
    fun headroomDb(gainsDb: FloatArray): Float {
        val peak = gainsDb.maxOrNull() ?: 0f
        return if (peak <= 0.05f) 0f else -(peak * 0.5f).coerceAtMost(6f)
    }

    /** Mean curve gain (dB) over the log-frequency span [loHz, hiHz]; used to map 10 bands onto device bands. */
    fun averageCurveDb(gainsDb: FloatArray, loHz: Float, hiHz: Float): Float {
        val lo = loHz.coerceIn(20f, 20000f)
        val hi = hiHz.coerceIn(lo, 20000f)
        if (hi <= lo * 1.001f) return sampleCurveAtHz(gainsDb, lo)
        val steps = 6
        val logLo = ln(lo.toDouble())
        val logHi = ln(hi.toDouble())
        var sum = 0f
        for (i in 0 until steps) {
            val f = kotlin.math.exp(logLo + (logHi - logLo) * (i + 0.5) / steps).toFloat()
            sum += sampleCurveAtHz(gainsDb, f)
        }
        return sum / steps
    }

    fun effectiveBandGainsDb(state: AudioMixerState): FloatArray {
        val s = state.normalized()
        return when (s.preset) {
            "bass" -> floatArrayOf(6.0f, 5.5f, 3.5f, 1.5f, 0.5f, 0.0f, -0.5f, -0.5f, 0.0f, 0.5f)
            "voice" -> floatArrayOf(-3.5f, -2.5f, -1.0f, -1.5f, 1.5f, 3.5f, 4.5f, 4.0f, 2.0f, -1.0f)
            "cinema" -> floatArrayOf(3.5f, 3.0f, 1.5f, 0.0f, -0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 2.5f)
            "night" -> floatArrayOf(-4.0f, -3.5f, -1.5f, 0.0f, 1.5f, 2.5f, 3.5f, 2.5f, -1.0f, -2.5f)
            "custom" -> {
                val tone = toneGainsDb(s)
                FloatArray(BAND_COUNT) { idx -> (s.bands[idx] + tone[idx]).coerceIn(-12f, 12f) }
            }
            else -> FloatArray(BAND_COUNT) { 0f }
        }
    }

    fun sampleCurveAtHz(bandsDb: FloatArray, freqHz: Float): Float {
        if (bandsDb.isEmpty()) return 0f
        if (bandsDb.size == 1 || freqHz <= BAND_FREQS_HZ[0]) return bandsDb[0]
        val last = minOf(bandsDb.size - 1, BAND_FREQS_HZ.size - 1)
        if (freqHz >= BAND_FREQS_HZ[last]) return bandsDb[last]

        val targetLog = ln(freqHz.toDouble())
        for (i in 0 until last) {
            val f0 = BAND_FREQS_HZ[i]
            val f1 = BAND_FREQS_HZ[i + 1]
            if (freqHz >= f0 && freqHz <= f1) {
                val l0 = ln(f0.toDouble())
                val l1 = ln(f1.toDouble())
                val t = if (l1 > l0) ((targetLog - l0) / (l1 - l0)).toFloat() else 0f
                return bandsDb[i] + (bandsDb[i + 1] - bandsDb[i]) * t.coerceIn(0f, 1f)
            }
        }
        return bandsDb[last]
    }

    fun semitonesToPitchFactor(semitones: Float): Float {
        if (!semitones.isFinite() || abs(semitones) < 0.01f) return 1.0f
        val clamped = semitones.coerceIn(-12f, 12f)
        return 2.0.pow(clamped / 12.0).toFloat().coerceIn(0.5f, 2.0f)
    }
}

/**
 * Safely manages Android LoudnessEnhancer (Stable Volume + Audio Boost),
 * DynamicsProcessing (10-band studio EQ + input preamp + soft limiter on API 28+),
 * Equalizer fallback (for devices/emulators without DynamicsProcessing),
 * BassBoost, Virtualizer (3D Surround), and PresetReverb on the active ExoPlayer session.
 */
class AudioFxController {
    private var currentSessionId: Int = 0
    private var failedLoudnessSessionId: Int = 0
    private var failedDpSessionId: Int = 0
    private var failedEqSessionId: Int = 0
    private var failedBassSessionId: Int = 0
    private var failedVirtSessionId: Int = 0
    private var failedReverbAttempted: Boolean = false

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    @Suppress("DEPRECATION")
    private var virtualizer: android.media.audiofx.Virtualizer? = null
    private var presetReverb: PresetReverb? = null

    private var lastState: AudioMixerState = AudioMixerState()

    // Last values pushed to the effects, so slider drags don't rebuild identical configs.
    private var dpGains: FloatArray? = null
    private var dpInputGainDb: Float = 0f
    private var dpEnabledApplied: Boolean = false
    private var eqLevels: ShortArray? = null
    private var eqEnabledApplied: Boolean = false

    fun attach(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == AudioManager.AUDIO_SESSION_ID_GENERATE) return
        if (audioSessionId != currentSessionId) {
            releaseSessionEffects()
            currentSessionId = audioSessionId
        }
        apply(lastState)
    }

    fun attachAndApply(audioSessionId: Int, state: AudioMixerState) {
        if (audioSessionId > 0 && audioSessionId != AudioManager.AUDIO_SESSION_ID_GENERATE) {
            if (audioSessionId != currentSessionId) {
                releaseSessionEffects()
                currentSessionId = audioSessionId
            }
        }
        apply(state)
    }

    fun apply(preset: String, boostMb: Int, stableVolume: Boolean) {
        apply(
            lastState.copy(
                preset = preset,
                boostMb = boostMb,
                stableVolume = stableVolume
            )
        )
    }

    fun apply(state: AudioMixerState) {
        val norm = state.normalized()
        lastState = norm

        val session = currentSessionId
        if (session <= 0) return

        val effectiveGains = AudioEqMath.effectiveBandGainsDb(norm)
        val hasEqCurves = effectiveGains.any { abs(it) >= 0.05f }
        val hasPreamp = norm.isCustomActive() && abs(norm.preampDb) >= 0.05f
        val wantCustomDp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            norm.preset != "flat" &&
            (hasEqCurves || hasPreamp)

        var dpActive = false
        if (wantCustomDp && dynamicsProcessing == null && session != failedDpSessionId) {
            runCatching {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    true,
                    AudioEqMath.BAND_COUNT,
                    false,
                    0,
                    false,
                    0,
                    true
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, session, cfg)
            }.onFailure {
                dynamicsProcessing = null
                failedDpSessionId = session
            }
        }
        val headroom = AudioEqMath.headroomDb(effectiveGains)
        val inputGainDb = (if (norm.isCustomActive()) norm.preampDb else 0f) + headroom
        runCatching {
            dynamicsProcessing?.let { dp ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    if (wantCustomDp) {
                        val changed = dpGains?.contentEquals(effectiveGains) != true ||
                            abs(dpInputGainDb - inputGainDb) > 0.01f
                        if (changed) {
                            val eq = DynamicsProcessing.Eq(true, true, AudioEqMath.BAND_COUNT)
                            for (b in 0 until AudioEqMath.BAND_COUNT) {
                                eq.setBand(
                                    b,
                                    DynamicsProcessing.EqBand(
                                        true,
                                        AudioEqMath.BAND_CUTOFFS_HZ[b],
                                        effectiveGains[b]
                                    )
                                )
                            }
                            dp.setPreEqAllChannelsTo(eq)
                            dp.setInputGainAllChannelsTo(inputGainDb)
                            dp.setLimiterAllChannelsTo(
                                DynamicsProcessing.Limiter(
                                    true,
                                    true,
                                    0,
                                    1.5f,
                                    60f,
                                    8f,
                                    -1.0f,
                                    0f
                                )
                            )
                            dpGains = effectiveGains.copyOf()
                            dpInputGainDb = inputGainDb
                        }
                        if (!dpEnabledApplied) {
                            dp.enabled = true
                            dpEnabledApplied = true
                        }
                        dpActive = true
                    } else if (dpEnabledApplied) {
                        dp.enabled = false
                        dpEnabledApplied = false
                    }
                }
            }
        }.onFailure {
            runCatching { dynamicsProcessing?.release() }
            dynamicsProcessing = null
            dpGains = null
            dpEnabledApplied = false
            failedDpSessionId = session
            dpActive = false
        }

        // Release Equalizer whenever DynamicsProcessing is active so two EQs are never allocated on one session.
        if (dpActive && equalizer != null) {
            runCatching { equalizer?.release() }
            equalizer = null
            eqLevels = null
            eqEnabledApplied = false
        }

        // Equalizer fallback: only allocated on pre-API 28 or if DynamicsProcessing failed on this session.
        val needFallbackEq = !dpActive &&
            norm.preset != "flat" &&
            hasEqCurves &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || session == failedDpSessionId)
        if (needFallbackEq && equalizer == null && session != failedEqSessionId) {
            runCatching { equalizer = Equalizer(0, session) }
                .onFailure { failedEqSessionId = session }
        }
        runCatching {
            equalizer?.let { eq ->
                if (!needFallbackEq) {
                    if (eqEnabledApplied) {
                        eq.enabled = false
                        eqEnabledApplied = false
                    }
                } else {
                    val bands = eq.numberOfBands.toInt()
                    if (bands > 0) {
                        val range = eq.bandLevelRange
                        val minLvl = range[0].toInt()
                        val maxLvl = range[1].toInt()
                        // Device bands differ in count/width: average the 10-band curve across each
                        // device band's span, minus the same headroom the DSP path uses.
                        val levels = ShortArray(bands) { b ->
                            val span = eq.getBandFreqRange(b.toShort())
                            val gainDb = AudioEqMath.averageCurveDb(
                                effectiveGains,
                                span[0] / 1000f,
                                span[1] / 1000f
                            ) + headroom
                            (gainDb * 100f).roundToInt().coerceIn(minLvl, maxLvl).toShort()
                        }
                        if (!eqEnabledApplied) {
                            eq.enabled = true
                            eqEnabledApplied = true
                        }
                        if (eqLevels?.contentEquals(levels) != true) {
                            for (b in 0 until bands) eq.setBandLevel(b.toShort(), levels[b])
                            eqLevels = levels
                        }
                    }
                }
            }
        }

        // LoudnessEnhancer handles Stable Volume + Volume Boost + fallback positive Preamp.
        val fallbackPreampMb = if (!dpActive && norm.isCustomActive() && norm.preampDb > 0.05f) {
            (norm.preampDb * 100f).roundToInt()
        } else {
            0
        }
        val effectiveBoost = ((if (norm.stableVolume) 350 else 0) + norm.boostMb + fallbackPreampMb)
            .coerceIn(0, 1200)
        if (effectiveBoost > 0 && loudnessEnhancer == null && session != failedLoudnessSessionId) {
            runCatching { loudnessEnhancer = LoudnessEnhancer(session) }
                .onFailure { failedLoudnessSessionId = session }
        }
        runCatching {
            loudnessEnhancer?.let { le ->
                le.setTargetGain(effectiveBoost)
                le.enabled = effectiveBoost > 0
            }
        }

        // Extra hardware BassBoost when user raises Custom Bass knob.
        val wantBass = norm.isCustomActive() && norm.bassDb > 0.25f
        if (wantBass && bassBoost == null && session != failedBassSessionId) {
            runCatching { bassBoost = BassBoost(0, session) }
                .onFailure { failedBassSessionId = session }
        }
        runCatching {
            bassBoost?.let { bb ->
                if (wantBass && bb.strengthSupported) {
                    val scale = if (dpActive) 450f else 850f
                    val strength = ((norm.bassDb / 12f) * scale).roundToInt().coerceIn(0, 1000).toShort()
                    bb.setStrength(strength)
                    bb.enabled = strength > 0
                } else {
                    bb.enabled = false
                }
            }
        }

        // 3D Surround via Android Virtualizer.
        @Suppress("DEPRECATION")
        val wantVirt = norm.isCustomActive() && norm.surround > 0
        @Suppress("DEPRECATION")
        if (wantVirt && virtualizer == null && session != failedVirtSessionId) {
            runCatching { virtualizer = android.media.audiofx.Virtualizer(0, session) }
                .onFailure { failedVirtSessionId = session }
        }
        @Suppress("DEPRECATION")
        runCatching {
            virtualizer?.let { virt ->
                if (wantVirt && virt.strengthSupported) {
                    val strength = (norm.surround.coerceIn(0, 100) * 10).toShort()
                    virt.setStrength(strength)
                    virt.enabled = strength > 0
                } else {
                    virt.enabled = false
                }
            }
        }

        // Aux PresetReverb (session 0, attached to ExoPlayer via setAuxEffectInfo).
        val wantReverb = norm.isCustomActive() && norm.reverb != "none"
        if (!wantReverb && presetReverb != null) {
            runCatching {
                presetReverb?.enabled = false
                presetReverb?.release()
            }
            presetReverb = null
        } else if (wantReverb && presetReverb == null && !failedReverbAttempted) {
            runCatching { presetReverb = PresetReverb(0, 0) }
                .onFailure {
                    presetReverb = null
                    failedReverbAttempted = true
                }
        }
        if (wantReverb) {
            runCatching {
                presetReverb?.let { pr ->
                    pr.preset = when (norm.reverb) {
                        "studio" -> PresetReverb.PRESET_SMALLROOM
                        "room" -> PresetReverb.PRESET_MEDIUMROOM
                        "hall" -> PresetReverb.PRESET_MEDIUMHALL
                        "stadium" -> PresetReverb.PRESET_LARGEHALL
                        else -> PresetReverb.PRESET_NONE
                    }
                    pr.enabled = true
                }
            }.onFailure {
                runCatching { presetReverb?.release() }
                presetReverb = null
                failedReverbAttempted = true
            }
        }
    }

    fun disableReverb() {
        lastState = lastState.copy(reverb = "none")
        runCatching {
            presetReverb?.enabled = false
            presetReverb?.release()
        }
        presetReverb = null
    }

    fun activeAuxEffectId(): Int {
        val pr = presetReverb ?: return NO_AUX_EFFECT_ID
        val enabled = lastState.isCustomActive() && lastState.reverb != "none" && runCatching { pr.enabled }.getOrDefault(false)
        return if (enabled) runCatching { pr.id }.getOrDefault(NO_AUX_EFFECT_ID) else NO_AUX_EFFECT_ID
    }

    fun activeAuxSendLevel(): Float {
        return if (activeAuxEffectId() != NO_AUX_EFFECT_ID) 0.85f else 0f
    }

    companion object {
        const val NO_AUX_EFFECT_ID = 0
    }

    private fun releaseSessionEffects() {
        runCatching { loudnessEnhancer?.release() }
        runCatching { dynamicsProcessing?.release() }
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        @Suppress("DEPRECATION")
        runCatching { virtualizer?.release() }
        loudnessEnhancer = null
        dynamicsProcessing = null
        equalizer = null
        bassBoost = null
        virtualizer = null
        dpGains = null
        dpEnabledApplied = false
        eqLevels = null
        eqEnabledApplied = false
        currentSessionId = 0
        failedLoudnessSessionId = 0
        failedDpSessionId = 0
        failedEqSessionId = 0
        failedBassSessionId = 0
        failedVirtSessionId = 0
        failedReverbAttempted = false
    }

    fun release() {
        releaseSessionEffects()
        runCatching { presetReverb?.release() }
        presetReverb = null
        failedReverbAttempted = false
    }
}
