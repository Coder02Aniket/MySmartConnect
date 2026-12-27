package com.mysmartconnect.app.trips

import com.mysmartconnect.app.trips.domain.ChartPlotMath
import com.mysmartconnect.app.trips.domain.GapSpan
import com.mysmartconnect.app.trips.model.ChartPanelData
import com.mysmartconnect.app.trips.model.ChartPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartPlotMathTest {

    private fun panel(
        key: String,
        min: Float,
        max: Float,
    ) = ChartPanelData(
        key = key,
        title = key,
        unit = "",
        points = emptyList(),
        minValue = min,
        maxValue = max,
    )

    private fun point(elapsedMs: Long, value: Float?) = ChartPoint(elapsedMs, value)

    // ---- adaptive gap threshold -------------------------------------------------------------

    @Test
    fun adaptiveThresholdUsesMinimumForSparseOrDenseData() {
        assertEquals(
            ChartPlotMath.MIN_GAP_THRESHOLD_MS,
            ChartPlotMath.adaptiveGapThresholdMs(emptyList()),
        )
        assertEquals(
            ChartPlotMath.MIN_GAP_THRESHOLD_MS,
            ChartPlotMath.adaptiveGapThresholdMs(listOf(point(0, 1f), point(10_000, 2f))),
        )
        // 1 Hz trip: spacing is 1 s, so the 15 s floor wins.
        val dense = (0 until 200).map { point(it * 1_000L, it.toFloat()) }
        assertEquals(15_000L, ChartPlotMath.adaptiveGapThresholdMs(dense))
    }

    @Test
    fun adaptiveThresholdScalesWithDecimatedSpacing() {
        // A long decimated ride: 400 points stretched over one hour (~9 s average spacing).
        val decimated = (0 until 400).map { i ->
            point(i * (3_600_000L / 399L), i.toFloat())
        }
        val threshold = ChartPlotMath.adaptiveGapThresholdMs(decimated)
        val avgStep = 3_600_000L / 399L
        assertEquals(avgStep * 4L, threshold)
        assertTrue(threshold > avgStep)
        assertTrue(threshold >= ChartPlotMath.MIN_GAP_THRESHOLD_MS)
    }

    @Test
    fun decimatedRideDoesNotShatterIntoBrokenSegments() {
        // 100 points every 20 s (decimated long ride) stay one continuous segment.
        val points = (0 until 100).map { i -> point(i * 20_000L, 30f + (i % 10)) }
        val threshold = ChartPlotMath.adaptiveGapThresholdMs(points)
        assertEquals(80_000L, threshold)
        val geometry = ChartPlotMath.buildSeriesGeometry(points, threshold)
        assertEquals(1, geometry.segments.size)
        assertEquals(100, geometry.segments.first().size)
        assertTrue(geometry.gaps.isEmpty())
    }

    // ---- null smoothing vs real gaps --------------------------------------------------------

    @Test
    fun singleTransientNullIsBridgedSmoothly() {
        val points = listOf(
            point(0, 10f),
            point(1_000, 20f),
            point(2_000, null),
            point(3_000, 30f),
        )
        val geometry = ChartPlotMath.buildSeriesGeometry(points, 15_000L)
        assertEquals(1, geometry.segments.size)
        assertEquals(listOf(0L, 1_000L, 3_000L), geometry.segments.first().map { it.elapsedMs })
        assertTrue(geometry.gaps.isEmpty())
    }

    @Test
    fun singleNullSpanningRealGapBreaksTheLine() {
        val points = listOf(
            point(0, 10f),
            point(1_000, 20f),
            point(10_000, null),
            point(60_000, 30f),
        )
        val geometry = ChartPlotMath.buildSeriesGeometry(points, 15_000L)
        assertEquals(2, geometry.segments.size)
        assertEquals(listOf(0L, 1_000L), geometry.segments[0].map { it.elapsedMs })
        assertEquals(listOf(60_000L), geometry.segments[1].map { it.elapsedMs })
        assertEquals(listOf(GapSpan(1_000L, 60_000L)), geometry.gaps)
    }

    @Test
    fun consecutiveNullsBreakEvenWhenCloseInTime() {
        val points = listOf(
            point(0, 10f),
            point(1_000, 20f),
            point(2_000, null),
            point(3_000, null),
            point(4_000, 30f),
        )
        val geometry = ChartPlotMath.buildSeriesGeometry(points, 15_000L)
        assertEquals(2, geometry.segments.size)
        assertEquals(listOf(GapSpan(1_000L, 4_000L)), geometry.gaps)
    }

    @Test
    fun realTimeGapWithoutNullBreaksAndPreservesIslands() {
        val points = listOf(
            point(0, 10f),
            point(1_000, 20f),
            point(2_000, null),
            point(3_000, null),
            point(30_000, 30f),
            point(31_000, null),
            point(32_000, null),
            point(60_000, 40f),
        )
        val geometry = ChartPlotMath.buildSeriesGeometry(points, 15_000L)
        assertEquals(listOf(2, 1, 1), geometry.segments.map { it.size })
        assertEquals(listOf(30_000L), geometry.segments[1].map { it.elapsedMs })
        assertEquals(
            listOf(GapSpan(1_000L, 30_000L), GapSpan(30_000L, 60_000L)),
            geometry.gaps,
        )
    }

    @Test
    fun leadingAndTrailingNullsAreIgnored() {
        val points = listOf(
            point(0, null),
            point(1_000, 10f),
            point(2_000, 20f),
            point(3_000, null),
        )
        val geometry = ChartPlotMath.buildSeriesGeometry(points, 15_000L)
        assertEquals(1, geometry.segments.size)
        assertEquals(2, geometry.segments.first().size)
        assertTrue(geometry.gaps.isEmpty())
    }

    @Test
    fun mergeGapsCombinesOverlappingSpans() {
        val merged = ChartPlotMath.mergeGaps(
            listOf(
                GapSpan(8_000, 20_000),
                GapSpan(0, 10_000),
                GapSpan(25_000, 30_000),
                GapSpan(30_000, 35_000),
            ),
        )
        assertEquals(
            listOf(GapSpan(0, 20_000), GapSpan(25_000, 35_000)),
            merged,
        )
    }

    // ---- nice Y-axis scales -----------------------------------------------------------------

    @Test
    fun speedAxisRoundsToCleanFourTicks() {
        val scale = ChartPlotMath.niceAxisScale(panel("speed", 0f, 58f))
        assertEquals(0f, scale.min, 0f)
        assertEquals(60f, scale.max, 0f)
        assertEquals(listOf(0f, 20f, 40f, 60f), scale.ticks)
    }

    @Test
    fun rpmAxisRoundsToThousands() {
        val scale = ChartPlotMath.niceAxisScale(panel("rpm", 0f, 5_900f))
        assertEquals(listOf(0f, 2_000f, 4_000f, 6_000f), scale.ticks)
    }

    @Test
    fun gearAxisListsNeutralThroughFive() {
        val scale = ChartPlotMath.niceAxisScale(panel("gear", 0f, 5f))
        assertEquals(0f, scale.min, 0f)
        assertEquals(5f, scale.max, 0f)
        assertEquals(listOf(0f, 1f, 2f, 3f, 4f, 5f), scale.ticks)
    }

    @Test
    fun batteryAxisUsesHalfVoltSteps() {
        val scale = ChartPlotMath.niceAxisScale(panel("battery", 11.7f, 12.3f))
        assertEquals(11.5f, scale.min, 0.0001f)
        assertEquals(13.0f, scale.max, 0.0001f)
        assertEquals(listOf(11.5f, 12.0f, 12.5f, 13.0f), scale.ticks)
    }

    @Test
    fun temperatureAxisUsesIntegerSteps() {
        val scale = ChartPlotMath.niceAxisScale(panel("temperature", 57f, 93f))
        assertEquals(listOf(40f, 60f, 80f, 100f), scale.ticks)
        assertEquals(4, scale.ticks.size)

        val narrow = ChartPlotMath.niceAxisScale(panel("temperature", 70f, 80f))
        assertEquals(listOf(68f, 72f, 76f, 80f), narrow.ticks)
        for (tick in narrow.ticks) {
            assertEquals(tick, tick.toInt().toFloat(), 0f)
        }
    }

    @Test
    fun scalesAlwaysCoverDataAndStayAscending() {
        val panels = listOf(
            panel("speed", 0f, 147f),
            panel("rpm", 0f, 10_500f),
            panel("battery", 11.4f, 14.6f),
            panel("temperature", -10f, 112f),
        )
        for (p in panels) {
            val scale = ChartPlotMath.niceAxisScale(p)
            assertTrue("${p.key} min must cover data", scale.min <= p.minValue + 1e-4f)
            assertTrue("${p.key} max must cover data", scale.max >= p.maxValue - 1e-4f)
            assertTrue("${p.key} needs at least 4 ticks", scale.ticks.size >= 4)
            assertTrue(scale.ticks.zipWithNext().all { (a, b) -> b > a })
            assertEquals(scale.min, scale.ticks.first(), 1e-4f)
            assertEquals(scale.max, scale.ticks.last(), 1e-4f)
            assertFalse(scale.ticks.any { it.isNaN() || it.isInfinite() })
        }
    }
}
