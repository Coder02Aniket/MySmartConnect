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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.ble.BleUiState
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.ble.ScannedDevice
import com.mysmartconnect.protocol.RoninTelemetry

@Composable
fun HomeScreen(
    state: BleUiState,
    hasPermissions: Boolean,
    lastBikeMac: String?,
    onRequestPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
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
        }

        if (hasPermissions) {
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
                        text = "No devices yet. Tap Scan, turn on the Ronin ignition, and select the cluster (often named TVSBT… or similar).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.connectionState == ConnectionState.Connected) {
            item {
                TelemetryCard(
                    telemetry = state.telemetry,
                    notificationsReady = state.notificationsEnabled,
                )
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
                    text = "Bike: ${state.connectedName ?: "TVS Cluster"} (${state.connectedAddress ?: "—"})",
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
            text = "Tip: The Ronin cluster may not advertise a service UUID, so scanning is unfiltered. Look for TVSBT… and connect to only one device at a time.",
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
                text = "Connected cluster",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${state.connectedName ?: "TVS Cluster"} · ${state.connectedAddress ?: "—"}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "MTU ${state.mtu} bytes · ${state.characteristics.size} characteristics · notifications ${
                    if (state.notificationsEnabled) "ready" else "enabling…"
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Live telemetry",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (!notificationsReady) {
                    "Waiting for GATT notifications to be enabled…"
                } else {
                    "Decoder pending 2026 Ronin Mid capture — raw frames appear in the Hex Log tab."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TelemetryValue("Speed", telemetry.speedKph?.let { "$it km/h" } ?: "—", Modifier.weight(1f))
                TelemetryValue("RPM", telemetry.rpm?.toString() ?: "—", Modifier.weight(1f))
                TelemetryValue("Gear", telemetry.gear?.toString() ?: "—", Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TelemetryValue("Fuel", telemetry.fuelBars?.toString() ?: "—", Modifier.weight(1f))
                TelemetryValue("Engine", telemetry.engineTempC?.let { "$it °C" } ?: "—", Modifier.weight(1f))
                TelemetryValue("Odo", telemetry.odometerKm?.let { "$it km" } ?: "—", Modifier.weight(1f))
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
