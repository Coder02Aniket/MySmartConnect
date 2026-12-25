package com.mysmartconnect.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameCodecTest {

    @Test
    fun xorObfuscate_roundTripsPayloadOnly() {
        val plain = ByteArray(20) { 0x20 }
        plain[0] = 0x5B
        plain[1] = 0x4F
        "MG ROAD".toByteArray().copyInto(plain, 2)
        plain[19] = 0xFF.toByte()

        val obfuscated = FrameCodec.xorObfuscate(plain)
        val restored = FrameCodec.xorObfuscate(obfuscated)

        assertArrayEquals(plain, restored)
        // Header and footer stay untouched
        assertEquals(0x5B.toByte(), obfuscated[0])
        assertEquals(0x4F.toByte(), obfuscated[1])
        assertEquals(0xFF.toByte(), obfuscated[19])
        // Payload bytes are actually obfuscated
        assertFalse(obfuscated[2] == plain[2])
    }

    @Test
    fun buildTextFrame_matchesProvisional20ByteLayout() {
        val frame = FrameCodec.buildTextFrame(0x5B, 0x4F, "MG ROAD")
        assertEquals(20, frame.size)
        assertEquals(0x5B.toByte(), frame[0])
        assertEquals(0x4F.toByte(), frame[1])
        assertEquals(0xFF.toByte(), frame[19])

        val plain = FrameCodec.xorObfuscate(frame)
        assertEquals("MG ROAD", String(plain, 2, 7))
    }

    @Test
    fun describe_identifiesCandidateHeaders() {
        val frame = FrameCodec.buildTextFrame(0x5A, 0x4E, "LEFT 250M")
        val desc = FrameCodec.describe(frame)
        assertTrue(desc.isLikelyTvsFrame)
        assertEquals("5A", desc.prefixHex)
        assertEquals("4E", desc.dataIdHex)
        assertNotNull(desc.candidateLabel)
        assertTrue(desc.deobfuscatedAscii.contains("LEFT 250M"))
    }

    @Test
    fun describe_handlesShortAndForeignFrames() {
        val desc = FrameCodec.describe(byteArrayOf(0x02, 0x01, 0x06))
        assertFalse(desc.isLikelyTvsFrame)
        assertEquals("01", desc.dataIdHex)
        assertEquals("--", FrameCodec.describe(byteArrayOf(0x01)).dataIdHex)
    }
}
