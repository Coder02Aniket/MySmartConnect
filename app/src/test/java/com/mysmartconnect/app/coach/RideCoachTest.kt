package com.mysmartconnect.app.coach

import com.mysmartconnect.app.BASE_MONO_MS
import com.mysmartconnect.app.BASE_WALL_MS
import com.mysmartconnect.app.telemetry
import com.mysmartconnect.app.testTrip
import com.mysmartconnect.app.tripSample
import com.mysmartconnect.app.trips.domain.TripAnalyzer
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.model.QualityFlag
import com.mysmartconnect.app.trips.model.TripRecord
import com.mysmartconnect.app.trips.model.TripSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideCoachTest {

    private fun wall(sec: Long) = BASE_WALL_MS + sec * 1000L
    private fun mono(sec: Long) = BASE_MONO_MS + sec * 1000L

    private data class Ride(val trip: TripRecord, val summary: TripSummary)

    /** 10 min constant 40 km/h cruise: already warming up quickly, calm RPM/throttle, one fuel drop. */
    private fun smoothRide(): Ride {
        val samples = (0..600).map { i ->
            val sec = i.toLong()
            tripSample(
                seq = i,
                wallMs = wall(sec),
                monoMs = mono(sec),
                telemetry = telemetry(
                    speed = 40,
                    rpm = 2500,
                    gear = 4,
                    fuel = if (i < 300) 20 else 10,
                    odo = 100.0 + i * 40.0 / 3600.0,
                    engineTemp = if (i < 60) 50 else 65,
                    intakeTemp = 30,
                    battery = 12.6,
                    throttle = 20,
                    avgMileage = 45,
                ),
            )
        }
        val trip = testTrip(
            startedAtMs = wall(0),
            lastMovingAtMs = wall(600),
            endedAtMs = wall(600),
            startOdoKm = 100.0,
            endOdoKm = 100.0 + 40.0 * 600.0 / 3600.0,
        )
        return Ride(trip, TripAnalyzer.analyze(trip, samples))
    }

    /** 10 min hot ride: long cold idle, high RPM/hard throttle for most of the moving time, 105 km/h peak. */
    private fun aggressiveRide(): Ride {
        val stoppedSec = 240
        val samples = (0..600).map { i ->
            val sec = i.toLong()
            val stopped = i < stoppedSec
            val speed = when {
                stopped -> 0
                i == 350 -> 105
                else -> 45
            }
            tripSample(
                seq = i,
                wallMs = wall(sec),
                monoMs = mono(sec),
                telemetry = telemetry(
                    speed = speed,
                    rpm = if (stopped) 1500 else 6500,
                    gear = if (stopped) 0 else 4,
                    fuel = if (i < 300) 20 else 12,
                    engineTemp = if (i < 300) 40 else 65,
                    intakeTemp = 32,
                    battery = 12.4,
                    throttle = if (stopped) 0 else 90,
                    avgMileage = 35,
                ),
            )
        }
        // Speed integral is ~4.523 km; matching odometer keeps the summary on the odometer basis.
        val trip = testTrip(
            startedAtMs = wall(0),
            lastMovingAtMs = wall(600),
            endedAtMs = wall(600),
            startOdoKm = 100.0,
            endOdoKm = 104.5229,
        )
        return Ride(trip, TripAnalyzer.analyze(trip, samples))
    }

    @Test
    fun smoothRideScoresWellWithGoodInsights() {
        val ride = smoothRide()
        val report = RideCoach.review(ride.trip, ride.summary)

        assertTrue("expected high score, was ${report.score}", report.score >= 85)
        assertEquals("Smooth", report.grade)
        assertFalse(report.lowConfidence)
        assertTrue(report.insights.isNotEmpty())
        assertTrue(report.insights.size <= 6)
        assertTrue(report.insights.none { it.tone == CoachTone.WARN || it.tone == CoachTone.ALERT })
        assertNotNull(report.focus)
        assertEquals("warmup", report.focus!!.id)
        assertEquals(CoachTone.GOOD, report.focus!!.tone)

        val ids = report.insights.map { it.id }
        assertTrue(ids.contains("warmup"))
        assertTrue(ids.contains("rpm"))
        assertTrue(ids.contains("throttle"))
        assertTrue(ids.contains("speed"))
        assertTrue(ids.contains("stops"))
        assertTrue(ids.contains("fuel"))

        val fuel = report.insights.first { it.id == "fuel" }
        assertEquals(CoachTone.INFO, fuel.tone)
        assertTrue(fuel.detail.contains("raw gauge step"))

        assertTrue(report.summaryLine.contains(TripFormat.formatDistance(ride.summary.distanceKm)))
        assertTrue(report.summaryLine.contains(TripFormat.formatDuration(ride.summary.durationMs)))
        assertTrue(report.summaryLine.contains("avg 40 km/h"))
        assertTrue(report.summaryLine.contains("max 40 km/h"))
        assertTrue(report.disclaimers.first().contains("not a safety rating"))
    }

    @Test
    fun aggressiveRideTriggersWarningsAndLowerScore() {
        val smooth = smoothRide()
        val smoothReport = RideCoach.review(smooth.trip, smooth.summary)
        val ride = aggressiveRide()
        val report = RideCoach.review(ride.trip, ride.summary)

        assertTrue("expected lower score than smooth", report.score < smoothReport.score)
        assertTrue(report.score in 0..100)
        assertFalse(report.lowConfidence)
        assertTrue(report.insights.size <= 6)
        assertTrue(report.insights.any { it.tone == CoachTone.WARN || it.tone == CoachTone.ALERT })
        assertTrue(report.focus != null)
        assertTrue(report.focus!!.tone == CoachTone.WARN || report.focus!!.tone == CoachTone.ALERT)
        assertTrue(report.insights.first().tone == CoachTone.WARN || report.insights.first().tone == CoachTone.ALERT)

        val ids = report.insights.map { it.id }
        assertTrue(ids.contains("warmup"))
        assertTrue(ids.contains("idle"))
        assertTrue(ids.contains("rpm"))
        assertTrue(ids.contains("throttle"))
        assertTrue(ids.contains("speed"))
        assertTrue(report.insights.first { it.id == "idle" }.tone == CoachTone.WARN)
        assertTrue(report.insights.first { it.id == "rpm" }.tone == CoachTone.WARN)
        assertTrue(report.insights.first { it.id == "throttle" }.tone == CoachTone.WARN)
        assertTrue(report.insights.first { it.id == "speed" }.tone == CoachTone.WARN)
    }

    @Test
    fun missingMetricsSetLowConfidenceWithoutCrashing() {
        val samples = (0..40).map { i ->
            tripSample(i, wall(i.toLong()), mono(i.toLong()), telemetry(speed = 30))
        }
        val trip = testTrip(wall(0), wall(40))
        val summary = TripAnalyzer.analyze(trip, samples)
        val report = RideCoach.review(trip, summary)

        assertTrue(report.lowConfidence)
        assertTrue(report.score in 0..100)
        assertTrue(report.insights.isNotEmpty())
        assertTrue(report.insights.size <= 6)
        assertTrue(report.insights.any { it.id == "data_quality" })
        val quality = report.insights.first { it.id == "data_quality" }
        assertTrue(quality.detail.contains("metrics available"))
        assertNotNull(report.focus)
        assertTrue(report.disclaimers.any { it.contains("less certain") })
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.MISSING_ENGINE_TEMP))
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.MISSING_BATTERY))
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.DISTANCE_SPEED_FALLBACK))

        // Even with flags cleared, missing metrics alone keep confidence low and never divide by zero.
        val stripped = summary.copy(
            qualityFlags = 0,
            warmupMs = null,
            rpmMax = null,
            rpmHighMs = 0L,
            throttleAvgPercent = null,
            throttleHighMs = 0L,
            maxSpeedKph = null,
            coverage = 1f,
        )
        val strippedReport = RideCoach.review(trip, stripped)
        assertTrue(strippedReport.lowConfidence)
        assertTrue(strippedReport.insights.any { it.id == "data_quality" })
        assertTrue(strippedReport.insights.first { it.id == "data_quality" }.detail.contains("only 1 of 6"))
        assertTrue(strippedReport.score in 0..100)

        val text = RideCoach.shareText(trip, summary, report)
        assertFalse(text.contains("NaN"))
        assertFalse(text.contains("Infinity"))
        assertTrue(text.contains("Generated offline by MySmartConnect · heuristic ride review, not a safety rating."))
    }

    @Test
    fun tinyZeroDurationTripIsHandledGracefully() {
        val trip = testTrip(wall(0), wall(0))
        val summary = TripAnalyzer.analyze(trip, emptyList())
        val report = RideCoach.review(trip, summary)

        assertEquals(0L, summary.durationMs)
        assertTrue(report.score in 0..100)
        assertTrue(report.lowConfidence)
        assertTrue(report.insights.isNotEmpty())
        assertTrue(report.insights.size <= 6)
        assertTrue(report.insights.any { it.id == "data_quality" })
        assertNotNull(report.focus)
        assertFalse(report.summaryLine.contains("NaN"))
        assertFalse(report.summaryLine.contains("Infinity"))

        val text = RideCoach.shareText(trip, summary, report)
        assertFalse(text.contains("NaN"))
        assertFalse(text.contains("Infinity"))
        assertTrue(text.contains("Score: ${report.score}/100"))
        assertTrue(text.contains("Generated offline by MySmartConnect · heuristic ride review, not a safety rating."))
    }

    @Test
    fun shareTextIncludesKeyStatsFocusInsightsAndFooter() {
        val ride = smoothRide()
        val report = RideCoach.review(ride.trip, ride.summary)
        val text = RideCoach.shareText(ride.trip, ride.summary, report)

        val expectedDateTime = TripFormat.formatDateTime(ride.trip.startedAtMs, ride.trip.startUtcOffsetMin)
        assertTrue(text.contains(expectedDateTime))
        assertTrue(text.contains(TripFormat.formatDistance(ride.summary.distanceKm)))
        assertTrue(text.contains(TripFormat.formatDuration(ride.summary.durationMs)))
        assertTrue(text.contains("avg ${TripFormat.formatSpeed(ride.summary.avgMovingKph!!)}"))
        assertTrue(text.contains("max ${TripFormat.formatSpeed(ride.summary.maxSpeedKph!!)}"))
        assertTrue(text.contains("Score: ${report.score}/100 (${report.grade})"))
        assertTrue(text.contains("Focus: ${report.focus!!.title}"))
        assertTrue(text.contains(report.headline))
        assertTrue(text.contains("Generated offline by MySmartConnect · heuristic ride review, not a safety rating."))

        val bullets = text.lines().count { it.startsWith("• ") }
        assertTrue(bullets <= 5)
        assertTrue(bullets >= 1)
    }

    @Test
    fun reviewIsDeterministicForSameInput() {
        val ride = aggressiveRide()
        val first = RideCoach.review(ride.trip, ride.summary)
        val second = RideCoach.review(ride.trip, ride.summary)
        assertEquals(first, second)
        assertEquals(first.insights.map { it.id }, second.insights.map { it.id })
        assertEquals(
            RideCoach.shareText(ride.trip, ride.summary, first),
            RideCoach.shareText(ride.trip, ride.summary, second),
        )
    }

    @Test
    fun speedToneEscalatesWithAlertAtVeryHighSpeed() {
        val ride = smoothRide()
        val fastSummary = ride.summary.copy(maxSpeedKph = 125)
        val report = RideCoach.review(ride.trip, fastSummary)
        val speed = report.insights.first { it.id == "speed" }

        assertEquals(CoachTone.ALERT, speed.tone)
        assertEquals("speed", report.focus?.id)
        assertTrue(speed.detail.contains("High-speed time"))
        assertFalse(speed.detail.contains("legal", ignoreCase = true))

        val brisk = RideCoach.review(ride.trip, ride.summary.copy(maxSpeedKph = 80))
        assertEquals(CoachTone.INFO, brisk.insights.first { it.id == "speed" }.tone)
    }
}
