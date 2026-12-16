package com.losmi.findmybus.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

@Composable
fun BusLoggerTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    val palette = remember(dark) { BusPalette(dark) }
    val scheme = remember(palette) {
        (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = palette.PrimaryLight,
            onPrimary = if (dark) palette.Bg else Color.White,
            primaryContainer = palette.Primary.copy(alpha = 0.18f),
            onPrimaryContainer = palette.Eyebrow,
            secondary = palette.Accent,
            onSecondary = Color.White,
            secondaryContainer = palette.SurfaceAlt,
            onSecondaryContainer = palette.Text,
            tertiary = palette.PrimaryLight,
            background = palette.Bg,
            onBackground = palette.Text,
            surface = palette.Surface,
            onSurface = palette.Text,
            surfaceVariant = palette.SurfaceAlt,
            onSurfaceVariant = palette.TextMuted,
            surfaceContainer = palette.Surface,
            surfaceContainerLow = palette.Surface,
            surfaceContainerHigh = palette.SurfaceAlt,
            surfaceContainerHighest = palette.SurfaceAlt,
            outline = palette.Border,
            outlineVariant = palette.BorderMuted,
            error = palette.Danger,
            onError = Color.White
        )
    }
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography,
            shapes = Shapes(
                small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
                large = RoundedCornerShape(15.dp)
            ),
            content = content
        )
    }
}
