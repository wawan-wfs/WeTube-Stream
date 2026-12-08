package com.wfsproject.wetubestream

import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WeTubeUiSmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @OptIn(ExperimentalTestApi::class)
    private fun waitForShellReady() {
        composeRule.waitUntilAtLeastOneExists(
            matcher = hasTestTag("top_cast_btn"),
            timeoutMillis = 20_000L
        )
        composeRule.waitForIdle()
    }

    @Test
    fun appLaunchesAndRendersTopBar() {
        waitForShellReady()
        composeRule.onNodeWithTag("top_cast_btn").assertExists()
        composeRule.onNodeWithTag("top_search_btn").assertExists()
        composeRule.onNodeWithTag("top_settings_btn").assertExists()
    }

    @Test
    fun searchAndCastSheetsOpenWithoutCrashing() {
        waitForShellReady()
        composeRule.onNodeWithTag("top_search_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_settings_btn").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForShellReady()

        composeRule.onNodeWithTag("top_cast_btn").performClick()
        composeRule.waitForIdle()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitForShellReady()
        composeRule.onNodeWithTag("top_settings_btn").assertExists()
    }
}
