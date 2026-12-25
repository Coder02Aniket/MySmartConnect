package com.mysmartconnect.app.trips.domain

import com.mysmartconnect.app.trips.model.ChartPanelData
import com.mysmartconnect.app.trips.model.ChartPoint
import com.mysmartconnect.app.trips.model.DistanceBasis
import com.mysmartconnect.app.trips.model.GearUsage
import com.mysmartconnect.app.trips.model.HistogramBin
import com.mysmartconnect.app.trips.model.QualityFlag
import com.mysmartconnect.app.trips.model.TripRecord
import com.mysmartconnect.app.trips.model.TripSample
import com.mysmartconnect.app.trips.model.TripSummary
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Tunables for [TripAnalyzer]. */
data class AnalyticsConfig(
    val maxGapMs: Long = 3_000,
    val stopMinMs: Long = 3_000,
    val warmupTempC: Int = 60,
    val rpmBinSize: Int = 500,
    val rpmHighThreshold: Int = 5_000,
    val throttleBinPct: Int = 10,
    val highThrottlePct: Int = 80,
    val lowBatteryV: Double = 12.0,
    val plausibleMaxAvgKph: Double = 200.0,
    val defaultMaxPoints: Int = 400,
)

/**
 * Pure, deterministic trip analytics. Recomputes every metric from raw samples so cached
 * values in the trips table are only a list-view optimization and can always be rebuilt.
 */
object TripAnalyzer {

    const val ANALYZER_VERSION = 1

    private const val RPM_BIN_COUNT = 20 // 0..9999 in 500 RPM steps
    private const val RPM_OVERFLOW_BIN = 20 // 10000+
    private const val THROTTLE_BIN_COUNT = 10

    fun analyze(
        trip: TripRecord,
        samples: List<TripSample>,
        config: AnalyticsConfig = AnalyticsConfig(),
    ): TripSummary {
        val startedAt = trip.startedAtMs
        val endedAt = trip.endedAtMs ?: trip.lastMovingAtMs
        val ordered = samples.sortedWith(compareBy<TripSample> { it.monoMs }.thenBy { it.wallMs }.thenBy { it.seq })
        val core = ordered.filter { !it.isPreRoll && it.wallMs >= startedAt && it.wallMs <= endedAt }
        val warmupPool = ordered.filter {
            it.wallMs <= endedAt && (it.isPreRoll || it.wallMs >= startedAt)
        }

        val durationMs = (endedAt - startedAt).coerceAtLeast(0L)

        var movingMs = 0L
        var stoppedMs = 0L
        var gapMs = 0L
        var unknownSpeedMs = 0L
        var speedIntegralKm = 0.0
        var clockFallbackUsed = false

        var rpmMax: Int? = null
        var rpmHighMs = 0L
        val rpmTime = LongArray(RPM_BIN_COUNT + 1)
        var rpmKnownMs = 0L

        val gearTime = LongArray(6)

        val throttleTime = LongArray(THROTTLE_BIN_COUNT)
        var throttleKnownMs = 0L
        var throttleWeighted = 0.0
        var throttleHighMs = 0L
        var batteryLowMs = 0L

        var stopCount = 0
        var longestStopMs = 0L
        var currentStopMs = 0L
        var currentStopIdleMs = 0L
        var idleMs = 0L

        fun finalizeStop() {
            if (currentStopMs >= config.stopMinMs) stopCount++
            if (currentStopMs > longestStopMs) longestStopMs = currentStopMs
            currentStopMs = 0L
            currentStopIdleMs = 0L
        }

        var prev: TripSample? = null
        for (sample in core) {
            val p = prev
            if (p == null) {
                prev = sample
                continue
            }
            val monoDelta = sample.monoMs - p.monoMs
            var dt = 0L
            var usedWall = false
            if (monoDelta > 0L && monoDelta <= MAX_PLAUSIBLE_INTERVAL_MS) {
                dt = monoDelta
            } else {
                val wallDelta = sample.wallMs - p.wallMs
                if (wallDelta > 0L && wallDelta <= MAX_PLAUSIBLE_INTERVAL_MS) {
                    dt = wallDelta
                    usedWall = true
                    clockFallbackUsed = true
                }
            }
            prev = sample
            if (dt <= 0L) continue

            if (dt > config.maxGapMs) {
                gapMs += dt
                finalizeStop()
                continue
            }

            if (usedWall) {
                // still attributed if a plausible fallback delta was used
            }

            val cur = sample.telemetry
            val prevSpeed = p.telemetry.speedKph
            val curSpeed = cur.speedKph
            when {
                curSpeed == null -> {
                    unknownSpeedMs += dt
                    finalizeStop()
                }
                curSpeed > 0 -> {
                    movingMs += dt
                    finalizeStop()
                }
                else -> {
                    stoppedMs += dt
                    currentStopMs += dt
                    val curRpm = cur.rpm
                    if (curRpm != null && curRpm > 0) {
                        idleMs += dt
                        currentStopIdleMs += dt
                    }
                }
            }

            if (prevSpeed != null && curSpeed != null) {
                speedIntegralKm += ((prevSpeed + curSpeed) / 2.0) * dt / 3_600_000.0
            }

            cur.rpm?.let { rpm ->
                val clamped = rpm.coerceAtLeast(0)
                val idx = if (clamped >= RPM_BIN_COUNT * config.rpmBinSize) {
                    RPM_OVERFLOW_BIN
                } else {
                    clamped / config.rpmBinSize
                }
                rpmTime[idx.coerceIn(0, RPM_OVERFLOW_BIN)] += dt
                rpmKnownMs += dt
                rpmMax = max(rpmMax ?: clamped, clamped)
                if (clamped >= config.rpmHighThreshold) rpmHighMs += dt
            }

            cur.gear?.let { gear ->
                if (gear in 0..5) gearTime[gear] += dt
            }

            cur.throttlePercent?.let { rawThrottle ->
                val pct = rawThrottle.coerceIn(0, 100)
                val idx = (pct / config.throttleBinPct).coerceIn(0, THROTTLE_BIN_COUNT - 1)
                throttleTime[idx] += dt
                throttleKnownMs += dt
                throttleWeighted += pct.toDouble() * dt
                if (pct >= config.highThrottlePct) throttleHighMs += dt
            }

            cur.batteryVoltage?.let { v ->
                if (v < config.lowBatteryV) batteryLowMs += dt
            }
        }
        finalizeStop()

        // ---- distance ---------------------------------------------------------------------
        val firstCoreOdo = trip.startOdoKm ?: core.firstNotNullOfOrNull { it.telemetry.odometerKm }
        val lastCoreOdo = trip.endOdoKm ?: core.lastOrNull { it.telemetry.odometerKm != null }?.telemetry?.odometerKm
        val odoDeltaKm: Double? = if (firstCoreOdo != null && lastCoreOdo != null && lastCoreOdo >= firstCoreOdo) {
            lastCoreOdo - firstCoreOdo
        } else {
            null
        }
        val maxSampleSpeed = core.mapNotNull { it.telemetry.speedKph }.maxOrNull()
        val durationHours = durationMs / 3_600_000.0
        val impliedAvgKph = if (durationHours > 0.0 && odoDeltaKm != null) odoDeltaKm / durationHours else 0.0
        val plausibleLimit = max(config.plausibleMaxAvgKph, (maxSampleSpeed ?: 0) + 30.0)
        val odoUsable = odoDeltaKm != null &&
            odoDeltaKm >= ODO_STEP_KM - EPSILON_KM &&
            (durationHours <= 0.0 || impliedAvgKph <= plausibleLimit) &&
            (
                speedIntegralKm < 0.5 ||
                    abs(odoDeltaKm - speedIntegralKm) <= max(0.3, 0.25 * speedIntegralKm)
                )

        val distanceKm: Double
        val distanceBasis: DistanceBasis
        if (odoUsable && odoDeltaKm != null) {
            distanceKm = odoDeltaKm
            distanceBasis = if (speedIntegralKm < 0.5) DistanceBasis.ODOMETER else DistanceBasis.ODOMETER_AND_SPEED
        } else {
            distanceKm = speedIntegralKm
            distanceBasis = DistanceBasis.SPEED_INTEGRAL
        }

        val avgMovingKph = if (movingMs > 0L) distanceKm / (movingMs / 3_600_000.0) else null
        val avgOverallKph = if (durationMs > 0L) distanceKm / (durationMs / 3_600_000.0) else null
        val clusterTopSpeed = core.lastOrNull { it.telemetry.topSpeedKph != null }?.telemetry?.topSpeedKph

        // ---- warm-up (includes pre-roll) ---------------------------------------------------
        val warmupCandidates = warmupPool.filter { it.telemetry.engineTempC != null }
        var warmupMs: Long? = null
        if (warmupCandidates.isNotEmpty()) {
            val first = warmupCandidates.first()
            val firstTemp = first.telemetry.engineTempC!!
            if (firstTemp >= config.warmupTempC) {
                warmupMs = 0L
            } else {
                val reached = warmupCandidates.firstOrNull { (it.telemetry.engineTempC ?: -999) >= config.warmupTempC }
                if (reached != null) {
                    val dm = reached.monoMs - first.monoMs
                    warmupMs = if (dm >= 0L) dm else (reached.wallMs - first.wallMs).coerceAtLeast(0L)
                }
            }
        }

        // ---- temperature / battery extrema over core samples --------------------------------
        val engineTemps = core.mapNotNull { it.telemetry.engineTempC }
        val intakeTemps = core.mapNotNull { it.telemetry.intakeTempC }
        val batteryVoltages = core.mapNotNull { it.telemetry.batteryVoltage }

        // ---- fuel ---------------------------------------------------------------------------
        val fuelSamples = core.mapNotNull { it.telemetry.fuelRaw }
        val fuelStart = fuelSamples.firstOrNull()
        val fuelEnd = fuelSamples.lastOrNull()
        var fuelRawDelta: Int? = null
        var kmPerRawStep: Double? = null
        var fuelNoDrop = false
        if (fuelStart != null && fuelEnd != null) {
            if (fuelEnd < fuelStart) {
                val delta = fuelStart - fuelEnd
                fuelRawDelta = delta
                kmPerRawStep = if (delta > 0) distanceKm / delta else null
            } else {
                fuelRawDelta = 0
                fuelNoDrop = true
            }
        }
        val clusterAvgMileage = core.lastOrNull { it.telemetry.avgMileageKmpl != null }?.telemetry?.avgMileageKmpl

        // ---- histograms ----------------------------------------------------------------------
        val gearBins = (0..5).map { gear ->
            val label = if (gear == 0) "N" else gear.toString()
            HistogramBin(label, gearTime[gear], percentOf(gearTime[gear], gearTime.sum()))
        }
        val totalGearMs = gearTime.sum()
        val gearUsage = GearUsage(
            gearTimeMs = gearTime.toList(),
            totalKnownMs = totalGearMs,
            bins = gearBins,
            neutralPercent = percentOf(gearTime[0], totalGearMs),
        )

        val rpmBins = (0..RPM_OVERFLOW_BIN).map { idx ->
            val label = if (idx == RPM_OVERFLOW_BIN) {
                "10k+"
            } else {
                val low = idx * config.rpmBinSize
                val high = low + config.rpmBinSize
                if (low == 0) "0-500" else "${formatRpmK(low)}-${formatRpmK(high)}"
            }
            HistogramBin(label, rpmTime[idx], percentOf(rpmTime[idx], rpmKnownMs))
        }

        val throttleBins = (0 until THROTTLE_BIN_COUNT).map { idx ->
            val low = idx * config.throttleBinPct
            val high = if (idx == THROTTLE_BIN_COUNT - 1) 100 else low + config.throttleBinPct
            HistogramBin("$low-$high%", throttleTime[idx], percentOf(throttleTime[idx], throttleKnownMs))
        }

        // ---- quality flags ---------------------------------------------------------------------
        var flags = trip.qualityFlags and (QualityFlag.PARTIAL_START.mask or QualityFlag.MERGED_GAP.mask)
        if (distanceBasis == DistanceBasis.SPEED_INTEGRAL) {
            flags = QualityFlag.set(flags, QualityFlag.DISTANCE_SPEED_FALLBACK)
        }
        if (clockFallbackUsed) flags = QualityFlag.set(flags, QualityFlag.CLOCK_FALLBACK)
        if (gapMs > 0L) flags = QualityFlag.set(flags, QualityFlag.TELEMETRY_GAPS)
        if (unknownSpeedMs > 0L) flags = QualityFlag.set(flags, QualityFlag.UNKNOWN_SPEED)
        if (fuelNoDrop) flags = QualityFlag.set(flags, QualityFlag.FUEL_NO_DROP)
        if (engineTemps.isEmpty()) flags = QualityFlag.set(flags, QualityFlag.MISSING_ENGINE_TEMP)
        if (batteryVoltages.isEmpty()) flags = QualityFlag.set(flags, QualityFlag.MISSING_BATTERY)

        val attributedMs = movingMs + stoppedMs
        val coverage = if (durationMs > 0L) (attributedMs.toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0).toFloat() else 0f

        return TripSummary(
            analyzerVersion = ANALYZER_VERSION,
            distanceKm = distanceKm,
            distanceBasis = distanceBasis,
            odoDeltaKm = odoDeltaKm,
            speedIntegralKm = speedIntegralKm,
            durationMs = durationMs,
            movingMs = movingMs,
            stoppedMs = stoppedMs,
            gapMs = gapMs,
            unknownSpeedMs = unknownSpeedMs,
            idleMs = idleMs,
            avgMovingKph = avgMovingKph,
            avgOverallKph = avgOverallKph,
            maxSpeedKph = maxSampleSpeed,
            clusterTopSpeedKph = clusterTopSpeed,
            stopCount = stopCount,
            longestStopMs = longestStopMs,
            warmupMs = warmupMs,
            engineTempStartC = engineTemps.firstOrNull(),
            engineTempEndC = engineTemps.lastOrNull(),
            engineTempMinC = engineTemps.minOrNull(),
            engineTempMaxC = engineTemps.maxOrNull(),
            intakeTempStartC = intakeTemps.firstOrNull(),
            intakeTempEndC = intakeTemps.lastOrNull(),
            intakeTempMinC = intakeTemps.minOrNull(),
            intakeTempMaxC = intakeTemps.maxOrNull(),
            batteryStartV = batteryVoltages.firstOrNull(),
            batteryEndV = batteryVoltages.lastOrNull(),
            batteryMinV = batteryVoltages.minOrNull(),
            batteryMaxV = batteryVoltages.maxOrNull(),
            batteryLowMs = batteryLowMs,
            fuelStartRaw = fuelStart,
            fuelEndRaw = fuelEnd,
            fuelRawDelta = fuelRawDelta,
            kmPerRawStep = kmPerRawStep,
            clusterAvgMileageKmpl = clusterAvgMileage,
            gear = gearUsage,
            rpmBins = rpmBins,
            rpmMax = rpmMax,
            rpmHighMs = rpmHighMs,
            throttleBins = throttleBins,
            throttleAvgPercent = if (throttleKnownMs > 0L) throttleWeighted / throttleKnownMs else null,
            throttleHighMs = throttleHighMs,
            sampleCount = core.size,
            coverage = coverage,
            clockFallbackUsed = clockFallbackUsed,
            qualityFlags = flags,
        )
    }

    /**
     * Builds downsampled timeline panels (speed, RPM, gear, temperature, battery) sharing one
     * elapsed-time axis. Null values are preserved so the UI breaks lines instead of
     * interpolating across missing data. Series with no valid data are omitted.
     */
    fun buildChartPanels(
        trip: TripRecord,
        samples: List<TripSample>,
        maxPoints: Int = AnalyticsConfig().defaultMaxPoints,
    ): List<ChartPanelData> {
        val startedAt = trip.startedAtMs
        val endedAt = trip.endedAtMs ?: trip.lastMovingAtMs
        val ordered = samples
            .sortedWith(compareBy<TripSample> { it.monoMs }.thenBy { it.wallMs }.thenBy { it.seq })
            .filter { !it.isPreRoll && it.wallMs >= startedAt && it.wallMs <= endedAt }
        if (ordered.isEmpty()) return emptyList()

        val elapsed = ordered.map { (it.wallMs - startedAt).coerceAtLeast(0L) }
        val limit = maxPoints.coerceAtLeast(16)

        fun series(selector: (TripSample) -> Float?): List<ChartPoint> {
            val values = ordered.map(selector)
            return decimateIndices(values, limit).map { idx -> ChartPoint(elapsed[idx], values[idx]) }
        }

        val panels = mutableListOf<ChartPanelData>()

        val speedPoints = series { it.telemetry.speedKph?.toFloat() }
        if (speedPoints.any { it.value != null }) {
            val maxV = speedPoints.mapNotNull { it.value }.maxOrNull() ?: 0f
            panels += ChartPanelData(
                key = "speed",
                title = "Speed",
                unit = "km/h",
                points = speedPoints,
                minValue = 0f,
                maxValue = max(10f, maxV),
            )
        }

        val rpmPoints = series { it.telemetry.rpm?.toFloat() }
        if (rpmPoints.any { it.value != null }) {
            val maxV = rpmPoints.mapNotNull { it.value }.maxOrNull() ?: 0f
            panels += ChartPanelData(
                key = "rpm",
                title = "RPM",
                unit = "rpm",
                points = rpmPoints,
                minValue = 0f,
                maxValue = max(1000f, maxV),
            )
        }

        val gearPoints = series { it.telemetry.gear?.toFloat() }
        if (gearPoints.any { it.value != null }) {
            panels += ChartPanelData(
                key = "gear",
                title = "Gear (N=0)",
                unit = "gear",
                points = gearPoints,
                minValue = 0f,
                maxValue = 5f,
                stepLine = true,
            )
        }

        val enginePoints = series { it.telemetry.engineTempC?.toFloat() }
        val intakePoints = series { it.telemetry.intakeTempC?.toFloat() }
        if (enginePoints.any { it.value != null } || intakePoints.any { it.value != null }) {
            val values = (enginePoints + intakePoints).mapNotNull { it.value }
            val lo = values.minOrNull() ?: 0f
            val hi = values.maxOrNull() ?: 0f
            val pad = if (hi - lo < 2f) 2f else 1f
            val minV = (lo - pad).coerceAtLeast(-40f)
            val maxV = hi + pad
            if (enginePoints.any { it.value != null }) {
                panels += ChartPanelData(
                    key = "temperature",
                    title = "Temperature",
                    unit = "°C",
                    points = enginePoints,
                    minValue = minV,
                    maxValue = maxV,
                    series = 0,
                )
            }
            if (intakePoints.any { it.value != null }) {
                panels += ChartPanelData(
                    key = "temperature",
                    title = "Temperature",
                    unit = "°C",
                    points = intakePoints,
                    minValue = minV,
                    maxValue = maxV,
                    series = 1,
                )
            }
        }

        val batteryPoints = series { it.telemetry.batteryVoltage?.toFloat() }
        if (batteryPoints.any { it.value != null }) {
            val values = batteryPoints.mapNotNull { it.value }
            val lo = values.minOrNull() ?: 0f
            val hi = values.maxOrNull() ?: 0f
            val pad = if (hi - lo < 0.4f) 0.3f else 0.15f
            panels += ChartPanelData(
                key = "battery",
                title = "Battery voltage",
                unit = "V",
                points = batteryPoints,
                minValue = (lo - pad).coerceAtLeast(0f),
                maxValue = hi + pad,
            )
        }

        return panels
    }

    /**
     * Decimates sample indices to roughly [limit] points while always keeping the first and
     * last sample plus bucket first/last/min/max and a null marker so gaps remain visible.
     */
    internal fun decimateIndices(values: List<Float?>, limit: Int): List<Int> {
        val size = values.size
        if (size <= limit) return (0 until size).toList()
        val keep = sortedSetOf<Int>()
        keep += 0
        keep += size - 1
        val buckets = (limit / 5).coerceAtLeast(1)
        val step = size.toDouble() / buckets
        for (b in 0 until buckets) {
            val start = (b * step).toInt().coerceIn(0, size - 1)
            val end = ((b + 1) * step).toInt().coerceIn(start + 1, size).coerceAtMost(size)
            if (start >= end) continue
            var minIdx = -1
            var maxIdx = -1
            var nullIdx = -1
            for (i in start until end) {
                val v = values[i]
                if (v == null) {
                    if (nullIdx < 0) nullIdx = i
                    continue
                }
                if (minIdx < 0 || v < values[minIdx]!!) minIdx = i
                if (maxIdx < 0 || v > values[maxIdx]!!) maxIdx = i
            }
            keep += start
            keep += end - 1
            if (minIdx >= 0) keep += minIdx
            if (maxIdx >= 0) keep += maxIdx
            if (nullIdx >= 0) keep += nullIdx
        }
        return keep.toList()
    }

    private fun percentOf(part: Long, total: Long): Float {
        if (total <= 0L) return 0f
        return (part.toDouble() / total.toDouble() * 100.0).toFloat()
    }

    private fun formatRpmK(rpm: Int): String {
        val k = rpm / 1000.0
        return if (rpm % 1000 == 0) "${rpm / 1000}k" else {
            String.format(java.util.Locale.US, "%.1fk", k)
        }
    }

    private const val MAX_PLAUSIBLE_INTERVAL_MS = 6 * 60 * 60 * 1000L

    // Odometer readings arrive in 0.1 km steps as Doubles; subtracting e.g. 100.1 - 100.0 can
    // land a few ULPs below 0.1, so step thresholds must allow a small tolerance.
    private const val ODO_STEP_KM = 0.1
    private const val EPSILON_KM = 1e-6

    /** Converts a summary into cache columns for the trips table. */
    fun cachedColumns(summary: TripSummary): CachedColumns = CachedColumns(
        distanceKm = summary.distanceKm,
        durationMs = summary.durationMs,
        movingMs = summary.movingMs,
        stoppedMs = summary.stoppedMs,
        gapMs = summary.gapMs,
        maxSpeedKph = summary.maxSpeedKph,
        avgSpeedKph = summary.avgOverallKph,
        sampleCount = summary.sampleCount,
        qualityFlags = summary.qualityFlags,
    )

    data class CachedColumns(
        val distanceKm: Double,
        val durationMs: Long,
        val movingMs: Long,
        val stoppedMs: Long,
        val gapMs: Long,
        val maxSpeedKph: Int?,
        val avgSpeedKph: Double?,
        val sampleCount: Int,
        val qualityFlags: Int,
    )
}
