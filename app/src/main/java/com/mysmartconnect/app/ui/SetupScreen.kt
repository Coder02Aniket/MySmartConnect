package com.mysmartconnect.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.alerts.AlertUiState
import com.mysmartconnect.app.alerts.HandlebarUiState
import com.mysmartconnect.app.alerts.domain.AlertSettings
import com.mysmartconnect.app.alerts.domain.HandlebarAction
import com.mysmartconnect.app.alerts.domain.HandlebarMapper
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.ui.components.BulletNote
import com.mysmartconnect.app.ui.components.ConnectionStatusPill
import com.mysmartconnect.app.ui.components.Hairline
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.components.Overline
import com.mysmartconnect.app.ui.components.RideButton
import com.mysmartconnect.app.ui.components.RideOutlinedButton
import com.mysmartconnect.app.ui.components.RideTonalButton
import com.mysmartconnect.app.ui.components.ScreenHeader
import com.mysmartconnect.app.ui.components.StatusPill
import com.mysmartconnect.app.ui.theme.RideTheme
import com.mysmartconnect.app.vehicle.VehicleCatalog
import com.mysmartconnect.app.vehicle.VehicleProfile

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
    routeRecordingEnabled: Boolean,
    hasFineLocation: Boolean,
    hasAnyLocation: Boolean,
    hasNotificationAccess: Boolean,
    alertSettings: AlertSettings,
    alertState: AlertUiState,
    handlebarEnabled: Boolean,
    handlebarMapping: Map<Int, HandlebarAction>,
    handlebarState: HandlebarUiState,
    onTripRecordingToggle: (Boolean) -> Unit,
    onParkingToggle: (Boolean) -> Unit,
    onRouteRecordingToggle: (Boolean) -> Unit,
    onGrantLocation: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onCallsAlertToggle: (Boolean) -> Unit,
    onSmsAlertToggle: (Boolean) -> Unit,
    onWhatsappAlertToggle: (Boolean) -> Unit,
    onVipOnlyToggle: (Boolean) -> Unit,
    onSaveVipContacts: (String) -> Unit,
    onHandlebarToggle: (Boolean) -> Unit,
    onAssignHandlebar: (HandlebarAction, Int) -> Unit,
    onClearHandlebarAction: (HandlebarAction) -> Unit,
    onTestHandlebarAction: (HandlebarAction) -> Unit,
    onDeleteTrips: () -> Unit,
    onDeleteParked: () -> Unit,
    onDeleteAll: () -> Unit,
    onForgetBike: () -> Unit,
    vehicleOverrideKey: String?,
    lastConnectedVehicleKey: String?,
    lastConnectedName: String?,
    onSelectVehicle: (String?) -> Unit,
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
                Spacer(modifier = Modifier.height(12.dp))
                Hairline()
                Spacer(modifier = Modifier.height(12.dp))

                ToggleRow(
                    title = "Save GPS route for GPX export",
                    body = when {
                        !routeRecordingEnabled -> "Off by default. Records offline GPS points during active trips so you can export GPX."
                        hasFineLocation -> "On · precise location granted. Samples only while a trip is recording."
                        else -> "On · precise location permission is needed before routes can be saved."
                    },
                    checked = routeRecordingEnabled,
                    onCheckedChange = onRouteRecordingToggle,
                )
                if ((parkingEnabled || routeRecordingEnabled) && !hasFineLocation) {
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

        item(key = "vehicle_image") {
            VehicleImageCard(
                overrideKey = vehicleOverrideKey,
                lastConnectedKey = lastConnectedVehicleKey,
                lastConnectedName = lastConnectedName,
                onSelect = onSelectVehicle,
            )
        }

        item(key = "alerts_bridge") {
            AlertsCard(
                settings = alertSettings,
                state = alertState,
                hasNotificationAccess = hasNotificationAccess,
                onOpenNotificationAccess = onOpenNotificationAccess,
                onCallsToggle = onCallsAlertToggle,
                onSmsToggle = onSmsAlertToggle,
                onWhatsappToggle = onWhatsappAlertToggle,
                onVipOnlyToggle = onVipOnlyToggle,
                onSaveVipContacts = onSaveVipContacts,
            )
        }

        item(key = "handlebar_mapping") {
            HandlebarCard(
                enabled = handlebarEnabled,
                mapping = handlebarMapping,
                state = handlebarState,
                onToggle = onHandlebarToggle,
                onAssign = onAssignHandlebar,
                onClear = onClearHandlebarAction,
                onTest = onTestHandlebarAction,
            )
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

@Composable
private fun VehicleImageCard(
    overrideKey: String?,
    lastConnectedKey: String?,
    lastConnectedName: String?,
    onSelect: (String?) -> Unit,
) {
    val current = VehicleCatalog.resolve(overrideKey, lastConnectedKey)
    val autoProfile = VehicleCatalog.resolve(null, lastConnectedKey)
    val autoSubtitle = when {
        lastConnectedName != null -> "Last connected: $lastConnectedName"
        lastConnectedKey != null -> "Last connected: ${autoProfile.displayName}"
        else -> "No bike connected yet · showing ${autoProfile.displayName} until one connects"
    }
    InstrumentCard(accent = MaterialTheme.colorScheme.primary) {
        Overline("Vehicle image")
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "My vehicle",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Current: ${current.displayName} · ${if (overrideKey == null) "Auto" else "Manual"}. " +
                "Auto follows the last bike that connected; pick a model to lock the Home hero image.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VehicleOptionRow(
                selected = overrideKey == null,
                profile = autoProfile,
                title = "Auto (follow last connected)",
                subtitle = autoSubtitle,
                onClick = { onSelect(null) },
            )
            VehicleCatalog.profiles.forEach { profile ->
                VehicleOptionRow(
                    selected = overrideKey == profile.key,
                    profile = profile,
                    title = profile.displayName,
                    subtitle = profile.subtitle,
                    onClick = { onSelect(profile.key) },
                )
            }
            VehicleOptionRow(
                selected = overrideKey == VehicleCatalog.generic.key,
                profile = VehicleCatalog.generic,
                title = VehicleCatalog.generic.displayName,
                subtitle = "Generic image for non-TVS or unknown bikes",
                onClick = { onSelect(VehicleCatalog.generic.key) },
            )
        }
    }
}

@Composable
private fun VehicleOptionRow(
    selected: Boolean,
    profile: VehicleProfile,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val border = BorderStroke(
        width = 1.dp,
        color = if (selected) MaterialTheme.colorScheme.primary else RideTheme.colors.panelBorder,
    )
    val container = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .border(border, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VehicleThumbnail(
            profile = profile,
            modifier = Modifier.size(width = 68.dp, height = 38.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.outline,
            ),
        )
    }
}

@Composable
private fun VehicleThumbnail(profile: VehicleProfile, modifier: Modifier = Modifier) {
    val illustration = vehicleImageIsIllustration(profile)
    val shape = RoundedCornerShape(10.dp)
    val backdrop: Brush = if (illustration) {
        Brush.linearGradient(listOf(RideTheme.colors.heroStart, RideTheme.colors.heroEnd))
    } else {
        SolidColor(RideTheme.colors.panelRaised)
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(backdrop),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(vehicleImageRes(profile)),
            contentDescription = null,
            contentScale = if (illustration) ContentScale.Fit else ContentScale.Crop,
            modifier = if (illustration) {
                Modifier
                    .fillMaxSize()
                    .padding(3.dp)
            } else {
                Modifier.fillMaxSize()
            },
        )
    }
}

@Composable
private fun AlertsCard(
    settings: AlertSettings,
    state: AlertUiState,
    hasNotificationAccess: Boolean,
    onOpenNotificationAccess: () -> Unit,
    onCallsToggle: (Boolean) -> Unit,
    onSmsToggle: (Boolean) -> Unit,
    onWhatsappToggle: (Boolean) -> Unit,
    onVipOnlyToggle: (Boolean) -> Unit,
    onSaveVipContacts: (String) -> Unit,
) {
    var vipInput by remember(settings.vipContacts) { mutableStateOf(settings.vipContacts) }
    val anyEnabled = settings.callsEnabled || settings.smsEnabled || settings.whatsappEnabled

    InstrumentCard(accent = MaterialTheme.colorScheme.secondary) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Overline("Cluster alerts")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Calls, SMS & WhatsApp",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            StatusPill(
                text = when {
                    !hasNotificationAccess -> "Access needed"
                    anyEnabled -> "Active"
                    else -> "Off"
                },
                tint = when {
                    !hasNotificationAccess -> RideTheme.colors.warn
                    anyEnabled -> RideTheme.colors.good
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = state.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!hasNotificationAccess) {
            Spacer(modifier = Modifier.height(10.dp))
            RideButton(
                onClick = onOpenNotificationAccess,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Grant Notification Access")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        ToggleRow(
            title = "Incoming call alerts",
            body = "Shows caller name on the cluster (5B 43 frame). Off by default.",
            checked = settings.callsEnabled,
            onCheckedChange = onCallsToggle,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Hairline()
        Spacer(modifier = Modifier.height(10.dp))
        ToggleRow(
            title = "SMS alerts",
            body = "Shows a short SMS sender banner on the cluster (5B 4C frame).",
            checked = settings.smsEnabled,
            onCheckedChange = onSmsToggle,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Hairline()
        Spacer(modifier = Modifier.height(10.dp))
        ToggleRow(
            title = "WhatsApp alerts",
            body = "Shows a short WhatsApp sender banner (skips group summaries).",
            checked = settings.whatsappEnabled,
            onCheckedChange = onWhatsappToggle,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Hairline()
        Spacer(modifier = Modifier.height(10.dp))
        ToggleRow(
            title = "VIP contacts only",
            body = "Only forward calls and messages matching a name or phone number below.",
            checked = settings.vipOnly,
            onCheckedChange = onVipOnlyToggle,
        )

        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = vipInput,
            onValueChange = { vipInput = it },
            label = { Text("VIP names or numbers (comma or newline separated)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RideTonalButton(
                onClick = { onSaveVipContacts(vipInput) },
                enabled = vipInput.trim() != settings.vipContacts.trim(),
            ) {
                Text("Save VIP list")
            }
            if (state.sentCount > 0) {
                Text(
                    text = "${state.sentCount} sent",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        BulletNote(
            text = "Message text is processed locally in memory and never stored or uploaded.",
            tint = MaterialTheme.colorScheme.secondary,
        )
    }
}

@Composable
private fun HandlebarCard(
    enabled: Boolean,
    mapping: Map<Int, HandlebarAction>,
    state: HandlebarUiState,
    onToggle: (Boolean) -> Unit,
    onAssign: (HandlebarAction, Int) -> Unit,
    onClear: (HandlebarAction) -> Unit,
    onTest: (HandlebarAction) -> Unit,
) {
    val lastCode = state.lastPressCode

    InstrumentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Overline("Experimental")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Handlebar button mapping",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            StatusPill(
                text = if (enabled) "On" else "Off",
                tint = if (enabled) RideTheme.colors.good else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        ToggleRow(
            title = "Trigger phone actions from cluster button",
            body = "Watches the inbound switch byte (5A 10[11]). Off by default.",
            checked = enabled,
            onCheckedChange = onToggle,
        )
        Spacer(modifier = Modifier.height(8.dp))
        BulletNote(
            text = state.lastMessage + if (lastCode != null) {
                " · Last code: ${HandlebarMapper.codeLabel(lastCode)}"
            } else {
                ""
            },
            tint = if (lastCode != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))
        BulletNote(
            text = "Press a handlebar switch while connected to capture its code, then tap Map last on any action below. Switch bit layout is experimental and may vary by cluster firmware.",
            tint = RideTheme.colors.warn,
        )

        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HandlebarAction.entries.forEach { action ->
                val assignedCode = mapping.entries.firstOrNull { it.value == action }?.key
                Hairline()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = action.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = assignedCode?.let { "Mapped to ${HandlebarMapper.codeLabel(it)}" } ?: "Not mapped",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (lastCode != null) {
                        RideTonalButton(
                            onClick = { onAssign(action, lastCode) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("Map ${HandlebarMapper.codeLabel(lastCode)}", maxLines = 1)
                        }
                    }
                    if (assignedCode != null) {
                        RideOutlinedButton(
                            onClick = { onClear(action) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("Clear", maxLines = 1)
                        }
                    } else {
                        RideOutlinedButton(
                            onClick = { onTest(action) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("Test", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
