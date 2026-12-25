package com.wfsproject.wetubestream.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Pure rules, kept free of Android types so they can be unit tested on the JVM. */
object DataSaverPolicy {
    const val MAX_QUALITY = 360

    /**
     * [requested]: -1 = use the user's default, 0 = auto, N = N-pixel height.
     * [userDefault]: the saved default quality (0 = auto). Returns a concrete height <= [cap].
     */
    fun capQuality(requested: Int, userDefault: Int, cap: Int = MAX_QUALITY): Int {
        val effective = if (requested < 0) userDefault else requested
        return if (effective <= 0 || effective > cap) cap else effective
    }

    private val ytThumb = Regex("^(https?://i\\d*\\.ytimg\\.com/vi(?:_webp)?/[^/?#]+/)(maxresdefault|sddefault|hq720|hqdefault)(\\.(?:jpg|webp))$")

    /** Swaps big YouTube thumbnails for the 320x180 variant. Signed (query-string) URLs are left alone. */
    fun smallThumbnail(url: String?): String? {
        if (url.isNullOrEmpty()) return url
        val m = ytThumb.matchEntire(url) ?: return url
        return m.groupValues[1] + "mqdefault" + m.groupValues[3]
    }
}

/** User opt-in switch that trades quality for mobile data. Default OFF; independent of Wi-Fi-only downloads. */
object DataSaver {
    private const val FILE = "wetube_data_saver"
    private const val KEY_ENABLED = "enabled"

    private var prefs: SharedPreferences? = null

    var enabled by mutableStateOf(false)
        private set

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        enabled = p.getBoolean(KEY_ENABLED, false)
    }

    fun turn(value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(KEY_ENABLED, value)?.apply()
    }

    fun thumbnail(url: String?): String? = if (enabled) DataSaverPolicy.smallThumbnail(url) else url
}
