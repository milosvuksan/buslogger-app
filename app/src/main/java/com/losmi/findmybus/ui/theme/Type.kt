package com.losmi.findmybus.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Mono = FontFamily.Default

val Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.2.sp
    )
)

/** Uppercase, tracked label used above sections and metrics (the site's "eyebrow"). */
val EyebrowStyle = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.2.sp
)

/** Tabular numerals for counts, IDs and dates. */
fun monoStyle(size: Int, weight: FontWeight = FontWeight.SemiBold) = TextStyle(
    fontFamily = Mono,
    fontFeatureSettings = "tnum",
    fontSize = size.sp,
    fontWeight = weight,
    letterSpacing = (-0.3).sp
)
