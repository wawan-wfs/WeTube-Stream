package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.core.TabletUiConfig
import com.wfsproject.wetubestream.core.TabletUiPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletUiPrefsTest {
    @Test
    fun resolveIsTablet_respectsAutoAndOverrides() {
        val auto = TabletUiConfig(layoutMode = "auto")
        assertFalse(TabletUiPrefs.resolveIsTablet(411, 891, auto))
        assertTrue(TabletUiPrefs.resolveIsTablet(800, 1280, auto))
        assertFalse(TabletUiPrefs.resolveIsTablet(800, 411, auto))

        val forcedTablet = TabletUiConfig(layoutMode = "tablet")
        assertTrue(TabletUiPrefs.resolveIsTablet(411, 891, forcedTablet))

        val forcedPhone = TabletUiConfig(layoutMode = "phone")
        assertFalse(TabletUiPrefs.resolveIsTablet(1280, 800, forcedPhone))
    }

    @Test
    fun resolveUseNavRail_keepsPortraitBottomInAutoMode() {
        val auto = TabletUiConfig(navStyle = "auto")
        assertFalse(TabletUiPrefs.resolveUseNavRail(isTablet = true, isLandscape = false, cfg = auto))
        assertTrue(TabletUiPrefs.resolveUseNavRail(isTablet = true, isLandscape = true, cfg = auto))
        assertFalse(TabletUiPrefs.resolveUseNavRail(isTablet = false, isLandscape = true, cfg = auto))

        val alwaysBottom = TabletUiConfig(navStyle = "bottom")
        assertFalse(TabletUiPrefs.resolveUseNavRail(isTablet = true, isLandscape = true, cfg = alwaysBottom))

        val alwaysRail = TabletUiConfig(navStyle = "rail")
        assertTrue(TabletUiPrefs.resolveUseNavRail(isTablet = true, isLandscape = false, cfg = alwaysRail))
        assertFalse(TabletUiPrefs.resolveUseNavRail(isTablet = false, isLandscape = true, cfg = alwaysRail))
    }

    @Test
    fun resolveFeedColumns_appliesOverrideOnlyInTabletMode() {
        val forcedCols = TabletUiConfig(gridColumns = 3)
        assertEquals(3, TabletUiPrefs.resolveFeedColumns(620, isTablet = true, cfg = forcedCols))
        assertEquals(1, TabletUiPrefs.resolveFeedColumns(411, isTablet = false, cfg = forcedCols))

        val auto = TabletUiConfig(gridColumns = 0)
        assertEquals(1, TabletUiPrefs.resolveFeedColumns(411, isTablet = false, cfg = auto))
        assertEquals(2, TabletUiPrefs.resolveFeedColumns(720, isTablet = true, cfg = auto))
        assertEquals(3, TabletUiPrefs.resolveFeedColumns(960, isTablet = true, cfg = auto))
        assertEquals(4, TabletUiPrefs.resolveFeedColumns(1280, isTablet = true, cfg = auto))
    }

    @Test
    fun resolveWatchAndPipSize_matchConfiguredPresets() {
        assertTrue(TabletUiPrefs.resolveIsTabletWatch(411, 891, false, TabletUiConfig(watchLayout = "two_pane")))
        assertFalse(TabletUiPrefs.resolveIsTabletWatch(1280, 800, true, TabletUiConfig(watchLayout = "single")))
        assertFalse(TabletUiPrefs.resolveIsTabletWatch(1280, 800, true, TabletUiConfig(layoutMode = "phone", watchLayout = "two_pane")))

        assertEquals(240, TabletUiPrefs.resolveTabletPipWidthDp(TabletUiConfig(pipSize = "compact")))
        assertEquals(308, TabletUiPrefs.resolveTabletPipWidthDp(TabletUiConfig(pipSize = "standard")))
        assertEquals(364, TabletUiPrefs.resolveTabletPipWidthDp(TabletUiConfig(pipSize = "large")))
    }
}
