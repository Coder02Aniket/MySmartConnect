package com.mysmartconnect.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.data.TripDetail
import com.mysmartconnect.app.parking.ParkedSpot
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.model.QualityFlag
import com.mysmartconnect.app.trips.model.RecorderSnapshot
import com.mysmartconnect.app.trips.model.TripListItem
import com.mysmartconnect.app.ui.components.ConnectionStatusPill
import com.mysmartconnect.app.ui.components.EmptyState
import com.mysmartconnect.app.ui.components.Hairline
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.components.Overline
import com.mysmartconnect.app.ui.components.RideButton
import com.mysmartconnect.app.ui.components.RideOutlinedButton
import com.mysmartconnect.app.ui.components.RideRing
import com.mysmartconnect.app.ui.components.ScreenHeader
import com.mysmartconnect.app.ui.components.StatTile
import com.mysmartconnect.app.ui.components.StatusPill
import com.mysmartconnect.app.ui.theme.RideTheme

@Composable
fun TripsScreen(
    viewModel: TripsViewModel,
    selectedTripId: Long?,
    connectionState: ConnectionState,
    hasLocationPermission: Boolean,
    onOpenTrip: (Long) -> Unit,
    onCloseTrip: () -> Unit,
    onSaveSpot: () -> Unit,
    onGrantLocation: () -> Unit,
    onOpenInMaps: (ParkedSpot) -> Unit,
    onCopyParked: (ParkedSpot) -> Unit,
    onShareParked: (ParkedSpot) -> Unit,
    onCopyCoach: (String) -> Unit,
    onShareCoach: (String) -> Unit,
    onExportGpx: (TripDetail) -> Unit,
) {
    LaunchedEffect(selectedTripId) {
        viewModel.selectTrip(selectedTripId)
    }

    val openTripId = selectedTripId
    if (openTripId != null) {
        BackHandler(enabled = true) { onCloseTrip() }
        val detailState by viewModel.detail.collectAsState()
        val shownState = if (detailState is TripDetailUiState.None) {
            TripDetailUiState.Loading
        } else {
            detailState
        }
        TripDetailScreen(
            state = shownState,
            onBack = onCloseTrip,
            onDelete = { viewModel.deleteTrip(openTripId) { onCloseTrip() } },
            onCopyCoach = onCopyCoach,
            onShareCoach = onShareCoach,
            onExportGpx = onExportGpx,
        )
        return
    }

    val trips by viewModel.trips.collectAsState()
    val parked by viewModel.parkedSpots.collectAsState()
    val recorder by viewModel.recorder.collectAsState()
    val parking by viewModel.parking.collectAsState()
    val parkingEnabled by viewModel.parkingEnabled.collectAsState()
    val manualSaveBusy by viewModel.manualSaveBusy.collectAsState()

    var parkedSelected by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            ScreenHeader(
                title = "Trips",
                subtitle = "Your rides, stored on this phone",
                trailing = { ConnectionStatusPill(connectionState) },
            )
        }

        item(key = "recorder") {
            RecorderBanner(recorder)
        }

        item(key = "filter") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SegmentPill(
                    label = "Rides",
                    selected = !parkedSelected,
                    onClick = { parkedSelected = false },
                )
                SegmentPill(
                    label = "Parked",
                    selected = parkedSelected,
                    onClick = { parkedSelected = true },
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = if (parkedSelected) {
                        "${parked.size} saved"
                    } else {
                        "${trips.size} ${if (trips.size == 1) "trip" else "trips"}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (!parkedSelected) {
            if (trips.isEmpty()) {
                item(key = "empty_rides") {
                    EmptyState(
                        title = "No trips recorded yet",
                        body = "Automatic recording starts a trip when the bike moves and ends it after 2 minutes stopped. " +
                            "Link your bike on Home and take a ride — completed trips appear here with charts and analysis.",
                    )
                }
            } else {
                item(key = "summary") {
                    TripsSummaryCard(trips)
                }
                items(trips, key = { it.id }) { trip ->
                    TripListCard(trip = trip, onClick = { onOpenTrip(trip.id) })
                }
            }
        } else {
            item(key = "parked_actions") {
                InstrumentCard(contentPadding = PaddingValues(16.dp)) {
                    Overline("Parked spots")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = parking.lastMessage,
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
                            enabled = parkingEnabled && hasLocationPermission && !manualSaveBusy,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        ) {
                            Text(if (manualSaveBusy) "Locating…" else "Save current spot", maxLines = 1)
                        }
                    }
                    if (!parkingEnabled) {
                        Text(
                            text = "Turn on Save parked location on Home or in Setup to enable saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
            if (parked.isEmpty()) {
                item(key = "empty_parked") {
                    EmptyState(
                        title = "No parked spots yet",
                        body = "With Save parked location on, MySmartConnect captures an offline GPS fix while the bike is stationary " +
                            "and saves it when the bike link drops. Up to 50 spots are kept on this phone.",
                    )
                }
            } else {
                items(parked, key = { it.id }) { spot ->
                    ParkedHistoryCard(
                        spot = spot,
                        onOpenInMaps = onOpenInMaps,
                        onCopy = onCopyParked,
                        onShare = onShareParked,
                        onDelete = { viewModel.deleteParkedSpot(spot.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary else RideTheme.colors.panelContainer,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(1.dp, if (selected) Color.Transparent else RideTheme.colors.panelBorder),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun TripsSummaryCard(trips: List<TripListItem>) {
    val totalDistanceKm = trips.sumOf { it.distanceKm ?: 0.0 }
    val totalDurationMs = trips.sumOf { it.durationMs ?: 0L }
    val cleanCount = trips.count { it.qualityFlags == 0 }
    val ringProgress = if (trips.isEmpty()) 0f else cleanCount.toFloat() / trips.size.toFloat()

    InstrumentCard(contentPadding = PaddingValues(18.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RideRing(
                progress = ringProgress,
                modifier = Modifier.size(176.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = trips.size.toString(),
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Rides",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatTile(
                    label = "Distance",
                    value = TripFormat.formatDistance(totalDistanceKm),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "Ride time",
                    value = TripFormat.formatDurationCompact(totalDurationMs),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RecorderBanner(recorder: RecorderSnapshot) {
    val active = recorder.activeTripId != null
    val tint = when {
        active -> MaterialTheme.colorScheme.primary
        recorder.recordingEnabled -> RideTheme.colors.good
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    InstrumentCard(
        accent = if (active) MaterialTheme.colorScheme.primary else null,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(tint, CircleShape),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Overline(
                        text = if (active) "Recording now" else "Trip recorder",
                        color = tint,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                if (active) {
                    val elapsed = TripFormat.formatDuration(recorder.elapsedMs)
                    val distance = TripFormat.formatDistance(recorder.distanceKm)
                    Text(
                        text = "$elapsed · $distance",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${recorder.sampleCount} samples · ${recorder.status}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = recorder.status,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (recorder.recordingEnabled) {
                            "Starts when the bike moves; ends after 2 min stopped."
                        } else {
                            "Off — turn on in Setup → Ride data."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when {
                active -> StatusPill("Live", MaterialTheme.colorScheme.primary)
                recorder.recordingEnabled -> StatusPill("Armed", RideTheme.colors.good)
                else -> StatusPill("Off", MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TripListCard(trip: TripListItem, onClick: () -> Unit) {
    val offset = trip.startUtcOffsetMin
    val distance = TripFormat.formatDistance(trip.distanceKm ?: 0.0)
    val duration = TripFormat.formatDuration(trip.durationMs ?: 0L)
    val flags = QualityFlag.describe(trip.qualityFlags)
    InstrumentCard(
        modifier = Modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${TripFormat.formatDate(trip.startedAtMs, offset)} · ${TripFormat.formatTimeOfDay(trip.startedAtMs, offset)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "$duration · Avg ${trip.avgSpeedKph?.let { TripFormat.formatSpeed(it) } ?: "—"} · Max ${
                        trip.maxSpeedKph?.let { "$it km/h" } ?: "—"
                    }",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = distance,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 1,
            )
        }
        if (flags.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Hairline()
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = flags.joinToString(" · ") { flagShortLabel(it) },
                style = MaterialTheme.typography.labelSmall,
                color = RideTheme.colors.warn,
                maxLines = 2,
            )
        }
    }
}

private fun flagShortLabel(flag: QualityFlag): String = when (flag) {
    QualityFlag.PARTIAL_START -> "Partial start"
    QualityFlag.DISTANCE_SPEED_FALLBACK -> "Speed-estimated distance"
    QualityFlag.CLOCK_FALLBACK -> "Clock fallback"
    QualityFlag.MERGED_GAP -> "Merged after link drop"
    QualityFlag.UNKNOWN_SPEED -> "Speed missing"
    QualityFlag.TELEMETRY_GAPS -> "Telemetry gaps"
    QualityFlag.FUEL_NO_DROP -> "Fuel gauge unchanged"
    QualityFlag.MISSING_ENGINE_TEMP -> "No engine temp"
    QualityFlag.MISSING_BATTERY -> "No battery voltage"
}
