package com.mysmartconnect.app.parking

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import androidx.core.util.Consumer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Offline platform location source (android.location.LocationManager only; no Play Services,
 * no network geocoding). One-shot current-location requests with mandatory cancellation and
 * timeout, plus a bounded last-known fallback.
 */
class AndroidLocationSource(context: Context) {

    private val appContext = context.applicationContext
    private val locationManager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    fun hasPermission(): Boolean = ParkingPermissions.hasFineLocation(appContext)

    /**
     * Requests one fresh current location fix. Returns null on permission loss, no enabled
     * provider, timeout or failure. Updates on the main executor.
     */
    @SuppressLint("MissingPermission")
    suspend fun currentFix(timeoutMs: Long): LocationFix? {
        if (!hasPermission()) return null
        val lm = locationManager ?: return null
        val provider = pickProvider(lm) ?: return null
        val location = withTimeoutOrNull(timeoutMs.coerceAtLeast(1_000L)) {
            suspendCancellableCoroutine<Location?> { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation {
                    runCatching { signal.cancel() }
                }
                try {
                    LocationManagerCompat.getCurrentLocation(
                        lm,
                        provider,
                        signal,
                        ContextCompat.getMainExecutor(appContext),
                        Consumer { loc ->
                            if (cont.isActive) cont.resume(loc)
                        },
                    )
                } catch (_: SecurityException) {
                    if (cont.isActive) cont.resume(null)
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
        return location?.toFix()
    }

    /** Most recent cached fix among GPS/network/passive, newest first. Never triggers a request. */
    @SuppressLint("MissingPermission")
    fun lastKnownFix(): LocationFix? {
        if (!hasPermission()) return null
        val lm = locationManager ?: return null
        val candidates = mutableListOf<Location>()
        for (provider in listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )) {
            try {
                lm.getLastKnownLocation(provider)?.let { candidates += it }
            } catch (_: SecurityException) {
            } catch (_: Throwable) {
            }
        }
        return candidates.mapNotNull { it.toFix() }.maxByOrNull { it.wallMs }
    }

    private fun pickProvider(lm: LocationManager): String? {
        val providers = try {
            lm.getProviders(true)
        } catch (_: Throwable) {
            emptyList()
        }
        return when {
            LocationManager.GPS_PROVIDER in providers -> LocationManager.GPS_PROVIDER
            LocationManager.NETWORK_PROVIDER in providers -> LocationManager.NETWORK_PROVIDER
            else -> null
        }
    }

    private fun Location.toFix(): LocationFix? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        if (!hasAccuracy() || !accuracy.isFinite() || accuracy <= 0f) return null
        val wall = if (time > 0L) time else System.currentTimeMillis()
        return LocationFix(
            lat = latitude,
            lon = longitude,
            accuracyM = accuracy.toDouble(),
            wallMs = wall,
            provider = provider,
        )
    }
}
