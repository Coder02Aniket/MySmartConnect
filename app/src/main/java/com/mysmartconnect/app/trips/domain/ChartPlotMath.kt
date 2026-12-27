package com.mysmartconnect.app.trips.domain

import com.mysmartconnect.app.trips.model.ChartPanelData
import com.mysmartconnect.app.trips.model.ChartPoint
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A clean, human-readable Y-axis scale for a chart panel. */
data class AxisScale(
    val min: Float,
    val max: Float,
    val ticks: List<Float>,
)

/** A valid plot point after null handling. */
data class PlotPoint(
    val elapsedMs: Long,
    val value: Float,
)

/** A real break in the timeline where no line should be bridged by a solid stroke. */
data class GapSpan(
    val startElapsedMs: Long,
    val endElapsedMs: Long,
)

/**
 * Geometry for one series: contiguous line segments (each with at least one point) and the
 * real gaps that separated them.
 */
data class SeriesGeometry(
    val segments: List<List<PlotPoint>>,
    val gaps: List<GapSpan>,
)

/**
 * Pure plotting math shared by the trip timeline charts. Kept free of Android imports so it can
 * be exercised by plain JVM unit tests.
 */
object ChartPlotMath {

    const val MIN_GAP_THRESHOLD_MS = 15_000L
    private const val GAP_STEP_MULTIPLIER = 4L
    private const val MIN_INTERVALS = 3

    /**
     * Adaptive gap threshold based on the panel's downsampled point spacing.
     *
     * A fixed 5 s threshold shatters long decimated rides because decimated samples are naturally
     * spaced much further apart than the raw 1 Hz cadence. Scaling with the average spacing keeps
     * normal decimated rides continuous while still breaking on multi-minute telemetry gaps.
     */
    fun adaptiveGapThresholdMs(points: List<ChartPoint>): Long {
        if (points.size <= 3) return MIN_GAP_THRESHOLD_MS
        val firstElapsed = points.minOf { it.elapsedMs }
        val lastElapsed = points.maxOf { it.elapsedMs }
        val span = (lastElapsed - firstElapsed).coerceAtLeast(0L)
        if (span <= 0L) return MIN_GAP_THRESHOLD_MS
        val avgStepMs = span / (points.size - 1)
        return maxOf(MIN_GAP_THRESHOLD_MS, avgStepMs * GAP_STEP_MULTIPLIER)
    }

    /**
     * Splits a series into drawable segments and gap spans.
     *
     * - Missing values are bridged when they are a single transient null whose surrounding valid
     *   samples are closer than [gapThresholdMs] (downsampling frequently injects one null per
     *   bucket for a single dropped sample).
     * - Two or more consecutive nulls, or a time interval wider than [gapThresholdMs], break the
     *   line and record a real gap so the UI can shade it and draw a dashed bridge.
     * - Single-point islands are preserved as one-point segments so they can be rendered as dots.
     */
    fun buildSeriesGeometry(points: List<ChartPoint>, gapThresholdMs: Long): SeriesGeometry {
        val segments = mutableListOf<List<PlotPoint>>()
        val gaps = mutableListOf<GapSpan>()
        var current = mutableListOf<PlotPoint>()
        var previous: PlotPoint? = null
        var nullRun = 0

        fun closeSegment() {
            if (current.isNotEmpty()) {
                segments += current.toList()
                current = mutableListOf()
            }
        }

        for (point in points) {
            val value = point.value
            if (value == null) {
                if (previous != null) nullRun++
                continue
            }
            val next = PlotPoint(point.elapsedMs, value)
            val prev = previous
            if (prev == null) {
                current += next
                previous = next
                nullRun = 0
                continue
            }

            val elapsedDelta = next.elapsedMs - prev.elapsedMs
            val spansRealGap = elapsedDelta > gapThresholdMs || nullRun > 1
            if (spansRealGap) {
                closeSegment()
                if (next.elapsedMs > prev.elapsedMs) {
                    gaps += GapSpan(prev.elapsedMs, next.elapsedMs)
                }
                current += next
            } else {
                current += next
            }
            previous = next
            nullRun = 0
        }
        closeSegment()
        return SeriesGeometry(segments = segments, gaps = gaps)
    }

    /** Merges overlapping or touching gap spans so shading is drawn once per gap. */
    fun mergeGaps(gaps: List<GapSpan>): List<GapSpan> {
        val sorted = gaps
            .filter { it.endElapsedMs > it.startElapsedMs }
            .sortedBy { it.startElapsedMs }
        if (sorted.isEmpty()) return emptyList()

        val merged = mutableListOf<GapSpan>()
        var currentStart = sorted.first().startElapsedMs
        var currentEnd = sorted.first().endElapsedMs
        for (i in 1 until sorted.size) {
            val gap = sorted[i]
            if (gap.startElapsedMs <= currentEnd) {
                if (gap.endElapsedMs > currentEnd) currentEnd = gap.endElapsedMs
            } else {
                merged += GapSpan(currentStart, currentEnd)
                currentStart = gap.startElapsedMs
                currentEnd = gap.endElapsedMs
            }
        }
        merged += GapSpan(currentStart, currentEnd)
        return merged
    }

    /**
     * Builds clean rounded Y-axis bounds and ticks for a panel: 4 ticks for continuous metrics
     * (e.g. 0/20/40/60 km/h, 0/2k/4k/6k rpm, 0.5 V battery steps) and N, 1..5 for gear.
     */
    fun niceAxisScale(panel: ChartPanelData): AxisScale {
        if (panel.key == "gear") {
            val ticks = (0..5).map { it.toFloat() }
            return AxisScale(min = 0f, max = 5f, ticks = ticks)
        }

        val rawMin = minOf(panel.minValue, panel.maxValue).toDouble()
        val rawMax = maxOf(panel.minValue, panel.maxValue).toDouble()
        val lo = rawMin
        val hi = if (rawMax > rawMin) rawMax else rawMin + 1.0
        val step = niceStep((hi - lo) / 3.0, panel.key)

        var minTick = floor(lo / step + 1e-9) * step
        var maxTick = ceil(hi / step - 1e-9) * step
        var intervals = ((maxTick - minTick) / step).roundToInt().coerceAtLeast(1)
        while (intervals < MIN_INTERVALS) {
            maxTick += step
            intervals++
        }

        val ticks = (0..intervals).map { index -> cleanFloat(minTick + index * step) }
        return AxisScale(
            min = cleanFloat(minTick),
            max = cleanFloat(maxTick),
            ticks = ticks,
        )
    }

    private fun niceStep(rawStep: Double, key: String): Double {
        val safe = rawStep.coerceAtLeast(1e-6)
        val exponent = floor(log10(safe))
        val magnitude = 10.0.pow(exponent)
        val fraction = safe / magnitude
        val multipliers = when (key) {
            // Battery keeps 0.5 V increments instead of 3 or 4 tenths.
            "battery" -> doubleArrayOf(1.0, 2.0, 2.5, 5.0, 10.0)
            else -> doubleArrayOf(1.0, 2.0, 2.5, 3.0, 4.0, 5.0, 10.0)
        }
        val chosen = multipliers.firstOrNull { fraction <= it + 1e-9 } ?: 10.0
        val step = chosen * magnitude
        return when (key) {
            "battery" -> max(0.5, step)
            "temperature" -> max(1.0, ceil(step))
            "rpm" -> max(500.0, ceil(step / 500.0) * 500.0)
            else -> max(1.0, ceil(step))
        }
    }

    private fun cleanFloat(value: Double): Float =
        (value * 1000.0).roundToLong().toDouble().div(1000.0).toFloat()
}
