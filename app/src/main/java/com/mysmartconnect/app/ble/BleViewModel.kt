package com.mysmartconnect.app.ble

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.StateFlow

class BleViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val ble = BleManager(application)
    val state: StateFlow<BleUiState> = ble.state

    private var autoConnectAttempted = false

    val lastBikeMac: String?
        get() = prefs.getString(KEY_LAST_MAC, null)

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

    override fun onCleared() {
        super.onCleared()
        ble.close()
    }

    companion object {
        private const val PREFS_NAME = "my_smart_connect_prefs"
        private const val KEY_LAST_MAC = "last_bike_mac"
    }
}
