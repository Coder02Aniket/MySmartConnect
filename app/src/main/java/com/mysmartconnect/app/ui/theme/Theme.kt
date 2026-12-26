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
 * "Midnight Ride / Daylight Ride" design system.
 *
 * Midnight Ride follows the modern companion-app language: deep navy canvas, soft indigo
 * cards, an indigo-to-blue hero slab, glacial cyan for live data and a warm ember orange for
 * the primary action. Daylight Ride is the same system on a cool paper-white canvas.
 * Display type is Barlow (bundled OFL font, offline) for bold modern numerals; Barlow Condensed
 * is reserved for small instrument overlines. Hex/debug data keeps the platform monospace.
 */
val BarlowFamily: FontFamily = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)

val BarlowCondensedFamily: FontFamily = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

private val MidnightRideScheme = darkColorScheme(
    primary = Color(0xFFFF7A1A),
    onPrimary = Color(0xFF1A0F00),
    primaryContainer = Color(0xFF4A2410),
    onPrimaryContainer = Color(0xFFFFDBC5),
    inversePrimary = Color(0xFFA83A0B),
    secondary = Color(0xFF5CE1E6),
    onSecondary = Color(0xFF052A2E),
    secondaryContainer = Color(0xFF123D45),
    onSecondaryContainer = Color(0xFFB6F2F5),
    tertiary = Color(0xFFFFC857),
    onTertiary = Color(0xFF2E2300),
    tertiaryContainer = Color(0xFF443700),
    onTertiaryContainer = Color(0xFFFFE9A6),
    background = Color(0xFF0B1430),
    onBackground = Color(0xFFF4F7FF),
    surface = Color(0xFF0B1430),
    onSurface = Color(0xFFF4F7FF),
    surfaceVariant = Color(0xFF16234A),
    onSurfaceVariant = Color(0xFFA9B6D9),
    surfaceTint = Color(0xFFFF7A1A),
    inverseSurface = Color(0xFFE2E6EB),
    inverseOnSurface = Color(0xFF22262B),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF3B0909),
    errorContainer = Color(0xFF5E1C1C),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF6B7AA8),
    outlineVariant = Color(0xFF26376A),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF223366),
    surfaceContainerLowest = Color(0xFF0A1230),
    surfaceContainerLow = Color(0xFF101B3D),
    surfaceContainer = Color(0xFF16234A),
    surfaceContainerHigh = Color(0xFF1C2B57),
    surfaceContainerHighest = Color(0xFF223366),
    surfaceDim = Color(0xFF0B1430),
)

private val DaylightRideScheme = lightColorScheme(
    primary = Color(0xFFB84A00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBC5),
    onPrimaryContainer = Color(0xFF3A1200),
    inversePrimary = Color(0xFFFFB68A),
    secondary = Color(0xFF007A82),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB2EFF2),
    onSecondaryContainer = Color(0xFF002E31),
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE08A),
    onTertiaryContainer = Color(0xFF271C00),
    background = Color(0xFFF2F5FC),
    onBackground = Color(0xFF0E1A3A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0E1A3A),
    surfaceVariant = Color(0xFFE8EEFA),
    onSurfaceVariant = Color(0xFF4A5878),
    surfaceTint = Color(0xFFB84A00),
    inverseSurface = Color(0xFF1B2B5C),
    inverseOnSurface = Color(0xFFF2F5FC),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF7A86A3),
    outlineVariant = Color(0xFFD5DEF0),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F9FE),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEEF3FC),
    surfaceContainerHighest = Color(0xFFE4EBF8),
    surfaceDim = Color(0xFFE4EBF8),
)

@Immutable
data class RideColors(
    val good: Color,
    val warn: Color,
    val bad: Color,
    val panelContainer: Color,
    val panelRaised: Color,
    val panelBorder: Color,
    val tileContainer: Color,
    val tileBorder: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroContent: Color,
    val heroMuted: Color,
    val navContainer: Color,
    val navActive: Color,
    val navActiveContent: Color,
    val navInactive: Color,
    val chartSpeed: Color,
    val chartRpm: Color,
    val chartGear: Color,
    val chartEngineTemp: Color,
    val chartIntakeTemp: Color,
    val chartBattery: Color,
    val chartGrid: Color,
    val chartAxis: Color,
)

private val MidnightRideColors = RideColors(
    good = Color(0xFF5CE1E6),
    warn = Color(0xFFFFC857),
    bad = Color(0xFFFF8A8A),
    panelContainer = Color(0xFF16234A),
    panelRaised = Color(0xFF1C2B57),
    panelBorder = Color(0xFF26376A),
    tileContainer = Color(0xFF16234A),
    tileBorder = Color(0xFF22325F),
    heroStart = Color(0xFF2B3F9E),
    heroEnd = Color(0xFF3F55C4),
    heroContent = Color(0xFFFFFFFF),
    heroMuted = Color(0xFFE3E9FF),
    navContainer = Color(0xFF16234A),
    navActive = Color(0xFFFFFFFF),
    navActiveContent = Color(0xFF0B1430),
    navInactive = Color(0xFFA9B6D9),
    chartSpeed = Color(0xFFFF7A1A),
    chartRpm = Color(0xFFFFC857),
    chartGear = Color(0xFF5CE1E6),
    chartEngineTemp = Color(0xFFFF7A1A),
    chartIntakeTemp = Color(0xFF7FB8FF),
    chartBattery = Color(0xFF8BE28B),
    chartGrid = Color(0xFF2A3A6B),
    chartAxis = Color(0xFFA9B6D9),
)

private val DaylightRideColors = RideColors(
    good = Color(0xFF007A82),
    warn = Color(0xFF8A5A00),
    bad = Color(0xFFB3261E),
    panelContainer = Color(0xFFFFFFFF),
    panelRaised = Color(0xFFEEF3FC),
    panelBorder = Color(0xFFD5DEF0),
    tileContainer = Color(0xFFFFFFFF),
    tileBorder = Color(0xFFD5DEF0),
    heroStart = Color(0xFF2B3F9E),
    heroEnd = Color(0xFF3F55C4),
    heroContent = Color(0xFFFFFFFF),
    heroMuted = Color(0xFFE3E9FF),
    navContainer = Color(0xFFFFFFFF),
    navActive = Color(0xFF1B2B5C),
    navActiveContent = Color(0xFFFFFFFF),
    navInactive = Color(0xFF5A6785),
    chartSpeed = Color(0xFFC24E00),
    chartRpm = Color(0xFF8A5A00),
    chartGear = Color(0xFF007A82),
    chartEngineTemp = Color(0xFFC24E00),
    chartIntakeTemp = Color(0xFF1565C0),
    chartBattery = Color(0xFF2E7D32),
    chartGrid = Color(0xFFD5DEF0),
    chartAxis = Color(0xFF4A5878),
)

val LocalRideColors = staticCompositionLocalOf { MidnightRideColors }

object RideTheme {
    val colors: RideColors
        @Composable get() = LocalRideColors.current
}

private val RideTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 56.sp,
        lineHeight = 58.sp,
        letterSpacing = (-1.0).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.8).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.1).sp,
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
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = BarlowFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp,
    ),
)

private val RideShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun MySmartConnectTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) MidnightRideScheme else DaylightRideScheme
    val rideColors = if (darkTheme) MidnightRideColors else DaylightRideColors
    CompositionLocalProvider(LocalRideColors provides rideColors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = RideTypography,
            shapes = RideShapes,
            content = content,
        )
    }
}
