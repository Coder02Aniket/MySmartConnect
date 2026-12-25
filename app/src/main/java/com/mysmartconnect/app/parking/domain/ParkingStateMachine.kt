package com.mysmartconnect.app.parking.domain

import com.mysmartconnect.app.parking.LocationFix
import com.mysmartconnect.app.parking.ManualSaveResult
import com.mysmartconnect.app.parking.ParkedSpot
import com.mysmartconnect.app.parking.ParkingConfig
import com.mysmartconnect.app.parking.ParkingQuality
import com.mysmartconnect.app.parking.ParkingTrigger
import com.mysmartconnect.app.parking.RoadNameSanitizer
import com.mysmartconnect.app.trips.model.RideSample

/** Commands emitted by [ParkingStateMachine] for the Android location tracker to execute. */
sealed interface ParkingCommand {
    data class RequestLocation(val episodeId: Long, val timeoutMs: Long) : ParkingCommand
    data class ClearEpisode(val episodeId: Long) : ParkingCommand
}

/**
 * Pure parked-location decision logic.
 *
 * Rules:
 *  - Disabled when parking saving is off or fine location permission is missing.
 *  - Stationary episode begins on the first fresh connected sample with speed == 0.
 *  - Fixes are accepted only while the bike remains stationary in the current episode.
 *  - Auto-save only when the BLE link drops after a fresh zero-speed sample (<= 10 s),
 *    using the best fix captured during that stationary episode.
 *  - Manual save uses a fresh fix or a labelled "last known" fallback; never a silent wrong pin.
 */
class ParkingStateMachine(private val config: ParkingConfig = ParkingConfig()) {

    enum class Phase { DISABLED, IDLE, STATIONARY }

    var phase: Phase = Phase.DISABLED
        private set

    private var episodeCounter: Long = 0L
    val episodeId: Long get() = episodeCounter
    var episodeStartMonoMs: Long = 0L
        private set
    var episodeStartWallMs: Long = 0L
        private set
    private var lastFreshMonoMs: Long = 0L
    private var lastFreshWallMs: Long = 0L
    private var lastSpeedKph: Int? = null
    private var lastRequestMonoMs: Long = 0L
    private var bestFix: LocationFix? = null
    private var newestFix: LocationFix? = null

    val isStationary: Boolean get() = phase == Phase.STATIONARY
    val currentBestFix: LocationFix? get() = bestFix
    val currentNewestFix: LocationFix? get() = newestFix
    val lastFreshSampleMonoMs: Long get() = lastFreshMonoMs
    val lastKnownSpeedKph: Int? get() = lastSpeedKph
    val hasStrongFix: Boolean get() = bestFix?.let { it.accuracyM <= config.strongFixAccuracyM } == true

    /** Applies the enabled + permission gates. Returns true when parking capture may run. */
    fun configure(enabled: Boolean, hasFinePermission: Boolean): Boolean {
        val active = enabled && hasFinePermission
        if (!active) {
            if (phase == Phase.STATIONARY) {
                episodeCounter++
            }
            phase = Phase.DISABLED
            clearFixes()
            return false
        }
        if (phase == Phase.DISABLED) {
            phase = Phase.IDLE
        }
        return true
    }

    /**
     * Feed the latest fresh, connected telemetry sample (or null when no new sample).
     * Returns commands to start/clear location requests.
     */
    fun onSample(
        sample: RideSample?,
        connected: Boolean,
        enabled: Boolean,
        hasFinePermission: Boolean,
    ): List<ParkingCommand> {
        if (!enabled || !hasFinePermission) {
            val commands = clearIfStationary()
            phase = Phase.DISABLED
            clearFixes()
            return commands
        }
        if (phase == Phase.DISABLED) phase = Phase.IDLE
        if (!connected || sample == null) return emptyList()

        val speed = sample.telemetry.speedKph
        if (speed == 0) {
            if (phase != Phase.STATIONARY) {
                episodeCounter++
                phase = Phase.STATIONARY
                episodeStartMonoMs = sample.monoMs
                episodeStartWallMs = sample.wallMs
                lastFreshMonoMs = sample.monoMs
                lastFreshWallMs = sample.wallMs
                lastSpeedKph = 0
                lastRequestMonoMs = sample.monoMs
                clearFixes()
                return listOf(ParkingCommand.RequestLocation(episodeCounter, config.fixAttemptWindowMs))
            }
            lastFreshMonoMs = sample.monoMs
            lastFreshWallMs = sample.wallMs
            lastSpeedKph = 0
            return emptyList()
        }

        // Moving (or unknown speed): stationary episode ends and its fixes are discarded.
        val commands = clearIfStationary()
        if (phase == Phase.STATIONARY || phase == Phase.DISABLED) {
            phase = if (enabled && hasFinePermission) Phase.IDLE else Phase.DISABLED
        }
        lastFreshMonoMs = sample.monoMs
        lastFreshWallMs = sample.wallMs
        lastSpeedKph = speed
        return commands
    }

    /**
     * Periodic tick while stationary: ask for additional one-shot fixes (to improve accuracy)
     * until the 60 s attempt window expires or a strong fix (<= 30 m) is captured.
     */
    fun onTick(monoMs: Long, enabled: Boolean, hasFinePermission: Boolean): List<ParkingCommand> {
        if (!enabled || !hasFinePermission) {
            val commands = clearIfStationary()
            phase = Phase.DISABLED
            clearFixes()
            return commands
        }
        if (phase != Phase.STATIONARY) return emptyList()
        val withinWindow = monoMs - episodeStartMonoMs <= config.fixAttemptWindowMs
        if (!withinWindow) return emptyList()
        if (bestFix != null && bestFix!!.accuracyM <= config.strongFixAccuracyM) return emptyList()
        if (monoMs - lastRequestMonoMs < config.fixRequestIntervalMs) return emptyList()
        lastRequestMonoMs = monoMs
        return listOf(ParkingCommand.RequestLocation(episodeCounter, config.fixAttemptWindowMs))
    }

    /**
     * Offer a platform fix. Returns true when it was accepted into the current stationary
     * episode. Fixes captured before the bike stopped (or while moving) are rejected.
     */
    fun onFix(fix: LocationFix, nowWallMs: Long): Boolean {
        if (phase != Phase.STATIONARY) return false
        if (!fix.isValid) return false
        val age = fix.ageMs(nowWallMs)
        if (age > config.maxFixAgeMs) return false
        if (fix.accuracyM > config.approxAccuracyM) return false
        if (fix.wallMs < episodeStartWallMs - config.episodeFixStartToleranceMs) return false
        val currentBest = bestFix
        if (currentBest == null ||
            fix.accuracyM < currentBest.accuracyM ||
            (fix.accuracyM == currentBest.accuracyM && fix.wallMs > currentBest.wallMs)
        ) {
            bestFix = fix
        }
        val currentNewest = newestFix
        if (currentNewest == null || fix.wallMs >= currentNewest.wallMs) {
            newestFix = fix
        }
        return true
    }

    /**
     * Called when the BLE link is lost. Returns a [ParkedSpot] ready to persist when the
     * bike was freshly confirmed stationary and this episode has an acceptable fix.
     */
    fun onLinkLost(
        nowMonoMs: Long,
        nowWallMs: Long,
        enabled: Boolean,
        hasFinePermission: Boolean,
        odometerKm: Double? = null,
        tripId: Long? = null,
        roadName: String? = null,
    ): ParkedSpot? {
        if (!enabled || !hasFinePermission) {
            phase = Phase.DISABLED
            clearFixes()
            return null
        }
        if (phase != Phase.STATIONARY) {
            phase = Phase.IDLE
            clearFixes()
            return null
        }
        val freshAge = nowMonoMs - lastFreshMonoMs
        val freshZeroSpeed = lastSpeedKph == 0 && freshAge >= 0L && freshAge <= config.staleSampleMs
        var spot: ParkedSpot? = null
        if (freshZeroSpeed) {
            val fix = pickBestAcceptableFix(nowWallMs)
            if (fix != null) {
                val age = fix.ageMs(nowWallMs)
                val good = fix.accuracyM <= config.goodAccuracyM && age <= config.goodAgeMs
                spot = ParkedSpot(
                    savedAtMs = nowWallMs,
                    lat = fix.lat,
                    lon = fix.lon,
                    accuracyM = fix.accuracyM,
                    fixWallMs = fix.wallMs,
                    fixAgeMs = age,
                    provider = fix.provider,
                    trigger = if (good) ParkingTrigger.AUTO_DISCONNECT else ParkingTrigger.AUTO_APPROX,
                    quality = if (good) ParkingQuality.GOOD else ParkingQuality.APPROXIMATE,
                    odometerKm = odometerKm,
                    tripId = tripId,
                    roadName = RoadNameSanitizer.sanitize(roadName),
                    isLatest = true,
                )
            }
        }
        episodeCounter++
        phase = Phase.IDLE
        clearFixes()
        lastSpeedKph = null
        return spot
    }

    /** Explicit session end / disable reset. */
    fun reset(enabled: Boolean, hasFinePermission: Boolean) {
        episodeCounter++
        phase = if (enabled && hasFinePermission) Phase.IDLE else Phase.DISABLED
        clearFixes()
        lastSpeedKph = null
    }

    /** Builds a manual parked spot from a fresh fix or a last-known fallback fix. */
    fun createManualSpot(
        fix: LocationFix?,
        isFallback: Boolean,
        nowWallMs: Long,
        enabled: Boolean,
        hasFinePermission: Boolean,
        odometerKm: Double? = null,
        tripId: Long? = null,
        roadName: String? = null,
    ): ManualSaveResult {
        if (!enabled) {
            return ManualSaveResult.Failed("Turn on \"Save parked location\" first to save a spot.")
        }
        if (!hasFinePermission) {
            return ManualSaveResult.Failed("Location permission is required to save a parked spot.")
        }
        if (fix == null || !fix.isValid) {
            return ManualSaveResult.Failed(
                if (isFallback) {
                    "No recent location fix is available. Move near a window or open Maps once, then try again."
                } else {
                    "Could not get a location fix. Try again where GPS signal is available."
                },
            )
        }
        val age = fix.ageMs(nowWallMs)
        val sanitizedRoad = RoadNameSanitizer.sanitize(roadName)
        if (isFallback) {
            if (age > config.manualFallbackMaxAgeMs || fix.accuracyM > config.manualFallbackMaxAccuracyM) {
                return ManualSaveResult.Failed(
                    "Last known location is too old or too inaccurate to trust. Try again outside.",
                )
            }
            return ManualSaveResult.Saved(
                ParkedSpot(
                    savedAtMs = nowWallMs,
                    lat = fix.lat,
                    lon = fix.lon,
                    accuracyM = fix.accuracyM,
                    fixWallMs = fix.wallMs,
                    fixAgeMs = age,
                    provider = fix.provider,
                    trigger = ParkingTrigger.MANUAL_FALLBACK,
                    quality = ParkingQuality.APPROXIMATE,
                    odometerKm = odometerKm,
                    tripId = tripId,
                    roadName = sanitizedRoad,
                    isLatest = true,
                ),
            )
        }
        if (age > config.manualFreshMaxAgeMs) {
            return ManualSaveResult.Failed("Location fix is stale. Try again.")
        }
        if (fix.accuracyM > config.approxAccuracyM) {
            return ManualSaveResult.Failed(
                "Location accuracy is poor (±${fix.accuracyM.toInt()} m). Move into the open and try again.",
            )
        }
        val good = fix.accuracyM <= config.goodAccuracyM
        return ManualSaveResult.Saved(
            ParkedSpot(
                savedAtMs = nowWallMs,
                lat = fix.lat,
                lon = fix.lon,
                accuracyM = fix.accuracyM,
                fixWallMs = fix.wallMs,
                fixAgeMs = age,
                provider = fix.provider,
                trigger = ParkingTrigger.MANUAL,
                quality = if (good) ParkingQuality.GOOD else ParkingQuality.APPROXIMATE,
                odometerKm = odometerKm,
                tripId = tripId,
                roadName = sanitizedRoad,
                isLatest = true,
            ),
        )
    }

    private fun pickBestAcceptableFix(nowWallMs: Long): LocationFix? {
        val candidate = bestFix ?: return null
        if (!candidate.isValid) return null
        val age = candidate.ageMs(nowWallMs)
        if (candidate.accuracyM > config.approxAccuracyM) return null
        if (age > config.maxFixAgeMs) return null
        return candidate
    }

    private fun clearIfStationary(): List<ParkingCommand> {
        if (phase != Phase.STATIONARY) return emptyList()
        val id = episodeCounter
        episodeCounter++
        phase = if (phase == Phase.DISABLED) Phase.DISABLED else Phase.IDLE
        clearFixes()
        return listOf(ParkingCommand.ClearEpisode(id))
    }

    private fun clearFixes() {
        bestFix = null
        newestFix = null
    }
}
