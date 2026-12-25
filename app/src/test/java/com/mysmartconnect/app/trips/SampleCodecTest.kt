package com.mysmartconnect.app.trips

import com.mysmartconnect.app.telemetry
import com.mysmartconnect.app.trips.domain.SampleCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleCodecTest {

    @Test
    fun roundTripsAllFields() {
        val original = telemetry(
            speed = 67,
            rpm = 4230,
            gear = 4,
            fuel = 5,
            odo = 12345.6,
            tripA = 45.2,
            tripB = 120.9,
            dte = 240,
            topSpeed = 98,
            avgMileage = 41,
            throttle = 33,
            intakeTemp = 34,
            engineTemp = 87,
            battery = 13.7,
            brightness = 80,
            rideMode = 2,
            firmware = 5,
            model = 66,
            switchByte = 0xA5,
        )
        val bytes = SampleCodec.encode(original, isPreRoll = true)
        val decoded = SampleCodec.decode(bytes)
        assertNotNull(decoded)
        assertEquals(original.copy(clusterMac = null), decoded!!.telemetry)
        assertTrue(decoded.isPreRoll)
    }

    @Test
    fun roundTripsSparseNulls() {
        val original = telemetry(speed = 0, engineTemp = -12, battery = 11.9)
        val decoded = SampleCodec.decode(SampleCodec.encode(original))
        assertNotNull(decoded)
        assertEquals(original, decoded!!.telemetry)
        assertFalse(decoded.isPreRoll)
        assertNull(decoded.telemetry.rpm)
        assertNull(decoded.telemetry.gear)
    }

    @Test
    fun clampsOutOfRangeValues() {
        val original = telemetry(speed = 999, rpm = -5, gear = 300, fuel = 400, engineTemp = 500, battery = 99.0, switchByte = 0x1FF)
        val decoded = SampleCodec.decode(SampleCodec.encode(original))!!.telemetry
        assertEquals(255, decoded.speedKph)
        assertEquals(0, decoded.rpm)
        assertEquals(255, decoded.gear)
        assertEquals(255, decoded.fuelRaw)
        assertEquals(127, decoded.engineTempC)
        assertEquals(25.5, decoded.batteryVoltage!!, 1e-9)
        assertEquals(0xFF, decoded.switchByte)
    }

    @Test
    fun rejectsWrongVersionTruncationAndTrailingBytes() {
        val good = SampleCodec.encode(telemetry(speed = 20, rpm = 2000))
        assertNull(SampleCodec.decode(ByteArray(0)))
        assertNull(SampleCodec.decode(good.copyOf(3)))

        val wrongVersion = good.copyOf()
        wrongVersion[0] = 2
        assertNull(SampleCodec.decode(wrongVersion))

        assertNull(SampleCodec.decode(good.copyOf(good.size - 1)))
        assertNull(SampleCodec.decode(good + byteArrayOf(0)))
    }
}
