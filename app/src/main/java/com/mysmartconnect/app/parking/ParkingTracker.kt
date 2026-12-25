package com.mysmartconnect.app.parking

import android.content.Context
import android.os.SystemClock
import com.mysmartconnect.app.ClusterLinkService
import com.mysmartconnect.app.ble.BleManager
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.data.AppPrefs
import com.mysmartconnect.app.data.TripRepository
import com.mysmartconnect.app.nav.LiveNavBridge
import com.mysmartconnect.app.parking.domain.ParkingCommand
import com.mysmartconnect.app.parking.domain.ParkingStateMachine
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.model.RideSample
import com.mysmartconnect.protocol.RoninTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Application-scoped parking capture coordinator. Owns the pure [ParkingStateMachine] and
 * drives the offline [AndroidLocationSource] + [TripRepository].
 *
 * All state-machine access is confined to one limited dispatcher so BLE events, ticks,
 * location callbacks and manual saves can never race.
 *
 * Nothing is requested or stored while "Save parked location" is off (the default) or when
 * fine location permission is missing.
 */
class ParkingTracker(
    context: Context,
    private val ble: BleManager,
    private val repository: TripRepository,
    private val prefs: AppPrefs,
    private val locationSource: AndroidLocationSource,
    private val scope: CoroutineScope,
    private val config: ParkingConfig = ParkingConfig(),
) {
    private val appContext = context.applicationContext
    private val dispatcher = Dispatchers.Default.limitedParallelism(1)
    private val stateMachine = ParkingStateMachine(config)

    private val _snapshot = MutableStateFlow(
        ParkingTrackerSnapshot(
            parkingEnabled = prefs.isParkingEnabled,
            hasFinePermission = ParkingPermissions.hasFineLocation(appContext),
            lastMessage = initialMessage(prefs.isParkingEnabled, ParkingPermissions.hasFineLocation(appContext)),
        ),
    )
    val snapshot: StateFlow<ParkingTrackerSnapshot> = _snapshot.asStateFlow()

    // Dispatcher-confined state
    private var enabled: Boolean = prefs.isParkingEnabled
    private var hasPermission: Boolean = ParkingPermissions.hasFineLocation(appContext)
    private var linked: Boolean = false
    private var lastTelemetrySeq: Long = -1L
    private var lastOdoKm: Double? = null
    private var requestJob: Job? = null
    private var requestEpisodeId: Long = -1L
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch(dispatcher) {
            enabled = prefs.isParkingEnabled
            hasPermission = ParkingPermissions.hasFineLocation(appContext)
            stateMachine.configure(enabled, hasPermission)
            updateSnapshot()

            launch {
                prefs.parkingEnabled.collect { newEnabled -> handleEnabledChanged(newEnabled) }
            }
            launch {
                ble.state
                    .map { s ->
                        LinkView(
                            linked = s.connectionState == ConnectionState.Connected && s.notificationsEnabled,
                            telemetrySeq = s.telemetrySeq,
                            updatedElapsedMs = s.telemetryUpdatedAtElapsedMs,
                            updatedWallMs = s.telemetryUpdatedAtWallMs,
                            telemetry = s.telemetry,
                        )
                    }
                    .distinctUntilChanged()
                    .collect { view -> handleBleState(view) }
            }
            launch {
                while (isActive) {
                    delay(1_000L)
                    handleTick()
                }
            }
        }
    }

    /** Re-checks location permission after returning from settings or a permission prompt. */
    fun refreshPermissionState() {
        scope.launch(dispatcher) {
            val newPermission = ParkingPermissions.hasFineLocation(appContext)
            val changed = newPermission != hasPermission
            hasPermission = newPermission
            if (!hasPermission) cancelRequest()
            stateMachine.configure(enabled, hasPermission)
            if (changed) ClusterLinkService.refresh(appContext)
            updateSnapshot()
        }
    }

    /**
     * Manual "Save parked spot". Tries a fresh one-shot fix (~15 s) and falls back to a
     * clearly labelled last-known fix only when it is recent and reasonably accurate.
     */
    suspend fun saveManualSpot(): ManualSaveResult = withContext(dispatcher) {
        hasPermission = ParkingPermissions.hasFineLocation(appContext)
        val nowWall = System.currentTimeMillis()
        if (!enabled || !hasPermission) {
            return@withContext stateMachine.createManualSpot(
                fix = null,
                isFallback = false,
                nowWallMs = nowWall,
                enabled = enabled,
                hasFinePermission = hasPermission,
            )
        }
        val odometer = lastOdoKm
        val tripId = repository.tripIdForParkingLink(nowWall)
        val roadHint = currentRoadHint()

        val freshFix = locationSource.currentFix(MANUAL_FIX_TIMEOUT_MS)
        val freshResult = stateMachine.createManualSpot(
            fix = freshFix,
            isFallback = false,
            nowWallMs = System.currentTimeMillis(),
            enabled = enabled,
            hasFinePermission = hasPermission,
            odometerKm = odometer,
            tripId = tripId,
            roadName = roadHint,
        )
        if (freshResult is ManualSaveResult.Saved) {
            return@withContext persistManualSpot(freshResult.spot)
        }
        if (freshFix == null) {
            val lastKnown = locationSource.lastKnownFix()
            if (lastKnown != null) {
                val fallbackResult = stateMachine.createManualSpot(
                    fix = lastKnown,
                    isFallback = true,
                    nowWallMs = System.currentTimeMillis(),
                    enabled = enabled,
                    hasFinePermission = hasPermission,
                    odometerKm = odometer,
                    tripId = tripId,
                    roadName = roadHint,
                )
                if (fallbackResult is ManualSaveResult.Saved) {
                    return@withContext persistManualSpot(fallbackResult.spot)
                }
                return@withContext fallbackResult
            }
        }
        freshResult
    }

    private suspend fun persistManualSpot(spot: ParkedSpot): ManualSaveResult {
        val savedId = try {
            repository.saveParkedSpot(spot, config.maxSpots)
        } catch (_: Throwable) {
            -1L
        }
        if (savedId < 0L) {
            return ManualSaveResult.Failed("Could not save the parked spot. Try again.")
        }
        val saved = spot.copy(id = savedId)
        val message = if (spot.trigger == ParkingTrigger.MANUAL_FALLBACK) {
            "Saved last-known location (${TripFormat.formatAge(spot.fixAgeMs)} old, ±${spot.accuracyM.toInt()} m)."
        } else {
            "Parked location saved (${spot.quality.label}, ±${spot.accuracyM.toInt()} m)."
        }
        _snapshot.update { prev ->
            prev.copy(
                lastSavedAtMs = spot.savedAtMs,
                lastSavedSpotId = savedId,
                lastSavedApprox = spot.quality == ParkingQuality.APPROXIMATE,
                lastMessage = message,
            )
        }
        return ManualSaveResult.Saved(saved)
    }

    private fun handleEnabledChanged(newEnabled: Boolean) {
        enabled = newEnabled
        val newPermission = ParkingPermissions.hasFineLocation(appContext)
        hasPermission = newPermission
        if (!enabled) cancelRequest()
        stateMachine.configure(enabled, hasPermission)
        ClusterLinkService.refresh(appContext)
        updateSnapshot()
    }

    private suspend fun handleBleState(view: LinkView) {
        val nowMono = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        view.telemetry.odometerKm?.let { lastOdoKm = it }

        val wasLinked = linked
        linked = view.linked
        if (wasLinked && !view.linked) {
            // Link dropped: decide auto-save from the current stationary episode.
            cancelRequest()
            lastTelemetrySeq = -1L
            handleLinkLost(nowMono, nowWall)
            return
        }
        if (view.linked) {
            if (!wasLinked) {
                // Seed with the current sequence so a stale frame from before the reconnect is
                // never treated as a fresh zero-speed sample.
                lastTelemetrySeq = view.telemetrySeq
            }
            val age = nowMono - view.updatedElapsedMs
            val isFresh = view.telemetrySeq > 0L &&
                view.telemetrySeq != lastTelemetrySeq &&
                view.updatedElapsedMs > 0L &&
                age in 0L..config.staleSampleMs
            if (isFresh) {
                lastTelemetrySeq = view.telemetrySeq
                val sample = RideSample(
                    wallMs = view.updatedWallMs,
                    monoMs = view.updatedElapsedMs,
                    telemetry = view.telemetry,
                )
                handleCommands(
                    stateMachine.onSample(
                        sample = sample,
                        connected = true,
                        enabled = enabled,
                        hasFinePermission = hasPermission,
                    ),
                )
            } else {
                // Newly linked session without a fresh frame yet: apply gates only.
                handleCommands(
                    stateMachine.onSample(
                        sample = null,
                        connected = true,
                        enabled = enabled,
                        hasFinePermission = hasPermission,
                    ),
                )
            }
        } else {
            handleCommands(
                stateMachine.onSample(
                    sample = null,
                    connected = false,
                    enabled = enabled,
                    hasFinePermission = hasPermission,
                ),
            )
        }
        updateSnapshot()
    }

    private fun handleTick() {
        if (!enabled) return
        handleCommands(
            stateMachine.onTick(
                monoMs = SystemClock.elapsedRealtime(),
                enabled = enabled,
                hasFinePermission = hasPermission,
            ),
        )
        updateSnapshot()
    }

    private fun handleCommands(commands: List<ParkingCommand>) {
        for (cmd in commands) {
            when (cmd) {
                is ParkingCommand.RequestLocation -> launchRequest(cmd.episodeId, cmd.timeoutMs)
                is ParkingCommand.ClearEpisode -> cancelRequest()
            }
        }
    }

    private fun launchRequest(episodeId: Long, windowMs: Long) {
        if (requestJob?.isActive == true && requestEpisodeId == episodeId) return
        requestJob?.cancel()
        requestEpisodeId = episodeId
        val perRequestTimeout = windowMs.coerceIn(3_000L, REQUEST_TIMEOUT_MS)
        requestJob = scope.launch(dispatcher) {
            val fix = locationSource.currentFix(perRequestTimeout)
            val best = fix ?: locationSource.lastKnownFix()
            if (best != null && stateMachine.isStationary && stateMachine.episodeId == episodeId) {
                if (stateMachine.onFix(best, System.currentTimeMillis())) {
                    updateSnapshot()
                }
            }
        }
    }

    private fun cancelRequest() {
        requestJob?.cancel()
        requestJob = null
        requestEpisodeId = -1L
    }

    private suspend fun handleLinkLost(nowMono: Long, nowWall: Long) {
        cancelRequest()
        // Decide synchronously on the confined dispatcher before any suspension, so a fast
        // reconnect cannot be mistaken for the episode that just ended.
        val spot = stateMachine.onLinkLost(
            nowMonoMs = nowMono,
            nowWallMs = nowWall,
            enabled = enabled,
            hasFinePermission = hasPermission,
            odometerKm = lastOdoKm,
            tripId = null,
            roadName = currentRoadHint(),
        )
        if (spot == null) {
            val message = when {
                !enabled -> "Parking saving is off."
                !hasPermission -> "Location permission missing — no parked spot saved."
                else -> "Link lost — no usable parked location was saved."
            }
            updateSnapshot(messageOverride = message)
            return
        }
        val tripId = try {
            repository.tripIdForParkingLink(nowWall)
        } catch (_: Throwable) {
            null
        }
        val toSave = if (tripId != null) spot.copy(tripId = tripId) else spot
        val savedId = try {
            repository.saveParkedSpot(toSave, config.maxSpots)
        } catch (_: Throwable) {
            -1L
        }
        if (savedId >= 0L) {
            val message = if (spot.quality == ParkingQuality.GOOD) {
                "Parked location saved (±${spot.accuracyM.toInt()} m)."
            } else {
                "Approximate parked location saved (±${spot.accuracyM.toInt()} m)."
            }
            _snapshot.update { prev ->
                prev.copy(
                    stationary = false,
                    hasEpisodeFix = false,
                    episodeFixAccuracyM = null,
                    episodeFixAgeMs = null,
                    episodeStrongFix = false,
                    lastSavedAtMs = spot.savedAtMs,
                    lastSavedSpotId = savedId,
                    lastSavedApprox = spot.quality == ParkingQuality.APPROXIMATE,
                    lastMessage = message,
                )
            }
        } else {
            updateSnapshot(messageOverride = "Link lost — parked location could not be saved.")
        }
    }

    private fun currentRoadHint(): String? {
        val nav = LiveNavBridge.state.value
        return if (nav.active) nav.guidance?.roadName else null
    }

    private fun initialMessage(isEnabled: Boolean, hasPermission: Boolean): String = when {
        !isEnabled -> "Parking saving is off"
        !hasPermission -> "Location permission needed for parked spots"
        else -> "Parking on — waiting for a stationary stop"
    }

    private fun updateSnapshot(messageOverride: String? = null) {
        val nowWall = System.currentTimeMillis()
        val best = stateMachine.currentBestFix
        val stationary = stateMachine.isStationary
        val defaultMessage: String = when {
            !enabled -> "Parking saving is off"
            !hasPermission -> "Location permission needed for parked spots"
            stationary && best != null -> "Stationary — fix ready (±${best.accuracyM.toInt()} m)"
            stationary -> "Stationary — finding location…"
            else -> "Parking on — waiting for a stationary stop"
        }
        _snapshot.update { prev ->
            prev.copy(
                parkingEnabled = enabled,
                hasFinePermission = hasPermission,
                stationary = stationary,
                hasEpisodeFix = best != null,
                episodeFixAccuracyM = best?.accuracyM,
                episodeFixAgeMs = best?.let { (nowWall - it.wallMs).coerceAtLeast(0L) },
                episodeStrongFix = stateMachine.hasStrongFix,
                lastMessage = messageOverride ?: defaultMessage,
            )
        }
    }

    private data class LinkView(
        val linked: Boolean,
        val telemetrySeq: Long,
        val updatedElapsedMs: Long,
        val updatedWallMs: Long,
        val telemetry: RoninTelemetry,
    )

    companion object {
        private const val MANUAL_FIX_TIMEOUT_MS = 15_000L
        private const val REQUEST_TIMEOUT_MS = 15_000L
    }
}
