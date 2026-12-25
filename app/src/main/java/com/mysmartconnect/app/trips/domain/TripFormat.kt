package com.mysmartconnect.app.trips.domain

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure formatting helpers shared by the Trips UI, parked-spot cards and tests.
 * Uses only java.text/java.util so it runs on the JVM without Android.
 */
object TripFormat {

    fun formatDuration(ms: Long): String {
        val totalSec = (abs(ms) / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return when {
            h > 0 -> String.format(Locale.US, "%dh %02dm", h, m)
            m > 0 -> String.format(Locale.US, "%dm %02ds", m, s)
            else -> "${s}s"
        }
    }

    fun formatDurationCompact(ms: Long): String {
        val totalSec = (abs(ms) / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            m > 0 -> "${m}m"
            else -> "${totalSec}s"
        }
    }

    fun formatDistance(km: Double): String {
        if (km < 1.0 && km > 0.0) {
            return "${(km * 1000.0).roundToInt()} m"
        }
        return String.format(Locale.US, "%.1f km", km)
    }

    fun formatDistancePrecise(km: Double): String = String.format(Locale.US, "%.2f km", km)

    fun formatSpeed(kph: Double): String = String.format(Locale.US, "%.0f km/h", kph)

    fun formatSpeed(kph: Int): String = "$kph km/h"

    fun formatDecimal(value: Double, digits: Int = 1): String =
        String.format(Locale.US, "%.${digits}f", value)

    fun formatTemp(c: Int): String = "$c °C"

    fun formatVoltage(v: Double): String = String.format(Locale.US, "%.1f V", v)

    fun formatAccuracy(meters: Double): String = "±${meters.roundToInt().coerceAtLeast(1)} m"

    fun formatFuelSteps(steps: Int): String = "$steps ${if (abs(steps) == 1) "step" else "steps"}"

    fun formatUtcOffset(min: Int): String {
        val sign = if (min < 0) "-" else "+"
        val absolute = abs(min)
        return String.format(Locale.US, "UTC%s%02d:%02d", sign, absolute / 60, absolute % 60)
    }

    private fun formatter(pattern: String, utcOffsetMin: Int): SimpleDateFormat {
        val fmt = SimpleDateFormat(pattern, Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt
    }

    private fun shifted(epochMs: Long, utcOffsetMin: Int): Date =
        Date(epochMs + utcOffsetMin * 60_000L)

    fun formatTimeOfDay(epochMs: Long, utcOffsetMin: Int): String =
        formatter("HH:mm", utcOffsetMin).format(shifted(epochMs, utcOffsetMin))

    fun formatTimeOfDaySeconds(epochMs: Long, utcOffsetMin: Int): String =
        formatter("HH:mm:ss", utcOffsetMin).format(shifted(epochMs, utcOffsetMin))

    fun formatDate(epochMs: Long, utcOffsetMin: Int): String =
        formatter("dd MMM yyyy", utcOffsetMin).format(shifted(epochMs, utcOffsetMin))

    fun formatShortDate(epochMs: Long, utcOffsetMin: Int): String =
        formatter("dd MMM", utcOffsetMin).format(shifted(epochMs, utcOffsetMin))

    fun formatDateTime(epochMs: Long, utcOffsetMin: Int): String =
        formatter("dd MMM yyyy, HH:mm", utcOffsetMin).format(shifted(epochMs, utcOffsetMin))

    fun formatShortDateTime(epochMs: Long, utcOffsetMin: Int): String =
        formatter("dd MMM, HH:mm", utcOffsetMin).format(shifted(epochMs, utcOffsetMin))

    fun formatClockTime(epochMs: Long, utcOffsetMin: Int): String =
        formatter("HH:mm:ss", utcOffsetMin).format(shifted(epochMs, utcOffsetMin))

    /** "just now", "2 min ago", "3 h ago", "2 d ago". */
    fun formatAge(ageMs: Long): String {
        val clamped = ageMs.coerceAtLeast(0L)
        val sec = clamped / 1000L
        return when {
            sec < 10 -> "just now"
            sec < 60 -> "${sec}s ago"
            sec < 3600 -> "${sec / 60} min ago"
            sec < 86_400 -> "${sec / 3600} h ${(sec % 3600) / 60} min ago"
            else -> "${sec / 86_400} d ago"
        }
    }

    fun formatCoordinate(lat: Double, lon: Double): String =
        String.format(Locale.US, "%.6f, %.6f", lat, lon)

    fun formatCoordinateShort(lat: Double, lon: Double): String =
        String.format(Locale.US, "%.5f, %.5f", lat, lon)

    fun geoUri(lat: Double, lon: Double): String =
        String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(MySmartConnect+Parked)", lat, lon, lat, lon)

    /** Local UTC offset in minutes for the given wall time (for new trip rows). */
    fun utcOffsetMinutesAt(epochMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Int =
        timeZone.getOffset(epochMs) / 60_000
}
