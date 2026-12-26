package com.mysmartconnect.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.mysmartconnect.app.vehicle.VehicleCatalog

/**
 * App-wide preferences stored in the existing `my_smart_connect_prefs` file so upgrades keep
 * the rider's saved bike, rider name and Maps mirror setting untouched.
 */
class AppPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _tripRecordingEnabled = MutableStateFlow(prefs.getBoolean(KEY_TRIP_RECORDING, true))
    val tripRecordingEnabled: StateFlow<Boolean> = _tripRecordingEnabled.asStateFlow()

    private val _parkingEnabled = MutableStateFlow(prefs.getBoolean(KEY_PARKING_ENABLED, false))
    val parkingEnabled: StateFlow<Boolean> = _parkingEnabled.asStateFlow()

    private val _routeRecordingEnabled = MutableStateFlow(prefs.getBoolean(KEY_ROUTE_RECORDING, false))
    val routeRecordingEnabled: StateFlow<Boolean> = _routeRecordingEnabled.asStateFlow()

    private val _lastConnectedVehicleKey = MutableStateFlow(prefs.getString(KEY_LAST_VEHICLE, null))
    val lastConnectedVehicleKey: StateFlow<String?> = _lastConnectedVehicleKey.asStateFlow()

    private val _lastConnectedName = MutableStateFlow(prefs.getString(KEY_LAST_CONNECTED_NAME, null))
    val lastConnectedName: StateFlow<String?> = _lastConnectedName.asStateFlow()

    private val _vehicleOverrideKey = MutableStateFlow(prefs.getString(KEY_VEHICLE_OVERRIDE, null))
    val vehicleOverrideKey: StateFlow<String?> = _vehicleOverrideKey.asStateFlow()

    val isTripRecordingEnabled: Boolean get() = _tripRecordingEnabled.value
    val isParkingEnabled: Boolean get() = _parkingEnabled.value
    val isRouteRecordingEnabled: Boolean get() = _routeRecordingEnabled.value

    fun setTripRecordingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TRIP_RECORDING, enabled).apply()
        _tripRecordingEnabled.value = enabled
    }

    fun setParkingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PARKING_ENABLED, enabled).apply()
        _parkingEnabled.value = enabled
    }

    fun setRouteRecordingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ROUTE_RECORDING, enabled).apply()
        _routeRecordingEnabled.value = enabled
    }

    fun riderName(): String = prefs.getString("rider_name", "RIDER") ?: "RIDER"

    fun lastBikeMac(): String? = prefs.getString("last_bike_mac", null)

    /**
     * Remembers the vehicle resolved from a successful BLE connection so the Home hero
     * follows the last connected bike. Unknown/non-TVS names fall back to the generic bike.
     */
    fun recordConnectedVehicle(deviceName: String?, address: String?) {
        val cleanName = deviceName?.trim()?.takeIf { it.isNotEmpty() }
        val profile = VehicleCatalog.fromDeviceName(cleanName) ?: VehicleCatalog.generic
        val editor = prefs.edit().putString(KEY_LAST_VEHICLE, profile.key)
        if (cleanName != null) {
            editor.putString(KEY_LAST_CONNECTED_NAME, cleanName)
        } else {
            editor.remove(KEY_LAST_CONNECTED_NAME)
        }
        editor.apply()
        _lastConnectedVehicleKey.value = profile.key
        _lastConnectedName.value = cleanName
    }

    /** `null` resets the hero image to Auto (follow the last connected vehicle). */
    fun setVehicleOverride(key: String?) {
        val clean = key?.trim()?.takeIf { it.isNotEmpty() }
        if (clean == null) {
            prefs.edit().remove(KEY_VEHICLE_OVERRIDE).apply()
        } else {
            prefs.edit().putString(KEY_VEHICLE_OVERRIDE, clean).apply()
        }
        _vehicleOverrideKey.value = clean
    }

    companion object {
        const val PREFS_NAME = "my_smart_connect_prefs"
        const val KEY_TRIP_RECORDING = "trip_recording_enabled"
        const val KEY_PARKING_ENABLED = "parking_enabled"
        const val KEY_ROUTE_RECORDING = "route_recording_enabled"
        const val KEY_LAST_VEHICLE = "last_vehicle_key"
        const val KEY_LAST_CONNECTED_NAME = "last_connected_name"
        const val KEY_VEHICLE_OVERRIDE = "vehicle_override_key"
    }
}
