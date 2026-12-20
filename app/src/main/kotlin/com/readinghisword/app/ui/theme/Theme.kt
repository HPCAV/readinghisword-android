package com.readinghisword.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Brand colors (docs/kit/01-PRODUCT-BRIEF.md, 06-UI-SPEC.md). */
object RhwColors {
    val Navy = Color(0xFF1F3A5F)
    val Gold = Color(0xFFD4A94E)
    val Paper = Color(0xFFF6F1E7)
    val Flame = Color(0xFFF6E3B4)
    val Night = Color(0xFF0E1622)
    val NightSurface = Color(0xFF16202E)
    val Ink = Color(0xFF1B1B1B)
}

private val Light = lightColorScheme(
    primary = RhwColors.Navy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E0EE),
    onPrimaryContainer = RhwColors.Navy,
    secondary = Color(0xFF7A5A12),   // gold darkened for AA contrast on paper
    onSecondary = Color.White,
    secondaryContainer = RhwColors.Flame,
    onSecondaryContainer = Color(0xFF3D2C00),
    background = RhwColors.Paper,
    onBackground = RhwColors.Ink,
    surface = RhwColors.Paper,
    onSurface = RhwColors.Ink,
    surfaceContainer = Color(0xFFEFE8DA),
    surfaceVariant = Color(0xFFE8E0CF),
    onSurfaceVariant = Color(0xFF4A4639),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA9C2E2),
    onPrimary = Color(0xFF0B2340),
    primaryContainer = RhwColors.Navy,
    onPrimaryContainer = Color(0xFFD5E0EE),
    secondary = RhwColors.Gold,
    onSecondary = Color(0xFF2E2100),
    secondaryContainer = Color(0xFF5A4410),
    onSecondaryContainer = RhwColors.Flame,
    background = RhwColors.Night,
    onBackground = RhwColors.Paper,
    surface = RhwColors.Night,
    onSurface = RhwColors.Paper,
    surfaceContainer = RhwColors.NightSurface,
    surfaceVariant = Color(0xFF263244),
    onSurfaceVariant = Color(0xFFC9C3B6),
)

private val LocalDarkTheme = staticCompositionLocalOf<Boolean?> { null }

/** Whether the app shows its dark theme: the reader's choice in Display settings, else the system's. */
@Composable
@ReadOnlyComposable
fun isAppInDarkTheme(): Boolean = LocalDarkTheme.current ?: isSystemInDarkTheme()

@Composable
fun RhwTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = RhwTypography, content = content)
    }
}
