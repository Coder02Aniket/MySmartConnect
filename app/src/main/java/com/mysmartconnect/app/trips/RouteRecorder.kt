package com.mysmartconnect.app.trips

import android.content.Context
import com.mysmartconnect.app.data.AppPrefs
import com.mysmartconnect.app.data.TripRepository
import com.mysmartconnect.app.parking.AndroidLocationSource
import com.mysmartconnect.app.parking.ParkingPermissions
import com.mysmartconnect.app.trips.model.RecorderSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RouteSnapshot(
    val enabled: Boolean = false,
    val recording: Boolean = false,
    val activeTripId: Long? = null,
    val hasPermission: Boolean = false,
    val pointsRecorded: Int = 0,
    val lastFixAtMs: Long? = null,
    val statusMessage: String = "Route saving off",
)

/**
 * Optional GPS track recorder for GPX export. Runs independently of [TripRecorder] and never
 * changes trip detection, thresholds or parking behaviour.
 *
 * While a trip is active AND the rider has enabled route saving AND fine location permission
 * is granted, polls the offline platform [AndroidLocationSource] at a low frequency and stores
 * accepted fixes in `trip_track_points` through [TripRepository]. Location never leaves the
 * phone. When the trip closes, route saving is turned off or permission is lost, sampling stops.
 */
class RouteRecorder(
    context: Context,
    private val locationSource: AndroidLocationSource,
    private val repository: TripRepository,
    private val prefs: AppPrefs,
    private val recorderSnapshot: StateFlow<RecorderSnapshot>,
    private val scope: CoroutineScope,
    private val config: RouteConfig = RouteConfig(),
) {
    private val appContext = context.applicationContext
    private val permissionEpoch = MutableStateFlow(0L)

    private val _snapshot = MutableStateFlow(
        RouteSnapshot(
            enabled = prefs.isRouteRecordingEnabled,
            hasPermission = ParkingPermissions.hasFineLocation(appContext),
        ),
    )
    val snapshot: StateFlow<RouteSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            val tripFlow = recorderSnapshot
                .map { it.activeTripId }
                .distinctUntilChanged()
            combine(
                tripFlow,
                prefs.routeRecordingEnabled,
                permissionEpoch,
            ) { tripId, routeEnabled, _ ->
                RouteInput(tripId, routeEnabled, ParkingPermissions.hasFineLocation(appContext))
            }
                .distinctUntilChanged()
                .collectLatest { input -> runRoute(input) }
        }
    }

    /** Re-evaluates permission after returning from a permission prompt or system settings. */
    fun refreshPermissionState() {
        permissionEpoch.value = permissionEpoch.value + 1L
    }

    private suspend fun runRoute(input: RouteInput) {
        val base = RouteSnapshot(
            enabled = input.routeEnabled,
            hasPermission = input.hasPermission,
            activeTripId = input.tripId,
        )
        if (!input.routeEnabled) {
            _snapshot.value = base.copy(statusMessage = "Route saving off")
            return
        }
        if (!input.hasPermission) {
            _snapshot.value = base.copy(statusMessage = "Location permission needed for route saving")
            return
        }
        val tripId = input.tripId
        if (tripId == null) {
            _snapshot.value = base.copy(statusMessage = "Route saving waits for an active trip")
            return
        }

        var points = 0
        var lastFixAt: Long? = null
        var lastWall = Long.MIN_VALUE
        var lastLat = Double.NaN
        var lastLon = Double.NaN
        _snapshot.value = base.copy(
            recording = true,
            statusMessage = "Saving route…",
        )

        try {
            while (currentCoroutineContext().isActive) {
                val loopStartedAt = System.currentTimeMillis()
                val fix = try {
                    locationSource.currentFix(config.fixTimeoutMs)
                } catch (_: Throwable) {
                    null
                }
                val now = System.currentTimeMillis()
                if (fix != null &&
                    fix.accuracyM.isFinite() &&
                    fix.accuracyM >= 0.0 &&
                    fix.accuracyM <= config.maxAccuracyM &&
                    fix.wallMs > 0L &&
                    now - fix.wallMs <= config.maxFixAgeMs &&
                    (fix.wallMs != lastWall || fix.lat != lastLat || fix.lon != lastLon)
                ) {
                    val appended = repository.appendTrackPoint(
                        tripId = tripId,
                        wallMs = fix.wallMs,
                        lat = fix.lat,
                        lon = fix.lon,
                        accuracyM = fix.accuracyM,
                    )
                    if (appended) {
                        points += 1
                        lastFixAt = fix.wallMs
                        lastWall = fix.wallMs
                        lastLat = fix.lat
                        lastLon = fix.lon
                    }
                }
                _snapshot.value = base.copy(
                    recording = true,
                    pointsRecorded = points,
                    lastFixAtMs = lastFixAt,
                    statusMessage = if (points == 0) "Waiting for GPS fix…" else "Saving route… $points fix${if (points == 1) "" else "es"}",
                )
                val elapsed = System.currentTimeMillis() - loopStartedAt
                val wait = (config.intervalMs - elapsed).coerceAtLeast(500L)
                delay(wait)
            }
        } finally {
            _snapshot.value = base.copy(
                recording = false,
                pointsRecorded = points,
                lastFixAtMs = lastFixAt,
                statusMessage = if (points > 0) "Route stopped ($points points)" else "Route stopped",
            )
        }
    }

    private data class RouteInput(
        val tripId: Long?,
        val routeEnabled: Boolean,
        val hasPermission: Boolean,
    )
}

data class RouteConfig(
    /** Time between fix requests while a trip is active. */
    val intervalMs: Long = 5_000L,
    /** Upper bound for one fresh-fix request. */
    val fixTimeoutMs: Long = 3_000L,
    /** Fixes with worse reported accuracy are ignored so exported tracks stay usable. */
    val maxAccuracyM: Double = 100.0,
    /** Cached fixes older than this are ignored. */
    val maxFixAgeMs: Long = 20_000L,
)
