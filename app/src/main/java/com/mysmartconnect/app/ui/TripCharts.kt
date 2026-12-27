package com.mysmartconnect.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysmartconnect.app.trips.domain.ChartPlotMath
import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.model.ChartPanelData
import com.mysmartconnect.app.trips.model.ChartPoint
import com.mysmartconnect.app.ui.components.InstrumentCard
import com.mysmartconnect.app.ui.theme.RideTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val chartLeftPadding = 44.dp
private val chartRightPadding = 8.dp
private val chartTopPadding = 10.dp
private val chartBottomPadding = 24.dp
private val chartHeight = 192.dp

/**
 * Offline Compose Canvas timeline charts sharing one elapsed-time axis.
 * Each card draws one metric (or the engine + intake temperature series together) with a soft
 * area fill, dashed grid, adaptive gap handling and tap-to-inspect readout. Exposes a text
 * alternative via semantics.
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
    val panelContainer = RideTheme.colors.panelContainer
    val axisStyle = MaterialTheme.typography.labelSmall.copy(
        color = axisColor,
        fontSize = 11.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )
    val textMeasurer = rememberTextMeasurer()

    val allValues = panels.flatMap { panel -> panel.points.mapNotNull { it.value } }
    val peak = allValues.maxOrNull()
    val low = allValues.minOrNull()
    val average = if (allValues.isNotEmpty()) allValues.average().toFloat() else null
    val hasData = allValues.isNotEmpty()

    val totalElapsed = remember(panels) {
        (panels.maxOfOrNull { panel ->
            panel.points.maxOfOrNull { it.elapsedMs } ?: 0L
        } ?: 0L).coerceAtLeast(1L)
    }

    val (scale, geometries, mergedGaps) = remember(panels) {
        val series = panels.map { panel ->
            ChartPlotMath.buildSeriesGeometry(
                points = panel.points,
                gapThresholdMs = ChartPlotMath.adaptiveGapThresholdMs(panel.points),
            )
        }
        Triple(
            ChartPlotMath.niceAxisScale(panels.first()),
            series,
            ChartPlotMath.mergeGaps(series.flatMap { it.gaps }),
        )
    }

    var selectedElapsedMs by remember(panels) { mutableStateOf<Long?>(null) }
    val selectedMs = selectedElapsedMs
    val selectedPoints = selectedMs?.let { selection ->
        panels.map { panel -> nearestPoint(panel.points, selection) }
    }.orEmpty()

    val description = buildString {
        append(first.title)
        append(" chart over time")
        if (hasData && peak != null && low != null) {
            append(", low ")
            append(formatMetricWithUnit(low, first.key, first.unit))
            append(", peak ")
            append(formatMetricWithUnit(peak, first.key, first.unit))
        }
        append('.')
    }

    InstrumentCard(
        modifier = modifier,
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = first.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (first.unit.isNotBlank() && first.key != "gear") {
                UnitBadge(text = first.unit, tint = colors.first())
            }
        }

        if (panels.size > 1) {
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                panels.forEachIndexed { index, panel ->
                    LegendPill(
                        label = legendLabel(first.key, panel.series),
                        color = colors[index],
                    )
                }
            }
        }

        if (hasData && peak != null && low != null && first.key != "gear") {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (first.key == "temperature") {
                    StatChip(
                        label = "Low",
                        value = formatMetricWithUnit(low, first.key, first.unit),
                    )
                    StatChip(
                        label = "Peak",
                        value = formatMetricWithUnit(peak, first.key, first.unit),
                    )
                } else {
                    StatChip(
                        label = "Peak",
                        value = formatMetricWithUnit(peak, first.key, first.unit),
                    )
                    if (average != null) {
                        StatChip(
                            label = "Avg",
                            value = formatMetricWithUnit(average, first.key, first.unit),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(panels, totalElapsed) {
                        detectTapGestures { offset ->
                            val left = chartLeftPadding.toPx()
                            val right = chartRightPadding.toPx()
                            val plotW = (size.width - left - right).coerceAtLeast(1f)
                            val fraction = ((offset.x - left) / plotW).coerceIn(0f, 1f)
                            val tappedMs = (fraction * totalElapsed.toFloat()).roundToLong()
                            val current = selectedElapsedMs
                            if (current != null) {
                                val currentX = left +
                                    (current.toFloat() / totalElapsed.toFloat()).coerceIn(0f, 1f) * plotW
                                if (abs(offset.x - currentX) < 18.dp.toPx()) {
                                    selectedElapsedMs = null
                                    return@detectTapGestures
                                }
                            }
                            selectedElapsedMs = tappedMs
                        }
                    }
                    .semantics { contentDescription = description },
            ) {
                val left = chartLeftPadding.toPx()
                val right = chartRightPadding.toPx()
                val top = chartTopPadding.toPx()
                val bottom = chartBottomPadding.toPx()
                val plotW = (size.width - left - right).coerceAtLeast(1f)
                val plotH = (size.height - top - bottom).coerceAtLeast(1f)
                val baseline = top + plotH

                val minV = scale.min
                val maxV = scale.max
                val range = (maxV - minV).takeIf { it > 0f } ?: 1f

                fun xOf(elapsedMs: Long): Float =
                    left + (elapsedMs.toFloat() / totalElapsed.toFloat()).coerceIn(0f, 1f) * plotW

                fun yOf(value: Float): Float =
                    top + (1f - ((value - minV) / range).coerceIn(0f, 1f)) * plotH

                val gridStroke = 1.dp.toPx()
                val gridDash = PathEffect.dashPathEffect(
                    floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
                    0f,
                )
                val bridgeDash = PathEffect.dashPathEffect(
                    floatArrayOf(3.dp.toPx(), 4.dp.toPx()),
                    0f,
                )
                val crosshairDash = PathEffect.dashPathEffect(
                    floatArrayOf(3.dp.toPx(), 3.dp.toPx()),
                    0f,
                )

                // Subtle shading for real telemetry gaps shared across every series.
                for (gap in mergedGaps) {
                    val x1 = xOf(gap.startElapsedMs)
                    val x2 = xOf(gap.endElapsedMs)
                    val bandWidth = ((x2 - x1).coerceAtLeast(1f))
                        .coerceAtMost((left + plotW - x1).coerceAtLeast(1f))
                    drawRect(
                        color = axisColor.copy(alpha = 0.07f),
                        topLeft = Offset(x1, top),
                        size = Size(bandWidth, plotH),
                    )
                }

                // Dashed horizontal gridlines and Y-axis labels from the nice rounded scale.
                for (tick in scale.ticks) {
                    val y = yOf(tick)
                    if (abs(y - baseline) > 0.5f) {
                        drawLine(
                            color = gridColor,
                            start = Offset(left, y),
                            end = Offset(left + plotW, y),
                            strokeWidth = gridStroke,
                            pathEffect = gridDash,
                        )
                    }
                    val layout = textMeasurer.measure(
                        formatAxisLabel(tick, first.key),
                        axisStyle,
                    )
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            left - 8.dp.toPx() - layout.size.width,
                            y - layout.size.height / 2f,
                        ),
                    )
                }

                // Crisp baseline.
                drawLine(
                    color = axisColor.copy(alpha = 0.34f),
                    start = Offset(left, baseline),
                    end = Offset(left + plotW, baseline),
                    strokeWidth = gridStroke,
                )

                // Four X-axis time ticks: start, 1/3, 2/3 and end.
                val xTickTimes = listOf(
                    0L,
                    totalElapsed / 3L,
                    (totalElapsed * 2L) / 3L,
                    totalElapsed,
                )
                for ((index, elapsed) in xTickTimes.withIndex()) {
                    val fraction = elapsed.toFloat() / totalElapsed.toFloat()
                    val x = left + plotW * fraction.coerceIn(0f, 1f)
                    drawLine(
                        color = axisColor.copy(alpha = 0.45f),
                        start = Offset(x, baseline),
                        end = Offset(x, baseline + 3.dp.toPx()),
                        strokeWidth = gridStroke,
                    )
                    val layout = textMeasurer.measure(
                        formatTimeTick(elapsed, totalElapsed),
                        axisStyle,
                    )
                    val labelX = when (index) {
                        0 -> left
                        xTickTimes.lastIndex -> left + plotW - layout.size.width
                        else -> x - layout.size.width / 2f
                    }
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(labelX, baseline + 5.dp.toPx()),
                    )
                }

                // Series: soft gradient fill under single-series curves, clean stroke, dashed
                // bridge across real gaps, and visible dots for single-point islands.
                val lineStroke = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                panels.forEachIndexed { index, panel ->
                    val color = colors[index]
                    val geometry = geometries[index]
                    val fillAlpha = if (panel.key == "gear") 0.12f else 0.24f
                    val fillBrush = if (panels.size == 1) {
                        Brush.verticalGradient(
                            colors = listOf(color.copy(alpha = fillAlpha), Color.Transparent),
                            startY = top,
                            endY = baseline,
                        )
                    } else {
                        null
                    }

                    for (segment in geometry.segments) {
                        if (segment.size < 2) continue
                        val firstPoint = segment.first()
                        val firstX = xOf(firstPoint.elapsedMs)
                        val firstY = yOf(firstPoint.value)
                        val linePath = Path()
                        linePath.moveTo(firstX, firstY)
                        val fillPath = if (fillBrush != null) {
                            Path().also {
                                it.moveTo(firstX, baseline)
                                it.lineTo(firstX, firstY)
                            }
                        } else {
                            null
                        }

                        var previousPoint = firstPoint
                        for (i in 1 until segment.size) {
                            val point = segment[i]
                            val x = xOf(point.elapsedMs)
                            val y = yOf(point.value)
                            if (panel.stepLine) {
                                val stepY = yOf(previousPoint.value)
                                linePath.lineTo(x, stepY)
                                fillPath?.lineTo(x, stepY)
                            }
                            linePath.lineTo(x, y)
                            fillPath?.lineTo(x, y)
                            previousPoint = point
                        }

                        if (fillPath != null && fillBrush != null) {
                            fillPath.lineTo(xOf(segment.last().elapsedMs), baseline)
                            fillPath.close()
                            drawPath(path = fillPath, brush = fillBrush)
                        }
                        drawPath(path = linePath, color = color, style = lineStroke)
                    }

                    // Faint dashed bridge across real gaps so broken data reads intentionally.
                    for (s in 0 until geometry.segments.size - 1) {
                        val leftEnd = geometry.segments[s].last()
                        val rightStart = geometry.segments[s + 1].first()
                        val x1 = xOf(leftEnd.elapsedMs)
                        val y1 = yOf(leftEnd.value)
                        val x2 = xOf(rightStart.elapsedMs)
                        val y2 = yOf(rightStart.value)
                        if (x2 - x1 > 0.5f) {
                            drawLine(
                                color = color.copy(alpha = 0.4f),
                                start = Offset(x1, y1),
                                end = Offset(x2, y2),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                pathEffect = bridgeDash,
                            )
                        }
                    }

                    // Single-point islands stay visible as dots.
                    for (segment in geometry.segments) {
                        if (segment.size == 1) {
                            val point = segment.first()
                            val center = Offset(xOf(point.elapsedMs), yOf(point.value))
                            drawCircle(color = panelContainer, radius = 5.5.dp.toPx(), center = center)
                            drawCircle(color = color, radius = 3.dp.toPx(), center = center)
                        }
                    }
                }

                // Crosshair + value markers for the pinned tap.
                selectedMs?.let { selection ->
                    val x = xOf(selection)
                    drawLine(
                        color = axisColor.copy(alpha = 0.6f),
                        start = Offset(x, top),
                        end = Offset(x, baseline),
                        strokeWidth = gridStroke,
                        pathEffect = crosshairDash,
                    )
                    panels.forEachIndexed { index, panel ->
                        val point = nearestPoint(panel.points, selection)
                        val value = point?.value
                        if (point != null && value != null) {
                            val center = Offset(xOf(point.elapsedMs), yOf(value))
                            drawCircle(color = panelContainer, radius = 6.dp.toPx(), center = center)
                            drawCircle(color = colors[index], radius = 4.dp.toPx(), center = center)
                        }
                    }
                }
            }

            selectedMs?.let { selection ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 2.dp)
                        .clickable { selectedElapsedMs = null },
                    shape = RoundedCornerShape(10.dp),
                    color = RideTheme.colors.panelRaised,
                    border = BorderStroke(1.dp, RideTheme.colors.tileBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = formatElapsedReadout(selection),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        panels.forEachIndexed { index, panel ->
                            val point = selectedPoints.getOrNull(index)
                            val value = point?.value
                            if (value != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(colors[index], CircleShape),
                                    )
                                    Text(
                                        text = formatMetricWithUnit(value, panel.key, panel.unit),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Text(
                            text = "×",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnitBadge(text: String, tint: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.30f)),
        contentColor = tint,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun LegendPill(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = RideTheme.colors.panelRaised,
        border = BorderStroke(1.dp, RideTheme.colors.tileBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = RideTheme.colors.panelRaised,
        border = BorderStroke(1.dp, RideTheme.colors.tileBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    letterSpacing = 0.4.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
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

private fun nearestPoint(points: List<ChartPoint>, elapsedMs: Long): ChartPoint? {
    var best: ChartPoint? = null
    var bestDistance = Long.MAX_VALUE
    for (point in points) {
        if (point.value == null) continue
        val distance = abs(point.elapsedMs - elapsedMs)
        if (distance < bestDistance) {
            bestDistance = distance
            best = point
        }
    }
    return best
}

private fun formatMetricValue(value: Float, key: String): String = when (key) {
    "rpm" -> formatRpm(value)
    "battery" -> String.format(Locale.US, "%.1f", value)
    "temperature" -> value.roundToInt().toString()
    "gear" -> if (value.roundToInt() == 0) "N" else value.roundToInt().toString()
    else -> value.roundToInt().toString()
}

private fun formatMetricWithUnit(value: Float, key: String, unit: String): String {
    val text = formatMetricValue(value, key)
    return when {
        unit.isBlank() || key == "gear" -> text
        unit.startsWith("°") -> "$text$unit"
        else -> "$text $unit"
    }
}

private fun formatAxisLabel(value: Float, key: String): String = when (key) {
    "rpm" -> formatRpm(value)
    "battery" -> String.format(Locale.US, "%.1f", value)
    "temperature" -> "${value.roundToInt()}°"
    "gear" -> if (value.roundToInt() == 0) "N" else value.roundToInt().toString()
    else -> value.roundToInt().toString()
}

private fun formatRpm(value: Float): String {
    if (value < 1000f) return value.roundToInt().toString()
    val k = value / 1000f
    val whole = k.roundToInt()
    return if (abs(k - whole) < 0.05f) {
        "${whole}k"
    } else {
        String.format(Locale.US, "%.1fk", k)
    }
}

private fun formatTimeTick(elapsedMs: Long, totalMs: Long): String {
    if (totalMs >= 3_600_000L) {
        return if (elapsedMs <= 0L) "0:00" else TripFormat.formatDurationCompact(elapsedMs)
    }
    val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSec / 60L
    val seconds = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}

private fun formatElapsedReadout(elapsedMs: Long): String {
    val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
