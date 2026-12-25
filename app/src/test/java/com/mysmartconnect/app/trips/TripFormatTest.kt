package com.mysmartconnect.app.trips

import com.mysmartconnect.app.trips.domain.TripFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TripFormatTest {

    @Test
    fun formatsDurations() {
        assertEquals("0s", TripFormat.formatDuration(0))
        assertEquals("45s", TripFormat.formatDuration(45_000))
        assertEquals("12m 34s", TripFormat.formatDuration(12 * 60_000L + 34_000L))
        assertEquals("1h 05m", TripFormat.formatDuration(65 * 60_000L))
        assertEquals("1h 30m", TripFormat.formatDurationCompact(90 * 60_000L))
        assertEquals("5s", TripFormat.formatDurationCompact(5_000))
    }

    @Test
    fun formatsDistancesAndSpeeds() {
        assertEquals("12.3 km", TripFormat.formatDistance(12.34))
        assertEquals("850 m", TripFormat.formatDistance(0.85))
        assertEquals("42 km/h", TripFormat.formatSpeed(42.4))
        assertEquals("13.7 V", TripFormat.formatVoltage(13.74))
        assertEquals("±15 m", TripFormat.formatAccuracy(14.6))
        assertEquals("3 steps", TripFormat.formatFuelSteps(3))
        assertEquals("1 step", TripFormat.formatFuelSteps(1))
    }

    @Test
    fun formatsTimeWithStoredUtcOffset() {
        // 2023-11-14T22:13:20Z
        val utcMs = 1_700_000_000_000L
        assertEquals("22:13", TripFormat.formatTimeOfDay(utcMs, 0))
        assertEquals("03:43", TripFormat.formatTimeOfDay(utcMs, 330)) // +05:30
        assertEquals("14 Nov 2023", TripFormat.formatDate(utcMs, 0))
        assertEquals("UTC+05:30", TripFormat.formatUtcOffset(330))
        assertEquals("UTC-04:00", TripFormat.formatUtcOffset(-240))
    }

    @Test
    fun formatsAgeAndCoordinates() {
        assertEquals("just now", TripFormat.formatAge(3_000))
        assertEquals("45s ago", TripFormat.formatAge(45_000))
        assertEquals("2 min ago", TripFormat.formatAge(125_000))
        assertEquals("1 h 5 min ago", TripFormat.formatAge(3_900_000))
        assertEquals("2 d ago", TripFormat.formatAge(2 * 86_400_000L))
        val coord = TripFormat.formatCoordinate(12.971599, 77.594566)
        assertEquals("12.971599, 77.594566", coord)
        val uri = TripFormat.geoUri(12.971599, 77.594566)
        assertTrue(uri.startsWith("geo:12.971599,77.594566?q="))
    }
}
