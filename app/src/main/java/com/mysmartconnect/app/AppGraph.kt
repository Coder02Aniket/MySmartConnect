package com.mysmartconnect.app

import android.content.Context
import com.mysmartconnect.app.ble.BleManager
import com.mysmartconnect.app.data.AppPrefs
import com.mysmartconnect.app.data.TripDatabase
import com.mysmartconnect.app.data.TripRepository
import com.mysmartconnect.app.parking.AndroidLocationSource
import com.mysmartconnect.app.parking.ParkingTracker
import com.mysmartconnect.app.trips.TripRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Application-wide object graph. Owns the recorder and parking tracker so they keep working
 * while the activity is destroyed and Google Maps is in the foreground.
 */
class AppGraph(context: Context) {
    private val appContext = context.applicationContext

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs: AppPrefs = AppPrefs(appContext)
    val database: TripDatabase = TripDatabase(appContext)
    val repository: TripRepository = TripRepository(database)
    val ble: BleManager = BleManager.getInstance(appContext)
    val locationSource: AndroidLocationSource = AndroidLocationSource(appContext)
    val parkingTracker: ParkingTracker = ParkingTracker(
        context = appContext,
        ble = ble,
        repository = repository,
        prefs = prefs,
        locationSource = locationSource,
        scope = appScope,
    )
    val tripRecorder: TripRecorder = TripRecorder(
        context = appContext,
        ble = ble,
        repository = repository,
        prefs = prefs,
        scope = appScope,
    )

    fun start() {
        tripRecorder.start()
        parkingTracker.start()
    }
}
