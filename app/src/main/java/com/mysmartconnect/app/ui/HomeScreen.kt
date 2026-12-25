package com.mysmartconnect.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.ble.BleUiState
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.ble.ScannedDevice
import com.mysmartconnect.protocol.RoninManeuver
import com.mysmartconnect.protocol.RoninTelemetry
import java.util.Locale

@Composable
fun HomeScreen(
    state: BleUiState,
    hasPermissions: Boolean,
    lastBikeMac: String?,
    riderName: String,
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
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            StatusCard(
                state = state,
                hasPermissions = hasPermissions,
                onRequestPermissions = onRequestPermissions,
                onOpenBluetoothSettings = onOpenBluetoothSettings,
            )
        }

        if (state.connectionState == ConnectionState.Connected) {
            item {
                ConnectedCard(state = state, onDisconnect = onDisconnect)
            }
            item {
                TelemetryCard(
                    telemetry = state.telemetry,
                    notificationsReady = state.notificationsEnabled,
                )
            }
            item {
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
        }

        if (hasPermissions && state.connectionState != ConnectionState.Connected) {
            item {
                ScanControls(
                    state = state,
                    lastBikeMac = lastBikeMac,
                    onStartScan = onStartScan,
                    onStopScan = onStopScan,
                    onConnect = onConnect,
                )
            }

            if (state.devices.isNotEmpty()) {
                item {
                    Text(
                        text = "Nearby BLE devices (${state.devices.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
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
                item {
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
private fun StatusCard(
    state: BleUiState,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Status",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = state.statusMessage,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!hasPermissions) {
                Text(
                    text = "Bluetooth Scan & Connect permissions are required to discover and talk to the Ronin cluster.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onRequestPermissions) {
                    Text("Grant Bluetooth permissions")
                }
            } else if (!state.bluetoothEnabled) {
                Text(
                    text = "Bluetooth is currently OFF on this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(onClick = onOpenBluetoothSettings) {
                    Text("Open Bluetooth settings")
                }
            }
            if (state.connectionState == ConnectionState.Connected) {
                Text(
                    text = "Bike: ${state.connectedName ?: "TVS Ronin"} (${state.connectedAddress ?: "—"})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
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
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.bodyLarge,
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
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "2026 TVS Ronin Mid (U368)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${state.connectedName ?: "TVS Cluster"} · ${state.connectedAddress ?: "—"}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "${state.characteristics.size} characteristics · notifications ${
                    if (state.notificationsEnabled) "active (2 s clock heartbeat ON)" else "enabling…"
                }",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onDisconnect) {
                Text("Disconnect")
            }
        }
    }
}

@Composable
private fun TelemetryCard(telemetry: RoninTelemetry, notificationsReady: Boolean) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Live Ronin Telemetry",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (!notificationsReady) {
                Text(
                    text = "Waiting for GATT notifications to be enabled…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TelemetryValue("Speed", telemetry.speedKph?.let { "$it km/h" } ?: "—", Modifier.weight(1f))
                TelemetryValue("RPM", telemetry.rpm?.toString() ?: "—", Modifier.weight(1f))
                TelemetryValue("Gear", telemetry.gearLabel ?: "—", Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TelemetryValue("Odometer", telemetry.odometerKm?.let { fmt1(it) + " km" } ?: "—", Modifier.weight(1f))
                TelemetryValue("Range", telemetry.distanceToEmptyKm?.let { "$it km" } ?: "—", Modifier.weight(1f))
                TelemetryValue("Fuel", telemetry.fuelRaw?.toString() ?: "—", Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TelemetryValue("Battery", telemetry.batteryVoltage?.let { fmt1(it) + " V" } ?: "—", Modifier.weight(1f))
                TelemetryValue("Engine", telemetry.engineTempC?.let { "$it °C" } ?: "—", Modifier.weight(1f))
                TelemetryValue("Intake", telemetry.intakeTempC?.let { "$it °C" } ?: "—", Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TelemetryValue("Trip A", telemetry.tripAKm?.let { fmt1(it) + " km" } ?: "—", Modifier.weight(1f))
                TelemetryValue("Trip B", telemetry.tripBKm?.let { fmt1(it) + " km" } ?: "—", Modifier.weight(1f))
                TelemetryValue("Avg Mileage", telemetry.avgMileageKmpl?.let { "$it km/L" } ?: "—", Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TelemetryValue("Top Speed", telemetry.topSpeedKph?.let { "$it km/h" } ?: "—", Modifier.weight(1f))
                TelemetryValue("Backlight", telemetry.brightnessPercent?.let { "$it%" } ?: "—", Modifier.weight(1f))
                TelemetryValue("Mode", telemetry.rideModeCode?.let { "Mode $it" } ?: "—", Modifier.weight(1f))
            }
            if (telemetry.firmwareVersion != null || telemetry.modelCode != null) {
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

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Cluster Controls (Hardware-Verified)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            Text(
                text = "LCD Backlight${currentBrightness?.let { " (now $it%)" } ?: ""}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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

            Text(
                text = "Test Turn-by-Turn on LCD (5A 4E + 5B 4F)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSendTestNav(RoninManeuver.TURN_LEFT) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Left 50m")
                }
                Button(
                    onClick = { onSendTestNav(RoninManeuver.TURN_RIGHT) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Right 50m")
                }
                Button(
                    onClick = { onSendTestNav(RoninManeuver.GO_STRAIGHT) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Straight")
                }
            }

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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { onSendTestCall("Home") },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Test Call Alert")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = riderInput,
                    onValueChange = { riderInput = it.take(17) },
                    label = { Text("Rider Name (sent on connect)") },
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
}

@Composable
private fun TelemetryValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun fmt1(value: Double): String = String.format(Locale.US, "%.1f", value)
