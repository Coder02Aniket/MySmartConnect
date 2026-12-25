package com.mysmartconnect.protocol

import java.util.Locale

/**
 * Hardware-verified 2026 TVS Ronin Mid (U368) protocol driver.
 * Verified against real Bluetooth HCI capture (`docs/RONIN_2026_PROTOCOL.md`).
 */
object Ronin2026Driver : ProtocolDriver {
    override val modelName: String = "2026 TVS Ronin Mid (U368)"
    override val isHardwareVerified: Boolean = true

    override fun decodeTelemetry(frame: ByteArray, current: RoninTelemetry): RoninTelemetry? {
        if (frame.size != TvsConstants.FRAME_SIZE) return null

        val prefix = frame[0].toInt() and 0xFF
        val did = frame[1].toInt() and 0xFF

        // Plain un-XORed cluster MAC announcement sent on connect:
        // 5B 42 00 00 00 00 00 00 <6-byte MAC> 00 00 00 00 00 FF
        if (prefix == 0x5B && did == TvsConstants.DID_RX_CLUSTER_MAC) {
            val mac = (8..13).joinToString(":") { idx ->
                (frame[idx].toInt() and 0xFF).toString(16).padStart(2, '0').uppercase(Locale.US)
            }
            return current.copy(clusterMac = mac)
        }

        if (prefix != 0x5A) return null

        val plain = FrameCodec.xorObfuscate(frame, TvsConstants.XOR_KEY)
        if (!FrameCodec.verifyChecksum(plain)) return null

        return when (did) {
            TvsConstants.DID_RX_SPEEDO_1 -> decode5A10(plain, current)
            TvsConstants.DID_RX_SPEEDO_2 -> decode5A11(plain, current)
            TvsConstants.DID_RX_ENGINE_BATT -> decode5A18(plain, current)
            TvsConstants.DID_RX_TRIPS_RANGE -> decode5A19(plain, current)
            TvsConstants.DID_RX_EXTRA -> current // 5A 12 acknowledged, no non-zero fields yet verified
            else -> null
        }
    }

    private fun decode5A10(p: ByteArray, current: RoninTelemetry): RoninTelemetry {
        val speed = p[2].u8()
        val odoTenths = (p[3].u8() shl 16) or (p[4].u8() shl 8) or p[5].u8()
        val fuel = p[6].u8()
        val topSpeed = p[9].u8()
        val throttle = p[10].u8() / 2
        val switchByte = p[11].u8()
        val avgMileage = p[13].u8()
        val rpm = (p[16].u8() shl 8) or p[17].u8()
        return current.copy(
            speedKph = speed,
            odometerKm = odoTenths / 10.0,
            fuelRaw = fuel,
            topSpeedKph = topSpeed,
            throttlePercent = throttle,
            switchByte = switchByte,
            avgMileageKmpl = avgMileage,
            rpm = rpm,
        )
    }

    private fun decode5A11(p: ByteArray, current: RoninTelemetry): RoninTelemetry {
        val gear = p[5].u8() and 0x0F
        val fwVersion = p[7].u8()
        val modelCode = p[9].u8()
        val modeAndBrightness = p[17].u8()
        val brightnessNibble = (modeAndBrightness ushr 4) and 0x0F
        val rideModeNibble = modeAndBrightness and 0x0F
        return current.copy(
            gear = gear,
            firmwareVersion = fwVersion,
            modelCode = modelCode,
            brightnessPercent = if (brightnessNibble in 1..10) brightnessNibble * 10 else current.brightnessPercent,
            rideModeCode = if (rideModeNibble <= 3) rideModeNibble else current.rideModeCode,
        )
    }

    private fun decode5A18(p: ByteArray, current: RoninTelemetry): RoninTelemetry {
        val intakeRaw = p[7].u8()
        val engineRaw = p[8].u8()
        val battTenths = p[11].u8()
        return current.copy(
            intakeTempC = if (intakeRaw > 0) intakeRaw - 40 else current.intakeTempC,
            engineTempC = if (engineRaw > 0) engineRaw - 40 else current.engineTempC,
            batteryVoltage = if (battTenths > 0) battTenths / 10.0 else current.batteryVoltage,
        )
    }

    private fun decode5A19(p: ByteArray, current: RoninTelemetry): RoninTelemetry {
        val tripATenths = (p[5].u8() shl 8) or p[6].u8()
        val tripBTenths = (p[8].u8() shl 8) or p[9].u8()
        val dteKm = (p[11].u8() shl 8) or p[12].u8()
        return current.copy(
            tripAKm = tripATenths / 10.0,
            tripBKm = tripBTenths / 10.0,
            distanceToEmptyKm = dteKm,
        )
    }

    private fun Byte.u8(): Int = toInt() and 0xFF
}

/**
 * TVS Ronin (U368) short-instruction maneuver codes (`5A 4E` byte 9).
 */
enum class RoninManeuver(val code: Int, val defaultText: String) {
    TURN_LEFT(0, "Turn Left"),
    SHARP_LEFT(1, "Sharp Left"),
    KEEP_LEFT(2, "Keep Left"),
    TURN_RIGHT(3, "Turn Right"),
    SHARP_RIGHT(4, "Sharp Right"),
    KEEP_RIGHT(5, "Keep Right"),
    GO_STRAIGHT(7, "Go Straight"),
    DESTINATION(8, "You Arrived"),
    SLIGHT_LEFT(15, "Slight Left"),
    SLIGHT_RIGHT(16, "Slight Right"),
    U_TURN(41, "U-Turn"),
    ROUNDABOUT(68, "Roundabout"),
}

/**
 * Hardware-verified outbound frame builders for the 2026 TVS Ronin Mid (U368).
 */
object RoninPacketBuilder {

    /**
     * `5B 52` Rider Name (up to 17 ASCII chars, no checksum, XOR 0xEB).
     * Sent 3x (400 ms apart) right after enabling notifications.
     */
    fun buildRiderName(name: String): ByteArray =
        FrameCodec.buildTextFrame(
            prefix = TvsConstants.FRAME_PREFIX_5B,
            dataId = TvsConstants.DID_TX_RIDER_NAME.toByte(),
            text = name,
            withChecksum = false,
            uppercase = true,
        )

    /**
     * `5B 4A` 2-second status/clock heartbeat (no checksum, XOR 0xEB).
     */
    fun buildStatusHeartbeat(
        signalLevel: Int,
        batteryPercent: Int,
        hour24: Int,
        minute: Int,
        second: Int,
        day: Int,
        month: Int,
        year: Int,
        overspeedLimitKph: Int = 80,
        missedCalls: Int = 0,
        missedSms: Int = 0,
        voiceAssistState: Int = 0,
    ): ByteArray {
        val plain = ByteArray(TvsConstants.FRAME_SIZE)
        plain[0] = TvsConstants.FRAME_PREFIX_5B
        plain[1] = TvsConstants.DID_TX_STATUS.toByte()

        val sig = signalLevel.coerceIn(0, 4)
        val batt = batteryPercentToU368Level(batteryPercent)
        plain[2] = ((sig shl 4) or batt).toByte()
        plain[3] = overspeedLimitKph.coerceIn(0, 255).toByte()
        plain[4] = 0x00
        plain[5] = 0x00 // SMS auto-reply sent flag
        plain[6] = hour24.coerceIn(0, 23).toByte()
        plain[7] = minute.coerceIn(0, 59).toByte()
        plain[8] = second.coerceIn(0, 59).toByte()
        // Verified on capture: 0x10 for 24h AM (hour < 12), 0x11 for 24h PM (hour >= 12)
        plain[9] = if (hour24 >= 12) 0x11.toByte() else 0x10.toByte()
        plain[10] = missedCalls.coerceIn(0, 255).toByte()
        plain[11] = 0x00
        plain[12] = day.coerceIn(1, 31).toByte()
        plain[13] = month.coerceIn(1, 12).toByte()
        plain[14] = (year % 100).coerceIn(0, 99).toByte()
        plain[15] = missedSms.coerceIn(0, 255).toByte()
        plain[16] = voiceAssistState.coerceIn(0, 255).toByte()
        plain[17] = 0x00 // crash flag
        plain[18] = 0x00
        plain[19] = TvsConstants.FOOTER_FF
        return FrameCodec.encodeFrame(plain, withChecksum = false)
    }

    /**
     * `5A 4E` Navigation control frame (**WITH checksum**, XOR 0xEB).
     */
    fun buildNavControl(
        distanceToTurnMeters: Int,
        etaMinutes: Int,
        remainingDistanceMeters: Int,
        maneuverCode: Int,
        lines: Int = 1,
        active: Boolean = true,
        stage: Int = 0,
    ): ByteArray {
        val plain = ByteArray(TvsConstants.FRAME_SIZE)
        plain[0] = TvsConstants.FRAME_PREFIX_5A
        plain[1] = TvsConstants.DID_TX_NAV_CONTROL.toByte()

        val dist = distanceToTurnMeters.coerceIn(0, 0xFFFF)
        plain[2] = ((dist ushr 8) and 0xFF).toByte()
        plain[3] = (dist and 0xFF).toByte()

        val eta = etaMinutes.coerceIn(0, 0xFFFF)
        plain[4] = ((eta ushr 8) and 0xFF).toByte()
        plain[5] = (eta and 0xFF).toByte()

        val rem = (if (remainingDistanceMeters > 0) remainingDistanceMeters else dist).coerceIn(0, 0xFFFFFF)
        plain[6] = ((rem ushr 16) and 0xFF).toByte()
        plain[7] = ((rem ushr 8) and 0xFF).toByte()
        plain[8] = (rem and 0xFF).toByte()

        plain[9] = (maneuverCode and 0xFF).toByte()
        plain[10] = lines.coerceIn(1, 2).toByte()
        plain[11] = if (active) 0x01 else 0x00
        plain[12] = 0x00
        plain[13] = 0x00
        plain[14] = (stage and 0xFF).toByte()
        plain[15] = 0x00
        plain[16] = 0x00
        plain[17] = 0x00
        return FrameCodec.encodeFrame(plain, withChecksum = true)
    }

    /**
     * `5B 4F` Navigation instruction text (**WITH checksum**, max 16 ASCII chars, XOR 0xEB).
     */
    fun buildNavText(text: String): ByteArray =
        FrameCodec.buildTextFrame(
            prefix = TvsConstants.FRAME_PREFIX_5B,
            dataId = TvsConstants.DID_TX_NAV_TEXT.toByte(),
            text = text,
            withChecksum = true,
            uppercase = false,
        )

    /**
     * `5B 43` Incoming call alert (up to 17 ASCII chars, no checksum, XOR 0xEB).
     */
    fun buildCallerAlert(callerNameOrNumber: String): ByteArray =
        FrameCodec.buildTextFrame(
            prefix = TvsConstants.FRAME_PREFIX_5B,
            dataId = TvsConstants.DID_TX_CALLER.toByte(),
            text = callerNameOrNumber.removePrefix("+91").trim(),
            withChecksum = false,
            uppercase = false,
        )

    /**
     * `5B 4C` Custom LCD banner / toast (up to 17 ASCII chars, no checksum, XOR 0xEB).
     */
    fun buildCustomBanner(text: String): ByteArray =
        FrameCodec.buildTextFrame(
            prefix = TvsConstants.FRAME_PREFIX_5B,
            dataId = TvsConstants.DID_TX_CUSTOM_TEXT.toByte(),
            text = text,
            withChecksum = false,
            uppercase = false,
        )

    /**
     * `5B 5C` Current location / locality (up to 17 ASCII chars, no checksum, XOR 0xEB).
     */
    fun buildLocation(placeName: String): ByteArray =
        FrameCodec.buildTextFrame(
            prefix = TvsConstants.FRAME_PREFIX_5B,
            dataId = TvsConstants.DID_TX_LOCATION.toByte(),
            text = placeName,
            withChecksum = false,
            uppercase = false,
        )

    /**
     * `5A F1` Cluster backlight brightness control (level 1..10 => 10%..100%, no checksum, XOR 0xEB).
     * Hardware-verified: sending level=6 changed cluster `5A 11[17]` from `0x51` (50%) to `0x61` (60%).
     */
    fun buildBrightness(level1to10: Int): ByteArray {
        val plain = ByteArray(TvsConstants.FRAME_SIZE)
        plain[0] = TvsConstants.FRAME_PREFIX_5A
        plain[1] = TvsConstants.DID_TX_VEHICLE_CTRL.toByte()
        plain[2] = level1to10.coerceIn(1, 10).toByte()
        plain[13] = 0x01
        plain[19] = TvsConstants.FOOTER_FF
        return FrameCodec.encodeFrame(plain, withChecksum = false)
    }

    /**
     * Plain (un-XORed) disconnect command observed in U368 legacy stack.
     */
    fun buildDisconnect(): ByteArray = byteArrayOf(
        0x5B, 0x4A, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x10, 0x11, 0x12, 0xFF.toByte(),
    )

    fun batteryPercentToU368Level(percent: Int): Int = when {
        percent <= 20 -> 0
        percent <= 40 -> 1
        percent <= 60 -> 2
        percent <= 80 -> 3
        else -> 4
    }
}
