package com.mysmartconnect.protocol

import java.util.Locale

/**
 * Result of describing a raw BLE notification/write frame for the 2026 TVS Ronin Mid.
 */
data class FrameDescription(
    val isLikelyTvsFrame: Boolean,
    val prefixHex: String,
    val dataIdHex: String,
    val label: String?,
    val checksumValid: Boolean?,
    val rawAscii: String,
    val deobfuscatedAscii: String,
    val deobfuscatedBytes: ByteArray,
) {
    /** Backward-compatible alias for older callers/tests. */
    val candidateLabel: String?
        get() = label

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FrameDescription) return false
        return isLikelyTvsFrame == other.isLikelyTvsFrame &&
            prefixHex == other.prefixHex &&
            dataIdHex == other.dataIdHex &&
            label == other.label &&
            checksumValid == other.checksumValid &&
            rawAscii == other.rawAscii &&
            deobfuscatedAscii == other.deobfuscatedAscii &&
            deobfuscatedBytes.contentEquals(other.deobfuscatedBytes)
    }

    override fun hashCode(): Int {
        var result = isLikelyTvsFrame.hashCode()
        result = 31 * result + prefixHex.hashCode()
        result = 31 * result + dataIdHex.hashCode()
        result = 31 * result + (label?.hashCode() ?: 0)
        result = 31 * result + (checksumValid?.hashCode() ?: 0)
        result = 31 * result + rawAscii.hashCode()
        result = 31 * result + deobfuscatedAscii.hashCode()
        result = 31 * result + deobfuscatedBytes.contentHashCode()
        return result
    }
}

object FrameCodec {
    private val knownHeaders = mapOf(
        (0x5A to TvsConstants.DID_RX_SPEEDO_1) to "Speed / Odo / Fuel / RPM",
        (0x5A to TvsConstants.DID_RX_SPEEDO_2) to "Gear / Brightness / Ride Mode",
        (0x5A to TvsConstants.DID_RX_EXTRA) to "Cluster Extras",
        (0x5A to TvsConstants.DID_RX_ENGINE_BATT) to "Engine Temp / Battery",
        (0x5A to TvsConstants.DID_RX_TRIPS_RANGE) to "Trip A / Trip B / Range",
        (0x5B to TvsConstants.DID_RX_CLUSTER_MAC) to "Cluster MAC (plain)",
        (0x5A to TvsConstants.DID_TX_NAV_CONTROL) to "Navigation Control",
        (0x5B to TvsConstants.DID_TX_NAV_TEXT) to "Navigation Text",
        (0x5B to TvsConstants.DID_TX_RIDER_NAME) to "Rider Name",
        (0x5B to TvsConstants.DID_TX_STATUS) to "Status / Clock Heartbeat",
        (0x5B to TvsConstants.DID_TX_CALLER) to "Incoming Call Alert",
        (0x5B to TvsConstants.DID_TX_CUSTOM_TEXT) to "Custom LCD Banner",
        (0x5B to TvsConstants.DID_TX_LOCATION) to "Current Location",
        (0x5A to TvsConstants.DID_TX_VEHICLE_CTRL) to "Cluster Brightness / Control",
    )

    private val checksummedHeaders = setOf(
        0x5A to TvsConstants.DID_RX_SPEEDO_1,
        0x5A to TvsConstants.DID_RX_SPEEDO_2,
        0x5A to TvsConstants.DID_RX_EXTRA,
        0x5A to TvsConstants.DID_RX_ENGINE_BATT,
        0x5A to TvsConstants.DID_RX_TRIPS_RANGE,
        0x5A to TvsConstants.DID_TX_NAV_CONTROL,
        0x5B to TvsConstants.DID_TX_NAV_TEXT,
    )

    fun describe(frame: ByteArray): FrameDescription {
        val prefixHex = if (frame.isNotEmpty()) hexByte(frame[0]) else "--"
        val dataIdHex = if (frame.size >= 2) hexByte(frame[1]) else "--"
        val isLikely = frame.size == TvsConstants.FRAME_SIZE &&
            (frame[0] == TvsConstants.FRAME_PREFIX_5A || frame[0] == TvsConstants.FRAME_PREFIX_5B)
        val header = if (frame.size >= 2) {
            (frame[0].toInt() and 0xFF) to (frame[1].toInt() and 0xFF)
        } else {
            null
        }
        val label = header?.let { knownHeaders[it] }
        val isPlainMac = header == (0x5B to TvsConstants.DID_RX_CLUSTER_MAC)
        val deobfuscated = if (isPlainMac) frame.copyOf() else xorObfuscate(frame, TvsConstants.XOR_KEY)
        val checksumValid = if (isLikely && header in checksummedHeaders) {
            verifyChecksum(deobfuscated)
        } else {
            null
        }
        return FrameDescription(
            isLikelyTvsFrame = isLikely,
            prefixHex = prefixHex,
            dataIdHex = dataIdHex,
            label = label,
            checksumValid = checksumValid,
            rawAscii = toPrintableAscii(frame),
            deobfuscatedAscii = toPrintableAscii(deobfuscated),
            deobfuscatedBytes = deobfuscated,
        )
    }

    /**
     * Verified 2026 Ronin Mid checksum over plain (un-XORed) bytes [0..17]:
     * `(255 - (sum(plain[0..17]) & 0xFF)) & 0xFF`.
     */
    fun checksum255(plain: ByteArray): Byte {
        require(plain.size >= TvsConstants.FRAME_SIZE - 1) {
            "Expected at least 19 bytes to compute Ronin checksum"
        }
        var sum = 0
        for (i in 0..17) {
            sum += plain[i].toInt() and 0xFF
        }
        return ((255 - (sum and 0xFF)) and 0xFF).toByte()
    }

    fun verifyChecksum(plain: ByteArray): Boolean {
        if (plain.size != TvsConstants.FRAME_SIZE) return false
        return plain[18] == checksum255(plain)
    }

    /**
     * Applies optional checksum at byte 18, enforces 0xFF footer, and XORs bytes 2..18 with 0xEB.
     */
    fun encodeFrame(
        plain: ByteArray,
        withChecksum: Boolean,
        xorKey: Byte = TvsConstants.XOR_KEY,
    ): ByteArray {
        require(plain.size == TvsConstants.FRAME_SIZE) { "Frame must be 20 bytes" }
        val copy = plain.copyOf()
        if (withChecksum) {
            copy[18] = checksum255(copy)
        }
        copy[19] = TvsConstants.FOOTER_FF
        return xorObfuscate(copy, xorKey)
    }

    /**
     * XORs payload bytes (indices 2 until the footer) with the TVS obfuscation key.
     * For a 20-byte frame ending in 0xFF, bytes 2..18 are transformed and later bytes untouched.
     */
    fun xorObfuscate(input: ByteArray, key: Byte = TvsConstants.XOR_KEY): ByteArray {
        if (input.size <= 2) return input.copyOf()
        val out = input.copyOf()
        val endExclusive = if (out.size == TvsConstants.FRAME_SIZE && out[out.size - 1] == TvsConstants.FOOTER_FF) {
            out.size - 1
        } else {
            out.size
        }
        for (i in 2 until endExclusive) {
            out[i] = (out[i].toInt() xor key.toInt()).toByte()
        }
        return out
    }

    /**
     * Builds a 20-byte zero-padded ASCII text frame:
     * `[prefix] [dataId] [ASCII text, zero-padded] [optional checksum] [0xFF]`,
     * with bytes 2..18 XORed by 0xEB.
     */
    fun buildTextFrame(
        prefix: Byte,
        dataId: Byte,
        text: String,
        withChecksum: Boolean = false,
        uppercase: Boolean = false,
        xorKey: Byte = TvsConstants.XOR_KEY,
    ): ByteArray {
        val plain = ByteArray(TvsConstants.FRAME_SIZE) { 0x00 }
        plain[0] = prefix
        plain[1] = dataId
        val source = if (uppercase) text.uppercase(Locale.US) else text
        val maxLen = if (withChecksum) 16 else 17
        val sanitized = sanitizeAscii(source)
        val count = minOf(sanitized.size, maxLen)
        for (i in 0 until count) {
            plain[2 + i] = sanitized[i]
        }
        return encodeFrame(plain, withChecksum = withChecksum, xorKey = xorKey)
    }

    fun sanitizeAscii(text: String): ByteArray {
        val out = ByteArray(text.length)
        for (i in text.indices) {
            val code = text[i].code
            out[i] = if (code in 0x20..0x7E) code.toByte() else ' '.code.toByte()
        }
        return out
    }

    fun toPrintableAscii(bytes: ByteArray): String = buildString(bytes.size) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append(if (v in 0x20..0x7E) v.toChar() else '.')
        }
    }

    fun hexByte(value: Byte): String =
        (value.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase(Locale.US)
}
