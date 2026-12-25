package com.mysmartconnect.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Byte-exact protocol tests verified against real 2026 TVS Ronin Mid (U368) wire captures.
 */
class RoninDriverTest {

    private fun hex(s: String): ByteArray =
        s.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun decode5A10_realCapturedFrame() {
        val wire = hex("5a 10 eb eb fb f3 ed eb c5 b5 eb eb eb c5 eb eb eb eb 46 ff")
        val t = Ronin2026Driver.decodeTelemetry(wire, RoninTelemetry())
        assertNotNull(t)
        assertEquals(0, t!!.speedKph)
        assertEquals(412.0, t.odometerKm!!, 0.001)
        assertEquals(6, t.fuelRaw)
        assertEquals(94, t.topSpeedKph)
        assertEquals(46, t.avgMileageKmpl)
        assertEquals(0, t.rpm)
        assertEquals(0, t.switchByte)
    }

    @Test
    fun decode5A11_beforeAndAfterBrightnessChange() {
        val before = hex("5a 11 eb ab eb eb ea f3 eb 2f cb eb eb fa e8 fb eb ba 09 ff")
        val after = hex("5a 11 eb ab eb eb ea f3 eb 2f cb eb eb fa e8 fb eb 8a 39 ff")

        val t1 = Ronin2026Driver.decodeTelemetry(before, RoninTelemetry())!!
        assertEquals(0, t1.gear)
        assertEquals("N", t1.gearLabel)
        assertEquals(24, t1.firmwareVersion)
        assertEquals(0xC4, t1.modelCode)
        assertEquals(50, t1.brightnessPercent)
        assertEquals(1, t1.rideModeCode)

        val t2 = Ronin2026Driver.decodeTelemetry(after, t1)!!
        assertEquals(60, t2.brightnessPercent)
        assertEquals(1, t2.rideModeCode)
    }

    @Test
    fun decode5A18_engineTempAndBatteryVoltage() {
        val wire = hex("5a 18 eb eb eb eb eb ae a6 e8 6b 94 eb eb eb eb eb eb 12 ff")
        val t = Ronin2026Driver.decodeTelemetry(wire, RoninTelemetry())!!
        assertEquals(29, t.intakeTempC)
        assertEquals(37, t.engineTempC)
        assertEquals(12.7, t.batteryVoltage!!, 0.001)
    }

    @Test
    fun decode5A19_tripsAndDistanceToEmpty() {
        val wire = hex("5a 19 eb eb eb fb f2 eb fb ca eb ea c8 c8 c8 eb eb eb 23 ff")
        val t = Ronin2026Driver.decodeTelemetry(wire, RoninTelemetry())!!
        assertEquals(412.1, t.tripAKm!!, 0.001)
        assertEquals(412.9, t.tripBKm!!, 0.001)
        assertEquals(291, t.distanceToEmptyKm)
    }

    @Test
    fun decode5B42_plainClusterMacFrame() {
        val wire = hex("5b 42 00 00 00 00 00 00 11 22 33 44 55 66 00 00 00 00 00 ff")
        val t = Ronin2026Driver.decodeTelemetry(wire, RoninTelemetry())!!
        assertEquals("11:22:33:44:55:66", t.clusterMac)
    }

    @Test
    fun decode_rejectsCorruptedChecksum() {
        val bad = hex("5a 10 eb eb fb f3 ed eb c5 b5 eb eb eb c5 eb eb eb eb 47 ff")
        assertNull(Ronin2026Driver.decodeTelemetry(bad, RoninTelemetry()))
    }

    @Test
    fun buildNavControl_matchesCapturedWireBytesExactly() {
        val expected = hex("5a 4e eb d9 eb 33 e9 20 d3 eb ea ea eb eb eb eb eb eb ad ff")
        val built = RoninPacketBuilder.buildNavControl(
            distanceToTurnMeters = 50,
            etaMinutes = 216,
            remainingDistanceMeters = 183096,
            maneuverCode = RoninManeuver.TURN_LEFT.code,
            lines = 1,
            active = true,
            stage = 0,
        )
        assertArrayEquals(expected, built)
        assertTrue(FrameCodec.describe(built).checksumValid == true)
    }

    @Test
    fun buildNavText_matchesCapturedWireBytesExactly() {
        val expected = hex("5b 4f bf 9e 99 85 cb a7 8e 8d 9f eb eb eb eb eb eb eb ea ff")
        val built = RoninPacketBuilder.buildNavText("Turn Left")
        assertArrayEquals(expected, built)
        assertTrue(FrameCodec.describe(built).checksumValid == true)
    }

    @Test
    fun buildStatusHeartbeat_matchesCapturedWireBytesExactly() {
        val expected = hex("5b 4a d8 bb eb eb e2 f6 fa fb eb eb f2 e7 f1 eb eb eb eb ff")
        // 09:29:17 on 2026-12-25, signal=3, batt=3 (61..80%), overspeed=80, missedCalls=0
        val built = RoninPacketBuilder.buildStatusHeartbeat(
            signalLevel = 3,
            batteryPercent = 75,
            hour24 = 9,
            minute = 29,
            second = 17,
            day = 25,
            month = 12,
            year = 2026,
            overspeedLimitKph = 80,
            missedCalls = 0,
        )
        assertArrayEquals(expected, built)
    }

    @Test
    fun buildCallerAlert_matchesCapturedWireBytesExactly() {
        val expected = hex("5b 43 a3 84 86 8e eb eb eb eb eb eb eb eb eb eb eb eb eb ff")
        val built = RoninPacketBuilder.buildCallerAlert("Home")
        assertArrayEquals(expected, built)
    }

    @Test
    fun buildCustomBanner_matchesCapturedWireBytesExactly() {
        val expected = hex("5b 4c a9 b9 a2 ac a3 bf a5 ae b8 b8 cb dd db ce eb eb eb ff")
        val built = RoninPacketBuilder.buildCustomBanner("BRIGHTNESS 60%")
        assertArrayEquals(expected, built)
    }

    @Test
    fun buildBrightness_matchesCapturedWireBytesExactly() {
        val expected = hex("5a f1 ed eb eb eb eb eb eb eb eb eb eb ea eb eb eb eb eb ff")
        val built = RoninPacketBuilder.buildBrightness(6)
        assertArrayEquals(expected, built)
    }
}
