package com.tmmedia.watermark.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Paleta: gotovo crna pozadina + topli jantar/narančasti naglasak
// (podsjeća na svjetla automobila i motora u noćnoj fotografiji).
val Amber = Color(0xFFFFA726)
val AmberDark = Color(0xFF8A4F00)
val Background = Color(0xFF0E0E10)
val Surface = Color(0xFF141417)
val SurfaceHigh = Color(0xFF1E1E23)
val SurfaceHighest = Color(0xFF28282E)
val OnSurface = Color(0xFFECE6E0)
val OnSurfaceVariant = Color(0xFFB3ABA3)

private val TmDarkColors = darkColorScheme(
    primary = Amber,
    onPrimary = Color(0xFF231300),
    primaryContainer = AmberDark,
    onPrimaryContainer = Color(0xFFFFDDB5),
    secondary = Color(0xFFE0C2A0),
    onSecondary = Color(0xFF2A1A08),
    secondaryContainer = Color(0xFF3D2E1E),
    onSecondaryContainer = Color(0xFFFCDDBB),
    tertiary = Color(0xFF8FB8FF),
    background = Background,
    onBackground = OnSurface,
    surface = Surface,
    onSurface = OnSurface,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = OnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF0A0A0C),
    surfaceContainerLow = Color(0xFF121215),
    surfaceContainer = Color(0xFF18181C),
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceHighest,
    outline = Color(0xFF5A544E),
    outlineVariant = Color(0xFF35322F),
    error = Color(0xFFFF6E62),
    onError = Color(0xFF410002),
)

/** Tema aplikacije – uvijek tamna, neovisno o postavkama sustava. */
@Composable
fun TmWatermarkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TmDarkColors,
        typography = Typography(),
        content = content,
    )
}
