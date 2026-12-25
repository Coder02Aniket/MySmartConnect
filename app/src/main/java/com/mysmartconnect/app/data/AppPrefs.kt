package com.mysmartconnect.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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

    val isTripRecordingEnabled: Boolean get() = _tripRecordingEnabled.value
    val isParkingEnabled: Boolean get() = _parkingEnabled.value

    fun setTripRecordingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TRIP_RECORDING, enabled).apply()
        _tripRecordingEnabled.value = enabled
    }

    fun setParkingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PARKING_ENABLED, enabled).apply()
        _parkingEnabled.value = enabled
    }

    fun riderName(): String = prefs.getString("rider_name", "RONIN RIDER") ?: "RONIN RIDER"

    fun lastBikeMac(): String? = prefs.getString("last_bike_mac", null)

    companion object {
        const val PREFS_NAME = "my_smart_connect_prefs"
        const val KEY_TRIP_RECORDING = "trip_recording_enabled"
        const val KEY_PARKING_ENABLED = "parking_enabled"
    }
}
