package com.mysmartconnect.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.ui.theme.BarlowCondensedFamily
import com.mysmartconnect.app.ui.theme.RideTheme
import com.mysmartconnect.protocol.RoninManeuver
import java.util.Locale

/**
 * Signature companion surface: soft rounded slab with a hairline border and optional accent strip.
 */
@Composable
fun InstrumentCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    containerColor: Color = RideTheme.colors.panelContainer,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        border = BorderStroke(1.dp, RideTheme.colors.panelBorder),
    ) {
        Column {
            if (accent != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(accent),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                content = content,
            )
        }
    }
}

/** Big-number tile used on Home, Trips and Navigate, matching the companion-app stat cards. */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    valueTint: Color = MaterialTheme.colorScheme.onSurface,
    valueStyle: TextStyle = MaterialTheme.typography.headlineMedium,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = RideTheme.colors.tileContainer,
        border = BorderStroke(1.dp, RideTheme.colors.tileBorder),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = valueStyle,
                    color = valueTint,
                    maxLines = 1,
                )
                if (unit != null) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 3.dp),
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
fun Overline(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(
        text = text.uppercase(Locale.US),
        style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = BarlowCondensedFamily,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            fontSize = 11.sp,
        ),
        color = color,
        modifier = modifier,
    )
}

@Composable
fun StatusPill(
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.38f)),
        contentColor = tint,
    ) {
        Text(
            text = text.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
fun StatBlock(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    valueTint: Color = MaterialTheme.colorScheme.onSurface,
    valueStyle: TextStyle = MaterialTheme.typography.headlineSmall,
) {
    Column(modifier = modifier) {
        Overline(label)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = valueStyle,
                color = valueTint,
                maxLines = 1,
            )
            if (unit != null) {
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 3.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    )
}

@Composable
fun MetricRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueTint: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = valueTint,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
fun BulletNote(
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .background(tint, CircleShape),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    InstrumentCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(top = 4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing()
    }
}

@Composable
fun ConnectionStatusPill(state: ConnectionState, modifier: Modifier = Modifier) {
    val (label, tint) = when (state) {
        ConnectionState.Connected -> "Connected" to RideTheme.colors.good
        ConnectionState.Connecting -> "Connecting" to RideTheme.colors.warn
        ConnectionState.Disconnected -> "Offline" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    StatusPill(text = label, tint = tint, modifier = modifier)
}

@Composable
fun RideButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun RideOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun RideTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
        ),
        contentPadding = contentPadding,
        content = content,
    )
}

/** Circular progress ring with centered content, used for the Trips summary. */
@Composable
fun RideRing(
    progress: Float,
    modifier: Modifier = Modifier,
    ringColor: Color = RideTheme.colors.good,
    trackColor: Color = RideTheme.colors.panelRaised,
    strokeWidth: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            val pad = strokeWidth.toPx() / 2f
            val diameter = (size.minDimension - strokeWidth.toPx()).coerceAtLeast(1f)
            drawCircle(
                color = trackColor,
                radius = diameter / 2f,
                center = Offset(size.width / 2f, size.height / 2f),
                style = stroke,
            )
            val clamped = progress.coerceIn(0f, 1f)
            if (clamped > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * clamped,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = Size(diameter, diameter),
                    style = stroke,
                )
            }
        }
        content()
    }
}

/** Decorative motorcycle silhouette for the Home hero card. */
@Composable
fun BikeIllustration(
    modifier: Modifier = Modifier,
    strokeColor: Color,
    accentColor: Color,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = 5.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        val wheelRadius = h * 0.20f
        val wheelY = h * 0.74f
        val rearX = w * 0.20f
        val frontX = w * 0.80f

        drawCircle(color = strokeColor, radius = wheelRadius, center = Offset(rearX, wheelY), style = stroke)
        drawCircle(color = strokeColor, radius = wheelRadius, center = Offset(frontX, wheelY), style = stroke)

        val body = Path().apply {
            moveTo(rearX, wheelY)
            lineTo(w * 0.30f, h * 0.44f)
            lineTo(w * 0.52f, h * 0.44f)
            lineTo(w * 0.60f, h * 0.66f)
            lineTo(w * 0.72f, h * 0.66f)
            lineTo(frontX, wheelY)
        }
        drawPath(body, color = strokeColor, style = stroke)

        val fork = Path().apply {
            moveTo(frontX, wheelY)
            lineTo(w * 0.74f, h * 0.26f)
            lineTo(w * 0.62f, h * 0.26f)
        }
        drawPath(fork, color = strokeColor, style = stroke)

        drawRoundRect(
            color = accentColor,
            topLeft = Offset(w * 0.27f, h * 0.35f),
            size = Size(w * 0.26f, h * 0.09f),
            cornerRadius = CornerRadius(6.dp.toPx()),
        )
    }
}

/** Decorative route map for the Navigate screen. */
@Composable
fun RouteIllustration(
    modifier: Modifier = Modifier,
    lineColor: Color,
    gridColor: Color,
    startColor: Color,
    endColor: Color,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gridStroke = 2.dp.toPx()
        // Street grid
        drawLine(gridColor, Offset(w * 0.30f, 0f), Offset(w * 0.24f, h), strokeWidth = gridStroke)
        drawLine(gridColor, Offset(w * 0.70f, 0f), Offset(w * 0.76f, h), strokeWidth = gridStroke)
        drawLine(gridColor, Offset(0f, h * 0.30f), Offset(w, h * 0.24f), strokeWidth = gridStroke)
        drawLine(gridColor, Offset(0f, h * 0.68f), Offset(w, h * 0.62f), strokeWidth = gridStroke)

        val route = Path().apply {
            moveTo(w * 0.26f, h * 0.84f)
            lineTo(w * 0.26f, h * 0.56f)
            lineTo(w * 0.68f, h * 0.48f)
            lineTo(w * 0.68f, h * 0.20f)
        }
        drawPath(
            path = route,
            color = lineColor,
            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(color = startColor, radius = 8.dp.toPx(), center = Offset(w * 0.26f, h * 0.84f))
        drawCircle(color = endColor, radius = 10.dp.toPx(), center = Offset(w * 0.68f, h * 0.20f))
    }
}

/** Simple turn glyph drawn from the parsed maneuver, used on the Navigate instruction card. */
@Composable
fun ManeuverGlyph(
    maneuver: RoninManeuver,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = 3.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        val path = Path()
        when (maneuver) {
            RoninManeuver.TURN_LEFT -> {
                path.moveTo(w * 0.68f, h * 0.90f)
                path.lineTo(w * 0.68f, h * 0.42f)
                path.lineTo(w * 0.28f, h * 0.42f)
                path.moveTo(w * 0.28f, h * 0.42f)
                path.lineTo(w * 0.46f, h * 0.24f)
                path.moveTo(w * 0.28f, h * 0.42f)
                path.lineTo(w * 0.46f, h * 0.60f)
                drawPath(path, color = tint, style = stroke)
            }
            RoninManeuver.TURN_RIGHT -> {
                path.moveTo(w * 0.32f, h * 0.90f)
                path.lineTo(w * 0.32f, h * 0.42f)
                path.lineTo(w * 0.72f, h * 0.42f)
                path.moveTo(w * 0.72f, h * 0.42f)
                path.lineTo(w * 0.54f, h * 0.24f)
                path.moveTo(w * 0.72f, h * 0.42f)
                path.lineTo(w * 0.54f, h * 0.60f)
                drawPath(path, color = tint, style = stroke)
            }
            RoninManeuver.ROUNDABOUT -> {
                drawArc(
                    color = tint,
                    startAngle = 30f,
                    sweepAngle = 300f,
                    useCenter = false,
                    topLeft = Offset(w * 0.22f, h * 0.22f),
                    size = Size(w * 0.56f, h * 0.56f),
                    style = stroke,
                )
                path.moveTo(w * 0.78f, h * 0.22f)
                path.lineTo(w * 0.62f, h * 0.22f)
                path.moveTo(w * 0.78f, h * 0.22f)
                path.lineTo(w * 0.78f, h * 0.38f)
                drawPath(path, color = tint, style = stroke)
            }
            RoninManeuver.DESTINATION -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.20f,
                    center = Offset(w * 0.50f, h * 0.36f),
                    style = stroke,
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.50f, h * 0.56f),
                    end = Offset(w * 0.50f, h * 0.90f),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            else -> {
                path.moveTo(w * 0.50f, h * 0.90f)
                path.lineTo(w * 0.50f, h * 0.18f)
                path.moveTo(w * 0.50f, h * 0.18f)
                path.lineTo(w * 0.32f, h * 0.36f)
                path.moveTo(w * 0.50f, h * 0.18f)
                path.lineTo(w * 0.68f, h * 0.36f)
                drawPath(path, color = tint, style = stroke)
            }
        }
    }
}
