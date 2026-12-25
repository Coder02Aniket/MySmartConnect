package com.mysmartconnect.app.util

object Hex {
    fun encode(bytes: ByteArray): String = bytes.joinToString(" ") { byteToHex(it) }

    fun encodeCompact(bytes: ByteArray): String = bytes.joinToString("") { byteToHex(it) }

    fun byteToHex(value: Byte): String =
        (value.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase()

    fun decode(text: String): ByteArray? {
        val cleaned = text.filter { !it.isWhitespace() && it != ',' && it != '-' }
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        if (cleaned.any { Character.digit(it, 16) < 0 }) return null
        return ByteArray(cleaned.length / 2) { index ->
            cleaned.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }
}
