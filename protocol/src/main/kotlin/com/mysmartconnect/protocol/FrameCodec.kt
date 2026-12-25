package com.mysmartconnect.protocol

import java.util.Locale

/**
 * Result of describing a raw BLE notification/write frame.
 * Labels marked "candidate" are NOT hardware-verified for the 2026 Ronin Mid until
 * `docs/RONIN_2026_PROTOCOL.md` is generated from a real capture.
 */
data class FrameDescription(
    val isLikelyTvsFrame: Boolean,
    val prefixHex: String,
    val dataIdHex: String,
    val candidateLabel: String?,
    val rawAscii: String,
    val deobfuscatedAscii: String,
    val deobfuscatedBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FrameDescription) return false
        return isLikelyTvsFrame == other.isLikelyTvsFrame &&
            prefixHex == other.prefixHex &&
            dataIdHex == other.dataIdHex &&
            candidateLabel == other.candidateLabel &&
            rawAscii == other.rawAscii &&
            deobfuscatedAscii == other.deobfuscatedAscii &&
            deobfuscatedBytes.contentEquals(other.deobfuscatedBytes)
    }

    override fun hashCode(): Int {
        var result = isLikelyTvsFrame.hashCode()
        result = 31 * result + prefixHex.hashCode()
        result = 31 * result + dataIdHex.hashCode()
        result = 31 * result + (candidateLabel?.hashCode() ?: 0)
        result = 31 * result + rawAscii.hashCode()
        result = 31 * result + deobfuscatedAscii.hashCode()
        result = 31 * result + deobfuscatedBytes.contentHashCode()
        return result
    }
}

object FrameCodec {
    private val candidates = mapOf(
        (0x5A to 0x4E) to "Navigation control candidate (unverified)",
        (0x5B to 0x4F) to "Navigation text candidate (unverified)",
        (0x5B to 0x52) to "Rider name / text row candidate (unverified)",
        (0x5B to 0x4A) to "Status / heartbeat candidate (unverified)",
        (0x5A to 0xF1) to "Heartbeat candidate (unverified)",
    )

    fun describe(frame: ByteArray): FrameDescription {
        val prefixHex = if (frame.isNotEmpty()) hexByte(frame[0]) else "--"
        val dataIdHex = if (frame.size >= 2) hexByte(frame[1]) else "--"
        val isLikely = frame.size == TvsConstants.FRAME_SIZE &&
            (frame[0] == TvsConstants.FRAME_PREFIX_5A || frame[0] == TvsConstants.FRAME_PREFIX_5B)
        val label = if (frame.size >= 2) {
            candidates[(frame[0].toInt() and 0xFF) to (frame[1].toInt() and 0xFF)]
        } else {
            null
        }
        val deobfuscated = xorObfuscate(frame, TvsConstants.XOR_KEY)
        return FrameDescription(
            isLikelyTvsFrame = isLikely,
            prefixHex = prefixHex,
            dataIdHex = dataIdHex,
            candidateLabel = label,
            rawAscii = toPrintableAscii(frame),
            deobfuscatedAscii = toPrintableAscii(deobfuscated),
            deobfuscatedBytes = deobfuscated,
        )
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
     * Builds a provisional 20-byte SmartXonnect text frame:
     * [prefix] [dataId] [17-byte ASCII text] [0xFF], with bytes 2..18 XORed by 0xEB.
     * Use only after the frame layout has been confirmed for the 2026 Ronin Mid.
     */
    fun buildTextFrame(
        prefix: Byte,
        dataId: Byte,
        text: String,
        xorKey: Byte = TvsConstants.XOR_KEY,
    ): ByteArray {
        val plain = ByteArray(TvsConstants.FRAME_SIZE) { 0x20 }
        plain[0] = prefix
        plain[1] = dataId
        val ascii = text.uppercase(Locale.US).map { ch ->
            when {
                ch.code in 0x20..0x7E -> ch.code.toByte()
                else -> ' '.code.toByte()
            }
        }
        for (i in 0 until minOf(ascii.size, TvsConstants.FRAME_SIZE - 3)) {
            plain[2 + i] = ascii[i]
        }
        plain[TvsConstants.FRAME_SIZE - 1] = TvsConstants.FOOTER_FF
        return xorObfuscate(plain, xorKey)
    }

    fun toPrintableAscii(bytes: ByteArray): String = buildString(bytes.size) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append(if (v in 0x20..0x7E) v.toChar() else '.')
        }
    }

    fun hexByte(value: Byte): String =
        (value.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase()
}
