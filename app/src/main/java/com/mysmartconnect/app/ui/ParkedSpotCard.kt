package com.mysmartconnect.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.parking.ParkedSpot
import com.mysmartconnect.app.parking.ParkingQuality
import com.mysmartconnect.app.parking.ParkingTrackerSnapshot
import com.mysmartconnect.app.parking.ParkingTrigger
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.ui.components.Hairline
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.components.Overline
import com.mysmartconnect.app.ui.components.RideButton
import com.mysmartconnect.app.ui.components.RideOutlinedButton
import com.mysmartconnect.app.ui.components.StatusPill
import com.mysmartconnect.app.ui.theme.RideTheme
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** Home card: latest parked spot, manual save and the "Save parked location" toggle. */
@Composable
fun ParkedSpotCard(
    latest: ParkedSpot?,
    parking: ParkingTrackerSnapshot,
    parkingEnabled: Boolean,
    hasLocationPermission: Boolean,
    manualSaveBusy: Boolean,
    onParkingToggle: (Boolean) -> Unit,
    onGrantLocation: () -> Unit,
    onSaveSpot: () -> Unit,
    onOpenInMaps: (ParkedSpot) -> Unit,
    onCopy: (ParkedSpot) -> Unit,
    onShare: (ParkedSpot) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(latest?.id, latest?.savedAtMs) {
        nowMs = System.currentTimeMillis()
        while (true) {
            delay(15_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val canSave = parkingEnabled && hasLocationPermission && !manualSaveBusy

    InstrumentCard(
        modifier = modifier,
        accent = if (latest != null) RideTheme.colors.good else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Overline("Last parked")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = latest?.displayLabel() ?: "No parked spot yet",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (latest != null) {
                val good = latest.quality == ParkingQuality.GOOD
                StatusPill(
                    text = if (good) "Good fix" else "Approximate",
                    tint = if (good) RideTheme.colors.good else RideTheme.colors.warn,
                )
            }
        }

        if (latest != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = TripFormat.formatCoordinate(latest.lat, latest.lon),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val savedAge = TripFormat.formatAge((nowMs - latest.savedAtMs).coerceAtLeast(0L))
            val savedClock = TripFormat.formatShortDateTime(
                latest.savedAtMs,
                TripFormat.utcOffsetMinutesAt(latest.savedAtMs),
            )
            Text(
                text = "${TripFormat.formatAccuracy(latest.accuracyM)} · saved $savedAge · $savedClock",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            latest.odometerKm?.let { odo ->
                Text(
                    text = "Odometer ${TripFormat.formatDistancePrecise(odo)} · ${latest.trigger.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            approxNote(latest)?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = RideTheme.colors.warn,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RideButton(
                    onClick = { onOpenInMaps(latest) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text("Open in Maps", maxLines = 1)
                }
                RideOutlinedButton(
                    onClick = onSaveSpot,
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text(if (manualSaveBusy) "Locating…" else "Save spot", maxLines = 1)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RideOutlinedButton(
                    onClick = { onCopy(latest) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text("Copy", maxLines = 1)
                }
                RideOutlinedButton(
                    onClick = { onShare(latest) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text("Share", maxLines = 1)
                }
                RideOutlinedButton(
                    onClick = onClear,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text("Clear", maxLines = 1)
                }
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = when {
                    !parkingEnabled ->
                        "Turn on Save parked location to capture the bike's spot when the Ronin link drops while parked, or save it manually."
                    !hasLocationPermission ->
                        "Allow precise location so MySmartConnect can save where you parked. The app is offline and never uploads it."
                    else ->
                        "Waiting for a stationary stop. The saved pin will appear here as soon as the bike is parked and the link drops."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (parkingEnabled && !hasLocationPermission) {
                    RideButton(
                        onClick = onGrantLocation,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Text("Allow location", maxLines = 1)
                    }
                }
                RideOutlinedButton(
                    onClick = onSaveSpot,
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text(if (manualSaveBusy) "Locating…" else "Save parked spot", maxLines = 1)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Hairline()
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Save parked location",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = parking.lastMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = parkingEnabled,
                onCheckedChange = onParkingToggle,
            )
        }
    }
}

/** History row used in the Trips → Parked list. */
@Composable
fun ParkedHistoryCard(
    spot: ParkedSpot,
    onOpenInMaps: (ParkedSpot) -> Unit,
    onCopy: (ParkedSpot) -> Unit,
    onShare: (ParkedSpot) -> Unit,
    onDelete: (ParkedSpot) -> Unit,
    modifier: Modifier = Modifier,
) {
    val good = spot.quality == ParkingQuality.GOOD
    InstrumentCard(
        modifier = modifier,
        accent = if (spot.isLatest) MaterialTheme.colorScheme.primary else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Overline(
                    text = if (spot.isLatest) "Latest · ${spot.trigger.label}" else spot.trigger.label,
                    color = if (spot.isLatest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = spot.displayLabel(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = if (good) "Good" else "Approx",
                tint = if (good) RideTheme.colors.good else RideTheme.colors.warn,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = TripFormat.formatCoordinate(spot.lat, spot.lon),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurface,
        )
        val savedClock = TripFormat.formatDateTime(
            spot.savedAtMs,
            TripFormat.utcOffsetMinutesAt(spot.savedAtMs),
        )
        Text(
            text = "${TripFormat.formatAccuracy(spot.accuracyM)} · $savedClock",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        approxNote(spot)?.let { note ->
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = RideTheme.colors.warn,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RideButton(
                onClick = { onOpenInMaps(spot) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Text("Open", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            RideOutlinedButton(
                onClick = { onCopy(spot) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Text("Copy", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            RideOutlinedButton(
                onClick = { onShare(spot) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Text("Share", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            RideOutlinedButton(
                onClick = { onDelete(spot) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Text("Delete", style = MaterialTheme.typography.labelMedium, color = RideTheme.colors.bad, maxLines = 1)
            }
        }
    }
}

fun parkedSpotClipboardText(spot: ParkedSpot): String = buildString {
    appendLine(spot.displayLabel())
    appendLine(TripFormat.formatCoordinate(spot.lat, spot.lon))
    append(TripFormat.geoUri(spot.lat, spot.lon))
}

fun parkedSpotShareText(spot: ParkedSpot): String = buildString {
    appendLine("Parked location: ${spot.displayLabel()}")
    appendLine(TripFormat.formatCoordinate(spot.lat, spot.lon))
    appendLine(TripFormat.geoUri(spot.lat, spot.lon))
    val approx = if (spot.quality == ParkingQuality.APPROXIMATE) " (approximate)" else ""
    appendLine("Accuracy: ${TripFormat.formatAccuracy(spot.accuracyM)}$approx")
    val offset = TripFormat.utcOffsetMinutesAt(spot.savedAtMs)
    append("Saved: ${TripFormat.formatDateTime(spot.savedAtMs, offset)}")
    spot.odometerKm?.let { odo ->
        append("\nOdometer: ${TripFormat.formatDistancePrecise(odo)}")
    }
}

private fun approxNote(spot: ParkedSpot): String? = when {
    spot.trigger == ParkingTrigger.MANUAL_FALLBACK ->
        "Approximate — last-known ${TripFormat.formatAccuracy(spot.accuracyM)} fix, captured ${fixAgeText(spot.fixAgeMs)}."
    spot.quality == ParkingQuality.APPROXIMATE ->
        "Approximate — ${TripFormat.formatAccuracy(spot.accuracyM)} fix, captured ${fixAgeText(spot.fixAgeMs)}."
    else -> null
}

private fun fixAgeText(ageMs: Long): String {
    val sec = (ageMs / 1000L).coerceAtLeast(0L)
    return when {
        sec < 5L -> "just before saving"
        sec < 60L -> "${sec}s before saving"
        sec < 3600L -> "${sec / 60L} min before saving"
        else -> String.format(Locale.US, "%.1f h before saving", sec / 3600.0)
    }
}

/** Short one-line summary used in snackbars and confirmations. */
fun parkedSpotSummary(spot: ParkedSpot): String =
    "${spot.displayLabel()} · ${TripFormat.formatAccuracy(spot.accuracyM)}"
