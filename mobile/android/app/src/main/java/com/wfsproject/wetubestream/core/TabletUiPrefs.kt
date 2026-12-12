package com.wfsproject.wetubestream.core

import android.content.SharedPreferences

data class TabletUiConfig(
    val layoutMode: String = "auto", // "auto" | "tablet" | "phone"
    val navStyle: String = "auto", // "auto" | "bottom" | "rail"
    val gridColumns: Int = 0, // 0 = auto, 2..4 = override
    val watchLayout: String = "auto", // "auto" | "two_pane" | "single"
    val pipSize: String = "standard", // "compact" | "standard" | "large"
    val topSearchBar: Boolean = true
)

object TabletUiPrefs {
    private const val KEY_LAYOUT_MODE = "tablet_layout_mode"
    private const val KEY_NAV_STYLE = "tablet_nav_style"
    private const val KEY_GRID_COLUMNS = "tablet_grid_columns"
    private const val KEY_WATCH_LAYOUT = "tablet_watch_layout"
    private const val KEY_PIP_SIZE = "tablet_pip_size"
    private const val KEY_TOP_SEARCH = "tablet_top_search"

    fun load(prefs: SharedPreferences): TabletUiConfig {
        val layoutMode = when (prefs.getString(KEY_LAYOUT_MODE, "auto")) {
            "tablet", "phone" -> prefs.getString(KEY_LAYOUT_MODE, "auto")!!
            else -> "auto"
        }
        val navStyle = when (prefs.getString(KEY_NAV_STYLE, "auto")) {
            "bottom", "rail" -> prefs.getString(KEY_NAV_STYLE, "auto")!!
            else -> "auto"
        }
        val gridCols = prefs.getInt(KEY_GRID_COLUMNS, 0).let { if (it in 2..4) it else 0 }
        val watchLayout = when (prefs.getString(KEY_WATCH_LAYOUT, "auto")) {
            "two_pane", "single" -> prefs.getString(KEY_WATCH_LAYOUT, "auto")!!
            else -> "auto"
        }
        val pipSize = when (prefs.getString(KEY_PIP_SIZE, "standard")) {
            "compact", "large" -> prefs.getString(KEY_PIP_SIZE, "standard")!!
            else -> "standard"
        }
        val topSearchBar = prefs.getBoolean(KEY_TOP_SEARCH, true)
        return TabletUiConfig(
            layoutMode = layoutMode,
            navStyle = navStyle,
            gridColumns = gridCols,
            watchLayout = watchLayout,
            pipSize = pipSize,
            topSearchBar = topSearchBar
        )
    }

    fun save(prefs: SharedPreferences, cfg: TabletUiConfig) {
        prefs.edit()
            .putString(KEY_LAYOUT_MODE, cfg.layoutMode)
            .putString(KEY_NAV_STYLE, cfg.navStyle)
            .putInt(KEY_GRID_COLUMNS, cfg.gridColumns)
            .putString(KEY_WATCH_LAYOUT, cfg.watchLayout)
            .putString(KEY_PIP_SIZE, cfg.pipSize)
            .putBoolean(KEY_TOP_SEARCH, cfg.topSearchBar)
            .apply()
    }

    fun resolveIsTablet(screenWidthDp: Int, screenHeightDp: Int, cfg: TabletUiConfig): Boolean =
        when (cfg.layoutMode) {
            "tablet" -> true
            "phone" -> false
            else -> screenWidthDp >= 600 && screenHeightDp >= 480
        }

    fun resolveUseNavRail(isTablet: Boolean, isLandscape: Boolean, cfg: TabletUiConfig): Boolean {
        if (!isTablet) return false
        return when (cfg.navStyle) {
            "bottom" -> false
            "rail" -> true
            else -> isLandscape
        }
    }

    fun resolveFeedColumns(maxWidthDp: Int, isTablet: Boolean, cfg: TabletUiConfig): Int {
        if (cfg.layoutMode == "phone") return 1
        val cap = (maxWidthDp / 200).coerceIn(1, 4)
        if (isTablet && cfg.gridColumns in 2..4) {
            return minOf(cfg.gridColumns, cap)
        }
        return when {
            maxWidthDp >= 1200 -> 4
            maxWidthDp >= 840 -> 3
            maxWidthDp >= 600 -> 2
            else -> 1
        }
    }

    fun resolveIsTabletWatch(
        screenWidthDp: Int,
        screenHeightDp: Int,
        isBookPosture: Boolean,
        cfg: TabletUiConfig
    ): Boolean {
        if (cfg.layoutMode == "phone") return false
        return when (cfg.watchLayout) {
            "two_pane" -> true
            "single" -> false
            else -> (screenWidthDp >= 840 && screenHeightDp >= 480) ||
                (screenWidthDp >= 640 && screenWidthDp > screenHeightDp) ||
                isBookPosture
        }
    }

    fun resolveTabletPipWidthDp(cfg: TabletUiConfig): Int = when (cfg.pipSize) {
        "compact" -> 240
        "large" -> 364
        else -> 308
    }
}
