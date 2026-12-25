package com.mysmartconnect.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import com.mysmartconnect.app.nav.LiveNavBridge
import com.mysmartconnect.app.nav.LiveNavUiState
import com.mysmartconnect.protocol.MapsNavGuidance
import com.mysmartconnect.protocol.MapsNavParser
import kotlinx.coroutines.delay

/**
 * Phase 2: live Google Maps turn-by-turn -> 2026 TVS Ronin LCD bridge.
 * Everything is local: a NotificationListenerService reads Google Maps' own navigation
 * notification and mirrors it as `5A 4E` + `5B 4F` frames.
 */
@Composable
fun MapsNavScreen(
    navState: LiveNavUiState,
    bleState: BleUiState,
    hasNotificationAccess: Boolean,
    onOpenNotificationAccess: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenMaps: () -> Unit,
    onToggleMirror: (Boolean) -> Unit,
    onStopLcdNavigation: () -> Unit,
) {
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(navState.lastUpdateAtMs, navState.lastSentAtMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val bikeConnected = bleState.connectionState == ConnectionState.Connected && bleState.notificationsEnabled
    val guidance = navState.guidance

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SetupCard(
                navState = navState,
                hasNotificationAccess = hasNotificationAccess,
                bikeConnected = bikeConnected,
                connectedName = bleState.connectedName,
                onOpenNotificationAccess = onOpenNotificationAccess,
                onOpenHome = onOpenHome,
                onOpenMaps = onOpenMaps,
            )
        }

        item {
            MirrorCard(
                navState = navState,
                onToggleMirror = onToggleMirror,
            )
        }

        if (guidance != null) {
            item {
                LiveGuidanceCard(
                    guidance = guidance,
                    navState = navState,
                    nowMs = nowMs,
                    bikeConnected = bikeConnected,
                )
            }
        } else {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Waiting for Google Maps navigation",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = when {
                                !hasNotificationAccess ->
                                    "Grant Notification access above so MySmartConnect can read Google Maps' navigation notification."
                                !bikeConnected ->
                                    "Connect to your Ronin on the Home tab, then start a route in Google Maps."
                                else ->
                                    "Open Google Maps and start a route. Turn arrows, distance and road name will appear here and on the Ronin LCD automatically."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Testing without a route",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "To check the cluster before riding, use the manual Left / Right / Straight buttons in Cluster Controls on the Home tab. " +
                            "\"Send stop frame\" tries to clear the navigation display (5A 4E active = 0; this end-of-navigation flag is best-effort).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onStopLcdNavigation,
                        enabled = bikeConnected,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Send stop frame to LCD")
                    }
                }
            }
        }

        if (navState.rawExtras.isNotBlank()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Last Google Maps notification (debug)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = navState.rawExtras,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Privacy: Google Maps notifications are parsed on-device only. The app has no INTERNET permission and sends nothing off the phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SetupCard(
    navState: LiveNavUiState,
    hasNotificationAccess: Boolean,
    bikeConnected: Boolean,
    connectedName: String?,
    onOpenNotificationAccess: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenMaps: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Google Maps → Ronin LCD",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Live turn-by-turn: the Ronin cluster shows the maneuver arrow, distance to the turn and a short road name while Google Maps navigates on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            StepRow(
                number = "1",
                title = "Notification access",
                ok = hasNotificationAccess,
                detail = if (hasNotificationAccess) {
                    "Granted — MySmartConnect can read Google Maps navigation notifications."
                } else {
                    "Required. On HyperOS you may first need App Info → ⋮ → Allow restricted settings."
                },
            )
            if (!hasNotificationAccess) {
                Button(
                    onClick = onOpenNotificationAccess,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Grant Notification Access")
                }
            }

            StepRow(
                number = "2",
                title = "Ronin BLE link",
                ok = bikeConnected,
                detail = if (bikeConnected) {
                    "Connected${connectedName?.let { " — $it" } ?: ""}. A silent \"Ronin link\" notification keeps it alive in the background."
                } else {
                    "Not connected yet. Connect on the Home tab (close official TVS Connect first)."
                },
            )
            if (!bikeConnected) {
                OutlinedButton(
                    onClick = onOpenHome,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Go to Home to connect")
                }
            }

            StepRow(
                number = "3",
                title = "Google Maps navigation",
                ok = navState.active,
                detail = if (navState.active) {
                    "Route active — guidance is being mirrored to the cluster."
                } else {
                    "Open Google Maps, start a route and keep navigation running."
                },
            )
            OutlinedButton(
                onClick = onOpenMaps,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Open Google Maps")
            }
        }
    }
}

@Composable
private fun StepRow(number: String, title: String, ok: Boolean, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = number,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "$title  ${if (ok) "✓" else "•"}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MirrorCard(
    navState: LiveNavUiState,
    onToggleMirror: (Boolean) -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Mirror Google Maps to Ronin LCD",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = navState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = navState.mirrorEnabled,
                    onCheckedChange = onToggleMirror,
                )
            }
            Text(
                text = "Navigation frame pairs sent: ${navState.packetsSent} · last event: ${navState.lastEvent}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (navState.active) {
                Text(
                    text = "Keep-alive: re-sending the latest turn every ${LiveNavBridge.KEEP_ALIVE_INTERVAL_MS} ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun LiveGuidanceCard(
    guidance: MapsNavGuidance,
    navState: LiveNavUiState,
    nowMs: Long,
    bikeConnected: Boolean,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Live cluster output",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                navState.lastSentAtMs?.let { sent ->
                    val agoSec = ((nowMs - sent) / 1000L).coerceAtLeast(0L)
                    Text(
                        text = if (agoSec <= 1L) "sent now" else "sent ${agoSec}s ago",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Text(
                text = "The Ronin LCD clears turn-by-turn unless frames keep arriving, so this pair is re-sent every 0.5 s (same cadence as TVS Connect) until navigation ends.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NavValue(
                    label = "Maneuver (code ${guidance.maneuver.code})",
                    value = guidance.maneuver.defaultText,
                    modifier = Modifier.weight(1.3f),
                )
                NavValue(
                    label = "Distance to turn",
                    value = guidance.distanceToTurnMeters?.let { LiveNavBridge.formatDistance(it) } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                NavValue(
                    label = "ETA",
                    value = guidance.etaMinutes?.let { "$it min" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NavValue(
                    label = "Remaining route",
                    value = guidance.remainingDistanceMeters?.let { LiveNavBridge.formatDistance(it) } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                NavValue(
                    label = "Sent in 5A 4E",
                    value = guidance.distanceToTurnMeters?.let { "${MapsNavParser.clusterDistanceMeters(it)} m" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                NavValue(
                    label = "LCD text (5B 4F)",
                    value = "\"${guidance.lcdText}\"",
                    modifier = Modifier.weight(1.4f),
                )
            }
            Text(
                text = "Google Maps instruction: ${guidance.instruction.ifBlank { "—" }}",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!bikeConnected) {
                Text(
                    text = "Bike not connected — guidance will be sent as soon as the Ronin link is up.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun NavValue(label: String, value: String, modifier: Modifier = Modifier) {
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
