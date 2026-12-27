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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mysmartconnect.app.coach.CoachTone
import com.mysmartconnect.app.coach.RideCoach
import com.mysmartconnect.app.data.TripDetail
import com.mysmartconnect.app.trips.domain.GpxExporter
import com.mysmartconnect.app.trips.domain.GpxPoint
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.model.ChartPanelData
import com.mysmartconnect.app.trips.model.DistanceBasis
import com.mysmartconnect.app.trips.model.EndReason
import com.mysmartconnect.app.trips.model.GearUsage
import com.mysmartconnect.app.trips.model.HistogramBin
import com.mysmartconnect.app.trips.model.QualityFlag
import com.mysmartconnect.app.trips.model.TripSummary
import com.mysmartconnect.app.ui.components.BulletNote
import com.mysmartconnect.app.ui.components.EmptyState
import com.mysmartconnect.app.ui.components.Hairline
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.components.MetricRow
import com.mysmartconnect.app.ui.components.Overline
import com.mysmartconnect.app.ui.components.RideButton
import com.mysmartconnect.app.ui.components.RideOutlinedButton
import com.mysmartconnect.app.ui.components.RideTonalButton
import com.mysmartconnect.app.ui.components.SectionHeader
import com.mysmartconnect.app.ui.components.StatusPill
import com.mysmartconnect.app.ui.theme.RideTheme
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TripDetailScreen(
    state: TripDetailUiState,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onCopyCoach: (String) -> Unit,
    onShareCoach: (String) -> Unit,
    onExportGpx: (TripDetail) -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this trip?") },
            text = {
                Text("All samples and analysis for this ride will be removed from this phone. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text("Delete", color = RideTheme.colors.bad)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    when (state) {
        TripDetailUiState.None, TripDetailUiState.Missing -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DetailTopBar(onBack = onBack, onDelete = null)
                EmptyState(
                    title = "Trip not found",
                    body = "This trip may have been deleted or was too short to keep.",
                )
            }
        }

        TripDetailUiState.Loading -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DetailTopBar(onBack = onBack, onDelete = null)
                EmptyState(title = "Loading trip…", body = "Computing analysis from stored samples.")
            }
        }

        is TripDetailUiState.Loaded -> {
            TripDetailContent(
                detail = state.detail,
                onBack = onBack,
                onRequestDelete = { confirmDelete = true },
                onCopyCoach = onCopyCoach,
                onShareCoach = onShareCoach,
                onExportGpx = onExportGpx,
            )
        }
    }
}

@Composable
private fun DetailTopBar(
    onBack: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RideOutlinedButton(
            onClick = onBack,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text("‹ Back")
        }
        Spacer(modifier = Modifier.weight(1f))
        if (onDelete != null) {
            RideOutlinedButton(
                onClick = onDelete,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text("Delete", color = RideTheme.colors.bad)
            }
        }
    }
}

@Composable
private fun TripDetailContent(
    detail: TripDetail,
    onBack: () -> Unit,
    onRequestDelete: () -> Unit,
    onCopyCoach: (String) -> Unit,
    onShareCoach: (String) -> Unit,
    onExportGpx: (TripDetail) -> Unit,
) {
    val s = detail.summary
    val chartGroups: List<List<ChartPanelData>> = remember(detail.panels) {
        detail.panels.groupBy { it.key }.values.toList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "top") {
            DetailTopBar(onBack = onBack, onDelete = onRequestDelete)
        }

        item(key = "hero") {
            TripHeroCard(detail)
        }

        item(key = "ride_coach") {
            RideCoachCard(
                detail = detail,
                onCopyCoach = onCopyCoach,
                onShareCoach = onShareCoach,
            )
        }

        item(key = "gpx_export") {
            GpxExportCard(
                detail = detail,
                onExportGpx = onExportGpx,
            )
        }

        item(key = "notes") {
            QualityNotesCard(s)
        }

        if (chartGroups.isNotEmpty()) {
            item(key = "charts_header") {
                SectionHeader("Ride timeline", "Shared elapsed-time axis · tap any chart to inspect values")
            }
            items(chartGroups.size, key = { idx -> "chart_$idx" }) { idx ->
                TimelineChartCard(panels = chartGroups[idx])
            }
        }

        item(key = "speed_time") {
            SectionHeader("Speed & time", null)
            InstrumentCard {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        MetricRow("Moving", TripFormat.formatDuration(s.movingMs))
                        MetricRow("Stopped", TripFormat.formatDuration(s.stoppedMs))
                        MetricRow("Idle (engine on)", TripFormat.formatDuration(s.idleMs))
                        MetricRow("Unknown speed", TripFormat.formatDuration(s.unknownSpeedMs))
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        MetricRow("Avg while moving", s.avgMovingKph?.let { TripFormat.formatSpeed(it) } ?: "—")
                        MetricRow("Avg overall", s.avgOverallKph?.let { TripFormat.formatSpeed(it) } ?: "—")
                        MetricRow("Max speed", s.maxSpeedKph?.let { "$it km/h" } ?: "—")
                        MetricRow("Cluster top speed", s.clusterTopSpeedKph?.let { "$it km/h" } ?: "—")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Hairline()
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        MetricRow("Stops", "${s.stopCount}")
                        MetricRow("Longest stop", TripFormat.formatDuration(s.longestStopMs))
                        MetricRow("Telemetry gap", TripFormat.formatDuration(s.gapMs))
                        MetricRow("Clock fallback", if (s.clockFallbackUsed) "Used" else "No")
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        MetricRow("Odometer Δ", s.odoDeltaKm?.let { TripFormat.formatDistancePrecise(it) } ?: "—")
                        MetricRow("Speed integral", TripFormat.formatDistancePrecise(s.speedIntegralKm))
                        MetricRow("Warm-up", s.warmupMs?.let { TripFormat.formatDuration(it) } ?: "—")
                        MetricRow("Analyzer", "v${s.analyzerVersion}")
                    }
                }
            }
        }

        item(key = "temps") {
            SectionHeader("Temperature", "Engine coolant & intake")
            InstrumentCard {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        MetricRow("Engine start", s.engineTempStartC?.let { TripFormat.formatTemp(it) } ?: "—")
                        MetricRow("Engine end", s.engineTempEndC?.let { TripFormat.formatTemp(it) } ?: "—")
                        MetricRow("Engine min", s.engineTempMinC?.let { TripFormat.formatTemp(it) } ?: "—")
                        MetricRow("Engine max", s.engineTempMaxC?.let { TripFormat.formatTemp(it) } ?: "—")
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        MetricRow("Intake start", s.intakeTempStartC?.let { TripFormat.formatTemp(it) } ?: "—")
                        MetricRow("Intake end", s.intakeTempEndC?.let { TripFormat.formatTemp(it) } ?: "—")
                        MetricRow("Intake min", s.intakeTempMinC?.let { TripFormat.formatTemp(it) } ?: "—")
                        MetricRow("Intake max", s.intakeTempMaxC?.let { TripFormat.formatTemp(it) } ?: "—")
                    }
                }
            }
        }

        item(key = "battery") {
            SectionHeader("Battery", "12 V system voltage")
            InstrumentCard {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        MetricRow("Start", s.batteryStartV?.let { TripFormat.formatVoltage(it) } ?: "—")
                        MetricRow("End", s.batteryEndV?.let { TripFormat.formatVoltage(it) } ?: "—")
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        MetricRow("Min", s.batteryMinV?.let { TripFormat.formatVoltage(it) } ?: "—")
                        MetricRow("Max", s.batteryMaxV?.let { TripFormat.formatVoltage(it) } ?: "—")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Hairline()
                Spacer(modifier = Modifier.height(8.dp))
                MetricRow("Time below 12.0 V", TripFormat.formatDuration(s.batteryLowMs))
            }
        }

        item(key = "fuel") {
            SectionHeader("Fuel reference", "Raw gauge steps only — no estimated litres")
            InstrumentCard {
                MetricRow("Gauge start", s.fuelStartRaw?.let { "$it" } ?: "—")
                MetricRow("Gauge end", s.fuelEndRaw?.let { "$it" } ?: "—")
                MetricRow("Gauge drop", s.fuelRawDelta?.let { TripFormat.formatFuelSteps(it) } ?: "—")
                MetricRow("Km per gauge step", s.kmPerRawStep?.let { String.format(Locale.US, "%.1f km/step", it) } ?: "—")
                MetricRow("Cluster avg mileage", s.clusterAvgMileageKmpl?.let { "$it km/L" } ?: "—")
                if (s.hasFlag(QualityFlag.FUEL_NO_DROP)) {
                    Spacer(modifier = Modifier.height(6.dp))
                    BulletNote(
                        text = "Fuel gauge did not drop (or rose) during this trip, so no consumption is derived.",
                        tint = RideTheme.colors.warn,
                    )
                }
            }
        }

        item(key = "gear") {
            SectionHeader("Gear usage", "Time in each gear while known")
            InstrumentCard {
                GearBars(s.gear)
                Spacer(modifier = Modifier.height(8.dp))
                Hairline()
                Spacer(modifier = Modifier.height(8.dp))
                MetricRow("Neutral share", "${s.gear.neutralPercent.roundToInt()}%")
            }
        }

        item(key = "rpm") {
            SectionHeader("RPM bands", "500 RPM bins")
            InstrumentCard {
                HistogramBars(bins = s.rpmBins, accent = RideTheme.colors.chartRpm)
                Spacer(modifier = Modifier.height(8.dp))
                Hairline()
                Spacer(modifier = Modifier.height(8.dp))
                MetricRow("Peak RPM", s.rpmMax?.toString() ?: "—")
                MetricRow("Time at or above 5000 RPM", TripFormat.formatDuration(s.rpmHighMs))
            }
        }

        item(key = "throttle") {
            SectionHeader("Throttle", "10% bins")
            InstrumentCard {
                HistogramBars(bins = s.throttleBins, accent = RideTheme.colors.chartSpeed)
                Spacer(modifier = Modifier.height(8.dp))
                Hairline()
                Spacer(modifier = Modifier.height(8.dp))
                MetricRow("Average throttle", s.throttleAvgPercent?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—")
                MetricRow("Time at or above 80%", TripFormat.formatDuration(s.throttleHighMs))
            }
        }

        item(key = "delete_bottom") {
            Spacer(modifier = Modifier.height(4.dp))
            RideOutlinedButton(
                onClick = onRequestDelete,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Delete this trip", color = RideTheme.colors.bad)
            }
        }
    }
}

@Composable
private fun RideCoachCard(
    detail: TripDetail,
    onCopyCoach: (String) -> Unit,
    onShareCoach: (String) -> Unit,
) {
    val coachReport = remember(detail.trip, detail.summary) {
        RideCoach.review(detail.trip, detail.summary)
    }
    val shareableCoach = remember(detail.trip, detail.summary, coachReport) {
        RideCoach.shareText(detail.trip, detail.summary, coachReport)
    }
    val accentColor = when {
        coachReport.score >= 85 -> RideTheme.colors.good
        coachReport.score >= 70 -> MaterialTheme.colorScheme.primary
        coachReport.score >= 55 -> RideTheme.colors.warn
        else -> RideTheme.colors.bad
    }

    InstrumentCard(accent = accentColor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Overline("Ride coach")
            StatusPill(text = coachReport.grade, tint = accentColor)
        }
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "${coachReport.score}/100",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = accentColor,
            )
            Text(
                text = coachReport.headline,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }

        if (coachReport.lowConfidence) {
            Spacer(modifier = Modifier.height(8.dp))
            BulletNote(
                text = "Limited data or quality flags — treat this score as a rough guide.",
                tint = RideTheme.colors.warn,
            )
        }

        coachReport.focus?.let { focus ->
            Spacer(modifier = Modifier.height(10.dp))
            val focusToneColor = when (focus.tone) {
                CoachTone.GOOD -> RideTheme.colors.good
                CoachTone.INFO -> MaterialTheme.colorScheme.secondary
                CoachTone.WARN -> RideTheme.colors.warn
                CoachTone.ALERT -> RideTheme.colors.bad
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = focusToneColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, focusToneColor.copy(alpha = 0.35f)),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Focus: ${focus.title}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = focusToneColor,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = focus.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (coachReport.insights.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                coachReport.insights.forEach { insight ->
                    val toneColor = when (insight.tone) {
                        CoachTone.GOOD -> RideTheme.colors.good
                        CoachTone.INFO -> MaterialTheme.colorScheme.secondary
                        CoachTone.WARN -> RideTheme.colors.warn
                        CoachTone.ALERT -> RideTheme.colors.bad
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 5.dp)
                                .size(8.dp)
                                .background(toneColor, CircleShape),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = insight.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = insight.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (coachReport.disclaimers.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Hairline()
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                coachReport.disclaimers.forEach { disclaimer ->
                    Text(
                        text = disclaimer,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RideTonalButton(
                onClick = { onCopyCoach(shareableCoach) },
                modifier = Modifier.weight(1f),
            ) {
                Text("Copy review")
            }
            RideOutlinedButton(
                onClick = { onShareCoach(shareableCoach) },
                modifier = Modifier.weight(1f),
            ) {
                Text("Share review")
            }
        }
    }
}

@Composable
private fun GpxExportCard(
    detail: TripDetail,
    onExportGpx: (TripDetail) -> Unit,
) {
    val gpxPoints = remember(detail.trackPoints) {
        detail.trackPoints.map { p ->
            GpxPoint(
                wallMs = p.wallMs,
                lat = p.lat,
                lon = p.lon,
                accuracyM = p.accuracyM,
                altitudeM = p.altitudeM,
                speedKph = p.speedKph,
            )
        }
    }
    val canExportGpx = remember(gpxPoints) {
        GpxExporter.hasExportableTrack(gpxPoints)
    }

    InstrumentCard {
        Overline("GPX route")
        Spacer(modifier = Modifier.height(6.dp))
        if (canExportGpx) {
            Text(
                text = "${gpxPoints.size} GPS points recorded",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Offline GPX 1.1 track ready to share or save.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            RideButton(
                onClick = { onExportGpx(detail) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Export GPX")
            }
        } else {
            Text(
                text = "No GPS track for this trip",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Enable Save GPS route in Care or Setup to record offline tracks on future rides.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            RideOutlinedButton(
                onClick = {},
                enabled = false,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Export GPX unavailable")
            }
        }
    }
}

@Composable
private fun TripHeroCard(detail: TripDetail) {
    val trip = detail.trip
    val s = detail.summary
    val offset = trip.startUtcOffsetMin
    val colors = RideTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(colors.heroStart, colors.heroEnd)))
            .padding(20.dp),
    ) {
        Column {
            Overline(
                text = "${TripFormat.formatDate(trip.startedAtMs, offset)} · ${
                    TripFormat.formatTimeOfDay(trip.startedAtMs, offset)
                }",
                color = colors.heroMuted,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = TripFormat.formatDistancePrecise(s.distanceKm),
                style = MaterialTheme.typography.displaySmall,
                color = colors.heroContent,
            )
            Text(
                text = "${TripFormat.formatDuration(s.durationMs)} · ${TripFormat.formatSpeed(s.avgOverallKph ?: 0.0)} overall avg",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.heroMuted,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPill(text = distanceBasisLabel(s.distanceBasis), tint = colors.heroContent)
                trip.endReason?.let { reason ->
                    StatusPill(text = endReasonLabel(reason), tint = colors.heroMuted)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.heroContent.copy(alpha = 0.22f)),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    HeroMetricRow("Started", TripFormat.formatTimeOfDay(trip.startedAtMs, offset))
                    HeroMetricRow("Ended", trip.endedAtMs?.let { TripFormat.formatTimeOfDay(it, offset) } ?: "—")
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    HeroMetricRow("Samples", "${s.sampleCount}")
                    HeroMetricRow("Coverage", "${(s.coverage * 100f).roundToInt()}%")
                }
            }
        }
    }
}

@Composable
private fun HeroMetricRow(label: String, value: String) {
    val colors = RideTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.heroMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = colors.heroContent,
        )
    }
}

@Composable
private fun QualityNotesCard(summary: TripSummary) {
    val flags = QualityFlag.describe(summary.qualityFlags)
    InstrumentCard {
        Overline("Data quality")
        Spacer(modifier = Modifier.height(6.dp))
        if (flags.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPill("Clean data", RideTheme.colors.good)
                Text(
                    text = "No quality warnings were raised for this trip.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                flags.forEach { flag ->
                    BulletNote(text = qualityFlagDetail(flag), tint = RideTheme.colors.warn)
                }
            }
        }
    }
}

@Composable
private fun GearBars(usage: GearUsage) {
    // Always render the full gear set (N, 1..5), including gears with zero recorded time.
    val bins = (0..5).map { index ->
        HistogramBin(
            label = if (index == 0) "N" else index.toString(),
            timeMs = usage.gearTimeMs.getOrNull(index) ?: 0L,
            percent = usage.percentFor(index),
        )
    }
    HistogramBars(bins = bins, accent = RideTheme.colors.chartGear)
}

@Composable
private fun HistogramBars(bins: List<HistogramBin>, accent: Color) {
    val grid = RideTheme.colors.chartGrid
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (bin in bins) {
            val fraction = (bin.percent / 100f).coerceIn(0f, 1f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bin.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(52.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .background(grid, RoundedCornerShape(5.dp)),
                ) {
                    if (fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(10.dp)
                                .background(accent, RoundedCornerShape(5.dp)),
                        )
                    }
                }
                Text(
                    text = if (bin.timeMs > 0L) TripFormat.formatDurationCompact(bin.timeMs) else "—",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .width(66.dp)
                        .padding(start = 8.dp),
                )
            }
        }
    }
}

private fun distanceBasisLabel(basis: DistanceBasis): String = when (basis) {
    DistanceBasis.ODOMETER -> "Odometer"
    DistanceBasis.ODOMETER_AND_SPEED -> "Odo + speed"
    DistanceBasis.SPEED_INTEGRAL -> "Speed-estimated"
}

private fun endReasonLabel(reason: EndReason): String = when (reason) {
    EndReason.STOP_TIMEOUT -> "Ended after stop"
    EndReason.DISCONNECT_STATIONARY -> "Link lost while parked"
    EndReason.DISCONNECT_UNKNOWN -> "Link lost"
    EndReason.TELEMETRY_LOST -> "Telemetry lost"
    EndReason.RECORDING_DISABLED -> "Recording turned off"
    EndReason.PROCESS_RESTART -> "Recovered after restart"
}

private fun qualityFlagDetail(flag: QualityFlag): String = when (flag) {
    QualityFlag.PARTIAL_START ->
        "Partial start — the trip began while already moving, so the first segment is missing."
    QualityFlag.DISTANCE_SPEED_FALLBACK ->
        "Distance estimated from speed — odometer was missing or implausible."
    QualityFlag.CLOCK_FALLBACK ->
        "Some intervals used wall-clock fallback because the monotonic clock jumped."
    QualityFlag.MERGED_GAP ->
        "Merged after a brief link drop — a telemetry gap was stitched into one ride."
    QualityFlag.UNKNOWN_SPEED ->
        "Speed was missing for part of the trip; those intervals were not classified."
    QualityFlag.TELEMETRY_GAPS ->
        "Telemetry gaps over 3 seconds were excluded from integration."
    QualityFlag.FUEL_NO_DROP ->
        "Fuel gauge did not drop (or rose); no consumption was derived."
    QualityFlag.MISSING_ENGINE_TEMP ->
        "Engine temperature was never reported during this trip."
    QualityFlag.MISSING_BATTERY ->
        "Battery voltage was never reported during this trip."
}
