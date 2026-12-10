package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.remote.isValidRemoteHost
import com.wfsproject.wetubestream.remote.parsePairUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePairUriTest {
    @Test
    fun parsesStandardWetubePairUri() {
        val parsed = parsePairUri("wetube://pair?host=192.168.1.42&port=38422&pin=654321")
        assertNotNull(parsed)
        assertEquals("192.168.1.42", parsed!!.host)
        assertEquals(38422, parsed.port)
        assertEquals("654321", parsed.pin)
    }

    @Test
    fun parsesAlternateSchemeAndDefaultPort() {
        val parsed = parsePairUri("  wetube-stream://pair?host=desktop.local&pin=123456 ")
        assertNotNull(parsed)
        assertEquals("desktop.local", parsed!!.host)
        assertEquals(38422, parsed.port)
        assertEquals("123456", parsed.pin)
    }

    @Test
    fun decodesPercentEncodedParamsAndClampsPort() {
        val parsed = parsePairUri("wetube://pair?host=10.0.2.2&port=70000&pin=00%3123")
        assertNotNull(parsed)
        assertEquals("10.0.2.2", parsed!!.host)
        assertEquals(65535, parsed.port)
        assertEquals("00123", parsed.pin)
    }

    @Test
    fun rejectsInvalidSchemesAndMalformedHosts() {
        assertNull(parsePairUri(""))
        assertNull(parsePairUri("https://youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(parsePairUri("wetube://pair?port=38422&pin=111111"))
        assertNull(parsePairUri("wetube://pair?host=bad/host&port=38422"))
        assertNull(parsePairUri("wetube://pair?host=bad@host&port=38422"))
        assertNull(parsePairUri("wetube://pair?host=evil.com&port=80&pin=123456"))
        assertNull(parsePairUri("wetube://pair?host=8.8.8.8&port=38422&pin=123456"))
        assertNull(parsePairUri("wetube://pair?host=169.254.169.254&port=80&pin=123456"))
        assertNull(parsePairUri("wetube://pair?host=127.0.0.1&port=38422&pin=123456"))

        assertTrue(isValidRemoteHost("192.168.1.55"))
        assertTrue(isValidRemoteHost("10.0.2.2"))
        assertTrue(isValidRemoteHost("172.16.4.10"))
        assertTrue(isValidRemoteHost("my-pc.local"))
        assertFalse(isValidRemoteHost("172.32.0.1"))
        assertFalse(isValidRemoteHost("localhost"))
    }
}
