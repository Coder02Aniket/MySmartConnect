package com.mysmartconnect.app

import com.mysmartconnect.app.util.Hex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HexTest {

    @Test
    fun encodeAndDecode_roundTrip() {
        val bytes = byteArrayOf(0x5B, 0x4F, 0x20, 0xFF.toByte())
        assertEquals("5B 4F 20 FF", Hex.encode(bytes))
        assertArrayEquals(bytes, Hex.decode("5b4f20ff"))
        assertArrayEquals(bytes, Hex.decode("5B 4F 20 FF"))
    }

    @Test
    fun decode_rejectsInvalidInput() {
        assertNull(Hex.decode(""))
        assertNull(Hex.decode("5B 4"))
        assertNull(Hex.decode("ZZ"))
    }
}
