package com.mysmartconnect.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.care.domain.FuelMath
import com.mysmartconnect.app.care.domain.MaintenanceItemDef
import com.mysmartconnect.app.care.domain.MaintenanceUrgency
import com.mysmartconnect.app.trips.RouteSnapshot
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.ui.components.BulletNote
import com.mysmartconnect.app.ui.components.ConnectionStatusPill
import com.mysmartconnect.app.ui.components.Hairline
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.components.Overline
import com.mysmartconnect.app.ui.components.RideButton
import com.mysmartconnect.app.ui.components.RideTonalButton
import com.mysmartconnect.app.ui.components.ScreenHeader
import com.mysmartconnect.app.ui.components.SectionHeader
import com.mysmartconnect.app.ui.components.StatTile
import com.mysmartconnect.app.ui.components.StatusPill
import com.mysmartconnect.app.ui.theme.RideTheme
import java.util.Locale

@Composable
fun CareScreen(
    state: CareUiState,
    connectionState: ConnectionState,
    routeEnabled: Boolean,
    routeSnapshot: RouteSnapshot,
    hasFineLocation: Boolean,
    onAddFuelFill: (atMs: Long, odometerKm: Double, litres: Double, pricePerLitre: Double?, fullTank: Boolean, note: String?) -> Unit,
    onDeleteFuelFill: (Long) -> Unit,
    onLogMaintenance: (code: String, title: String, performedAtMs: Long, odometerKm: Double, note: String?) -> Unit,
    onDeleteMaintenanceLog: (Long) -> Unit,
    onRouteToggle: (Boolean) -> Unit,
    onGrantLocation: () -> Unit,
) {
    var showAddFuelDialog by remember { mutableStateOf(false) }
    var activeMaintenanceItem by remember { mutableStateOf<MaintenanceItemDef?>(null) }

    if (showAddFuelDialog) {
        AddFuelDialog(
            initialOdometerKm = state.currentOdometerKm,
            onDismissRequest = { showAddFuelDialog = false },
            onSave = onAddFuelFill,
        )
    }

    activeMaintenanceItem?.let { item ->
        LogMaintenanceDialog(
            item = item,
            initialOdometerKm = state.currentOdometerKm,
            onDismissRequest = { activeMaintenanceItem = null },
            onSave = onLogMaintenance,
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "Bike care",
                subtitle = "Fuel log, service & GPX routes",
                trailing = { ConnectionStatusPill(connectionState) },
            )
        }

        item(key = "odometer_card") {
            InstrumentCard {
                Overline("Odometer status")
                Spacer(modifier = Modifier.height(4.dp))
                val odoFormatted = state.currentOdometerKm?.takeIf { it.isFinite() }
                    ?.let { String.format(Locale.US, "%,.1f km", it) } ?: "—"
                Text(
                    text = odoFormatted,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = state.odometerSource,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item(key = "fuel_header") {
            SectionHeader("Fuel economy", "Full-tank to full-tank mileage")
        }

        item(key = "fuel_stat_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatTile(
                        label = "Latest mileage",
                        value = state.fuelSummary.latestKmPerLitre?.let { TripFormat.formatDecimal(it, 1) } ?: "—",
                        unit = if (state.fuelSummary.latestKmPerLitre != null) "km/L" else null,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Avg mileage",
                        value = state.fuelSummary.averageKmPerLitre?.let { TripFormat.formatDecimal(it, 1) } ?: "—",
                        unit = if (state.fuelSummary.averageKmPerLitre != null) "km/L" else null,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatTile(
                        label = "Total fuel",
                        value = if (state.fuelSummary.totalLitres > 0) TripFormat.formatDecimal(state.fuelSummary.totalLitres, 1) else "0.0",
                        unit = "L",
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Total spend",
                        value = state.fuelSummary.totalCost?.let { String.format(Locale.US, "₹%.2f", it) } ?: "—",
                        unit = null,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "fuel_card") {
            InstrumentCard {
                BulletNote(
                    text = "Mileage is computed only between consecutive full-tank fill-ups and is never inferred from cluster gauge steps.",
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Spacer(modifier = Modifier.height(12.dp))
                RideButton(
                    onClick = { showAddFuelDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Log fuel fill")
                }
                Spacer(modifier = Modifier.height(14.dp))
                Hairline()
                Spacer(modifier = Modifier.height(12.dp))
                Overline("Recent fill-ups")
                Spacer(modifier = Modifier.height(8.dp))

                val recentFills = state.fuelFills.sortedByDescending { it.atMs }.take(15)
                if (recentFills.isEmpty()) {
                    Text(
                        text = "No fuel fills logged yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        recentFills.forEachIndexed { index, fill ->
                            if (index > 0) Hairline()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = TripFormat.formatShortDate(
                                                fill.atMs,
                                                TripFormat.utcOffsetMinutesAt(fill.atMs),
                                            ),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        StatusPill(
                                            text = if (fill.fullTank) "Full" else "Partial",
                                            tint = if (fill.fullTank) RideTheme.colors.good else RideTheme.colors.warn,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val details = buildList {
                                        add("${TripFormat.formatDecimal(fill.odometerKm, 1)} km")
                                        add("${TripFormat.formatDecimal(fill.litres, 2)} L")
                                        val cost = FuelMath.totalCost(fill.litres, fill.pricePerLitre)
                                        if (cost != null) {
                                            add(String.format(Locale.US, "₹%.2f", cost))
                                        }
                                    }
                                    Text(
                                        text = details.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (!fill.note.isNullOrBlank()) {
                                        Text(
                                            text = fill.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                TextButton(onClick = { onDeleteFuelFill(fill.id) }) {
                                    Text("Delete", color = RideTheme.colors.bad)
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "maintenance_header") {
            SectionHeader("Maintenance", "Default guidance — confirm in owner's manual")
        }

        items(state.maintenanceDue, key = { it.item.code }) { due ->
            val (urgencyLabel, urgencyTint) = when (due.urgency) {
                MaintenanceUrgency.OVERDUE -> "Overdue" to RideTheme.colors.bad
                MaintenanceUrgency.DUE_SOON -> "Due soon" to RideTheme.colors.warn
                MaintenanceUrgency.OK -> "OK" to RideTheme.colors.good
                MaintenanceUrgency.NOT_LOGGED -> "Not logged" to MaterialTheme.colorScheme.onSurfaceVariant
            }

            InstrumentCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = due.item.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusPill(text = urgencyLabel, tint = urgencyTint)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = due.headline,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Every ${due.item.intervalKm.toInt()} km or ${due.item.intervalDays} days",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (due.lastDoneAtMs != null || due.lastDoneOdoKm != null) {
                    val lastDoneParts = buildList {
                        if (due.lastDoneAtMs != null) {
                            add(TripFormat.formatShortDate(due.lastDoneAtMs, TripFormat.utcOffsetMinutesAt(due.lastDoneAtMs)))
                        }
                        if (due.lastDoneOdoKm != null) {
                            add("${TripFormat.formatDecimal(due.lastDoneOdoKm, 1)} km")
                        }
                    }
                    Text(
                        text = "Last done: ${lastDoneParts.joinToString(" at ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                RideTonalButton(onClick = { activeMaintenanceItem = due.item }) {
                    Text("Mark done")
                }
            }
        }

        if (state.maintenanceLogs.isNotEmpty()) {
            item(key = "service_history") {
                InstrumentCard {
                    Overline("Service history")
                    Spacer(modifier = Modifier.height(8.dp))
                    val recentLogs = state.maintenanceLogs
                        .sortedByDescending { it.performedAtMs }
                        .take(15)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        recentLogs.forEachIndexed { index, log ->
                            if (index > 0) Hairline()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = log.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    val dateStr = TripFormat.formatShortDate(
                                        log.performedAtMs,
                                        TripFormat.utcOffsetMinutesAt(log.performedAtMs),
                                    )
                                    val odoStr = "${TripFormat.formatDecimal(log.odometerKm, 1)} km"
                                    Text(
                                        text = "$dateStr · $odoStr",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (!log.note.isNullOrBlank()) {
                                        Text(
                                            text = log.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                TextButton(onClick = { onDeleteMaintenanceLog(log.id) }) {
                                    Text("Delete", color = RideTheme.colors.bad)
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "gpx_route_card") {
            InstrumentCard {
                Overline("Route export")
                Spacer(modifier = Modifier.height(2.dp))
                ToggleRow(
                    title = "Save GPS route during trips",
                    body = routeSnapshot.statusMessage,
                    checked = routeEnabled,
                    onCheckedChange = onRouteToggle,
                )
                if (routeEnabled && !hasFineLocation) {
                    Spacer(modifier = Modifier.height(10.dp))
                    RideButton(onClick = onGrantLocation) {
                        Text("Allow precise location")
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Hairline()
                Spacer(modifier = Modifier.height(12.dp))
                BulletNote(
                    text = "Routes stay 100% local on this phone and are only exported when you tap Export GPX on a trip.",
                    tint = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    body: String?,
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
            if (body != null) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun AddFuelDialog(
    initialOdometerKm: Double?,
    onDismissRequest: () -> Unit,
    onSave: (atMs: Long, odometerKm: Double, litres: Double, pricePerLitre: Double?, fullTank: Boolean, note: String?) -> Unit,
) {
    var odoText by remember {
        mutableStateOf(
            initialOdometerKm?.takeIf { it.isFinite() && it >= 0.0 }
                ?.let { TripFormat.formatDecimal(it, 1) } ?: "",
        )
    }
    var litresText by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var fullTank by remember { mutableStateOf(true) }
    var noteText by remember { mutableStateOf("") }

    val odo = odoText.toDoubleOrNull() ?: Double.NaN
    val litres = litresText.toDoubleOrNull() ?: Double.NaN
    val trimmedPrice = priceText.trim()
    val price = if (trimmedPrice.isEmpty()) null else (trimmedPrice.toDoubleOrNull() ?: Double.NaN)

    val validationError = FuelMath.validate(odo, litres, price)

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("Log fuel fill") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = odoText,
                    onValueChange = { odoText = it },
                    label = { Text("Odometer (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = litresText,
                    onValueChange = { litresText = it },
                    label = { Text("Litres") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text("Price per litre (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    title = "Full tank",
                    body = null,
                    checked = fullTank,
                    onCheckedChange = { fullTank = it },
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (validationError != null && (odoText.isNotEmpty() || litresText.isNotEmpty() || priceText.isNotEmpty())) {
                    Text(
                        text = validationError,
                        color = RideTheme.colors.bad,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (validationError == null) {
                        onSave(
                            System.currentTimeMillis(),
                            odo,
                            litres,
                            price,
                            fullTank,
                            noteText.trim().ifEmpty { null },
                        )
                        onDismissRequest()
                    }
                },
                enabled = validationError == null,
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun LogMaintenanceDialog(
    item: MaintenanceItemDef,
    initialOdometerKm: Double?,
    onDismissRequest: () -> Unit,
    onSave: (code: String, title: String, performedAtMs: Long, odometerKm: Double, note: String?) -> Unit,
) {
    var odoText by remember {
        mutableStateOf(
            initialOdometerKm?.takeIf { it.isFinite() && it >= 0.0 }
                ?.let { TripFormat.formatDecimal(it, 1) } ?: "",
        )
    }
    var noteText by remember { mutableStateOf("") }

    val odo = odoText.toDoubleOrNull() ?: Double.NaN
    val isOdoValid = odo.isFinite() && odo >= 0.0
    val validationError = if (!isOdoValid) {
        if (odoText.isEmpty()) "Odometer is required"
        else "Odometer must be a finite non-negative number"
    } else null

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("Mark ${item.title} done") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = odoText,
                    onValueChange = { odoText = it },
                    label = { Text("Odometer (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (validationError != null && odoText.isNotEmpty()) {
                    Text(
                        text = validationError,
                        color = RideTheme.colors.bad,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isOdoValid) {
                        onSave(
                            item.code,
                            item.title,
                            System.currentTimeMillis(),
                            odo,
                            noteText.trim().ifEmpty { null },
                        )
                        onDismissRequest()
                    }
                },
                enabled = isOdoValid,
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel")
            }
        },
    )
}
