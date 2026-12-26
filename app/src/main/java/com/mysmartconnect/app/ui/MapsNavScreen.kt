package com.mysmartconnect.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.ble.BleUiState
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.nav.LiveNavBridge
import com.mysmartconnect.app.nav.LiveNavUiState
import com.mysmartconnect.app.ui.components.ConnectionStatusPill
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.components.ManeuverGlyph
import com.mysmartconnect.app.ui.components.Overline
import com.mysmartconnect.app.ui.components.RideButton
import com.mysmartconnect.app.ui.components.RideOutlinedButton
import com.mysmartconnect.app.ui.components.RouteIllustration
import com.mysmartconnect.app.ui.components.ScreenHeader
import com.mysmartconnect.app.ui.components.StatTile
import com.mysmartconnect.app.ui.theme.RideTheme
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "Navigate",
                subtitle = "Google Maps → cluster LCD",
                trailing = { ConnectionStatusPill(bleState.connectionState) },
            )
        }

        if (guidance != null) {
            item(key = "instruction") {
                InstructionCard(guidance)
            }
            item(key = "route") {
                RouteCard(guidance = guidance, navState = navState, nowMs = nowMs)
            }
            item(key = "stats") {
                NavStatTiles(guidance)
            }
            item(key = "stop_cta") {
                RideButton(
                    onClick = onStopLcdNavigation,
                    enabled = bikeConnected,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Send stop frame to LCD")
                }
            }
            item(key = "live_detail") {
                LiveGuidanceCard(
                    guidance = guidance,
                    navState = navState,
                    nowMs = nowMs,
                    bikeConnected = bikeConnected,
                )
            }
        } else {
            item(key = "waiting") {
                WaitingCard(
                    hasNotificationAccess = hasNotificationAccess,
                    bikeConnected = bikeConnected,
                    onOpenMaps = onOpenMaps,
                )
            }
        }

        item(key = "setup") {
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

        item(key = "mirror") {
            MirrorCard(
                navState = navState,
                onToggleMirror = onToggleMirror,
            )
        }

        item(key = "testing") {
            InstrumentCard {
                Overline("Testing")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Testing without a route",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "To check the cluster before riding, use the manual Left / Right / Straight buttons in Cluster Controls on the Home tab. " +
                        "\"Send stop frame\" tries to clear the navigation display (5A 4E active = 0; this end-of-navigation flag is best-effort).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                RideOutlinedButton(
                    onClick = onStopLcdNavigation,
                    enabled = bikeConnected,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Send stop frame to LCD")
                }
            }
        }

        if (navState.rawExtras.isNotBlank()) {
            item(key = "debug") {
                InstrumentCard {
                    Overline("Debug")
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Last Google Maps notification (debug)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = navState.rawExtras,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "privacy") {
            Text(
                text = "Privacy: Google Maps notifications are parsed on-device only. The app has no INTERNET permission and sends nothing off the phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InstructionCard(guidance: MapsNavGuidance) {
    val ink = Color(0xFF0E1A3A)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Color.White,
        contentColor = ink,
        border = BorderStroke(1.dp, Color(0xFFE2E8F5)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ManeuverGlyph(
                maneuver = guidance.maneuver,
                modifier = Modifier.size(44.dp),
                tint = ink,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = guidance.distanceToTurnMeters?.let { LiveNavBridge.formatDistance(it) } ?: "—",
                    style = MaterialTheme.typography.displaySmall,
                    color = ink,
                )
                Text(
                    text = guidance.instruction.ifBlank { guidance.roadName ?: guidance.maneuver.defaultText },
                    style = MaterialTheme.typography.bodyLarge,
                    color = ink.copy(alpha = 0.82f),
                )
            }
        }
    }
}

@Composable
private fun RouteCard(
    guidance: MapsNavGuidance,
    navState: LiveNavUiState,
    nowMs: Long,
) {
    val colors = RideTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(colors.heroStart, colors.heroEnd))),
    ) {
        RouteIllustration(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            lineColor = colors.good,
            gridColor = colors.heroContent.copy(alpha = 0.12f),
            startColor = colors.heroContent,
            endColor = MaterialTheme.colorScheme.primary,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Overline("Cluster output", color = colors.heroMuted)
                Text(
                    text = guidance.maneuver.defaultText,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.heroContent,
                )
                Text(
                    text = "\"${guidance.lcdText}\"",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.heroContent,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = "Sent in 5A 4E: ${
                        guidance.distanceToTurnMeters?.let { "${MapsNavParser.clusterDistanceMeters(it)} m" } ?: "—"
                    }",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.heroMuted,
                    modifier = Modifier.weight(1f),
                )
                navState.lastSentAtMs?.let { sent ->
                    val agoSec = ((nowMs - sent) / 1000L).coerceAtLeast(0L)
                    Text(
                        text = if (agoSec <= 1L) "sent now" else "sent ${agoSec}s ago",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.heroContent,
                    )
                }
            }
        }
    }
}

@Composable
private fun NavStatTiles(guidance: MapsNavGuidance) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatTile(
            label = "Arrival",
            value = guidance.etaMinutes?.let { "$it min" } ?: "—",
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = "Left",
            value = guidance.remainingDistanceMeters?.let { LiveNavBridge.formatDistance(it) } ?: "—",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun WaitingCard(
    hasNotificationAccess: Boolean,
    bikeConnected: Boolean,
    onOpenMaps: () -> Unit,
) {
    InstrumentCard {
        Overline("Live guidance")
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Waiting for Google Maps navigation",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = when {
                !hasNotificationAccess ->
                    "Grant Notification access below so MySmartConnect can read Google Maps' navigation notification."
                !bikeConnected ->
                    "Connect your bike on the Home tab, then start a route in Google Maps."
                else ->
                    "Open Google Maps and start a route. Turn arrows, distance and road name will appear here and on the cluster LCD automatically."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        RideButton(
            onClick = onOpenMaps,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Open Google Maps")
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
    InstrumentCard {
        Overline("Setup")
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Google Maps → cluster LCD",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Live turn-by-turn: the bike cluster shows the maneuver arrow, distance to the turn and a short road name while Google Maps navigates on this phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))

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
            Spacer(modifier = Modifier.height(8.dp))
            RideButton(
                onClick = onOpenNotificationAccess,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Grant Notification Access")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        StepRow(
            number = "2",
            title = "Bike BLE link",
            ok = bikeConnected,
            detail = if (bikeConnected) {
                "Connected${connectedName?.let { " — $it" } ?: ""}. A silent \"Bike link\" notification keeps it alive in the background."
            } else {
                "Not connected yet. Connect on the Home tab (close official TVS Connect first)."
            },
        )
        if (!bikeConnected) {
            Spacer(modifier = Modifier.height(8.dp))
            RideOutlinedButton(
                onClick = onOpenHome,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Go to Home to connect")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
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
        Spacer(modifier = Modifier.height(10.dp))
        RideOutlinedButton(
            onClick = onOpenMaps,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Open Google Maps")
        }
    }
}

@Composable
private fun StepRow(number: String, title: String, ok: Boolean, detail: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(
                    color = if (ok) RideTheme.colors.good.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelLarge,
                color = if (ok) RideTheme.colors.good else MaterialTheme.colorScheme.primary,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "$title  ${if (ok) "✓" else "•"}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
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
    InstrumentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Mirror Google Maps to cluster LCD",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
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
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Navigation frame pairs sent: ${navState.packetsSent} · last event: ${navState.lastEvent}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (navState.active) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Keep-alive: re-sending the latest turn every ${LiveNavBridge.KEEP_ALIVE_INTERVAL_MS} ms",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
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
    InstrumentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Overline("Live cluster output")
                Text(
                    text = "Sent to the cluster LCD",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            navState.lastSentAtMs?.let { sent ->
                val agoSec = ((nowMs - sent) / 1000L).coerceAtLeast(0L)
                Text(
                    text = if (agoSec <= 1L) "sent now" else "sent ${agoSec}s ago",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "The cluster LCD clears turn-by-turn unless frames keep arriving, so this pair is re-sent every 0.5 s (same cadence as TVS Connect) until navigation ends.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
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
        Spacer(modifier = Modifier.height(10.dp))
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
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Google Maps instruction: ${guidance.instruction.ifBlank { "—" }}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (!bikeConnected) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Bike not connected — guidance will be sent as soon as the bike link is up.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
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
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
