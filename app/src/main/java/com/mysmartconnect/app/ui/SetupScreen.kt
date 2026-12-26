package com.mysmartconnect.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.ui.components.BulletNote
import com.mysmartconnect.app.ui.components.ConnectionStatusPill
import com.mysmartconnect.app.ui.components.Hairline
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.components.Overline
import com.mysmartconnect.app.ui.components.RideButton
import com.mysmartconnect.app.ui.components.RideOutlinedButton
import com.mysmartconnect.app.ui.components.ScreenHeader
import com.mysmartconnect.app.ui.theme.RideTheme

private enum class DeleteConfirm(val title: String, val body: String) {
    TRIPS("Delete trip history?", "Every recorded ride, its samples and analysis will be removed from this phone."),
    PARKED("Delete parked spots?", "All saved parked locations will be removed from this phone."),
    ALL("Delete all ride data?", "All recorded trips, samples, analysis and saved parked locations will be removed from this phone."),
}

@Composable
fun SetupScreen(
    lastBikeMac: String?,
    connectionState: ConnectionState,
    tripRecordingEnabled: Boolean,
    parkingEnabled: Boolean,
    hasFineLocation: Boolean,
    hasAnyLocation: Boolean,
    onTripRecordingToggle: (Boolean) -> Unit,
    onParkingToggle: (Boolean) -> Unit,
    onGrantLocation: () -> Unit,
    onDeleteTrips: () -> Unit,
    onDeleteParked: () -> Unit,
    onDeleteAll: () -> Unit,
    onForgetBike: () -> Unit,
) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf<DeleteConfirm?>(null) }

    confirm?.let { pending ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(pending.title) },
            text = { Text(pending.body + " This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = null
                        when (pending) {
                            DeleteConfirm.TRIPS -> onDeleteTrips()
                            DeleteConfirm.PARKED -> onDeleteParked()
                            DeleteConfirm.ALL -> onDeleteAll()
                        }
                    },
                ) {
                    Text("Delete", color = RideTheme.colors.bad)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Cancel") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "Setup",
                subtitle = "Ride data, reliability & local privacy",
                trailing = { ConnectionStatusPill(connectionState) },
            )
        }

        item(key = "ride_data") {
            InstrumentCard(accent = MaterialTheme.colorScheme.primary) {
                Overline("Ride data")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Trip recorder & parking",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(12.dp))

                ToggleRow(
                    title = "Record trips automatically",
                    body = "Starts when the bike moves, ends after 2 minutes stopped. Samples stay on this phone.",
                    checked = tripRecordingEnabled,
                    onCheckedChange = onTripRecordingToggle,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Hairline()
                Spacer(modifier = Modifier.height(12.dp))

                ToggleRow(
                    title = "Save parked location",
                    body = when {
                        !parkingEnabled -> "Off by default. When on, saves the bike's last spot when the link drops while parked."
                        hasFineLocation -> "On · precise location granted. Only requests GPS while stationary."
                        else -> "On · precise location permission is needed. Nothing is requested or saved until you allow it."
                    },
                    checked = parkingEnabled,
                    onCheckedChange = onParkingToggle,
                )
                if (parkingEnabled && !hasFineLocation) {
                    Spacer(modifier = Modifier.height(10.dp))
                    RideButton(onClick = onGrantLocation) {
                        Text("Allow precise location")
                    }
                } else if (hasAnyLocation && !hasFineLocation) {
                    Spacer(modifier = Modifier.height(10.dp))
                    RideOutlinedButton(onClick = onGrantLocation) {
                        Text("Grant precise location")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Hairline()
                Spacer(modifier = Modifier.height(12.dp))
                BulletNote(
                    text = "Privacy: trips and parked spots are stored only in this phone's local database. " +
                        "The app has no INTERNET permission and never uploads, geocodes or shares data unless you tap Share.",
                    tint = MaterialTheme.colorScheme.secondary,
                )
            }
        }

        item(key = "delete_actions") {
            InstrumentCard {
                Overline("Delete local data")
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RideOutlinedButton(
                        onClick = { confirm = DeleteConfirm.TRIPS },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Delete trip history", color = RideTheme.colors.bad)
                    }
                    RideOutlinedButton(
                        onClick = { confirm = DeleteConfirm.PARKED },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Delete parked locations", color = RideTheme.colors.bad)
                    }
                    RideOutlinedButton(
                        onClick = { confirm = DeleteConfirm.ALL },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Delete all ride data", color = RideTheme.colors.bad)
                    }
                }
            }
        }

        item(key = "reliability") {
            InstrumentCard {
                Overline("Reliability")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Android reliability checklist",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BulletNote(
                        text = "1. App Info → ⋮ → Allow restricted settings (needed on Android 13+ for Notification Access on a sideloaded APK).",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    BulletNote(
                        text = "2. Battery → No restrictions, and enable Autostart / Background activity so your OEM (HyperOS, One UI, ColorOS, etc.) keeps the BLE link alive in your pocket.",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    BulletNote(
                        text = "3. Keep official TVS Connect force-stopped while using MySmartConnect so both apps do not fight over the single BLE link.",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    BulletNote(
                        text = "4. Maps Nav tab → Grant Notification Access. Keep battery unrestricted and autostart on so the BLE link + turn-by-turn bridge stay alive while Google Maps is on screen.",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    BulletNote(
                        text = "5. For parked locations, allow precise location and keep GPS on. Battery savers may delay the first GPS fix; the app retries for up to 60 seconds while the bike is stationary.",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        item(key = "shortcuts") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RideButton(
                    onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open MySmartConnect App Info")
                }
                RideOutlinedButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open Bluetooth Settings")
                }
                RideOutlinedButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open Notification Access (Maps bridge)")
                }
            }
        }

        item(key = "saved_bike") {
            InstrumentCard {
                Overline("Saved bike")
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = lastBikeMac
                        ?: "No bike saved yet — connect once and it becomes the auto-reconnect target.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (lastBikeMac != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    RideOutlinedButton(onClick = onForgetBike) {
                        Text("Forget saved bike")
                    }
                }
            }
        }

        item(key = "footer") {
            Text(
                text = "MySmartConnect is fully offline: no INTERNET permission, no accounts, no Play Services. " +
                    "Everything is stored locally on your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    body: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
