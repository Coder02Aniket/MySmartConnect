package com.mysmartconnect.app.trips

import android.content.Context
import android.os.SystemClock
import com.mysmartconnect.app.ble.BleManager
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.data.AppPrefs
import com.mysmartconnect.app.data.TripRepository
import com.mysmartconnect.app.trips.domain.SegmentCommand
import com.mysmartconnect.app.trips.domain.TripConfig
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.domain.TripSegmenter
import com.mysmartconnect.app.trips.model.EndReason
import com.mysmartconnect.app.trips.model.RecorderSnapshot
import com.mysmartconnect.app.trips.model.RideSample
import com.mysmartconnect.protocol.RoninTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Application-scoped automatic trip recorder.
 *
 * Observes the process-wide [BleManager] state, coalesces fresh telemetry to a 1 Hz sample
 * stream, keeps a 120 s stationary pre-roll ring for warm-up analysis and serializes all
 * segmenter commands through a single actor coroutine so DB writes never race.
 */
class TripRecorder(
    context: Context,
    private val ble: BleManager,
    private val repository: TripRepository,
    private val prefs: AppPrefs,
    private val scope: CoroutineScope,
    private val config: TripConfig = TripConfig(),
) {
    private val appContext = context.applicationContext
    private val segmenter = TripSegmenter(config)
    private val channel = Channel<RecorderEvent>(Channel.UNLIMITED)
    private val preRoll = ArrayDeque<RideSample>()

    private val _snapshot = MutableStateFlow(RecorderSnapshot())
    val snapshot: StateFlow<RecorderSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var recordingEnabled: Boolean = prefs.isTripRecordingEnabled

    @Volatile
    private var started = false

    // Actor-confined state
    private var linked: Boolean = false
    private var bikeAddress: String? = null
    private var lastRecordedSeq: Long = -1L
    private var activeTripId: Long? = null
    private var activeStartedAtMs: Long? = null
    private var activeStartOdoKm: Double? = null
    private var activeSampleCount: Int = 0
    private var lastSampleWallMs: Long? = null
    private var lastSampleMonoMs: Long? = null
    private var lastOdoKm: Double? = null
    private var status: String = "Idle"

    fun start() {
        if (started) return
        started = true
        scope.launch { runActor() }
        scope.launch {
            prefs.tripRecordingEnabled.collect { enabled ->
                recordingEnabled = enabled
                channel.send(RecorderEvent.RecordingChanged(enabled))
            }
        }
        scope.launch {
            ble.state
                .map { s -> LinkSignal(s.connectionState == ConnectionState.Connected && s.notificationsEnabled, s.connectedAddress) }
                .distinctUntilChanged()
                .collect { sig ->
                    channel.send(RecorderEvent.Link(sig.linked, sig.address))
                }
        }
        scope.launch {
            while (isActive) {
                delay(1_000L)
                channel.send(RecorderEvent.Tick(SystemClock.elapsedRealtime(), System.currentTimeMillis()))
            }
        }
    }

    private suspend fun runActor() {
        try {
            val recovered = repository.recoverInterruptedTrips()
            if (recovered > 0) {
                status = "Recovered $recovered interrupted trip${if (recovered == 1) "" else "s"}"
            }
        } catch (_: Throwable) {
        }
        status = if (!recordingEnabled) "Recording off" else if (linked) "Waiting for movement" else "Idle"
        publishSnapshot()
        for (event in channel) {
            try {
                when (event) {
                    is RecorderEvent.Link -> handleLink(event)
                    is RecorderEvent.Tick -> handleTick(event)
                    is RecorderEvent.RecordingChanged -> handleRecordingChanged(event.enabled)
                }
            } catch (_: Throwable) {
                // Keep the actor alive even if a single DB operation fails.
            }
        }
    }

    private suspend fun handleLink(event: RecorderEvent.Link) {
        val nowMono = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        bikeAddress = event.address
        val wasLinked = linked
        linked = event.linked

        if (wasLinked && !event.linked) {
            lastRecordedSeq = -1L
            preRoll.clear()
            val cmds = segmenter.onLinkLost(nowMono, nowWall)
            execute(cmds)
            if (activeTripId == null && status == "Recording") status = "Idle"
            publishSnapshot()
            return
        }
        if (!event.linked) {
            preRoll.clear()
            lastRecordedSeq = -1L
            if (activeTripId == null && recordingEnabled) status = "Idle"
            publishSnapshot()
            return
        }
        // Freshly linked session: do not reset telemetrySeq; wait for the next fresh frame.
        lastRecordedSeq = -1L
        if (activeTripId == null) {
            status = if (recordingEnabled) "Waiting for movement" else "Recording off"
        }
        publishSnapshot()
    }

    private suspend fun handleTick(event: RecorderEvent.Tick) {
        val state = ble.state.value
        val nowMono = event.monoMs
        val nowWall = event.wallMs

        // Stalled detection / telemetry-lost finalization runs regardless of sampling.
        execute(segmenter.onTick(nowMono))

        if (recordingEnabled && linked) {
            val seq = state.telemetrySeq
            val updatedAt = state.telemetryUpdatedAtElapsedMs
            val freshEnough = updatedAt > 0L && (nowMono - updatedAt) in 0L..config.maxSampleGapMs
            if (seq > 0L && seq != lastRecordedSeq && freshEnough) {
                lastRecordedSeq = seq
                val sample = RideSample(
                    wallMs = nowWall,
                    monoMs = nowMono,
                    telemetry = state.telemetry,
                )
                state.telemetry.odometerKm?.let { lastOdoKm = it }
                val wasActive = segmenter.isActive
                val cmds = segmenter.onSample(sample)
                val startsTrip = cmds.any { it is SegmentCommand.StartTrip }
                if (!wasActive && !startsTrip) {
                    // Idle: keep a 120 s ring of stationary, plausibly-running samples.
                    if ((sample.telemetry.speedKph ?: 0) == 0 && isPlausiblyRunning(sample.telemetry)) {
                        preRoll.addLast(sample.copy(isPreRoll = true))
                        prunePreRoll(nowMono)
                    }
                }
                execute(cmds)
            }
        }
        publishSnapshot()
    }

    private suspend fun handleRecordingChanged(enabled: Boolean) {
        recordingEnabled = enabled
        val nowMono = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        if (!enabled) {
            preRoll.clear()
            execute(segmenter.onRecordingDisabled(nowMono, nowWall))
            if (activeTripId == null) status = "Recording off"
        } else {
            if (activeTripId == null) status = if (linked) "Waiting for movement" else "Idle"
        }
        publishSnapshot()
    }

    private suspend fun execute(commands: List<SegmentCommand>) {
        for (cmd in commands) {
            when (cmd) {
                is SegmentCommand.StartTrip -> {
                    val pre = if (cmd.preRoll.isNotEmpty()) cmd.preRoll else preRoll.toList()
                    preRoll.clear()
                    val first = cmd.firstSample
                    val opened = repository.openTrip(
                        firstSample = first,
                        preRoll = pre,
                        bikeAddress = bikeAddress,
                        clusterMac = first.telemetry.clusterMac,
                        utcOffsetMin = TripFormat.utcOffsetMinutesAt(first.wallMs),
                        nowWallMs = first.wallMs,
                    )
                    activeTripId = opened.tripId
                    activeStartedAtMs = opened.startedAtMs
                    activeStartOdoKm = first.telemetry.odometerKm
                        ?: pre.lastOrNull { it.telemetry.odometerKm != null }?.telemetry?.odometerKm
                    activeSampleCount = opened.initialSampleCount
                    lastSampleWallMs = first.wallMs
                    lastSampleMonoMs = first.monoMs
                    lastOdoKm = first.telemetry.odometerKm ?: lastOdoKm
                    status = "Recording"
                    publishSnapshot()
                }

                is SegmentCommand.AppendSample -> {
                    val tripId = activeTripId
                    if (tripId != null) {
                        if (repository.appendSample(tripId, cmd.sample)) {
                            activeSampleCount += 1
                        }
                    }
                    lastSampleWallMs = cmd.sample.wallMs
                    lastSampleMonoMs = cmd.sample.monoMs
                    cmd.sample.telemetry.odometerKm?.let { lastOdoKm = it }
                    status = "Recording"
                }

                is SegmentCommand.CloseTrip -> {
                    val tripId = activeTripId
                    if (tripId != null) {
                        repository.closeTrip(
                            tripId = tripId,
                            endedAtWallMs = cmd.endedAtWallMs,
                            closedAtWallMs = cmd.closedAtWallMs,
                            reason = cmd.reason,
                            mergeEligible = cmd.mergeEligible,
                        )
                    }
                    activeTripId = null
                    activeStartedAtMs = null
                    activeStartOdoKm = null
                    activeSampleCount = 0
                    lastSampleWallMs = null
                    lastSampleMonoMs = null
                    status = when (cmd.reason) {
                        EndReason.STOP_TIMEOUT -> "Trip saved"
                        EndReason.DISCONNECT_STATIONARY,
                        EndReason.DISCONNECT_UNKNOWN,
                        -> "Link lost — trip saved"
                        EndReason.TELEMETRY_LOST -> "Telemetry lost — trip saved"
                        EndReason.RECORDING_DISABLED -> "Recording off — trip saved"
                        EndReason.PROCESS_RESTART -> "Recovered"
                    }
                }

                is SegmentCommand.EnterStalled -> status = "Telemetry stalled — waiting…"
                is SegmentCommand.ResumeFromGap -> status = "Recording"
            }
        }
        if (commands.isNotEmpty()) publishSnapshot()
    }

    private fun isPlausiblyRunning(t: RoninTelemetry): Boolean {
        val speed = t.speedKph ?: 0
        val rpm = t.rpm ?: 0
        val charging = (t.batteryVoltage ?: 0.0) >= 13.0
        return speed > 0 || rpm > 0 || charging
    }

    private fun prunePreRoll(nowMonoMs: Long) {
        while (preRoll.isNotEmpty() && nowMonoMs - preRoll.first().monoMs > config.preRollMs) {
            preRoll.removeFirst()
        }
        val maxSamples = (config.preRollMs / 1000L + 5L).toInt()
        while (preRoll.size > maxSamples) {
            preRoll.removeFirst()
        }
    }

    private fun publishSnapshot() {
        val active = activeTripId != null
        val startedAt = activeStartedAtMs
        val elapsed = if (active && startedAt != null && lastSampleWallMs != null) {
            (lastSampleWallMs!! - startedAt).coerceAtLeast(0L)
        } else {
            0L
        }
        val distance = if (active) {
            val startOdo = activeStartOdoKm
            val lastOdo = lastOdoKm
            if (startOdo != null && lastOdo != null && lastOdo >= startOdo) lastOdo - startOdo else 0.0
        } else {
            0.0
        }
        _snapshot.value = RecorderSnapshot(
            recordingEnabled = recordingEnabled,
            activeTripId = activeTripId,
            activeStartedAtMs = startedAt,
            elapsedMs = elapsed,
            distanceKm = distance,
            lastSampleWallMs = lastSampleWallMs,
            lastSampleMonoMs = lastSampleMonoMs,
            sampleCount = activeSampleCount,
            linked = linked,
            status = status,
        )
    }

    private sealed interface RecorderEvent {
        data class Link(val linked: Boolean, val address: String?) : RecorderEvent
        data class Tick(val monoMs: Long, val wallMs: Long) : RecorderEvent
        data class RecordingChanged(val enabled: Boolean) : RecorderEvent
    }

    private data class LinkSignal(val linked: Boolean, val address: String?)
}
