package com.mysmartconnect.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysmartconnect.app.R

/**
 * "Night Ride / Daylight Ride" design system.
 *
 * The palette is drawn from the Ronin cluster itself: graphite instrument panel, ember
 * telltale orange for the primary action, glacial teal for live data and a signal amber for
 * cautions. Display type is Barlow Condensed (bundled OFL font, offline) for an instrument
 * readout character; body copy is Barlow; hex/debug data keeps the platform monospace.
 */
val BarlowFamily: FontFamily = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)

val BarlowCondensedFamily: FontFamily = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

private val NightRideScheme = darkColorScheme(
    primary = Color(0xFFFF8A3C),
    onPrimary = Color(0xFF2B1300),
    primaryContainer = Color(0xFF4A2410),
    onPrimaryContainer = Color(0xFFFFDBC5),
    inversePrimary = Color(0xFFA83A0B),
    secondary = Color(0xFF5EDCCB),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF123D39),
    onSecondaryContainer = Color(0xFFB6F2EA),
    tertiary = Color(0xFFF2C94C),
    onTertiary = Color(0xFF2E2300),
    tertiaryContainer = Color(0xFF443700),
    onTertiaryContainer = Color(0xFFFFE9A6),
    background = Color(0xFF090C10),
    onBackground = Color(0xFFEDF1F5),
    surface = Color(0xFF0E1218),
    onSurface = Color(0xFFEDF1F5),
    surfaceVariant = Color(0xFF1A212B),
    onSurfaceVariant = Color(0xFFB7C2CF),
    surfaceTint = Color(0xFFFF8A3C),
    inverseSurface = Color(0xFFE2E6EB),
    inverseOnSurface = Color(0xFF22262B),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF3B0909),
    errorContainer = Color(0xFF5E1C1C),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF6B7887),
    outlineVariant = Color(0xFF2A3441),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF262E38),
    surfaceContainerLowest = Color(0xFF0A0D12),
    surfaceContainerLow = Color(0xFF11161D),
    surfaceContainer = Color(0xFF151B23),
    surfaceContainerHigh = Color(0xFF1A212B),
    surfaceContainerHighest = Color(0xFF222A35),
    surfaceDim = Color(0xFF090C10),
)

private val DaylightRideScheme = lightColorScheme(
    primary = Color(0xFFA83A0B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBC5),
    onPrimaryContainer = Color(0xFF3A1200),
    inversePrimary = Color(0xFFFFB68A),
    secondary = Color(0xFF00695C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB2EFE4),
    onSecondaryContainer = Color(0xFF002E29),
    tertiary = Color(0xFF7A5200),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE08A),
    onTertiaryContainer = Color(0xFF271C00),
    background = Color(0xFFF4F0E8),
    onBackground = Color(0xFF1A1D21),
    surface = Color(0xFFFCFAF5),
    onSurface = Color(0xFF1A1D21),
    surfaceVariant = Color(0xFFEFE9DD),
    onSurfaceVariant = Color(0xFF4B5158),
    surfaceTint = Color(0xFFA83A0B),
    inverseSurface = Color(0xFF2E3237),
    inverseOnSurface = Color(0xFFF2F1EC),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF7A828C),
    outlineVariant = Color(0xFFD5CEC1),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFCF7),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF7F1),
    surfaceContainer = Color(0xFFF5F1E8),
    surfaceContainerHigh = Color(0xFFEFE9DD),
    surfaceContainerHighest = Color(0xFFE8E1D4),
    surfaceDim = Color(0xFFE4DED2),
)

@Immutable
data class RideColors(
    val good: Color,
    val warn: Color,
    val bad: Color,
    val panelContainer: Color,
    val panelRaised: Color,
    val panelBorder: Color,
    val chartSpeed: Color,
    val chartRpm: Color,
    val chartGear: Color,
    val chartEngineTemp: Color,
    val chartIntakeTemp: Color,
    val chartBattery: Color,
    val chartGrid: Color,
    val chartAxis: Color,
)

private val NightRideColors = RideColors(
    good = Color(0xFF5EDCCB),
    warn = Color(0xFFF2C94C),
    bad = Color(0xFFFF8A8A),
    panelContainer = Color(0xFF151B23),
    panelRaised = Color(0xFF1C2430),
    panelBorder = Color(0xFF2A3441),
    chartSpeed = Color(0xFFFF8A3C),
    chartRpm = Color(0xFFF2C94C),
    chartGear = Color(0xFF5EDCCB),
    chartEngineTemp = Color(0xFFFF8A3C),
    chartIntakeTemp = Color(0xFF7FC8FF),
    chartBattery = Color(0xFFA7E36B),
    chartGrid = Color(0xFF2A3441),
    chartAxis = Color(0xFFB7C2CF),
)

private val DaylightRideColors = RideColors(
    good = Color(0xFF00695C),
    warn = Color(0xFF8A5A00),
    bad = Color(0xFFB3261E),
    panelContainer = Color(0xFFFCFAF5),
    panelRaised = Color(0xFFF1ECE2),
    panelBorder = Color(0xFFD5CEC1),
    chartSpeed = Color(0xFFA83A0B),
    chartRpm = Color(0xFF8A5A00),
    chartGear = Color(0xFF00695C),
    chartEngineTemp = Color(0xFFA83A0B),
    chartIntakeTemp = Color(0xFF1565C0),
    chartBattery = Color(0xFF2E7D32),
    chartGrid = Color(0xFFD5CEC1),
    chartAxis = Color(0xFF4B5158),
)

val LocalRideColors = staticCompositionLocalOf { NightRideColors }

object RideTheme {
    val colors: RideColors
        @Composable get() = LocalRideColors.current
}

private val RideTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 56.sp,
        lineHeight = 58.sp,
        letterSpacing = (-0.5).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 46.sp,
    ),
    displaySmall = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 40.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.2.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.4.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.5.sp,
    ),
)

private val RideShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MySmartConnectTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) NightRideScheme else DaylightRideScheme
    val rideColors = if (darkTheme) NightRideColors else DaylightRideColors
    CompositionLocalProvider(LocalRideColors provides rideColors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = RideTypography,
            shapes = RideShapes,
            content = content,
        )
    }
}
