package com.mysmartconnect.app.trips.domain

import com.mysmartconnect.protocol.RoninTelemetry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.roundToInt

/**
 * Compact, versioned binary encoding for one [RoninTelemetry] sample.
 *
 * Layout (big-endian):
 *   byte 0      version (currently 1)
 *   byte 1      flags (bit 0 = pre-roll)
 *   bytes 2..5  presence bitmask for the 19 numeric telemetry fields
 *   bytes 6..   present fields only, in fixed bit order with fixed widths
 *
 * Decoding is defensive: a corrupt or future-version row returns null instead of throwing,
 * so one bad sample can never crash a trip detail view.
 */
object SampleCodec {

    const val VERSION = 1
    const val FLAG_PREROLL = 0x01

    private const val FIELD_COUNT = 19
    private val ALL_MASK = (1 shl FIELD_COUNT) - 1

    fun encode(telemetry: RoninTelemetry, isPreRoll: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream(40)
        val data = DataOutputStream(out)
        data.writeByte(VERSION)
        data.writeByte(if (isPreRoll) FLAG_PREROLL else 0)

        var mask = 0
        telemetry.speedKph?.let { mask = mask or (1 shl 0) }
        telemetry.rpm?.let { mask = mask or (1 shl 1) }
        telemetry.gear?.let { mask = mask or (1 shl 2) }
        telemetry.fuelRaw?.let { mask = mask or (1 shl 3) }
        telemetry.odometerKm?.let { mask = mask or (1 shl 4) }
        telemetry.tripAKm?.let { mask = mask or (1 shl 5) }
        telemetry.tripBKm?.let { mask = mask or (1 shl 6) }
        telemetry.distanceToEmptyKm?.let { mask = mask or (1 shl 7) }
        telemetry.topSpeedKph?.let { mask = mask or (1 shl 8) }
        telemetry.avgMileageKmpl?.let { mask = mask or (1 shl 9) }
        telemetry.throttlePercent?.let { mask = mask or (1 shl 10) }
        telemetry.intakeTempC?.let { mask = mask or (1 shl 11) }
        telemetry.engineTempC?.let { mask = mask or (1 shl 12) }
        telemetry.batteryVoltage?.let { mask = mask or (1 shl 13) }
        telemetry.brightnessPercent?.let { mask = mask or (1 shl 14) }
        telemetry.rideModeCode?.let { mask = mask or (1 shl 15) }
        telemetry.firmwareVersion?.let { mask = mask or (1 shl 16) }
        telemetry.modelCode?.let { mask = mask or (1 shl 17) }
        telemetry.switchByte?.let { mask = mask or (1 shl 18) }

        data.writeInt(mask)
        if (mask and (1 shl 0) != 0) data.writeByte(clamp(telemetry.speedKph!!, 0, 255))
        if (mask and (1 shl 1) != 0) data.writeShort(clamp(telemetry.rpm!!, 0, 65535))
        if (mask and (1 shl 2) != 0) data.writeByte(clamp(telemetry.gear!!, 0, 255))
        if (mask and (1 shl 3) != 0) data.writeByte(clamp(telemetry.fuelRaw!!, 0, 255))
        if (mask and (1 shl 4) != 0) data.writeInt(tenths(telemetry.odometerKm!!).coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
        if (mask and (1 shl 5) != 0) data.writeShort(clamp(tenths(telemetry.tripAKm!!).toInt(), 0, 65535))
        if (mask and (1 shl 6) != 0) data.writeShort(clamp(tenths(telemetry.tripBKm!!).toInt(), 0, 65535))
        if (mask and (1 shl 7) != 0) data.writeShort(clamp(telemetry.distanceToEmptyKm!!, 0, 65535))
        if (mask and (1 shl 8) != 0) data.writeByte(clamp(telemetry.topSpeedKph!!, 0, 255))
        if (mask and (1 shl 9) != 0) data.writeByte(clamp(telemetry.avgMileageKmpl!!, 0, 255))
        if (mask and (1 shl 10) != 0) data.writeByte(clamp(telemetry.throttlePercent!!, 0, 255))
        if (mask and (1 shl 11) != 0) data.writeByte(clamp(telemetry.intakeTempC!!, -128, 127))
        if (mask and (1 shl 12) != 0) data.writeByte(clamp(telemetry.engineTempC!!, -128, 127))
        if (mask and (1 shl 13) != 0) data.writeByte(clamp((telemetry.batteryVoltage!! * 10.0).roundToInt(), 0, 255))
        if (mask and (1 shl 14) != 0) data.writeByte(clamp(telemetry.brightnessPercent!!, 0, 255))
        if (mask and (1 shl 15) != 0) data.writeByte(clamp(telemetry.rideModeCode!!, 0, 255))
        if (mask and (1 shl 16) != 0) data.writeByte(clamp(telemetry.firmwareVersion!!, 0, 255))
        if (mask and (1 shl 17) != 0) data.writeByte(clamp(telemetry.modelCode!!, 0, 255))
        if (mask and (1 shl 18) != 0) data.writeByte(telemetry.switchByte!! and 0xFF)
        data.flush()
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): DecodedSample? {
        if (bytes.size < 6) return null
        return try {
            val input = DataInputStream(ByteArrayInputStream(bytes))
            val version = input.readUnsignedByte()
            if (version != VERSION) return null
            val flags = input.readUnsignedByte()
            val mask = input.readInt()
            if (mask and ALL_MASK.inv() != 0) return null

            fun present(bit: Int) = (mask and (1 shl bit)) != 0

            val telemetry = RoninTelemetry(
                speedKph = if (present(0)) input.readUnsignedByte() else null,
                rpm = if (present(1)) input.readUnsignedShort() else null,
                gear = if (present(2)) input.readUnsignedByte() else null,
                fuelRaw = if (present(3)) input.readUnsignedByte() else null,
                odometerKm = if (present(4)) input.readInt().toLong().and(0xFFFFFFFFL).div(10.0) else null,
                tripAKm = if (present(5)) input.readUnsignedShort() / 10.0 else null,
                tripBKm = if (present(6)) input.readUnsignedShort() / 10.0 else null,
                distanceToEmptyKm = if (present(7)) input.readUnsignedShort() else null,
                topSpeedKph = if (present(8)) input.readUnsignedByte() else null,
                avgMileageKmpl = if (present(9)) input.readUnsignedByte() else null,
                throttlePercent = if (present(10)) input.readUnsignedByte() else null,
                intakeTempC = if (present(11)) input.readByte().toInt() else null,
                engineTempC = if (present(12)) input.readByte().toInt() else null,
                batteryVoltage = if (present(13)) input.readUnsignedByte() / 10.0 else null,
                brightnessPercent = if (present(14)) input.readUnsignedByte() else null,
                rideModeCode = if (present(15)) input.readUnsignedByte() else null,
                firmwareVersion = if (present(16)) input.readUnsignedByte() else null,
                modelCode = if (present(17)) input.readUnsignedByte() else null,
                switchByte = if (present(18)) input.readUnsignedByte() else null,
            )
            // Anything left over means the blob is malformed.
            if (input.available() != 0) return null
            DecodedSample(telemetry = telemetry, isPreRoll = (flags and FLAG_PREROLL) != 0)
        } catch (_: Throwable) {
            null
        }
    }

    data class DecodedSample(
        val telemetry: RoninTelemetry,
        val isPreRoll: Boolean,
    )

    private fun clamp(value: Int, min: Int, max: Int): Int = value.coerceIn(min, max)

    private fun tenths(km: Double): Long = (km * 10.0).roundToInt().toLong()
}
