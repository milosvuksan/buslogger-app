package com.losmi.findmybus.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Design tokens shared with losmi.rs: GitHub-dark surfaces, royal blue primary, teal accent. */
object Tokens {
    val Bg = Color(0xFF0D1117)
    val BgDeep = Color(0xFF0A0E14)
    val Surface = Color(0xFF161B22)
    val SurfaceAlt = Color(0xFF1A1F26)
    val Border = Color(0xFF30363D)
    val BorderMuted = Color(0xFF21262D)

    val Text = Color(0xFFE6E6E6)
    val TextSoft = Color(0xFFB0B8C4)
    val TextMuted = Color(0xFF8B949E)
    val Eyebrow = Color(0xFF9EB3FF)

    val Primary = Color(0xFF4169E1)
    val PrimaryLight = Color(0xFF6B8AFF)
    val Accent = Color(0xFF19A6B3)
    val Success = Color(0xFF3FB950)
    val Warning = Color(0xFFD29922)
    val Danger = Color(0xFFF85149)

    val PrimaryGradient = Brush.linearGradient(listOf(Primary, PrimaryLight))
    val IconGradient = Brush.linearGradient(listOf(Primary, Accent))
    val HeaderLine = Brush.horizontalGradient(listOf(Primary, Color.Transparent))

    /** Ordered series palette for charts; blue → teal family first so single-series charts stay on brand. */
    val Series = listOf(
        Primary,
        Accent,
        PrimaryLight,
        Color(0xFF56D4DD),
        Color(0xFF8B9CF7),
        Color(0xFF2F8F9D),
        Color(0xFFB0B8C4),
        Color(0xFF5A6B8C)
    )
}
