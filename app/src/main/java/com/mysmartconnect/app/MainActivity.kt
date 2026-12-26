package com.mysmartconnect.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mysmartconnect.app.alerts.AlertBridge
import com.mysmartconnect.app.alerts.AlertPrefs
import com.mysmartconnect.app.alerts.HandlebarExecutor
import com.mysmartconnect.app.alerts.HandlebarUiState
import com.mysmartconnect.app.ble.BlePermissions
import com.mysmartconnect.app.ble.BleViewModel
import com.mysmartconnect.app.data.AppPrefs
import com.mysmartconnect.app.data.TripDetail
import com.mysmartconnect.app.nav.LiveNavBridge
import com.mysmartconnect.app.nav.NotificationAccess
import com.mysmartconnect.app.parking.ManualSaveResult
import com.mysmartconnect.app.parking.ParkedSpot
import com.mysmartconnect.app.parking.ParkingPermissions
import com.mysmartconnect.app.trips.domain.GpxExporter
import com.mysmartconnect.app.trips.domain.GpxPoint
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.ui.CareScreen
import com.mysmartconnect.app.ui.CareViewModel
import com.mysmartconnect.app.ui.DiagnosticsScreen
import com.mysmartconnect.app.ui.HomeScreen
import com.mysmartconnect.app.ui.MapsNavScreen
import com.mysmartconnect.app.ui.SetupScreen
import com.mysmartconnect.app.ui.TripsScreen
import com.mysmartconnect.app.ui.TripsViewModel
import com.mysmartconnect.app.ui.parkedSpotClipboardText
import com.mysmartconnect.app.ui.parkedSpotShareText
import com.mysmartconnect.app.ui.theme.MySmartConnectTheme
import com.mysmartconnect.app.ui.theme.RideTheme
import com.mysmartconnect.app.vehicle.VehicleCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MySmartConnectTheme {
                AppRoot()
            }
        }
    }
}

private enum class MainTab(val label: String) {
    Home("Home"),
    Trips("Trips"),
    Care("Care"),
    Navigation("Nav"),
    Diagnostics("Hex"),
    Setup("Setup"),
}

@Composable
private fun AppRoot(
    bleViewModel: BleViewModel = viewModel(),
    tripsViewModel: TripsViewModel = viewModel(),
    careViewModel: CareViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val state by bleViewModel.state.collectAsState()
    val riderName by bleViewModel.riderName.collectAsState()
    val appGraph = remember(context) {
        (context.applicationContext as? SmartConnectApp)?.graph
    }
    val appPrefs = remember(context) {
        appGraph?.prefs ?: AppPrefs(context.applicationContext)
    }
    val alertPrefs = remember(context) {
        appGraph?.alertPrefs ?: AlertPrefs.get(context.applicationContext)
    }
    val lastConnectedVehicleKey by appPrefs.lastConnectedVehicleKey.collectAsState()
    val vehicleOverrideKey by appPrefs.vehicleOverrideKey.collectAsState()
    val lastConnectedName by appPrefs.lastConnectedName.collectAsState()
    val navState by LiveNavBridge.state.collectAsState()
    val alertSettings by alertPrefs.settings.collectAsState()
    val alertState by AlertBridge.state.collectAsState()
    val handlebarEnabled by alertPrefs.handlebarEnabled.collectAsState()
    val handlebarMapping by alertPrefs.handlebarMapping.collectAsState()
    val fallbackHandlebarFlow = remember { MutableStateFlow(HandlebarUiState()) }
    val handlebarState by (appGraph?.handlebarBridge?.state ?: fallbackHandlebarFlow).collectAsState()

    val parkedSpots by tripsViewModel.parkedSpots.collectAsState()
    val recorder by tripsViewModel.recorder.collectAsState()
    val parking by tripsViewModel.parking.collectAsState()
    val parkingEnabled by tripsViewModel.parkingEnabled.collectAsState()
    val tripRecordingEnabled by tripsViewModel.tripRecordingEnabled.collectAsState()
    val manualSaveBusy by tripsViewModel.manualSaveBusy.collectAsState()

    val careState by careViewModel.state.collectAsState()
    val routeEnabled by careViewModel.routeEnabled.collectAsState()
    val routeSnapshot by careViewModel.routeSnapshot.collectAsState()

    var hasPermissions by remember { mutableStateOf(BlePermissions.allGranted(context)) }
    var hasNotificationAccess by remember { mutableStateOf(NotificationAccess.isGranted(context)) }
    var hasFineLocation by remember { mutableStateOf(ParkingPermissions.hasFineLocation(context)) }
    var hasAnyLocation by remember { mutableStateOf(ParkingPermissions.hasAnyLocation(context)) }
    val listenerConnected by rememberUpdatedState(navState.listenerConnected)
    var selectedTabName by rememberSaveable { mutableStateOf(MainTab.Home.name) }
    val selectedTab = MainTab.valueOf(selectedTabName)
    var selectedTripId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingSaveAfterGrant by remember { mutableStateOf(false) }

    fun showMessage(text: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(text)
        }
    }

    fun performSaveSpot() {
        tripsViewModel.saveManualSpot { result ->
            when (result) {
                is ManualSaveResult.Saved -> {
                    val prefix = if (result.spot.quality == com.mysmartconnect.app.parking.ParkingQuality.APPROXIMATE) {
                        "Approximate parked spot saved"
                    } else {
                        "Parked spot saved"
                    }
                    showMessage("$prefix (${TripFormat.formatAccuracy(result.spot.accuracyM)}).")
                }
                is ManualSaveResult.Failed -> showMessage(result.reason)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasPermissions = BlePermissions.allGranted(context)
        bleViewModel.ble.refreshBluetoothState()
        if (hasPermissions) bleViewModel.tryAutoConnect()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasFineLocation = ParkingPermissions.hasFineLocation(context)
        hasAnyLocation = ParkingPermissions.hasAnyLocation(context)
        tripsViewModel.refreshParkingPermission()
        careViewModel.refreshLocationPermission()
        ClusterLinkService.refresh(context)
        if (pendingSaveAfterGrant) {
            pendingSaveAfterGrant = false
            if (hasFineLocation) {
                performSaveSpot()
            } else {
                showMessage("Precise location permission is needed to save a parked spot.")
            }
        }
    }

    fun requestSaveSpot() {
        hasFineLocation = ParkingPermissions.hasFineLocation(context)
        if (!hasFineLocation) {
            pendingSaveAfterGrant = true
            locationPermissionLauncher.launch(ParkingPermissions.required())
        } else {
            performSaveSpot()
        }
    }

    fun openParkedInMaps(spot: ParkedSpot) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TripFormat.geoUri(spot.lat, spot.lon))))
        } catch (_: Throwable) {
            showMessage("No maps app is available to open this location.")
        }
    }

    fun copyParked(spot: ParkedSpot) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Parked location", parkedSpotClipboardText(spot)))
            showMessage("Parked location copied.")
        } catch (_: Throwable) {
            showMessage("Could not copy to clipboard.")
        }
    }

    fun shareParked(spot: ParkedSpot) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Parked location")
            putExtra(Intent.EXTRA_TEXT, parkedSpotShareText(spot))
        }
        try {
            context.startActivity(Intent.createChooser(send, "Share parked location"))
        } catch (_: Throwable) {
            showMessage("No app is available to share this location.")
        }
    }

    fun copyCoach(text: String) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Ride Coach", text))
            showMessage("Ride review copied.")
        } catch (_: Throwable) {
            showMessage("Could not copy to clipboard.")
        }
    }

    fun shareCoach(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "MySmartConnect Ride Review")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            context.startActivity(Intent.createChooser(send, "Share ride review"))
        } catch (_: Throwable) {
            showMessage("No app is available to share this review.")
        }
    }

    fun exportGpx(detail: TripDetail) {
        val gpxPoints = detail.trackPoints.map { p ->
            GpxPoint(
                wallMs = p.wallMs,
                lat = p.lat,
                lon = p.lon,
                accuracyM = p.accuracyM,
                altitudeM = p.altitudeM,
                speedKph = p.speedKph,
            )
        }
        if (!GpxExporter.hasExportableTrack(gpxPoints)) {
            showMessage("This trip has no GPS track to export.")
            return
        }
        val title = "Ride ${TripFormat.formatDateTime(detail.trip.startedAtMs, detail.trip.startUtcOffsetMin)}"
        val desc = "${TripFormat.formatDistance(detail.summary.distanceKm)} · ${TripFormat.formatDuration(detail.summary.durationMs)}"
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val xml = GpxExporter.buildGpx(title, gpxPoints, desc)
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val file = File(dir, "trip_${detail.trip.id}.gpx")
                    file.writeText(xml, Charsets.UTF_8)
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull()
            }
            if (uri == null) {
                showMessage("Could not prepare GPX file.")
                return@launch
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/gpx+xml"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                context.startActivity(Intent.createChooser(send, "Export trip GPX"))
            } catch (_: Throwable) {
                showMessage("No app is available to receive GPX files.")
            }
        }
    }

    fun openNotificationAccess() {
        try {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Throwable) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
            )
        }
    }

    LaunchedEffect(Unit) {
        if (!BlePermissions.allGranted(context)) {
            permissionLauncher.launch(BlePermissions.required())
        } else {
            bleViewModel.tryAutoConnect()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermissions = BlePermissions.allGranted(context)
                val access = NotificationAccess.isGranted(context)
                hasNotificationAccess = access
                if (access && !listenerConnected) {
                    // Rebind the listener after the user returns from Notification Access settings.
                    NotificationAccess.requestRebind(context)
                }
                val fine = ParkingPermissions.hasFineLocation(context)
                hasFineLocation = fine
                hasAnyLocation = ParkingPermissions.hasAnyLocation(context)
                tripsViewModel.refreshParkingPermission()
                careViewModel.refreshLocationPermission()
                AlertBridge.refreshStatus(context)
                bleViewModel.ble.refreshBluetoothState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val latestParked = remember(parkedSpots) { parkedSpots.firstOrNull { it.isLatest } }

    val onParkingToggle: (Boolean) -> Unit = { enabled ->
        tripsViewModel.setParkingEnabled(enabled)
        ClusterLinkService.refresh(context)
        if (enabled) {
            hasFineLocation = ParkingPermissions.hasFineLocation(context)
            if (!hasFineLocation) {
                pendingSaveAfterGrant = false
                locationPermissionLauncher.launch(ParkingPermissions.required())
            }
        } else {
            pendingSaveAfterGrant = false
        }
    }

    val onRouteToggle: (Boolean) -> Unit = { enabled ->
        careViewModel.setRouteRecordingEnabled(enabled)
        ClusterLinkService.refresh(context)
        if (enabled) {
            hasFineLocation = ParkingPermissions.hasFineLocation(context)
            if (!hasFineLocation) {
                pendingSaveAfterGrant = false
                locationPermissionLauncher.launch(ParkingPermissions.required())
            }
        }
    }

    val onGrantLocation: () -> Unit = {
        pendingSaveAfterGrant = false
        locationPermissionLauncher.launch(ParkingPermissions.required())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            RideBottomBar(
                selected = selectedTab,
                onSelect = { tab ->
                    selectedTabName = tab.name
                    if (tab != MainTab.Trips) selectedTripId = null
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (selectedTab) {
                MainTab.Home -> HomeScreen(
                    state = state,
                    hasPermissions = hasPermissions,
                    lastBikeMac = bleViewModel.lastBikeMac,
                    riderName = riderName,
                    vehicleProfile = VehicleCatalog.resolve(vehicleOverrideKey, lastConnectedVehicleKey),
                    recorder = recorder,
                    latestParked = latestParked,
                    parking = parking,
                    parkingEnabled = parkingEnabled,
                    hasLocationPermission = hasFineLocation,
                    manualSaveBusy = manualSaveBusy,
                    onUpdateRiderName = { bleViewModel.updateRiderName(it) },
                    onRequestPermissions = { permissionLauncher.launch(BlePermissions.required()) },
                    onStartScan = { bleViewModel.ble.startScan() },
                    onStopScan = { bleViewModel.ble.stopScan() },
                    onConnect = { bleViewModel.connect(it) },
                    onDisconnect = { bleViewModel.ble.disconnect() },
                    onOpenBluetoothSettings = {
                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    },
                    onSetBrightness = { bleViewModel.ble.sendBrightness(it) },
                    onSendBanner = { bleViewModel.ble.sendCustomBanner(it) },
                    onSendTestNav = { bleViewModel.ble.sendTestNavigation(it) },
                    onSendTestCall = { bleViewModel.ble.sendTestCallerAlert(it) },
                    onParkingToggle = onParkingToggle,
                    onGrantLocation = onGrantLocation,
                    onSaveSpot = { requestSaveSpot() },
                    onOpenInMaps = { openParkedInMaps(it) },
                    onCopyParked = { copyParked(it) },
                    onShareParked = { shareParked(it) },
                    onClearParked = {
                        tripsViewModel.clearLatestParkedSpot {
                            showMessage("Latest parked spot cleared.")
                        }
                    },
                )

                MainTab.Trips -> {
                    TripsScreen(
                        viewModel = tripsViewModel,
                        selectedTripId = selectedTripId,
                        connectionState = state.connectionState,
                        hasLocationPermission = hasFineLocation,
                        onOpenTrip = { selectedTripId = it },
                        onCloseTrip = { selectedTripId = null },
                        onSaveSpot = { requestSaveSpot() },
                        onGrantLocation = onGrantLocation,
                        onOpenInMaps = { openParkedInMaps(it) },
                        onCopyParked = { copyParked(it) },
                        onShareParked = { shareParked(it) },
                        onCopyCoach = { copyCoach(it) },
                        onShareCoach = { shareCoach(it) },
                        onExportGpx = { exportGpx(it) },
                    )
                }

                MainTab.Care -> CareScreen(
                    state = careState,
                    connectionState = state.connectionState,
                    routeEnabled = routeEnabled,
                    routeSnapshot = routeSnapshot,
                    hasFineLocation = hasFineLocation,
                    onAddFuelFill = { atMs, odo, litres, price, full, note ->
                        careViewModel.addFuelFill(atMs, odo, litres, price, full, note)
                        showMessage("Fuel fill logged.")
                    },
                    onDeleteFuelFill = { id ->
                        careViewModel.deleteFuelFill(id)
                        showMessage("Fuel entry removed.")
                    },
                    onLogMaintenance = { code, title, atMs, odo, note ->
                        careViewModel.logMaintenance(code, title, atMs, odo, note)
                        showMessage("$title logged.")
                    },
                    onDeleteMaintenanceLog = { id ->
                        careViewModel.deleteMaintenanceLog(id)
                        showMessage("Service entry removed.")
                    },
                    onRouteToggle = onRouteToggle,
                    onGrantLocation = onGrantLocation,
                )

                MainTab.Navigation -> MapsNavScreen(
                    navState = navState,
                    bleState = state,
                    hasNotificationAccess = hasNotificationAccess,
                    onOpenNotificationAccess = { openNotificationAccess() },
                    onOpenHome = { selectedTabName = MainTab.Home.name },
                    onOpenMaps = { openGoogleMaps(context) },
                    onToggleMirror = { LiveNavBridge.setMirrorEnabled(context, it) },
                    onStopLcdNavigation = { LiveNavBridge.sendStopFrame(context) },
                )

                MainTab.Diagnostics -> DiagnosticsScreen(
                    state = state,
                    onSendRaw = { uuid, bytes -> bleViewModel.ble.sendRaw(uuid, bytes) },
                    onClearLog = { bleViewModel.ble.clearFrames() },
                )

                MainTab.Setup -> SetupScreen(
                    lastBikeMac = bleViewModel.lastBikeMac,
                    connectionState = state.connectionState,
                    tripRecordingEnabled = tripRecordingEnabled,
                    parkingEnabled = parkingEnabled,
                    routeRecordingEnabled = routeEnabled,
                    hasFineLocation = hasFineLocation,
                    hasAnyLocation = hasAnyLocation,
                    hasNotificationAccess = hasNotificationAccess,
                    alertSettings = alertSettings,
                    alertState = alertState,
                    handlebarEnabled = handlebarEnabled,
                    handlebarMapping = handlebarMapping,
                    handlebarState = handlebarState,
                    onTripRecordingToggle = { tripsViewModel.setTripRecordingEnabled(it) },
                    onParkingToggle = onParkingToggle,
                    onRouteRecordingToggle = onRouteToggle,
                    onGrantLocation = onGrantLocation,
                    onOpenNotificationAccess = { openNotificationAccess() },
                    onCallsAlertToggle = {
                        alertPrefs.setCallsEnabled(it)
                        AlertBridge.refreshStatus(context)
                    },
                    onSmsAlertToggle = {
                        alertPrefs.setSmsEnabled(it)
                        AlertBridge.refreshStatus(context)
                    },
                    onWhatsappAlertToggle = {
                        alertPrefs.setWhatsappEnabled(it)
                        AlertBridge.refreshStatus(context)
                    },
                    onVipOnlyToggle = {
                        alertPrefs.setVipOnly(it)
                        AlertBridge.refreshStatus(context)
                    },
                    onSaveVipContacts = {
                        alertPrefs.setVipContacts(it)
                        showMessage("VIP list saved.")
                    },
                    onHandlebarToggle = { alertPrefs.setHandlebarEnabled(it) },
                    onAssignHandlebar = { action, code ->
                        alertPrefs.assignHandlebar(action, code)
                        showMessage("Mapped ${action.label}.")
                    },
                    onClearHandlebarAction = { action ->
                        alertPrefs.removeHandlebar(action)
                        showMessage("Cleared ${action.label}.")
                    },
                    onTestHandlebarAction = { action ->
                        HandlebarExecutor.execute(context, bleViewModel.ble, action) { _, detail ->
                            showMessage("${action.label}: $detail")
                        }
                    },
                    onDeleteTrips = {
                        tripsViewModel.deleteAllTrips { showMessage("Trip history deleted.") }
                    },
                    onDeleteParked = {
                        tripsViewModel.deleteAllParkedSpots { showMessage("Parked locations deleted.") }
                    },
                    onDeleteAll = {
                        tripsViewModel.deleteAllRideData {
                            selectedTripId = null
                            showMessage("All ride data deleted.")
                        }
                    },
                    onForgetBike = { bleViewModel.forgetSavedBike() },
                    vehicleOverrideKey = vehicleOverrideKey,
                    lastConnectedVehicleKey = lastConnectedVehicleKey,
                    lastConnectedName = lastConnectedName,
                    onSelectVehicle = { key -> appPrefs.setVehicleOverride(key) },
                )
            }
        }
    }
}

@Composable
private fun RideBottomBar(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
            color = RideTheme.colors.navContainer,
            border = BorderStroke(1.dp, RideTheme.colors.panelBorder),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainTab.entries.forEach { tab ->
                    val isSelected = tab == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isSelected) RideTheme.colors.navActive else Color.Transparent)
                            .clickable { onSelect(tab) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                            ),
                            color = if (isSelected) RideTheme.colors.navActiveContent else RideTheme.colors.navInactive,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun openGoogleMaps(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
    if (launch != null) {
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")))
    } catch (_: Throwable) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
