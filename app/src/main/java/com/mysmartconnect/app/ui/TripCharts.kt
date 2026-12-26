package com.mysmartconnect.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.model.ChartPanelData
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.theme.RideTheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Offline Compose Canvas timeline charts sharing one elapsed-time axis.
 * Each card draws one metric (or the engine + intake temperature series together), breaks
 * its line on null values or telemetry gaps, and exposes a text alternative via semantics.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
fun TimelineChartCard(
    panels: List<ChartPanelData>,
    modifier: Modifier = Modifier,
) {
    if (panels.isEmpty()) return
    val first = panels.first()
    val colors = panels.map { chartColor(it) }
    val gridColor = RideTheme.colors.chartGrid
    val axisColor = RideTheme.colors.chartAxis
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = axisColor, fontSize = 10.sp)
    val textMeasurer = rememberTextMeasurer()

    val allValues = panels.flatMap { panel -> panel.points.mapNotNull { it.value } }
    val peak = allValues.maxOrNull()
    val low = allValues.minOrNull()
    val hasData = allValues.isNotEmpty()

    val description = buildString {
        append(first.title)
        append(" chart over time")
        if (hasData && peak != null && low != null) {
            append(", low ")
            append(formatAxisValue(low, first))
            append(", peak ")
            append(formatAxisValue(peak, first))
            if (first.unit.isNotBlank()) {
                append(' ')
                append(first.unit)
            }
        }
        append('.')
    }

    InstrumentCard(
        modifier = modifier,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = first.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (panels.size > 1) {
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        panels.forEachIndexed { index, panel ->
                            ChartLegend(
                                label = legendLabel(first.key, panel.series),
                                color = colors[index],
                            )
                        }
                    }
                }
            }
            if (hasData && peak != null && low != null && first.key != "gear") {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "PEAK ${formatAxisValue(peak, first)}${if (first.unit.isNotBlank()) " ${first.unit}" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "LOW ${formatAxisValue(low, first)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp)
                .semantics { contentDescription = description },
        ) {
            val left = 40.dp.toPx()
            val right = 6.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = 20.dp.toPx()
            val plotW = (size.width - left - right).coerceAtLeast(1f)
            val plotH = (size.height - top - bottom).coerceAtLeast(1f)

            val minV = first.minValue
            val maxV = first.maxValue
            val range = (maxV - minV).takeIf { it > 0f } ?: 1f
            val totalElapsed = (panels.maxOfOrNull { panel ->
                panel.points.maxOfOrNull { it.elapsedMs } ?: 0L
            } ?: 0L).coerceAtLeast(1L)

            fun xOf(elapsedMs: Long): Float =
                left + (elapsedMs.toFloat() / totalElapsed.toFloat()).coerceIn(0f, 1f) * plotW

            fun yOf(value: Float): Float =
                top + (1f - ((value - minV) / range).coerceIn(0f, 1f)) * plotH

            // Vertical grid is shared by every panel; horizontal grid and y-axis labels
            // depend on the metric. Gear panels list every gear (N, 1..5) explicitly.
            for (i in 0..2) {
                val x = left + plotW * i / 2f
                drawLine(
                    color = gridColor,
                    start = Offset(x, top),
                    end = Offset(x, top + plotH),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            if (first.key == "gear") {
                for (gear in 0..5) {
                    val y = yOf(gear.toFloat())
                    drawLine(
                        color = gridColor,
                        start = Offset(left, y),
                        end = Offset(left + plotW, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                    val label = if (gear == 0) "N" else gear.toString()
                    val layout = textMeasurer.measure(label, axisStyle)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            left - 6.dp.toPx() - layout.size.width,
                            y - layout.size.height / 2f,
                        ),
                    )
                }
            } else {
                for (i in 0..2) {
                    val y = top + plotH * i / 2f
                    drawLine(
                        color = gridColor,
                        start = Offset(left, y),
                        end = Offset(left + plotW, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                val midV = (minV + maxV) / 2f
                val yLabels = listOf(
                    formatAxisValue(maxV, first) to top,
                    formatAxisValue(midV, first) to (top + plotH / 2f),
                    formatAxisValue(minV, first) to (top + plotH),
                )
                for ((text, centerY) in yLabels) {
                    val layout = textMeasurer.measure(text, axisStyle)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(left - 6.dp.toPx() - layout.size.width, centerY - layout.size.height / 2f),
                    )
                }
            }

            // X-axis labels (start / middle / end)
            val xLabels = listOf(
                "0:00" to left,
                TripFormat.formatDurationCompact(totalElapsed / 2L) to (left + plotW / 2f),
                TripFormat.formatDurationCompact(totalElapsed) to (left + plotW),
            )
            for ((text, x) in xLabels) {
                val layout = textMeasurer.measure(text, axisStyle)
                val xPos = when {
                    x <= left + 1f -> left
                    x >= left + plotW - 1f -> left + plotW - layout.size.width
                    else -> x - layout.size.width / 2f
                }
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(xPos, size.height - layout.size.height),
                )
            }

            // Series lines: null values and telemetry gaps break the path instead of bridging.
            val gapThresholdMs = 5_000L
            panels.forEachIndexed { index, panel ->
                val color = colors[index]
                val validCount = panel.points.count { it.value != null }
                var currentPath: Path? = null
                var previousElapsed = 0L
                var previousValue: Float? = null
                val paths = mutableListOf<Path>()

                for (point in panel.points) {
                    val value = point.value
                    if (value == null) {
                        currentPath = null
                        previousValue = null
                        continue
                    }
                    val x = xOf(point.elapsedMs)
                    val y = yOf(value)
                    val previous = previousValue
                    if (currentPath == null || previous == null || point.elapsedMs - previousElapsed > gapThresholdMs) {
                        val path = Path()
                        path.moveTo(x, y)
                        paths += path
                        currentPath = path
                        if (validCount == 1) {
                            drawCircle(color = color, radius = 3.dp.toPx(), center = Offset(x, y))
                        }
                    } else {
                        if (panel.stepLine) {
                            currentPath.lineTo(x, yOf(previous))
                        }
                        currentPath.lineTo(x, y)
                    }
                    previousElapsed = point.elapsedMs
                    previousValue = value
                }

                val stroke = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                for (path in paths) {
                    drawPath(path = path, color = color, style = stroke)
                }
            }
        }
    }
}

@Composable
private fun ChartLegend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 5.dp),
        )
    }
}

@Composable
private fun chartColor(panel: ChartPanelData): Color {
    val c = RideTheme.colors
    return when (panel.key) {
        "speed" -> c.chartSpeed
        "rpm" -> c.chartRpm
        "gear" -> c.chartGear
        "temperature" -> if (panel.series == 1) c.chartIntakeTemp else c.chartEngineTemp
        "battery" -> c.chartBattery
        else -> MaterialTheme.colorScheme.primary
    }
}

private fun legendLabel(key: String, series: Int): String = when {
    key == "temperature" && series == 1 -> "Intake"
    key == "temperature" -> "Engine"
    else -> key.replaceFirstChar { it.uppercase(Locale.US) }
}

private fun formatAxisValue(value: Float, panel: ChartPanelData): String = when (panel.key) {
    "rpm" -> if (value >= 1000f) {
        String.format(Locale.US, "%.1fk", value / 1000f)
    } else {
        value.roundToInt().toString()
    }
    "battery" -> String.format(Locale.US, "%.1f", value)
    "temperature" -> "${value.roundToInt()}°"
    else -> value.roundToInt().toString()
}
