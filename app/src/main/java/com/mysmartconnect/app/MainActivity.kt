package com.mysmartconnect.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
import com.mysmartconnect.app.ui.DiagnosticsScreen
import com.mysmartconnect.app.ui.HomeScreen
import com.mysmartconnect.app.ui.MapsNavScreen
import com.mysmartconnect.app.ui.SetupScreen
import com.mysmartconnect.app.ui.theme.MySmartConnectTheme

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
    Navigation("Maps Nav"),
    Diagnostics("Hex Log"),
    Setup("Setup"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRoot(viewModel: BleViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.state.collectAsState()
    val riderName by viewModel.riderName.collectAsState()
    val navState by LiveNavBridge.state.collectAsState()

    var hasPermissions by remember { mutableStateOf(BlePermissions.allGranted(context)) }
    var hasNotificationAccess by remember { mutableStateOf(NotificationAccess.isGranted(context)) }
    val listenerConnected by rememberUpdatedState(navState.listenerConnected)
    var selectedTabName by rememberSaveable { mutableStateOf(MainTab.Home.name) }
    val selectedTab = MainTab.valueOf(selectedTabName)

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasPermissions = BlePermissions.allGranted(context)
        viewModel.ble.refreshBluetoothState()
        if (hasPermissions) viewModel.tryAutoConnect()
    }

    LaunchedEffect(Unit) {
        if (!BlePermissions.allGranted(context)) {
            permissionLauncher.launch(BlePermissions.required())
        } else {
            viewModel.tryAutoConnect()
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
                viewModel.ble.refreshBluetoothState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "MySmartConnect",
                        style = MaterialTheme.typography.titleLarge,
                    )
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
            TabRow(selectedTabIndex = selectedTab.ordinal) {
                MainTab.entries.forEach { item ->
                    Tab(
                        selected = selectedTab == item,
                        onClick = { selectedTabName = item.name },
                        text = { Text(item.label) },
                    )
                }
            }

            when (selectedTab) {
                MainTab.Home -> HomeScreen(
                    state = state,
                    hasPermissions = hasPermissions,
                    lastBikeMac = viewModel.lastBikeMac,
                    riderName = riderName,
                    onUpdateRiderName = { viewModel.updateRiderName(it) },
                    onRequestPermissions = { permissionLauncher.launch(BlePermissions.required()) },
                    onStartScan = { viewModel.ble.startScan() },
                    onStopScan = { viewModel.ble.stopScan() },
                    onConnect = { viewModel.connect(it) },
                    onDisconnect = { viewModel.ble.disconnect() },
                    onOpenBluetoothSettings = {
                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    },
                    onSetBrightness = { viewModel.ble.sendBrightness(it) },
                    onSendBanner = { viewModel.ble.sendCustomBanner(it) },
                    onSendTestNav = { viewModel.ble.sendTestNavigation(it) },
                    onSendTestCall = { viewModel.ble.sendTestCallerAlert(it) },
                )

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
                    onSendRaw = { uuid, bytes -> viewModel.ble.sendRaw(uuid, bytes) },
                    onClearLog = { viewModel.ble.clearFrames() },
                )

                MainTab.Setup -> SetupScreen(
                    lastBikeMac = viewModel.lastBikeMac,
                    onForgetBike = { viewModel.forgetSavedBike() },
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
        ConnectionState.Connected -> "Connected" to Color(0xFF4FD1C5)
        ConnectionState.Connecting -> "Connecting…" to Color(0xFFFFC857)
        ConnectionState.Disconnected -> "Offline" to Color(0xFF8A94A6)
    }
    Text(
        text = label,
        color = color,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(end = 16.dp),
    )
}
