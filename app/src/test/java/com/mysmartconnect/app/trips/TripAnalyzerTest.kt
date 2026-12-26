package com.mysmartconnect.app.trips

import com.mysmartconnect.app.BASE_MONO_MS
import com.mysmartconnect.app.BASE_WALL_MS
import com.mysmartconnect.app.telemetry
import com.mysmartconnect.app.testTrip
import com.mysmartconnect.app.tripSample
import com.mysmartconnect.app.trips.domain.AnalyticsConfig
import com.mysmartconnect.app.trips.domain.TripAnalyzer
import com.mysmartconnect.app.trips.model.DistanceBasis
import com.mysmartconnect.app.trips.model.QualityFlag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripAnalyzerTest {

    private fun wall(sec: Long) = BASE_WALL_MS + sec * 1000L
    private fun mono(sec: Long) = BASE_MONO_MS + sec * 1000L

    /** 14 s of samples: 4 s moving, 4 s stopped, 5 s telemetry gap, 1 s moving. */
    private fun mainScenario(): Pair<com.mysmartconnect.app.trips.model.TripRecord, List<com.mysmartconnect.app.trips.model.TripSample>> {
        val t = listOf(
            tripSample(0, wall(-10), mono(-10), telemetry(engineTemp = 40, speed = 0), isPreRoll = true),
            tripSample(1, wall(0), mono(0), telemetry(speed = 20, rpm = 2000, gear = 3, fuel = 10, odo = 100.0, throttle = 20, engineTemp = 45, intakeTemp = 30, battery = 12.3, avgMileage = 40)),
            tripSample(2, wall(1), mono(1), telemetry(speed = 20, rpm = 2000, gear = 3, fuel = 10, odo = 100.0, throttle = 30, engineTemp = 48, intakeTemp = 31, battery = 12.2, avgMileage = 41)),
            tripSample(3, wall(2), mono(2), telemetry(speed = 20, rpm = 3000, gear = 3, fuel = 10, odo = 100.0, throttle = 30, engineTemp = 52, intakeTemp = 32, battery = 12.1, avgMileage = 42)),
            tripSample(4, wall(3), mono(3), telemetry(speed = 20, rpm = 3000, gear = 3, fuel = 10, odo = 100.0, throttle = 30, engineTemp = 55, intakeTemp = 33, battery = 12.0, avgMileage = 42)),
            tripSample(5, wall(4), mono(4), telemetry(speed = 0, rpm = 0, gear = 0, fuel = 10, odo = 100.0, throttle = 0, engineTemp = 60, intakeTemp = 34, battery = 11.8, avgMileage = 42)),
            tripSample(6, wall(5), mono(5), telemetry(speed = 0, rpm = 1500, gear = 0, fuel = 10, odo = 100.0, throttle = 0, engineTemp = 62, intakeTemp = 35, battery = 11.7, avgMileage = 42)),
            tripSample(7, wall(6), mono(6), telemetry(speed = 0, rpm = 1500, gear = 0, fuel = 10, odo = 100.0, throttle = 0, engineTemp = 64, intakeTemp = 36, battery = 12.05, avgMileage = 42)),
            tripSample(8, wall(7), mono(7), telemetry(speed = 0, rpm = 0, gear = 0, fuel = 10, odo = 100.0, throttle = 0, engineTemp = 63, intakeTemp = 35, battery = 11.8, avgMileage = 42)),
            tripSample(9, wall(12), mono(12), telemetry(speed = 30, rpm = 5200, gear = 4, fuel = 8, odo = 100.1, throttle = 90, engineTemp = 70, intakeTemp = 37, battery = 12.1, avgMileage = 42, topSpeed = 30)),
            tripSample(10, wall(13), mono(13), telemetry(speed = 30, rpm = 5200, gear = 4, fuel = 7, odo = 100.1, throttle = 90, engineTemp = 72, intakeTemp = 38, battery = 11.9, avgMileage = 43, topSpeed = 30)),
        )
        val trip = testTrip(
            startedAtMs = wall(0),
            lastMovingAtMs = wall(13),
            endedAtMs = wall(13),
            startOdoKm = 100.0,
            endOdoKm = 100.1,
        )
        return trip to t
    }

    @Test
    fun computesTimeTotalsStopsAndHistograms() {
        val (trip, samples) = mainScenario()
        val summary = TripAnalyzer.analyze(trip, samples, AnalyticsConfig())

        assertEquals(13_000L, summary.durationMs)
        assertEquals(4_000L, summary.movingMs) // 0-1,1-2,2-3, 12-13
        assertEquals(4_000L, summary.stoppedMs) // 3-4, 4-5, 5-6, 6-7 (interval attributed to later sample)
        assertEquals(5_000L, summary.gapMs) // 7-12
        assertEquals(0L, summary.unknownSpeedMs)
        assertEquals(2_000L, summary.idleMs) // 4-5 and 5-6 (later sample rpm > 0), not 6-7

        assertEquals(1, summary.stopCount)
        assertEquals(4_000L, summary.longestStopMs)
        assertEquals(8f / 13f, summary.coverage, 0.002f) // 4 s moving + 4 s stopped over 13 s

        // Odometer basis wins: 0.1 km delta, small speed integral
        assertEquals(DistanceBasis.ODOMETER, summary.distanceBasis)
        assertEquals(0.1, summary.distanceKm, 1e-9)
        assertEquals(100.0 / 3600.0, summary.speedIntegralKm, 1e-9)
        assertEquals(0.1, summary.odoDeltaKm!!, 1e-9)
        assertEquals(0.1 / (4_000.0 / 3_600_000.0), summary.avgMovingKph!!, 1e-6)
        assertEquals(0.1 / (13_000.0 / 3_600_000.0), summary.avgOverallKph!!, 1e-6)

        assertEquals(30, summary.maxSpeedKph)
        assertEquals(30, summary.clusterTopSpeedKph)

        // Warm-up measured from the pre-roll sample at t=-10 s (40 C) to t=4 s (60 C)
        assertEquals(14_000L, summary.warmupMs)
        assertEquals(45, summary.engineTempStartC)
        assertEquals(72, summary.engineTempEndC)
        assertEquals(45, summary.engineTempMinC)
        assertEquals(72, summary.engineTempMaxC)
        assertEquals(30, summary.intakeTempStartC)
        assertEquals(38, summary.intakeTempEndC)

        assertEquals(12.3, summary.batteryStartV!!, 1e-9)
        assertEquals(11.9, summary.batteryEndV!!, 1e-9)
        assertEquals(11.7, summary.batteryMinV!!, 1e-9)
        assertEquals(12.3, summary.batteryMaxV!!, 1e-9)
        assertEquals(4_000L, summary.batteryLowMs) // intervals whose later sample is < 12.0 V

        // Fuel gauge steps: 10 -> 7
        assertEquals(10, summary.fuelStartRaw)
        assertEquals(7, summary.fuelEndRaw)
        assertEquals(3, summary.fuelRawDelta)
        assertEquals(0.1 / 3.0, summary.kmPerRawStep!!, 1e-9)
        assertEquals(43, summary.clusterAvgMileageKmpl)
        assertFalse(QualityFlag.has(summary.qualityFlags, QualityFlag.FUEL_NO_DROP))

        // Gear: 3 -> 3 s, 0 -> 4 s, 4 -> 1 s over 8 attributed seconds
        assertEquals(3_000L, summary.gear.gearTimeMs[3])
        assertEquals(4_000L, summary.gear.gearTimeMs[0])
        assertEquals(1_000L, summary.gear.gearTimeMs[4])
        assertEquals(8_000L, summary.gear.totalKnownMs)
        assertEquals(50f, summary.gear.neutralPercent, 0.01f)
        assertEquals(37.5f, summary.gear.percentFor(3), 0.01f)
        // The gear chart must list every gear, including gears never used on this ride.
        assertEquals(listOf("N", "1", "2", "3", "4", "5"), summary.gear.bins.map { it.label })
        assertEquals(0L, summary.gear.bins[1].timeMs)
        assertEquals(0L, summary.gear.bins[2].timeMs)
        assertEquals(0L, summary.gear.bins[5].timeMs)
        assertEquals(0f, summary.gear.percentFor(1), 0.001f)

        // RPM: bins are time-weighted; 5200 RPM is the max and only 1 s above 5000
        assertEquals(5200, summary.rpmMax)
        assertEquals(1_000L, summary.rpmHighMs)
        assertEquals(21, summary.rpmBins.size)
        assertEquals(1_000L, summary.rpmBins.first { it.label == "2k-2.5k" }.timeMs)
        assertEquals(2_000L, summary.rpmBins.first { it.label == "1.5k-2k" }.timeMs)
        assertEquals(0L, summary.rpmBins.last().timeMs) // 10k+ overflow bin unused at 5200 RPM
        assertEquals(1_000L, summary.rpmBins.first { it.label == "5k-5.5k" }.timeMs)

        // Throttle over 8 attributed intervals: 3 x 30% + 4 x 0% + 1 x 90%
        assertEquals(22.5, summary.throttleAvgPercent!!, 1e-6)
        assertEquals(1_000L, summary.throttleHighMs)
        assertEquals(10, summary.throttleBins.size)
        assertEquals(3_000L, summary.throttleBins[3].timeMs) // 30-39%
        assertEquals(4_000L, summary.throttleBins[0].timeMs) // 0-9%
        assertEquals(1_000L, summary.throttleBins[9].timeMs) // 90-100%

        assertEquals(10, summary.sampleCount)
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.TELEMETRY_GAPS))
        assertFalse(QualityFlag.has(summary.qualityFlags, QualityFlag.DISTANCE_SPEED_FALLBACK))
        assertEquals(TripAnalyzer.ANALYZER_VERSION, summary.analyzerVersion)
    }

    @Test
    fun usesSpeedIntegralWhenOdometerUnavailableAndFlagsIt() {
        val samples = listOf(
            tripSample(0, wall(0), mono(0), telemetry(speed = 10)),
            tripSample(1, wall(1), mono(1), telemetry(speed = 10)),
            tripSample(2, wall(2), mono(2), telemetry(speed = 20)),
        )
        val summary = TripAnalyzer.analyze(testTrip(wall(0), wall(2)), samples)
        assertEquals(DistanceBasis.SPEED_INTEGRAL, summary.distanceBasis)
        assertEquals(25.0 / 3600.0, summary.distanceKm, 1e-9)
        assertNull(summary.odoDeltaKm)
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.DISTANCE_SPEED_FALLBACK))
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.MISSING_ENGINE_TEMP))
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.MISSING_BATTERY))
    }

    @Test
    fun rejectsImplausibleOdometerDelta() {
        val samples = listOf(
            tripSample(0, wall(0), mono(0), telemetry(speed = 20)),
            tripSample(1, wall(1), mono(1), telemetry(speed = 20)),
        )
        // 50 km in 1 s is impossible -> speed fallback
        val trip = testTrip(wall(0), wall(1), startOdoKm = 100.0, endOdoKm = 150.0)
        val summary = TripAnalyzer.analyze(trip, samples)
        assertEquals(DistanceBasis.SPEED_INTEGRAL, summary.distanceBasis)
        assertEquals(20.0 / 3600.0, summary.distanceKm, 1e-9)
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.DISTANCE_SPEED_FALLBACK))
    }

    @Test
    fun warmupAlreadyWarmAndNeverWarm() {
        val warm = listOf(
            tripSample(0, wall(-5), mono(-5), telemetry(speed = 0, engineTemp = 70), isPreRoll = true),
            tripSample(1, wall(0), mono(0), telemetry(speed = 20, engineTemp = 80)),
            tripSample(2, wall(1), mono(1), telemetry(speed = 20, engineTemp = 82)),
        )
        assertEquals(0L, TripAnalyzer.analyze(testTrip(wall(0), wall(1)), warm).warmupMs)

        val cold = listOf(
            tripSample(0, wall(0), mono(0), telemetry(speed = 20, engineTemp = 30)),
            tripSample(1, wall(1), mono(1), telemetry(speed = 20, engineTemp = 40)),
        )
        assertNull(TripAnalyzer.analyze(testTrip(wall(0), wall(1)), cold).warmupMs)
    }

    @Test
    fun handlesMissingSpeedAsUnknownAndIgnoresTrailingSamples() {
        val samples = listOf(
            tripSample(0, wall(0), mono(0), telemetry(speed = 20)),
            tripSample(1, wall(1), mono(1), telemetry(speed = null)),
            tripSample(2, wall(2), mono(2), telemetry(speed = 20)),
            // trailing stopped samples after ended_at must be ignored
            tripSample(3, wall(3), mono(3), telemetry(speed = 0)),
            tripSample(4, wall(20), mono(20), telemetry(speed = 0)),
        )
        val trip = testTrip(wall(0), lastMovingAtMs = wall(2), endedAtMs = wall(2))
        val summary = TripAnalyzer.analyze(trip, samples)
        assertEquals(1_000L, summary.unknownSpeedMs)
        assertEquals(1_000L, summary.movingMs)
        assertEquals(0L, summary.stoppedMs)
        assertEquals(3, summary.sampleCount)
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.UNKNOWN_SPEED))
    }

    @Test
    fun fuelRefuelSetsFlagAndNullsStepEconomy() {
        val samples = listOf(
            tripSample(0, wall(0), mono(0), telemetry(speed = 20, fuel = 5, odo = 10.0)),
            tripSample(1, wall(1), mono(1), telemetry(speed = 20, fuel = 9, odo = 10.1)),
        )
        val summary = TripAnalyzer.analyze(testTrip(wall(0), wall(1), startOdoKm = 10.0, endOdoKm = 10.1), samples)
        assertEquals(0, summary.fuelRawDelta)
        assertNull(summary.kmPerRawStep)
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.FUEL_NO_DROP))
    }

    @Test
    fun preservesPartialStartAndMergedGapFlags() {
        val flags = QualityFlag.set(QualityFlag.set(0, QualityFlag.PARTIAL_START), QualityFlag.MERGED_GAP)
        val samples = listOf(
            tripSample(0, wall(0), mono(0), telemetry(speed = 20)),
            tripSample(1, wall(1), mono(1), telemetry(speed = 20)),
        )
        val summary = TripAnalyzer.analyze(testTrip(wall(0), wall(1), qualityFlags = flags), samples)
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.PARTIAL_START))
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.MERGED_GAP))
    }

    @Test
    fun clockFallbackWhenMonoIsNonPositive() {
        val samples = listOf(
            tripSample(0, wall(0), monoMs = 5_000L, telemetry(speed = 20)),
            tripSample(1, wall(1), monoMs = 5_000L, telemetry(speed = 40)),
        )
        val summary = TripAnalyzer.analyze(testTrip(wall(0), wall(1)), samples)
        assertEquals(1_000L, summary.movingMs)
        assertTrue(summary.clockFallbackUsed)
        assertTrue(QualityFlag.has(summary.qualityFlags, QualityFlag.CLOCK_FALLBACK))
    }

    @Test
    fun chartPanelsDecimateAndPreserveNullGaps() {
        val samples = (0 until 600).map { i ->
            val speed = when {
                i in 200..260 -> null
                else -> 30 + (i % 25)
            }
            tripSample(
                seq = i,
                wallMs = wall(i.toLong()),
                monoMs = mono(i.toLong()),
                telemetry = telemetry(
                    speed = speed,
                    rpm = 2000 + (i % 10) * 500,
                    gear = (i / 100 % 5),
                    engineTemp = 60 + i / 60,
                    battery = 12.0 + (i % 7) * 0.1,
                ),
            )
        }
        val trip = testTrip(wall(0), wall(599))
        val panels = TripAnalyzer.buildChartPanels(trip, samples, maxPoints = 100)
        assertTrue(panels.isNotEmpty())
        val speedPanel = panels.first { it.key == "speed" }
        // 20 buckets * up to 6 kept indices (first/last/min/max/null) + global endpoints
        assertTrue(speedPanel.points.size <= 130)
        assertTrue(speedPanel.points.any { it.value == null })
        assertTrue(speedPanel.points.first().value != null)
        assertEquals(0L, speedPanel.points.first().elapsedMs)
        assertEquals(599_000L, speedPanel.points.last().elapsedMs)
        assertEquals(0f, speedPanel.minValue, 0f)

        val gearPanel = panels.first { it.key == "gear" }
        assertTrue(gearPanel.stepLine)
        assertEquals(0f, gearPanel.minValue, 0f)
        assertEquals(5f, gearPanel.maxValue, 0f)

        // Temperature panel groups engine + intake series; intake is absent here
        val tempPanels = panels.filter { it.key == "temperature" }
        assertEquals(1, tempPanels.size)
        assertEquals(0, tempPanels.first().series)

        // No samples -> no panels
        assertTrue(TripAnalyzer.buildChartPanels(trip, emptyList()).isEmpty())
    }

    @Test
    fun chartPanelRpmOverflowAndTemperatureSeries() {
        val samples = (0 until 10).map { i ->
            tripSample(
                seq = i,
                wallMs = wall(i.toLong()),
                monoMs = mono(i.toLong()),
                telemetry = telemetry(
                    speed = if (i % 2 == 0) 10 else null,
                    rpm = 10_500,
                    gear = if (i == 1) 0 else 5,
                    engineTemp = 70,
                    intakeTemp = 30,
                ),
            )
        }
        val trip = testTrip(wall(0), wall(9))
        val summary = TripAnalyzer.analyze(trip, samples)
        assertNotNull(summary.rpmMax)
        assertEquals(10_500, summary.rpmMax)
        assertEquals(9_000L, summary.rpmBins.last().timeMs)
        assertEquals(8_000L, summary.gear.gearTimeMs[5])
        assertEquals(1_000L, summary.gear.gearTimeMs[0])

        val panels = TripAnalyzer.buildChartPanels(trip, samples)
        val temp = panels.filter { it.key == "temperature" }
        assertEquals(2, temp.size)
        assertEquals(setOf(0, 1), temp.map { it.series }.toSet())
        assertNotNull(panels.firstOrNull { it.key == "rpm" })
    }
}
