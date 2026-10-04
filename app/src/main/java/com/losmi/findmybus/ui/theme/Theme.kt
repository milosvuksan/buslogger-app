package com.losmi.findmybus.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TelemetryColorScheme = darkColorScheme(
    primary = Tokens.Primary,
    onPrimary = Color.White,
    primaryContainer = Tokens.Primary.copy(alpha = 0.18f),
    onPrimaryContainer = Tokens.Eyebrow,
    secondary = Tokens.Accent,
    onSecondary = Color.White,
    secondaryContainer = Tokens.SurfaceAlt,
    onSecondaryContainer = Tokens.Text,
    tertiary = Tokens.PrimaryLight,
    background = Tokens.Bg,
    onBackground = Tokens.Text,
    surface = Tokens.Surface,
    onSurface = Tokens.Text,
    surfaceVariant = Tokens.SurfaceAlt,
    onSurfaceVariant = Tokens.TextMuted,
    surfaceContainer = Tokens.Surface,
    surfaceContainerLow = Tokens.Surface,
    surfaceContainerHigh = Tokens.SurfaceAlt,
    surfaceContainerHighest = Tokens.SurfaceAlt,
    outline = Tokens.Border,
    outlineVariant = Tokens.BorderMuted,
    error = Tokens.Danger,
    onError = Color.White
)

/** The app always uses the dark telemetry palette so it matches losmi.rs regardless of system theme. */
@Composable
fun BusLoggerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TelemetryColorScheme,
        typography = Typography,
        content = content
    )
}
