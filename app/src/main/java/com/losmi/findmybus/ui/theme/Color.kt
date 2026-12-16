package com.losmi.findmybus.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Colors from the web and phone previews. Use Primary for fills and PrimaryLight for text. */
class BusPalette(val dark: Boolean) {
    val Bg = if (dark) Color(0xFF0D1117) else Color(0xFFF5F7FB)
    val Surface = if (dark) Color(0xFF161B22) else Color.White
    val BgDeep = Surface
    val SurfaceAlt = if (dark) Color(0xFF202A39) else Color(0xFFEFF4FC)
    val Border = if (dark) Color(0xFF3B4655) else Color(0xFFCCD6E4)
    val BorderMuted = if (dark) Color(0xFF2A323E) else Color(0xFFE1E6EF)

    val Text = if (dark) Color(0xFFF1F4F9) else Color(0xFF13233E)
    val TextSoft = if (dark) Color(0xFFBFCBDE) else Color(0xFF344A6A)
    val TextMuted = if (dark) Color(0xFFA5B0BF) else Color(0xFF586880)
    val Primary = if (dark) Color(0xFF385ED0) else Color(0xFF315CCA)
    val PrimaryLight = if (dark) Color(0xFF93ACFF) else Color(0xFF245BDE)
    val Eyebrow = PrimaryLight
    val Accent = if (dark) Color(0xFF6CE0BC) else Color(0xFF0B7259)
    val Success = Accent
    val Warning = if (dark) Color(0xFFF0BE57) else Color(0xFF915400)
    val Danger = if (dark) Color(0xFFFF948C) else Color(0xFFB0232A)

    val PrimaryGradient = Brush.horizontalGradient(listOf(Primary, Primary))
    val IconGradient = PrimaryGradient
    val HeaderLine = Brush.horizontalGradient(listOf(Color(0xFF4169E1), PrimaryLight))
    val Series = listOf(Primary, Accent, PrimaryLight, Color(0xFF399BB1),
        Color(0xFF8576C9), Color(0xFF2F8F9D), TextMuted, Color(0xFF5A6B8C))
}

internal val LocalPalette = staticCompositionLocalOf { BusPalette(true) }
val Tokens: BusPalette @Composable get() = LocalPalette.current
