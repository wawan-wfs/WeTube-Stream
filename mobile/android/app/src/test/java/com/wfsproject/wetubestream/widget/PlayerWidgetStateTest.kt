package com.wfsproject.wetubestream.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerWidgetStateTest {
    @Test
    fun formatsClock() {
        assertEquals("0:00", PlayerWidgetState.formatClock(0))
        assertEquals("0:09", PlayerWidgetState.formatClock(9))
        assertEquals("3:45", PlayerWidgetState.formatClock(225))
        assertEquals("1:02:03", PlayerWidgetState.formatClock(3723))
        assertEquals("0:00", PlayerWidgetState.formatClock(-5))
    }

    @Test
    fun subtitleCombinesWhatIsKnown() {
        assertEquals("Chan • 3:45", PlayerWidgetState(title = "t", channel = "Chan", durationSecs = 225).subtitle)
        assertEquals("Chan", PlayerWidgetState(title = "t", channel = " Chan ").subtitle)
        assertEquals("3:45", PlayerWidgetState(title = "t", durationSecs = 225).subtitle)
        assertEquals("", PlayerWidgetState(title = "t").subtitle)
    }

    @Test
    fun hasContentNeedsATitle() {
        assertFalse(PlayerWidgetState().hasContent)
        assertFalse(PlayerWidgetState(title = "  ").hasContent)
        assertTrue(PlayerWidgetState(title = "x").hasContent)
    }
}
