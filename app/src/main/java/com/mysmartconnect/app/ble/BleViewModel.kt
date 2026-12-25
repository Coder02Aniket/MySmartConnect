package com.mysmartconnect.app.ble

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BleViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val ble: BleManager = BleManager.getInstance(application)
    val state: StateFlow<BleUiState> = ble.state

    private val _riderName = MutableStateFlow(prefs.getString(KEY_RIDER_NAME, DEFAULT_RIDER_NAME) ?: DEFAULT_RIDER_NAME)
    val riderName: StateFlow<String> = _riderName.asStateFlow()

    private var autoConnectAttempted = false

    init {
        ble.setRiderName(_riderName.value)
    }

    val lastBikeMac: String?
        get() = prefs.getString(KEY_LAST_MAC, null)

    fun updateRiderName(name: String) {
        val clean = name.trim().take(17).ifEmpty { DEFAULT_RIDER_NAME }
        _riderName.value = clean
        prefs.edit().putString(KEY_RIDER_NAME, clean).apply()
        ble.setRiderName(clean)
    }

    fun tryAutoConnect() {
        if (autoConnectAttempted) return
        autoConnectAttempted = true
        val saved = lastBikeMac ?: return
        if (BlePermissions.allGranted(getApplication())) {
            ble.connect(saved)
        }
    }

    fun connect(address: String) {
        prefs.edit().putString(KEY_LAST_MAC, address).apply()
        ble.connect(address)
    }

    fun forgetSavedBike() {
        prefs.edit().remove(KEY_LAST_MAC).apply()
    }

    // Note: the BLE connection is owned by the process-wide BleManager singleton and kept
    // alive by ClusterLinkService, so it deliberately survives ViewModel/activity teardown
    // while the rider switches to Google Maps. Use "Disconnect" to close it explicitly.

    companion object {
        private const val PREFS_NAME = "my_smart_connect_prefs"
        private const val KEY_LAST_MAC = "last_bike_mac"
        private const val KEY_RIDER_NAME = "rider_name"
        private const val DEFAULT_RIDER_NAME = "RONIN RIDER"
    }
}
