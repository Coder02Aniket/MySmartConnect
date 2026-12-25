package com.mysmartconnect.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val AmoledDark = darkColorScheme(
    primary = Color(0xFFFF7A3D),
    onPrimary = Color(0xFF1B0A00),
    primaryContainer = Color(0xFF4A1F0A),
    onPrimaryContainer = Color(0xFFFFD9C7),
    secondary = Color(0xFF4FD1C5),
    onSecondary = Color(0xFF00201D),
    secondaryContainer = Color(0xFF123A37),
    onSecondaryContainer = Color(0xFFB8F2EC),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF2F3F5),
    surface = Color(0xFF0B0D10),
    onSurface = Color(0xFFF2F3F5),
    surfaceVariant = Color(0xFF161A20),
    onSurfaceVariant = Color(0xFFB8C0CC),
    outline = Color(0xFF39414D),
    error = Color(0xFFFF6B6B),
)

private val Daylight = lightColorScheme(
    primary = Color(0xFFD94F12),
    onPrimary = Color.White,
    secondary = Color(0xFF00796B),
    onSecondary = Color.White,
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF111418),
    surface = Color.White,
    onSurface = Color(0xFF111418),
    surfaceVariant = Color(0xFFE9EDF2),
    onSurfaceVariant = Color(0xFF404752),
    outline = Color(0xFFB6BEC9),
)

@Composable
fun MySmartConnectTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) AmoledDark else Daylight,
        content = content,
    )
}
