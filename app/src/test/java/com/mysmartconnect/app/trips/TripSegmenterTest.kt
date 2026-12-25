package com.mysmartconnect.app.trips

import com.mysmartconnect.app.BASE_MONO_MS
import com.mysmartconnect.app.BASE_WALL_MS
import com.mysmartconnect.app.rideSample
import com.mysmartconnect.app.telemetry
import com.mysmartconnect.app.trips.domain.SegmentCommand
import com.mysmartconnect.app.trips.domain.TripConfig
import com.mysmartconnect.app.trips.domain.TripSegmenter
import com.mysmartconnect.app.trips.model.EndReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripSegmenterTest {

    private val config = TripConfig()
    private fun sample(sec: Long, speed: Int, odo: Double? = null) =
        rideSample(BASE_WALL_MS + sec * 1000L, BASE_MONO_MS + sec * 1000L, telemetry(speed = speed, odo = odo))

    @Test
    fun idleAtZeroNeverStartsButOdometerStepDoes() {
        val seg = TripSegmenter(config)
        assertTrue(seg.onSample(sample(0, 0, 100.0)).isEmpty())
        assertTrue(seg.onSample(sample(1, 0, 100.0)).isEmpty())
        assertFalse(seg.isActive)

        val started = seg.onSample(sample(2, 0, 100.1))
        assertEquals(1, started.size)
        assertTrue(started.first() is SegmentCommand.StartTrip)
        assertTrue(seg.isActive)
    }

    @Test
    fun startsOnSpeedAndConfirmsStopAtLastMovement() {
        val seg = TripSegmenter(config)
        val start = seg.onSample(sample(0, 25))
        assertTrue((start.single() as SegmentCommand.StartTrip).firstSample.telemetry.speedKph == 25)

        val moving = seg.onSample(sample(5, 40))
        assertTrue(moving.single() is SegmentCommand.AppendSample)

        // stopped from t=6 s, still inside the 120 s confirmation window
        var closed: SegmentCommand.CloseTrip? = null
        for (sec in 6L..125L) {
            val cmds = seg.onSample(sample(sec, 0))
            cmds.filterIsInstance<SegmentCommand.CloseTrip>().firstOrNull()?.let { closed = it }
            if (closed != null) break
            assertTrue(sec < 125L || closed != null)
        }
        val close = closed!!
        assertEquals(EndReason.STOP_TIMEOUT, close.reason)
        assertEquals(BASE_WALL_MS + 5_000L, close.endedAtWallMs)
        assertEquals(BASE_WALL_MS + 125_000L, close.closedAtWallMs)
        assertFalse(close.mergeEligible)
        assertFalse(seg.isActive)
    }

    @Test
    fun speedResumptionBeforeTimeoutCancelsStop() {
        val seg = TripSegmenter(config)
        seg.onSample(sample(0, 20))
        for (sec in 1L..100L) seg.onSample(sample(sec, 0))
        val resumed = seg.onSample(sample(101, 20))
        assertTrue(resumed.single() is SegmentCommand.AppendSample)
        assertTrue(seg.isActive)

        val closed = seg.onLinkLost(BASE_MONO_MS + 102_000L, BASE_WALL_MS + 102_000L)
        val close = closed.single() as SegmentCommand.CloseTrip
        assertEquals(EndReason.DISCONNECT_UNKNOWN, close.reason)
        assertEquals(BASE_WALL_MS + 101_000L, close.endedAtWallMs)
    }

    @Test
    fun linkLostClassifiesStationaryDisconnect() {
        val seg = TripSegmenter(config)
        seg.onSample(sample(0, 20))
        seg.onSample(sample(10, 0))
        val close = seg.onLinkLost(BASE_MONO_MS + 14_000L, BASE_WALL_MS + 14_000L)
            .single() as SegmentCommand.CloseTrip
        assertEquals(EndReason.DISCONNECT_STATIONARY, close.reason)
        assertTrue(close.mergeEligible)
        // last movement was at t=0
        assertEquals(BASE_WALL_MS, close.endedAtWallMs)
        assertEquals(BASE_WALL_MS + 14_000L, close.closedAtWallMs)
    }

    @Test
    fun linkLostWhileMovingIsUnknown() {
        val seg = TripSegmenter(config)
        seg.onSample(sample(0, 20))
        seg.onSample(sample(1, 30))
        val close = seg.onLinkLost(BASE_MONO_MS + 2_000L, BASE_WALL_MS + 2_000L)
            .single() as SegmentCommand.CloseTrip
        assertEquals(EndReason.DISCONNECT_UNKNOWN, close.reason)
        assertTrue(close.mergeEligible)
    }

    @Test
    fun linkLostWhileIdleEmitsNothing() {
        val seg = TripSegmenter(config)
        seg.onSample(sample(0, 0))
        assertTrue(seg.onLinkLost(BASE_MONO_MS + 1000L, BASE_WALL_MS + 1000L).isEmpty())
    }

    @Test
    fun telemetryStallEntersAndResumesWithGap() {
        val seg = TripSegmenter(config)
        seg.onSample(sample(0, 20))
        seg.onSample(sample(1, 25))
        assertTrue(seg.onTick(BASE_MONO_MS + 4_500L).single() is SegmentCommand.EnterStalled)
        assertTrue(seg.isStalled)
        // still stalled before 30 s
        assertTrue(seg.onTick(BASE_MONO_MS + 20_000L).isEmpty())

        // sample returns at t=10 s (within 30 s stall window)
        val seg2 = TripSegmenter(config)
        seg2.onSample(sample(0, 20))
        seg2.onTick(BASE_MONO_MS + 4_000L)
        val resumed = seg2.onSample(sample(10, 30))
        assertTrue(resumed.any { it is SegmentCommand.AppendSample })
        assertTrue(resumed.any { it is SegmentCommand.ResumeFromGap })
        assertFalse(seg2.isStalled)
    }

    @Test
    fun telemetryStallFinalizesAfter30Seconds() {
        val seg = TripSegmenter(config)
        seg.onSample(sample(0, 20))
        seg.onSample(sample(1, 30))
        seg.onTick(BASE_MONO_MS + 4_500L)
        assertTrue(seg.onTick(BASE_MONO_MS + 30_500L).isEmpty())
        val cmds = seg.onTick(BASE_MONO_MS + 31_000L)
        val close = cmds.single() as SegmentCommand.CloseTrip
        assertEquals(EndReason.TELEMETRY_LOST, close.reason)
        assertEquals(BASE_WALL_MS + 1_000L, close.endedAtWallMs)
        assertTrue(close.mergeEligible)
        assertFalse(seg.isActive)
    }

    @Test
    fun recordingDisabledClosesNonMergeable() {
        val seg = TripSegmenter(config)
        seg.onSample(sample(0, 20))
        val close = seg.onRecordingDisabled(BASE_MONO_MS + 5_000L, BASE_WALL_MS + 5_000L)
            .single() as SegmentCommand.CloseTrip
        assertEquals(EndReason.RECORDING_DISABLED, close.reason)
        assertFalse(close.mergeEligible)
        assertFalse(seg.isActive)
    }

    @Test
    fun shortTripPredicateUsesEitherThreshold() {
        assertTrue(TripSegmenter.isShortTrip(config, 20_000, 5.0))
        assertTrue(TripSegmenter.isShortTrip(config, 600_000, 0.2))
        assertFalse(TripSegmenter.isShortTrip(config, 30_000, 0.3))
        assertFalse(TripSegmenter.isShortTrip(config, 600_000, 4.2))
    }
}
