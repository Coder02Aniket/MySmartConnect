package com.mysmartconnect.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.ble.BleUiState
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.ble.ScannedDevice
import com.mysmartconnect.app.parking.ParkedSpot
import com.mysmartconnect.app.parking.ParkingTrackerSnapshot
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.model.RecorderSnapshot
import com.mysmartconnect.app.ui.components.Hairline
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.components.Overline
import com.mysmartconnect.app.ui.components.StatBlock
import com.mysmartconnect.app.ui.components.StatusPill
import com.mysmartconnect.app.ui.theme.RideTheme
import com.mysmartconnect.protocol.RoninManeuver
import com.mysmartconnect.protocol.RoninTelemetry
import java.util.Locale

@Composable
fun HomeScreen(
    state: BleUiState,
    hasPermissions: Boolean,
    lastBikeMac: String?,
    riderName: String,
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (recorder.activeTripId != null) {
            item(key = "recorder_banner") {
                LiveRecordingBanner(recorder)
            }
        }

        item(key = "status") {
            StatusCard(
                state = state,
                hasPermissions = hasPermissions,
                onRequestPermissions = onRequestPermissions,
                onOpenBluetoothSettings = onOpenBluetoothSettings,
            )
        }

        if (state.connectionState == ConnectionState.Connected) {
            item(key = "connected") {
                ConnectedCard(state = state, onDisconnect = onDisconnect)
            }
            item(key = "telemetry") {
                TelemetryCard(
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
        }

        if (hasPermissions && state.connectionState != ConnectionState.Connected) {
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
                        text = "No devices yet. Tap Scan, turn on the Ronin ignition, and select the TVS cluster.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveRecordingBanner(recorder: RecorderSnapshot) {
    InstrumentCard(
        accent = MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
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
private fun StatusCard(
    state: BleUiState,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
) {
    val accent = when (state.connectionState) {
        ConnectionState.Connected -> RideTheme.colors.good
        ConnectionState.Connecting -> RideTheme.colors.warn
        ConnectionState.Disconnected -> null
    }
    InstrumentCard(accent = accent) {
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
            when (state.connectionState) {
                ConnectionState.Connected -> StatusPill("Connected", RideTheme.colors.good)
                ConnectionState.Connecting -> StatusPill("Connecting", RideTheme.colors.warn)
                ConnectionState.Disconnected -> StatusPill("Offline", MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!hasPermissions) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Bluetooth Scan & Connect permissions are required to discover and talk to the Ronin cluster.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onRequestPermissions) {
                Text("Grant Bluetooth permissions")
            }
        } else if (!state.bluetoothEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Bluetooth is currently OFF on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = RideTheme.colors.bad,
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenBluetoothSettings) {
                Text("Open Bluetooth settings")
            }
        }
        if (state.connectionState == ConnectionState.Connected) {
            Spacer(modifier = Modifier.height(8.dp))
            Hairline()
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Bike: ${state.connectedName ?: "TVS Ronin"} (${state.connectedAddress ?: "—"})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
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
                OutlinedButton(
                    onClick = onStopScan,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Stop scan")
                }
            } else {
                Button(
                    onClick = onStartScan,
                    modifier = Modifier.weight(1f),
                    enabled = state.connectionState != ConnectionState.Connecting,
                ) {
                    Text("Scan for Ronin / TVS")
                }
            }
            if (lastBikeMac != null &&
                state.connectionState == ConnectionState.Disconnected &&
                !state.scanning
            ) {
                OutlinedButton(
                    onClick = { onConnect(lastBikeMac) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Reconnect last")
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
    InstrumentCard(contentPadding = PaddingValues(12.dp)) {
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
            Button(onClick = onConnect, enabled = !connected && !busy) {
                Text(if (connected) "Connected" else "Connect")
            }
        }
    }
}

@Composable
private fun ConnectedCard(state: BleUiState, onDisconnect: () -> Unit) {
    InstrumentCard(accent = RideTheme.colors.good) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Overline("Bike")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "2026 TVS Ronin Mid (U368)",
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
            }
            OutlinedButton(onClick = onDisconnect) {
                Text("Disconnect")
            }
        }
    }
}

@Composable
private fun TelemetryCard(telemetry: RoninTelemetry, notificationsReady: Boolean) {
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
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatBlock(
                label = "Speed",
                value = telemetry.speedKph?.toString() ?: "—",
                unit = "km/h",
                modifier = Modifier.weight(1.2f),
                valueStyle = MaterialTheme.typography.displaySmall,
                valueTint = MaterialTheme.colorScheme.primary,
            )
            StatBlock(
                label = "RPM",
                value = telemetry.rpm?.toString() ?: "—",
                modifier = Modifier.weight(1f),
                valueStyle = MaterialTheme.typography.headlineMedium,
            )
            StatBlock(
                label = "Gear",
                value = telemetry.gearLabel ?: "—",
                modifier = Modifier.weight(0.7f),
                valueStyle = MaterialTheme.typography.headlineMedium,
                valueTint = MaterialTheme.colorScheme.secondary,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Hairline()
        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TelemetryValue("Odometer", telemetry.odometerKm?.let { fmt1(it) + " km" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Range", telemetry.distanceToEmptyKm?.let { "$it km" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Fuel gauge", telemetry.fuelRaw?.toString() ?: "—", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TelemetryValue("Battery", telemetry.batteryVoltage?.let { fmt1(it) + " V" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Engine", telemetry.engineTempC?.let { "$it °C" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Intake", telemetry.intakeTempC?.let { "$it °C" } ?: "—", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TelemetryValue("Trip A", telemetry.tripAKm?.let { fmt1(it) + " km" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Trip B", telemetry.tripBKm?.let { fmt1(it) + " km" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Cluster avg", telemetry.avgMileageKmpl?.let { "$it km/L" } ?: "—", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TelemetryValue("Top speed", telemetry.topSpeedKph?.let { "$it km/h" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Backlight", telemetry.brightnessPercent?.let { "$it%" } ?: "—", Modifier.weight(1f))
            TelemetryValue("Mode", telemetry.rideModeCode?.let { "Mode $it" } ?: "—", Modifier.weight(1f))
        }
        if (telemetry.firmwareVersion != null || telemetry.modelCode != null) {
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
    var bannerText by remember { mutableStateOf("HELLO RONIN") }
    var riderInput by remember(riderName) { mutableStateOf(riderName) }

    InstrumentCard {
        Overline("Cluster controls")
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Hardware-verified LCD controls",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "LCD Backlight${currentBrightness?.let { " · now $it%" } ?: ""}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2, 4, 6, 8, 10).forEach { level ->
                OutlinedButton(
                    onClick = { onSetBrightness(level) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text("${level * 10}%", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Test Turn-by-Turn on LCD (5A 4E + 5B 4F)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onSendTestNav(RoninManeuver.TURN_LEFT) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text("Left", maxLines = 1)
            }
            Button(
                onClick = { onSendTestNav(RoninManeuver.TURN_RIGHT) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text("Right", maxLines = 1)
            }
            Button(
                onClick = { onSendTestNav(RoninManeuver.GO_STRAIGHT) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text("Straight", maxLines = 1)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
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
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { onSendBanner(bannerText) },
                enabled = enabled && bannerText.isNotBlank(),
            ) {
                Text("Send")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = { onSendTestCall("Home") },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Test Call Alert")
        }

        Spacer(modifier = Modifier.height(8.dp))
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
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = { onUpdateRiderName(riderInput) },
                enabled = riderInput.isNotBlank(),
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
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun fmt1(value: Double): String = String.format(Locale.US, "%.1f", value)
