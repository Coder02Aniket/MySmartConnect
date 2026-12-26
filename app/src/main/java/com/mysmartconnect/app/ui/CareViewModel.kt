package com.mysmartconnect.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysmartconnect.app.SmartConnectApp
import com.mysmartconnect.app.care.domain.FuelFill
import com.mysmartconnect.app.care.domain.FuelMath
import com.mysmartconnect.app.care.domain.FuelSummary
import com.mysmartconnect.app.care.domain.MaintenanceCalculator
import com.mysmartconnect.app.care.domain.MaintenanceDue
import com.mysmartconnect.app.care.domain.MaintenanceLogEntry
import com.mysmartconnect.app.care.domain.MaintenanceRecord
import com.mysmartconnect.app.data.TripRepository
import com.mysmartconnect.app.trips.RouteSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CareUiState(
    val fuelFills: List<FuelFill> = emptyList(),
    val fuelSummary: FuelSummary = FuelMath.summarize(emptyList()),
    val maintenanceRecords: Map<String, MaintenanceRecord> = emptyMap(),
    val maintenanceDue: List<MaintenanceDue> = emptyList(),
    val maintenanceLogs: List<MaintenanceLogEntry> = emptyList(),
    val currentOdometerKm: Double? = null,
    val odometerSource: String = "No odometer yet",
)

private data class CareBase(
    val fuelFills: List<FuelFill>,
    val fuelSummary: FuelSummary,
    val maintenanceRecords: Map<String, MaintenanceRecord>,
    val maintenanceLogs: List<MaintenanceLogEntry>,
    val fallbackOdometerKm: Double?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CareViewModel(application: Application) : AndroidViewModel(application) {

    private val graph = (application as SmartConnectApp).graph
    private val repository: TripRepository = graph.repository
    private val prefs = graph.prefs

    val routeEnabled: StateFlow<Boolean> = prefs.routeRecordingEnabled
    val routeSnapshot: StateFlow<RouteSnapshot> = graph.routeRecorder.snapshot

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val base: StateFlow<CareBase> = repository.invalidation
        .mapLatest { loadBase() }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000L),
            CareBase(
                fuelFills = emptyList(),
                fuelSummary = FuelMath.summarize(emptyList()),
                maintenanceRecords = emptyMap(),
                maintenanceLogs = emptyList(),
                fallbackOdometerKm = null,
            ),
        )

    private val liveOdometer: StateFlow<Pair<Double?, Long>> = graph.ble.state
        .map { s -> s.telemetry.odometerKm to s.telemetrySeq }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null to 0L)

    val state: StateFlow<CareUiState> = combine(base, liveOdometer) { b, live ->
        val liveOdo = live.first
        val odometer = liveOdo ?: b.fallbackOdometerKm
        CareUiState(
            fuelFills = b.fuelFills,
            fuelSummary = b.fuelSummary,
            maintenanceRecords = b.maintenanceRecords,
            maintenanceDue = MaintenanceCalculator.evaluateAll(
                records = b.maintenanceRecords,
                currentOdometerKm = odometer,
                nowMs = System.currentTimeMillis(),
            ),
            maintenanceLogs = b.maintenanceLogs,
            currentOdometerKm = odometer,
            odometerSource = when {
                liveOdo != null -> "Live bike odometer"
                b.fallbackOdometerKm != null -> "Latest recorded trip odometer"
                else -> "No odometer yet — enter it manually"
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CareUiState())

    private suspend fun loadBase(): CareBase {
        val fills = repository.listFuelFills()
        return CareBase(
            fuelFills = fills,
            fuelSummary = FuelMath.summarize(fills),
            maintenanceRecords = repository.listMaintenanceRecords(),
            maintenanceLogs = repository.listMaintenanceLogs(),
            fallbackOdometerKm = repository.latestKnownOdometerKm(),
        )
    }

    fun addFuelFill(
        atMs: Long,
        odometerKm: Double,
        litres: Double,
        pricePerLitre: Double?,
        fullTank: Boolean,
        note: String?,
    ) {
        viewModelScope.launch {
            repository.addFuelFill(
                FuelFill(
                    atMs = atMs,
                    odometerKm = odometerKm,
                    litres = litres,
                    pricePerLitre = pricePerLitre,
                    fullTank = fullTank,
                    note = note,
                ),
            )
        }
    }

    fun deleteFuelFill(id: Long) {
        viewModelScope.launch { repository.deleteFuelFill(id) }
    }

    fun logMaintenance(
        code: String,
        title: String,
        performedAtMs: Long,
        odometerKm: Double,
        note: String?,
    ) {
        viewModelScope.launch {
            repository.logMaintenance(
                code = code,
                title = title,
                performedAtMs = performedAtMs,
                odometerKm = odometerKm,
                note = note,
            )
        }
    }

    fun deleteMaintenanceLog(id: Long) {
        viewModelScope.launch { repository.deleteMaintenanceLog(id) }
    }

    fun setRouteRecordingEnabled(enabled: Boolean) {
        prefs.setRouteRecordingEnabled(enabled)
    }

    fun refreshLocationPermission() {
        graph.routeRecorder.refreshPermissionState()
    }
}
