package com.mysmartconnect.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.ble.BleUiState
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.ble.ScannedDevice
import com.mysmartconnect.app.parking.ParkedSpot
import com.mysmartconnect.app.parking.ParkingTrackerSnapshot
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.model.RecorderSnapshot
import com.mysmartconnect.app.ui.components.ConnectionStatusPill
import com.mysmartconnect.app.ui.components.Hairline
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.components.Overline
import com.mysmartconnect.app.ui.components.RideButton
import com.mysmartconnect.app.ui.components.RideOutlinedButton
import com.mysmartconnect.app.ui.components.RideTonalButton
import com.mysmartconnect.app.ui.components.ScreenHeader
import com.mysmartconnect.app.ui.components.SectionHeader
import com.mysmartconnect.app.ui.components.StatTile
import com.mysmartconnect.app.ui.components.StatusPill
import com.mysmartconnect.app.ui.theme.RideTheme
import com.mysmartconnect.app.vehicle.VehicleCatalog
import com.mysmartconnect.app.vehicle.VehicleProfile
import com.mysmartconnect.protocol.RoninManeuver
import com.mysmartconnect.protocol.RoninTelemetry
import java.util.Locale

@Composable
fun HomeScreen(
    state: BleUiState,
    hasPermissions: Boolean,
    lastBikeMac: String?,
    riderName: String,
    vehicleProfile: VehicleProfile,
    recorder: RecorderSnapshot,
    latestParked: ParkedSpot?,
    parking: ParkingTrackerSnapshot,
    parkingEnabled: Boolean,
    hasLocationPermission: Boolean,
    manualSaveBusy: Boolean,
    onUpdateRiderName: (String) -> Unit,
    onRequestPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onSetBrightness: (Int) -> Unit,
    onSendBanner: (String) -> Unit,
    onSendTestNav: (RoninManeuver) -> Unit,
    onSendTestCall: (String) -> Unit,
    onParkingToggle: (Boolean) -> Unit,
    onGrantLocation: () -> Unit,
    onSaveSpot: () -> Unit,
    onOpenInMaps: (ParkedSpot) -> Unit,
    onCopyParked: (ParkedSpot) -> Unit,
    onShareParked: (ParkedSpot) -> Unit,
    onClearParked: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "Hi, ${riderName.ifBlank { "Rider" }}",
                subtitle = "My ${vehicleProfile.model} · ${connectionLabel(state.connectionState)}",
                trailing = { ConnectionStatusPill(state.connectionState) },
            )
        }

        if (recorder.activeTripId != null) {
            item(key = "recorder_banner") {
                LiveRecordingBanner(recorder)
            }
        }

        item(key = "hero") {
            BikeHeroCard(state = state, profile = vehicleProfile)
        }

        item(key = "status") {
            LinkStatusCard(
                state = state,
                profile = vehicleProfile,
                hasPermissions = hasPermissions,
                onRequestPermissions = onRequestPermissions,
                onOpenBluetoothSettings = onOpenBluetoothSettings,
                onDisconnect = onDisconnect,
            )
        }

        if (state.connectionState == ConnectionState.Connected) {
            item(key = "telemetry_header") {
                SectionHeader("Live telemetry", "Streaming from the bike cluster")
            }
            item(key = "telemetry_tiles") {
                TelemetryTiles(state.telemetry)
            }
            item(key = "telemetry_detail") {
                TelemetryDetailCard(
                    telemetry = state.telemetry,
                    notificationsReady = state.notificationsEnabled,
                )
            }
            item(key = "parked") {
                ParkedSpotCard(
                    latest = latestParked,
                    parking = parking,
                    parkingEnabled = parkingEnabled,
                    hasLocationPermission = hasLocationPermission,
                    manualSaveBusy = manualSaveBusy,
                    onParkingToggle = onParkingToggle,
                    onGrantLocation = onGrantLocation,
                    onSaveSpot = onSaveSpot,
                    onOpenInMaps = onOpenInMaps,
                    onCopy = onCopyParked,
                    onShare = onShareParked,
                    onClear = onClearParked,
                )
            }
            item(key = "controls") {
                ClusterControlsCard(
                    enabled = state.notificationsEnabled,
                    currentBrightness = state.telemetry.brightnessPercent,
                    riderName = riderName,
                    onUpdateRiderName = onUpdateRiderName,
                    onSetBrightness = onSetBrightness,
                    onSendBanner = onSendBanner,
                    onSendTestNav = onSendTestNav,
                    onSendTestCall = onSendTestCall,
                )
            }
        } else {
            item(key = "parked") {
                ParkedSpotCard(
                    latest = latestParked,
                    parking = parking,
                    parkingEnabled = parkingEnabled,
                    hasLocationPermission = hasLocationPermission,
                    manualSaveBusy = manualSaveBusy,
                    onParkingToggle = onParkingToggle,
                    onGrantLocation = onGrantLocation,
                    onSaveSpot = onSaveSpot,
                    onOpenInMaps = onOpenInMaps,
                    onCopy = onCopyParked,
                    onShare = onShareParked,
                    onClear = onClearParked,
                )
            }

            if (hasPermissions) {
                item(key = "scan") {
                    ScanControls(
                        state = state,
                        lastBikeMac = lastBikeMac,
                        onStartScan = onStartScan,
                        onStopScan = onStopScan,
                        onConnect = onConnect,
                    )
                }

                if (state.devices.isNotEmpty()) {
                    item(key = "devices_header") {
                        Overline("Nearby BLE devices (${state.devices.size})")
                    }
                    items(state.devices, key = { it.address }) { device ->
                        DeviceRow(
                            device = device,
                            connected = state.connectionState == ConnectionState.Connected &&
                                state.connectedAddress == device.address,
                            busy = state.connectionState == ConnectionState.Connecting,
                            onConnect = { onConnect(device.address) },
                        )
                    }
                } else if (!state.scanning) {
                    item(key = "devices_empty") {
                        Text(
                            text = "No devices yet. Tap Scan, turn on the bike ignition, and select the TVS cluster.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun connectionLabel(state: ConnectionState): String = when (state) {
    ConnectionState.Connected -> "Connected"
    ConnectionState.Connecting -> "Connecting…"
    ConnectionState.Disconnected -> "Offline"
}

private fun vehicleHeading(profile: VehicleProfile): String = when (profile.key) {
    VehicleCatalog.KEY_TVS_DEFAULT -> "TVS SmartXonnect cluster"
    else -> profile.displayName
}

@Composable
private fun BikeHeroCard(state: BleUiState, profile: VehicleProfile) {
    val colors = RideTheme.colors
    val illustration = vehicleImageIsIllustration(profile)
    val mediaShape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(colors.heroStart, colors.heroEnd)))
            .padding(20.dp),
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Overline(profile.subtitle, color = colors.heroMuted)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = connectionLabel(state.connectionState),
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.heroContent,
                    )
                }
                StatusPill(
                    text = when {
                        state.connectionState == ConnectionState.Connected && state.notificationsEnabled -> "Live"
                        state.connectionState == ConnectionState.Connected -> "Syncing"
                        state.connectionState == ConnectionState.Connecting -> "Linking"
                        else -> "Standby"
                    },
                    tint = colors.heroContent,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f)
                    .clip(mediaShape)
                    .background(Color.White.copy(alpha = if (illustration) 0.06f else 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), mediaShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(vehicleImageRes(profile)),
                    contentDescription = profile.displayName,
                    contentScale = if (illustration) ContentScale.Fit else ContentScale.Crop,
                    modifier = if (illustration) {
                        Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                    } else {
                        Modifier.fillMaxSize()
                    },
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.heroContent,
                    )
                    if (state.connectionState == ConnectionState.Connected) {
                        Text(
                            text = "${state.connectedName ?: "TVS Cluster"} · ${state.connectedAddress ?: "—"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.heroMuted,
                        )
                    }
                }
                Text(
                    text = when {
                        state.connectionState == ConnectionState.Connected && state.notificationsEnabled -> "Live"
                        state.connectionState == ConnectionState.Connected -> "Waiting for data"
                        state.connectionState == ConnectionState.Connecting -> "Linking…"
                        else -> "Not linked"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.heroMuted,
                )
            }
        }
    }
}

@Composable
private fun LiveRecordingBanner(recorder: RecorderSnapshot) {
    InstrumentCard(
        accent = MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Overline("Recording ride", color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = TripFormat.formatDuration(recorder.elapsedMs),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = TripFormat.formatDistance(recorder.distanceKm),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 10.dp, bottom = 2.dp),
                    )
                }
            }
            StatusPill("Live", MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun LinkStatusCard(
    state: BleUiState,
    profile: VehicleProfile,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onDisconnect: () -> Unit,
) {
    InstrumentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Overline("Link status")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = state.statusMessage,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            ConnectionStatusPill(state.connectionState)
        }

        if (state.connectionState == ConnectionState.Connected) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = vehicleHeading(profile),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${state.connectedName ?: "TVS Cluster"} · ${state.connectedAddress ?: "—"} · ${
                    state.characteristics.size
                } chars · ${
                    if (state.notificationsEnabled) "notify active" else "enabling notify…"
                }",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            RideOutlinedButton(
                onClick = onDisconnect,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Disconnect")
            }
        }

        if (!hasPermissions) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Bluetooth Scan & Connect permissions are required to discover and talk to the bike cluster.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            RideButton(
                onClick = onRequestPermissions,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Grant Bluetooth permissions")
            }
        } else if (!state.bluetoothEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Bluetooth is currently OFF on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = RideTheme.colors.bad,
            )
            Spacer(modifier = Modifier.height(10.dp))
            RideOutlinedButton(
                onClick = onOpenBluetoothSettings,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Open Bluetooth settings")
            }
        }
    }
}

@Composable
private fun TelemetryTiles(telemetry: RoninTelemetry) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatTile(
                label = "Speed",
                value = telemetry.speedKph?.toString() ?: "—",
                unit = "km/h",
                modifier = Modifier.weight(1f),
                valueTint = MaterialTheme.colorScheme.primary,
            )
            StatTile(
                label = "RPM",
                value = telemetry.rpm?.toString() ?: "—",
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatTile(
                label = "Gear",
                value = telemetry.gearLabel ?: "—",
                modifier = Modifier.weight(1f),
                valueTint = MaterialTheme.colorScheme.secondary,
            )
            StatTile(
                label = "Range",
                value = telemetry.distanceToEmptyKm?.toString() ?: "—",
                unit = "km",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TelemetryDetailCard(telemetry: RoninTelemetry, notificationsReady: Boolean) {
    InstrumentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Overline("Live telemetry", modifier = Modifier.weight(1f))
            if (!notificationsReady) {
                Text(
                    text = "Waiting for notifications…",
                    style = MaterialTheme.typography.labelSmall,
                    color = RideTheme.colors.warn,
                )
            } else {
                StatusPill("Live", RideTheme.colors.good)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TelemetryValue("Odometer", telemetry.odometerKm?.let { fmt1(it) + " km" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Fuel gauge", telemetry.fuelRaw?.toString() ?: "—", Modifier.weight(1f))
            TelemetryValue("Battery", telemetry.batteryVoltage?.let { fmt1(it) + " V" } ?: "—", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TelemetryValue("Engine", telemetry.engineTempC?.let { "$it °C" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Intake", telemetry.intakeTempC?.let { "$it °C" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Trip A", telemetry.tripAKm?.let { fmt1(it) + " km" } ?: "—", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TelemetryValue("Trip B", telemetry.tripBKm?.let { fmt1(it) + " km" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Cluster avg", telemetry.avgMileageKmpl?.let { "$it km/L" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Top speed", telemetry.topSpeedKph?.let { "$it km/h" } ?: "—", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TelemetryValue("Backlight", telemetry.brightnessPercent?.let { "$it%" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Mode", telemetry.rideModeCode?.let { "Mode $it" } ?: "—", Modifier.weight(1f))
            Spacer(modifier = Modifier.weight(1f))
        }
        if (telemetry.firmwareVersion != null || telemetry.modelCode != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Hairline()
            Spacer(modifier = Modifier.height(8.dp))
            val fw = telemetry.firmwareVersion?.toString() ?: "—"
            val model = telemetry.modelCode?.let { "0x" + it.toString(16).uppercase(Locale.US) } ?: "—"
            Text(
                text = "Cluster FW v$fw · Model $model",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ScanControls(
    state: BleUiState,
    lastBikeMac: String?,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.scanning) {
                RideOutlinedButton(
                    onClick = onStopScan,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Stop scan", maxLines = 1)
                }
            } else {
                RideButton(
                    onClick = onStartScan,
                    modifier = Modifier.weight(1f),
                    enabled = state.connectionState != ConnectionState.Connecting,
                ) {
                    Text("Scan for TVS", maxLines = 1)
                }
            }
            if (lastBikeMac != null &&
                state.connectionState == ConnectionState.Disconnected &&
                !state.scanning
            ) {
                RideOutlinedButton(
                    onClick = { onConnect(lastBikeMac) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Reconnect last", maxLines = 1)
                }
            }
        }
        Text(
            text = "Close official TVS Connect before connecting here so only one app holds the GATT link.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DeviceRow(
    device: ScannedDevice,
    connected: Boolean,
    busy: Boolean,
    onConnect: () -> Unit,
) {
    InstrumentCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${device.address} · RSSI ${device.rssi} dBm",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RideTonalButton(
                onClick = onConnect,
                enabled = !connected && !busy,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(if (connected) "Connected" else "Connect", maxLines = 1)
            }
        }
    }
}

@Composable
private fun ClusterControlsCard(
    enabled: Boolean,
    currentBrightness: Int?,
    riderName: String,
    onUpdateRiderName: (String) -> Unit,
    onSetBrightness: (Int) -> Unit,
    onSendBanner: (String) -> Unit,
    onSendTestNav: (RoninManeuver) -> Unit,
    onSendTestCall: (String) -> Unit,
) {
    var bannerText by remember { mutableStateOf("HELLO RIDER") }
    var riderInput by remember(riderName) { mutableStateOf(riderName) }

    InstrumentCard {
        Overline("Cluster controls")
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Hardware-verified LCD controls",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "LCD Backlight${currentBrightness?.let { " · now $it%" } ?: ""}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2, 4, 6, 8, 10).forEach { level ->
                val selected = currentBrightness == level * 10
                if (selected) {
                    RideButton(
                        onClick = { onSetBrightness(level) },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                    ) {
                        Text("${level * 10}%", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                } else {
                    RideOutlinedButton(
                        onClick = { onSetBrightness(level) },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                    ) {
                        Text("${level * 10}%", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Test Turn-by-Turn on LCD (5A 4E + 5B 4F)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RideTonalButton(
                onClick = { onSendTestNav(RoninManeuver.TURN_LEFT) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text("Left", maxLines = 1)
            }
            RideTonalButton(
                onClick = { onSendTestNav(RoninManeuver.TURN_RIGHT) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text("Right", maxLines = 1)
            }
            RideTonalButton(
                onClick = { onSendTestNav(RoninManeuver.GO_STRAIGHT) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text("Straight", maxLines = 1)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = bannerText,
                onValueChange = { bannerText = it.take(17) },
                label = { Text("LCD banner (max 17)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f),
            )
            RideButton(
                onClick = { onSendBanner(bannerText) },
                enabled = enabled && bannerText.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text("Send")
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        RideOutlinedButton(
            onClick = { onSendTestCall("Home") },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Test Call Alert")
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = riderInput,
                onValueChange = { riderInput = it.take(17) },
                label = { Text("Rider name (sent on connect)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f),
            )
            RideOutlinedButton(
                onClick = { onUpdateRiderName(riderInput) },
                enabled = riderInput.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text("Save")
            }
        }
    }
}

@Composable
private fun TelemetryValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

private fun fmt1(value: Double): String = String.format(Locale.US, "%.1f", value)
