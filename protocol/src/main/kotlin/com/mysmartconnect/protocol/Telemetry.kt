package com.mysmartconnect.protocol

/**
 * Live telemetry decoded from inbound 2026 TVS Ronin Mid cluster frames.
 */
data class RoninTelemetry(
    val speedKph: Int? = null,
    val rpm: Int? = null,
    val gear: Int? = null,
    val fuelRaw: Int? = null,
    val odometerKm: Double? = null,
    val tripAKm: Double? = null,
    val tripBKm: Double? = null,
    val distanceToEmptyKm: Int? = null,
    val topSpeedKph: Int? = null,
    val avgMileageKmpl: Int? = null,
    val throttlePercent: Int? = null,
    val intakeTempC: Int? = null,
    val engineTempC: Int? = null,
    val batteryVoltage: Double? = null,
    val brightnessPercent: Int? = null,
    val rideModeCode: Int? = null,
    val firmwareVersion: Int? = null,
    val modelCode: Int? = null,
    val switchByte: Int? = null,
    val clusterMac: String? = null,
) {
    /** Formatted gear string: N for 0, or 1..5. */
    val gearLabel: String?
        get() = when (gear) {
            null -> null
            0 -> "N"
            else -> gear.toString()
        }
}

interface ProtocolDriver {
    val modelName: String
    val isHardwareVerified: Boolean

    /** Returns updated telemetry if [frame] matches a known inbound layout, otherwise null. */
    fun decodeTelemetry(frame: ByteArray, current: RoninTelemetry): RoninTelemetry?
}

object RoninDriverPlaceholder : ProtocolDriver {
    override val modelName: String = "2026 TVS Ronin Mid (capture pending)"
    override val isHardwareVerified: Boolean = false

    override fun decodeTelemetry(frame: ByteArray, current: RoninTelemetry): RoninTelemetry? = null
}
