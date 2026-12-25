package com.mysmartconnect.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysmartconnect.app.SmartConnectApp
import com.mysmartconnect.app.data.TripDetail
import com.mysmartconnect.app.data.TripRepository
import com.mysmartconnect.app.parking.ManualSaveResult
import com.mysmartconnect.app.parking.ParkedSpot
import com.mysmartconnect.app.parking.ParkingTrackerSnapshot
import com.mysmartconnect.app.trips.model.RecorderSnapshot
import com.mysmartconnect.app.trips.model.TripListItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface TripDetailUiState {
    data object None : TripDetailUiState
    data object Loading : TripDetailUiState
    data class Loaded(val detail: TripDetail) : TripDetailUiState
    data object Missing : TripDetailUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class TripsViewModel(application: Application) : AndroidViewModel(application) {

    private val graph = (application as SmartConnectApp).graph
    private val repository: TripRepository = graph.repository
    private val prefs = graph.prefs

    val recorder: StateFlow<RecorderSnapshot> = graph.tripRecorder.snapshot
    val parking: StateFlow<ParkingTrackerSnapshot> = graph.parkingTracker.snapshot
    val tripRecordingEnabled: StateFlow<Boolean> = prefs.tripRecordingEnabled
    val parkingEnabled: StateFlow<Boolean> = prefs.parkingEnabled

    private val _manualSaveBusy = MutableStateFlow(false)
    val manualSaveBusy: StateFlow<Boolean> = _manualSaveBusy.asStateFlow()

    val trips: StateFlow<List<TripListItem>> = repository.invalidation
        .mapLatest { repository.listTrips() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val parkedSpots: StateFlow<List<ParkedSpot>> = repository.invalidation
        .mapLatest { repository.listParkedSpots(MAX_PARKED) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val selectedTripId = MutableStateFlow<Long?>(null)

    val detail: StateFlow<TripDetailUiState> =
        combine(selectedTripId, repository.invalidation) { id, _ -> id }
            .flatMapLatest { id ->
                if (id == null) {
                    flowOf<TripDetailUiState>(TripDetailUiState.None)
                } else {
                    flow<TripDetailUiState> {
                        emit(TripDetailUiState.Loading)
                        val loaded = repository.loadTripDetail(id)
                        emit(if (loaded != null) TripDetailUiState.Loaded(loaded) else TripDetailUiState.Missing)
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), TripDetailUiState.None)

    fun selectTrip(id: Long?) {
        if (selectedTripId.value != id) selectedTripId.value = id
    }

    fun setTripRecordingEnabled(enabled: Boolean) {
        prefs.setTripRecordingEnabled(enabled)
    }

    fun setParkingEnabled(enabled: Boolean) {
        prefs.setParkingEnabled(enabled)
    }

    fun refreshParkingPermission() {
        graph.parkingTracker.refreshPermissionState()
    }

    fun saveManualSpot(onResult: (ManualSaveResult) -> Unit) {
        if (_manualSaveBusy.value) return
        _manualSaveBusy.value = true
        viewModelScope.launch {
            val result = try {
                graph.parkingTracker.saveManualSpot()
            } catch (_: Throwable) {
                ManualSaveResult.Failed("Could not save parked spot. Try again.")
            }
            _manualSaveBusy.value = false
            onResult(result)
        }
    }

    fun clearLatestParkedSpot(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.clearLatestParkedSpot()
            onDone()
        }
    }

    fun deleteParkedSpot(id: Long) {
        viewModelScope.launch { repository.deleteParkedSpot(id) }
    }

    fun deleteTrip(id: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteTrip(id)
            if (selectedTripId.value == id) selectedTripId.value = null
            onDone()
        }
    }

    fun deleteAllTrips(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteAllTrips()
            onDone()
        }
    }

    fun deleteAllParkedSpots(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteAllParkedSpots()
            onDone()
        }
    }

    fun deleteAllRideData(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteAllRideData()
            onDone()
        }
    }

    companion object {
        private const val MAX_PARKED = 50
    }
}
