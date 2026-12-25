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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mysmartconnect.app.ble.BlePermissions
import com.mysmartconnect.app.ble.BleUiState
import com.mysmartconnect.app.ble.BleViewModel
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.nav.LiveNavBridge
import com.mysmartconnect.app.nav.NotificationAccess
import com.mysmartconnect.app.parking.ManualSaveResult
import com.mysmartconnect.app.parking.ParkedSpot
import com.mysmartconnect.app.parking.ParkingPermissions
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.ui.DiagnosticsScreen
import com.mysmartconnect.app.ui.HomeScreen
import com.mysmartconnect.app.ui.MapsNavScreen
import com.mysmartconnect.app.ui.SetupScreen
import com.mysmartconnect.app.ui.TripsScreen
import com.mysmartconnect.app.ui.TripsViewModel
import com.mysmartconnect.app.ui.parkedSpotClipboardText
import com.mysmartconnect.app.ui.parkedSpotShareText
import com.mysmartconnect.app.ui.theme.BarlowCondensedFamily
import com.mysmartconnect.app.ui.theme.MySmartConnectTheme
import com.mysmartconnect.app.ui.theme.RideTheme
import kotlinx.coroutines.launch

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
    Navigation("Maps Nav"),
    Diagnostics("Hex Log"),
    Setup("Setup"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRoot(
    bleViewModel: BleViewModel = viewModel(),
    tripsViewModel: TripsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val state by bleViewModel.state.collectAsState()
    val riderName by bleViewModel.riderName.collectAsState()
    val navState by LiveNavBridge.state.collectAsState()

    val trips by tripsViewModel.trips.collectAsState()
    val parkedSpots by tripsViewModel.parkedSpots.collectAsState()
    val recorder by tripsViewModel.recorder.collectAsState()
    val parking by tripsViewModel.parking.collectAsState()
    val parkingEnabled by tripsViewModel.parkingEnabled.collectAsState()
    val tripRecordingEnabled by tripsViewModel.tripRecordingEnabled.collectAsState()
    val manualSaveBusy by tripsViewModel.manualSaveBusy.collectAsState()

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
                bleViewModel.ble.refreshBluetoothState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val latestParked = remember(parkedSpots) { parkedSpots.firstOrNull { it.isLatest } }

    val onParkingToggle: (Boolean) -> Unit = { enabled ->
        tripsViewModel.setParkingEnabled(enabled)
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

    val onGrantLocation: () -> Unit = {
        pendingSaveAfterGrant = false
        locationPermissionLauncher.launch(ParkingPermissions.required())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "MySmartConnect",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "TVS RONIN · OFFLINE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = BarlowCondensedFamily,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.4.sp,
                                fontSize = 10.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = { ConnectionBadge(state) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            TabRow(
                selectedTabIndex = selectedTab.ordinal,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                MainTab.entries.forEach { item ->
                    Tab(
                        selected = selectedTab == item,
                        onClick = {
                            selectedTabName = item.name
                            if (item != MainTab.Trips) selectedTripId = null
                        },
                        text = {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = BarlowCondensedFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.3.sp,
                                    fontSize = 14.sp,
                                ),
                                maxLines = 1,
                            )
                        },
                    )
                }
            }

            when (selectedTab) {
                MainTab.Home -> HomeScreen(
                    state = state,
                    hasPermissions = hasPermissions,
                    lastBikeMac = bleViewModel.lastBikeMac,
                    riderName = riderName,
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
                        hasLocationPermission = hasFineLocation,
                        onOpenTrip = { selectedTripId = it },
                        onCloseTrip = { selectedTripId = null },
                        onSaveSpot = { requestSaveSpot() },
                        onGrantLocation = onGrantLocation,
                        onOpenInMaps = { openParkedInMaps(it) },
                        onCopyParked = { copyParked(it) },
                        onShareParked = { shareParked(it) },
                    )
                }

                MainTab.Navigation -> MapsNavScreen(
                    navState = navState,
                    bleState = state,
                    hasNotificationAccess = hasNotificationAccess,
                    onOpenNotificationAccess = {
                        try {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        } catch (_: Throwable) {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                            )
                        }
                    },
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
                    tripRecordingEnabled = tripRecordingEnabled,
                    parkingEnabled = parkingEnabled,
                    hasFineLocation = hasFineLocation,
                    hasAnyLocation = hasAnyLocation,
                    onTripRecordingToggle = { tripsViewModel.setTripRecordingEnabled(it) },
                    onParkingToggle = onParkingToggle,
                    onGrantLocation = onGrantLocation,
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
                )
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

@Composable
private fun ConnectionBadge(state: BleUiState) {
    val (label, color) = when (state.connectionState) {
        ConnectionState.Connected -> "Connected" to RideTheme.colors.good
        ConnectionState.Connecting -> "Connecting…" to RideTheme.colors.warn
        ConnectionState.Disconnected -> "Offline" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = label.uppercase(),
        color = color,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.padding(end = 16.dp),
    )
}
