package com.mysmartconnect.protocol

/**
 * Live telemetry decoded from inbound cluster frames.
 * Fields stay null until real, hardware-verified decoders are added for the 2026 Ronin Mid.
 */
data class RoninTelemetry(
    val speedKph: Int? = null,
    val rpm: Int? = null,
    val gear: Int? = null,
    val fuelBars: Int? = null,
    val engineTempC: Int? = null,
    val batteryVoltage: Double? = null,
    val odometerKm: Int? = null,
    val absMode: String? = null,
)

/**
 * Driver abstraction so model-specific protocol logic can be filled in
 * once `docs/RONIN_2026_PROTOCOL.md` is captured.
 */
interface ProtocolDriver {
    val modelName: String
    val isHardwareVerified: Boolean

    /** Returns updated telemetry if [frame] matches a known inbound layout, otherwise null. */
    fun decodeTelemetry(frame: ByteArray, current: RoninTelemetry): RoninTelemetry?
}

object RoninDriverPlaceholder : ProtocolDriver {
    override val modelName: String = "2026 TVS Ronin Mid (capture pending)"
    override val isHardwareVerified: Boolean = false

    override fun decodeTelemetry(frame: ByteArray, current: RoninTelemetry): RoninTelemetry? {
        // Deliberately returns null until the frame layouts are verified on hardware.
        return null
    }
}
