package com.wfsproject.wetubestream.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMediaIdsTest {
    @Test
    fun roundTripsEveryKind() {
        val ids = listOf(
            AutoMediaId.Root, AutoMediaId.Recent, AutoMediaId.Downloads, AutoMediaId.Playlists,
            AutoMediaId.Video("dQw4w9WgXcQ"),
            AutoMediaId.Download("a1b2:c3"),
            AutoMediaId.Playlist(42L),
            AutoMediaId.PlaylistVideo(7L, "-_abcDEF123")
        )
        for (id in ids) assertEquals(id, AutoMediaId.parse(id.format()))
    }

    @Test
    fun rejectsMalformedIds() {
        listOf(null, "", "video:", "pl:x", "plv:1", "plv:x:abc", "plv::abc", "nope:1", "VIDEO:abc")
            .forEach { assertNull("'$it'", AutoMediaId.parse(it)) }
    }

    @Test
    fun downloadIdKeepsEverythingAfterFirstColon() {
        assertEquals(AutoMediaId.Download("x:y:z"), AutoMediaId.parse("dl:x:y:z"))
    }

    @Test
    fun onlyLeavesArePlayable() {
        assertTrue(AutoMediaId.Video("a").isPlayable)
        assertTrue(AutoMediaId.Download("a").isPlayable)
        assertTrue(AutoMediaId.PlaylistVideo(1, "a").isPlayable)
        assertFalse(AutoMediaId.Root.isPlayable)
        assertFalse(AutoMediaId.Playlist(1).isPlayable)
        assertFalse(AutoMediaId.Downloads.isPlayable)
    }

    @Test
    fun trustedControllers() {
        assertTrue(AutoLibraryCallback.isTrusted("com.other", 10, 10, "me"))
        assertTrue(AutoLibraryCallback.isTrusted("me", 11, 10, "me"))
        assertTrue(AutoLibraryCallback.isTrusted("com.google.android.projection.gearhead", 99, 10, "me"))
        assertFalse(AutoLibraryCallback.isTrusted("com.evil.app", 99, 10, "me"))
    }
}
