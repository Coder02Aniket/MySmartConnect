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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.ble.BleUiState
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.ble.FrameDirection
import com.mysmartconnect.app.ble.FrameLogEntry
import com.mysmartconnect.app.util.Hex
import com.mysmartconnect.protocol.FrameCodec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    state: BleUiState,
    onSendRaw: (String, ByteArray) -> Unit,
    onClearLog: () -> Unit,
) {
    val writableChars = remember(state.characteristics) {
        state.characteristics.filter { it.isWritable }
    }
    var selectedUuid by remember { mutableStateOf<String?>(null) }
    var hexInput by remember { mutableStateOf("5B 4F ") }
    var inputError by remember { mutableStateOf<String?>(null) }
    var showDeobfuscated by remember { mutableStateOf(true) }

    LaunchedEffect(writableChars) {
        if (selectedUuid == null || writableChars.none { it.uuid == selectedUuid }) {
            selectedUuid = writableChars.firstOrNull()?.uuid
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Live Hex Diagnostics",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = showDeobfuscated,
                        onClick = { showDeobfuscated = !showDeobfuscated },
                        label = { Text("XOR 0xEB decode") },
                    )
                }
                Text(
                    text = "Every ATT notification and GATT write is logged with timestamp, direction, UUID, raw hex, and provisional deobfuscated text.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Send raw frame (diagnostics)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (writableChars.isEmpty()) {
                        Text(
                            text = "Connect to the Ronin cluster to select a writable characteristic.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            writableChars.forEach { ch ->
                                FilterChip(
                                    selected = selectedUuid == ch.uuid,
                                    onClick = { selectedUuid = ch.uuid },
                                    label = { Text(shortUuid(ch.uuid)) },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = hexInput,
                            onValueChange = {
                                hexInput = it
                                inputError = null
                            },
                            label = { Text("Hex bytes (e.g. 20-byte frame)") },
                            isError = inputError != null,
                            supportingText = {
                                inputError?.let { message -> Text(message) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val uuid = selectedUuid
                                    val bytes = Hex.decode(hexInput)
                                    if (uuid == null) {
                                        inputError = "Select a target characteristic"
                                    } else if (bytes == null || bytes.isEmpty()) {
                                        inputError = "Enter valid hex bytes, e.g. 5B 4F 20 ... FF"
                                    } else {
                                        inputError = null
                                        onSendRaw(uuid, bytes)
                                    }
                                },
                                enabled = state.notificationsEnabled &&
                                    state.connectionState == ConnectionState.Connected,
                            ) {
                                Text("Send frame")
                            }
                            OutlinedButton(onClick = onClearLog, enabled = state.frames.isNotEmpty()) {
                                Text("Clear log")
                            }
                        }
                        if (!state.notificationsEnabled) {
                            Text(
                                text = "GATT setup still in progress — waiting to avoid overlapping writes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (state.frames.isEmpty()) {
            item {
                Text(
                    text = "No frames captured yet. Connect to the Ronin and interact with the cluster — every notification will appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(state.frames, key = { it.id }) { entry ->
                FrameRow(entry = entry, showDeobfuscated = showDeobfuscated)
            }
        }
    }
}

@Composable
private fun FrameRow(entry: FrameLogEntry, showDeobfuscated: Boolean) {
    val time = remember(entry.timestampMs) {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(entry.timestampMs))
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = entry.direction.name,
                    color = directionColor(entry.direction),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = time,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (entry.uuid != null) {
                    Text(
                        text = shortUuid(entry.uuid),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (entry.bytes.isNotEmpty()) {
                Text(
                    text = Hex.encode(entry.bytes),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val desc = remember(entry.bytes) { FrameCodec.describe(entry.bytes) }
                if (showDeobfuscated) {
                    Text(
                        text = "DEC: ${Hex.encode(desc.deobfuscatedBytes)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = "ASC: ${desc.deobfuscatedAscii}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Text(
                text = entry.note,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun directionColor(direction: FrameDirection) = when (direction) {
    FrameDirection.TX -> MaterialTheme.colorScheme.primary
    FrameDirection.RX -> MaterialTheme.colorScheme.secondary
    FrameDirection.SYSTEM -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun shortUuid(uuid: String): String {
    if (uuid.length >= 8 && uuid.startsWith("0000")) {
        return "0x" + uuid.substring(4, 8).uppercase(Locale.US)
    }
    return uuid.take(8) + "…"
}
