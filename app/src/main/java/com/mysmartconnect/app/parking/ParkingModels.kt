package com.mysmartconnect.app.parking

import java.util.Locale

/** How a parked spot was captured. Persisted as an integer code. */
enum class ParkingTrigger(val code: Int, val label: String) {
    AUTO_DISCONNECT(0, "Saved on disconnect"),
    AUTO_APPROX(1, "Saved on disconnect (approx)"),
    MANUAL(2, "Saved manually"),
    MANUAL_FALLBACK(3, "Manual (last known)"),
    ;

    companion object {
        fun fromCode(code: Int): ParkingTrigger = entries.firstOrNull { it.code == code } ?: MANUAL
    }
}

enum class ParkingQuality(val code: Int, val label: String) {
    GOOD(0, "GOOD"),
    APPROXIMATE(1, "APPROX"),
    ;

    companion object {
        fun fromCode(code: Int): ParkingQuality = entries.firstOrNull { it.code == code } ?: APPROXIMATE
    }
}

/** A single platform location fix. Pure data so the state machine is JVM-testable. */
data class LocationFix(
    val lat: Double,
    val lon: Double,
    val accuracyM: Double,
    val wallMs: Long,
    val provider: String? = null,
) {
    val isValid: Boolean
        get() = lat.isFinite() && lon.isFinite() &&
            lat in -90.0..90.0 && lon in -180.0..180.0 &&
            accuracyM.isFinite() && accuracyM > 0.0

    fun ageMs(nowWallMs: Long): Long = (nowWallMs - wallMs).coerceAtLeast(0L)
}

/** A persisted parked location row. */
data class ParkedSpot(
    val id: Long = 0L,
    val savedAtMs: Long,
    val lat: Double,
    val lon: Double,
    val accuracyM: Double,
    val fixWallMs: Long,
    val fixAgeMs: Long,
    val provider: String? = null,
    val trigger: ParkingTrigger = ParkingTrigger.MANUAL,
    val quality: ParkingQuality = ParkingQuality.APPROXIMATE,
    val odometerKm: Double? = null,
    val tripId: Long? = null,
    val roadName: String? = null,
    val isLatest: Boolean = false,
) {
    val hasCoordinates: Boolean
        get() = lat.isFinite() && lon.isFinite()

    fun displayLabel(): String = roadName?.takeIf { it.isNotBlank() } ?: "Parked location"
}

/** Tunable parking thresholds. */
data class ParkingConfig(
    val staleSampleMs: Long = 10_000,
    val goodAccuracyM: Double = 50.0,
    val approxAccuracyM: Double = 200.0,
    val goodAgeMs: Long = 60_000,
    val maxFixAgeMs: Long = 15 * 60_000L,
    val manualFallbackMaxAgeMs: Long = 10 * 60_000L,
    val manualFallbackMaxAccuracyM: Double = 500.0,
    val fixAttemptWindowMs: Long = 60_000L,
    val strongFixAccuracyM: Double = 30.0,
    val fixRequestIntervalMs: Long = 10_000L,
    val maxSpots: Int = 50,
    val linkTripWindowMs: Long = 10 * 60_000L,
    val manualFreshMaxAgeMs: Long = 30_000L,
    val episodeFixStartToleranceMs: Long = 2_000L,
)

/** Live parking status for the UI. */
data class ParkingTrackerSnapshot(
    val parkingEnabled: Boolean = false,
    val hasFinePermission: Boolean = false,
    val stationary: Boolean = false,
    val hasEpisodeFix: Boolean = false,
    val episodeFixAccuracyM: Double? = null,
    val episodeFixAgeMs: Long? = null,
    val episodeStrongFix: Boolean = false,
    val lastMessage: String = "Parking saving is off",
    val lastSavedAtMs: Long? = null,
    val lastSavedSpotId: Long? = null,
    val lastSavedApprox: Boolean = false,
)

/** Result of a manual "Save parked spot" attempt. */
sealed interface ManualSaveResult {
    data class Saved(val spot: ParkedSpot) : ManualSaveResult
    data class Failed(val reason: String) : ManualSaveResult
}

/** Helpers for road-name hints coming from the offline Maps bridge. */
object RoadNameSanitizer {
    private val placeholders = setOf(
        "on route", "route", "navigation", "navigating", "arriving", "destination",
        "start", "continue", "unknown", "n/a", "na", "null", "none", "-", "--", "—",
        "…", "...", "•", "·", "google maps", "maps",
    )

    fun sanitize(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US).trim(' ', '.', ',', '·', '•', '-', '—', '…')
        if (lower.isEmpty()) return null
        if (lower in placeholders) return null
        // Instructions like "Turn left onto ..." are not road names.
        if (lower.startsWith("turn ") || lower.startsWith("keep ") || lower.startsWith("take ") ||
            lower.startsWith("continue ") || lower.startsWith("head ") || lower.startsWith("merge ")
        ) {
            return null
        }
        return trimmed.take(60)
    }
}
