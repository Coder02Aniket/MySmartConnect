package com.mysmartconnect.app.trips.domain

import com.mysmartconnect.app.trips.model.EndReason
import com.mysmartconnect.app.trips.model.RideSample
import kotlin.math.abs

/** Tunable thresholds for automatic trip segmentation. */
data class TripConfig(
    val stopConfirmMs: Long = 120_000,
    val stopEpisodeMinMs: Long = 3_000,
    val maxSampleGapMs: Long = 3_000,
    val mergeWindowMs: Long = 120_000,
    val telemetryStallFinalizeMs: Long = 30_000,
    val minTripDurationMs: Long = 30_000,
    val minTripDistanceKm: Double = 0.3,
    val preRollMs: Long = 120_000,
    val linkLossFreshMs: Long = 10_000,
)

/** Commands emitted by [TripSegmenter] for the recorder/persistence layer to execute. */
sealed interface SegmentCommand {
    data class StartTrip(
        val firstSample: RideSample,
        val preRoll: List<RideSample> = emptyList(),
    ) : SegmentCommand

    data class AppendSample(val sample: RideSample) : SegmentCommand

    data class CloseTrip(
        val endedAtWallMs: Long,
        val endedAtMonoMs: Long,
        val closedAtWallMs: Long,
        val reason: EndReason,
        val mergeEligible: Boolean,
    ) : SegmentCommand

    data class EnterStalled(val monoMs: Long) : SegmentCommand

    data class ResumeFromGap(val monoMs: Long) : SegmentCommand
}

/**
 * Pure trip boundary state machine. Feed it fresh (coalesced, 1 Hz) samples plus a
 * periodic tick and link-loss / recording-off events; it emits start/append/close commands.
 *
 * No Android or IO dependencies so it can be unit tested on the JVM.
 */
class TripSegmenter(private val config: TripConfig = TripConfig()) {

    private enum class State { IDLE, ACTIVE, STALLED }

    private var state: State = State.IDLE

    // Idle odometer anchor: last odometer seen while parked with no trip open.
    private var odoAnchorKm: Double? = null

    // Active / stalled trip bookkeeping.
    private var startedAtWallMs: Long = 0L
    private var startedAtMonoMs: Long = 0L
    private var lastMovingWallMs: Long = 0L
    private var lastMovingMonoMs: Long = 0L
    private var lastSampleWallMs: Long = 0L
    private var lastSampleMonoMs: Long = 0L
    private var lastSpeedKph: Int? = null
    private var lastOdoKm: Double? = null

    val isActive: Boolean get() = state != State.IDLE
    val isStalled: Boolean get() = state == State.STALLED
    val activeStartedAtMs: Long? get() = if (state != State.IDLE) startedAtWallMs else null
    val lastMovingAtMs: Long? get() = if (state != State.IDLE) lastMovingWallMs else null
    val lastSampleAtMs: Long? get() = if (state != State.IDLE) lastSampleWallMs else null
    val lastSampleMono: Long? get() = if (state != State.IDLE) lastSampleMonoMs else null
    val lastKnownSpeedKph: Int? get() = if (state != State.IDLE) lastSpeedKph else null

    /** The odometer anchor used to detect movement while speed reads zero (e.g. pushed bike). */
    val parkedOdometerAnchorKm: Double? get() = odoAnchorKm

    fun onSample(sample: RideSample): List<SegmentCommand> {
        if (sample.isPreRoll) return emptyList()
        val t = sample.telemetry
        val speed = t.speedKph?.coerceAtLeast(0)
        val odo = t.odometerKm

        if (state == State.IDLE) {
            val movingBySpeed = speed != null && speed > 0
            val anchor = odoAnchorKm
            val movingByOdo = speed == 0 && odo != null && anchor != null && odo - anchor >= ODO_STEP_KM - EPS
            if (movingBySpeed || movingByOdo) {
                state = State.ACTIVE
                startedAtWallMs = sample.wallMs
                startedAtMonoMs = sample.monoMs
                lastMovingWallMs = sample.wallMs
                lastMovingMonoMs = sample.monoMs
                lastSampleWallMs = sample.wallMs
                lastSampleMonoMs = sample.monoMs
                lastSpeedKph = speed
                lastOdoKm = odo
                return listOf(SegmentCommand.StartTrip(sample))
            }
            if (speed == 0 && odo != null) {
                odoAnchorKm = odo
            }
            return emptyList()
        }

        // ACTIVE or STALLED
        val dt = sample.monoMs - lastSampleMonoMs
        if (dt <= 0L) return emptyList()

        val wasStalled = state == State.STALLED
        val odoAdvanced = odo != null && lastOdoKm != null && odo - lastOdoKm!! >= ODO_STEP_KM - EPS
        val moving = (speed != null && speed > 0) || odoAdvanced

        val gapTooLarge = dt > config.maxSampleGapMs

        // Decide stop-timeout before appending: a fresh zero-speed sample confirms a stop.
        if (!moving && speed == 0 && sample.monoMs - lastMovingMonoMs >= config.stopConfirmMs) {
            val commands = buildList {
                if (wasStalled) add(SegmentCommand.ResumeFromGap(sample.monoMs))
                add(
                    SegmentCommand.CloseTrip(
                        endedAtWallMs = lastMovingWallMs,
                        endedAtMonoMs = lastMovingMonoMs,
                        closedAtWallMs = sample.wallMs,
                        reason = EndReason.STOP_TIMEOUT,
                        mergeEligible = false,
                    ),
                )
            }
            resetToIdle(anchor = odo)
            return commands
        }

        val commands = mutableListOf<SegmentCommand>()
        commands += SegmentCommand.AppendSample(sample)
        if (wasStalled) commands += SegmentCommand.ResumeFromGap(sample.monoMs)

        lastSampleWallMs = sample.wallMs
        lastSampleMonoMs = sample.monoMs
        lastSpeedKph = speed
        if (odo != null) lastOdoKm = odo
        if (moving) {
            lastMovingWallMs = sample.wallMs
            lastMovingMonoMs = sample.monoMs
        }
        state = State.ACTIVE
        // A gap larger than maxSampleGapMs simply stays in the raw samples; the analyzer
        // attributes it to gapMs and excludes it from metrics/histograms.
        if (gapTooLarge) {
            // no synthetic stopped/moving time is generated for the skipped interval
        }
        return commands
    }

    /** Periodic tick (e.g. once per second) used to detect stalled telemetry. */
    fun onTick(monoMs: Long): List<SegmentCommand> {
        return when (state) {
            State.IDLE -> emptyList()
            State.ACTIVE -> {
                if (monoMs - lastSampleMonoMs > config.maxSampleGapMs) {
                    state = State.STALLED
                    listOf(SegmentCommand.EnterStalled(monoMs))
                } else {
                    emptyList()
                }
            }
            State.STALLED -> {
                if (monoMs - lastSampleMonoMs >= config.telemetryStallFinalizeMs) {
                    val close = SegmentCommand.CloseTrip(
                        endedAtWallMs = lastMovingWallMs,
                        endedAtMonoMs = lastMovingMonoMs,
                        closedAtWallMs = wallFromMono(monoMs),
                        reason = EndReason.TELEMETRY_LOST,
                        mergeEligible = true,
                    )
                    resetToIdle(anchor = lastOdoKm)
                    listOf(close)
                } else {
                    emptyList()
                }
            }
        }
    }

    /** BLE link dropped or the session ended. Closes immediately for crash safety. */
    fun onLinkLost(monoMs: Long, wallMs: Long): List<SegmentCommand> {
        if (state == State.IDLE) return emptyList()
        val sampleAge = (monoMs - lastSampleMonoMs).coerceAtLeast(0L)
        val wasStationary = sampleAge <= config.linkLossFreshMs && lastSpeedKph == 0
        val close = SegmentCommand.CloseTrip(
            endedAtWallMs = lastMovingWallMs,
            endedAtMonoMs = lastMovingMonoMs,
            closedAtWallMs = wallMs,
            reason = if (wasStationary) {
                EndReason.DISCONNECT_STATIONARY
            } else {
                EndReason.DISCONNECT_UNKNOWN
            },
            mergeEligible = true,
        )
        resetToIdle(anchor = lastOdoKm)
        return listOf(close)
    }

    /** User turned automatic recording off. Not merge-eligible. */
    fun onRecordingDisabled(monoMs: Long, wallMs: Long): List<SegmentCommand> {
        if (state == State.IDLE) return emptyList()
        val close = SegmentCommand.CloseTrip(
            endedAtWallMs = lastMovingWallMs,
            endedAtMonoMs = lastMovingMonoMs,
            closedAtWallMs = wallMs,
            reason = EndReason.RECORDING_DISABLED,
            mergeEligible = false,
        )
        resetToIdle(anchor = lastOdoKm)
        return listOf(close)
    }

    /** Reset all active state (used after process recovery and by tests). */
    fun reset() {
        state = State.IDLE
        odoAnchorKm = null
        startedAtWallMs = 0L
        startedAtMonoMs = 0L
        lastMovingWallMs = 0L
        lastMovingMonoMs = 0L
        lastSampleWallMs = 0L
        lastSampleMonoMs = 0L
        lastSpeedKph = null
        lastOdoKm = null
    }

    private fun wallFromMono(monoMs: Long): Long =
        lastSampleWallMs + (monoMs - lastSampleMonoMs).coerceAtLeast(0L)

    private fun resetToIdle(anchor: Double?) {
        state = State.IDLE
        odoAnchorKm = anchor
        startedAtWallMs = 0L
        startedAtMonoMs = 0L
        lastMovingWallMs = 0L
        lastMovingMonoMs = 0L
        lastSampleWallMs = 0L
        lastSampleMonoMs = 0L
        lastSpeedKph = null
        lastOdoKm = null
    }

    companion object {
        const val ODO_STEP_KM = 0.1
        private const val EPS = 1e-6

        /** True when a trip fails either keep threshold (duration OR distance). */
        fun isShortTrip(config: TripConfig, durationMs: Long, distanceKm: Double): Boolean {
            val belowDuration = durationMs < config.minTripDurationMs
            val belowDistance = distanceKm < config.minTripDistanceKm
            return belowDuration || belowDistance
        }

        fun almostEqual(a: Double, b: Double, tolerance: Double = 1e-6): Boolean = abs(a - b) <= tolerance
    }
}
