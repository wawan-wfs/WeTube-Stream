package com.wfsproject.wetubestream.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupEnvelopeTest {
    private val core = """{"wetube-stream":1,"subscriptions":[{"channel_id":"UC1","name":"A"}],"settings":{"theme":"dark"}}"""

    private val snapshot: Map<String, Map<String, Any?>> = mapOf(
        "wetube_ui_fx" to mapOf("enabled" to false, "haptics" to true),
        "wetube_data_saver" to mapOf("enabled" to true),
        "wetube_audio_fx" to mapOf("preset" to "Rock", "bass" to 0.75f, "bands" to 5, "ts" to 123456789012L, "tags" to setOf("a", "b")),
        "wetube_bootstrap" to mapOf(
            "dynamic_color" to true,
            "tablet_grid_columns" to 3,
            "device_locale_applied" to true // not whitelisted
        ),
        "wetube_remote_prefs" to mapOf("token" to "SECRET") // whole file not whitelisted
    )

    private val expected: Map<String, Map<String, Any>> = mapOf(
        "wetube_ui_fx" to mapOf("enabled" to false, "haptics" to true),
        "wetube_data_saver" to mapOf("enabled" to true),
        "wetube_audio_fx" to mapOf("preset" to "Rock", "bass" to 0.75f, "bands" to 5, "ts" to 123456789012L, "tags" to setOf("a", "b")),
        "wetube_bootstrap" to mapOf("dynamic_color" to true, "tablet_grid_columns" to 3)
    )

    @Test
    fun roundTripKeepsWhitelistedPrefsAndTypes() {
        val text = BackupEnvelope.attach(core, snapshot)
        assertEquals(expected, BackupEnvelope.parse(text).prefs)
    }

    @Test
    fun exportNeverContainsSecretsOrNonWhitelistedKeys() {
        val text = BackupEnvelope.attach(core, snapshot)
        assertFalse(text.contains("SECRET"))
        assertFalse(text.contains("wetube_remote_prefs"))
        assertFalse(text.contains("device_locale_applied"))
    }

    @Test
    fun coreSectionIsPreserved() {
        val obj = Json.parseToJsonElement(BackupEnvelope.attach(core, snapshot)) as JsonObject
        assertEquals(Json.parseToJsonElement(core).let { (it as JsonObject)["subscriptions"] }, obj["subscriptions"])
        assertTrue(obj.containsKey("wetube-stream"))
        assertEquals("1", obj[BackupEnvelope.PREFS_VERSION_KEY].toString())
    }

    @Test
    fun futureCoreVersionIsRejected() {
        expectRejected("""{"wetube-stream":2,"subscriptions":[]}""")
    }

    @Test
    fun futurePrefsVersionIsRejected() {
        expectRejected("""{"wetube-stream":1,"android_prefs_version":2,"android_prefs":{}}""")
    }

    @Test
    fun missingPrefsVersionIsRejectedWhenPrefsPresent() {
        expectRejected("""{"wetube-stream":1,"android_prefs":{}}""")
    }

    @Test
    fun wrongValueTypeIsRejected() {
        val bad = """{"wetube-stream":1,"android_prefs_version":1,"android_prefs":{"wetube_ui_fx":{"enabled":{"t":"i","v":"x"}}}}"""
        expectRejected(bad)
    }

    @Test
    fun injectedFilesAndKeysAreIgnored() {
        val text = """{"wetube-stream":1,"android_prefs_version":1,"android_prefs":{
            "wetube_remote_prefs":{"token":{"t":"s","v":"evil"}},
            "wetube_bootstrap":{"device_locale_applied":{"t":"b","v":true},"dynamic_color":{"t":"b","v":true}}}}"""
        assertEquals(mapOf("wetube_bootstrap" to mapOf<String, Any>("dynamic_color" to true)), BackupEnvelope.parse(text).prefs)
    }

    @Test
    fun legacyCoreOnlyAndForeignFormatsPassThrough() {
        assertTrue(BackupEnvelope.parse(core).prefs.isEmpty())
        assertTrue(BackupEnvelope.parse("""<?xml version="1.0"?><opml/>""").prefs.isEmpty())
        assertTrue(BackupEnvelope.parse("""["not","an","object"]""").prefs.isEmpty())
        assertTrue(BackupEnvelope.parse("""{"streamtube":1}""").prefs.isEmpty())
        assertTrue(BackupEnvelope.parse("\uFEFF" + core).prefs.isEmpty())
    }

    private fun expectRejected(text: String) {
        try {
            BackupEnvelope.parse(text)
            fail("expected BackupFormatException")
        } catch (_: BackupFormatException) {
        }
    }
}
