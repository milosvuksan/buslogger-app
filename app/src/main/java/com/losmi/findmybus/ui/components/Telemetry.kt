package com.losmi.findmybus.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.losmi.findmybus.model.InsightPoint
import com.losmi.findmybus.ui.theme.EyebrowStyle
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle

val PanelShape = RoundedCornerShape(12.dp)
private val ControlShape = RoundedCornerShape(8.dp)

/**
 * Page title with the site's blue header line underneath. The line bleeds past the screen's
 * horizontal padding ([edgeBleed]) so it spans the full display width.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    edgeBleed: Dp = 16.dp,
    trailing: (@Composable () -> Unit)? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = Color.White,
                style = (if (LocalDensity.current.fontScale >= 1.5f) MaterialTheme.typography.titleLarge
                    else MaterialTheme.typography.headlineMedium).copy(fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp),
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            trailing?.invoke()
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .layout { measurable, constraints ->
                    val bleed = edgeBleed.roundToPx()
                    val width = constraints.maxWidth + bleed * 2
                    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
                }
                .height(3.dp)
                .background(Tokens.HeaderLine)
        )
    }
}

@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = Tokens.Eyebrow) {
    Text(text.uppercase(), color = color, style = EyebrowStyle, modifier = modifier)
}

/** Section label with an optional trailing action, e.g. `RECENT RIDES ........ VIEW ALL →`. */
@Composable
fun SectionLabel(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Eyebrow(title, color = Tokens.TextMuted, modifier = Modifier.weight(1f, fill = false).semantics { heading() })
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(Tokens.BorderMuted)
        )
        if (action != null && onAction != null) {
            Spacer(Modifier.width(10.dp))
            Text(
                "${action.uppercase()} →",
                color = Tokens.PrimaryLight,
                style = EyebrowStyle,
                modifier = Modifier
                    .clip(ControlShape)
                    .clickable(role = Role.Button) { onAction() }
                    .heightIn(min = 48.dp)
                    .wrapContentHeight()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(Brush.linearGradient(listOf(Tokens.Surface, Tokens.SurfaceAlt)))
            .border(1.dp, if (highlighted) Tokens.Primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f), PanelShape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button) { onClick() } else Modifier)
            .padding(contentPadding),
        content = content
    )
}

/** A KPI: eyebrow label, large mono value and an optional caption. */
@Composable
fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    valueColor: Color = Color.White,
    progress: Float? = null
) {
    Panel(modifier = modifier, contentPadding = PaddingValues(14.dp)) {
        Eyebrow(label, color = Tokens.TextMuted)
        Spacer(Modifier.height(8.dp))
        Text(value, color = valueColor, style = monoStyle(24), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (progress != null) {
            Spacer(Modifier.height(8.dp))
            ProgressTrack(progress)
        }
        if (caption != null) {
            Spacer(Modifier.height(4.dp))
            Text(caption, color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ProgressTrack(fraction: Float, modifier: Modifier = Modifier, color: Brush = Tokens.PrimaryGradient, height: Dp = 4.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(Tokens.BorderMuted)
    ) {
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped > 0f) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(clamped)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

/** Ranked "share of choices" row: `01  Line 7a  ███████░░  12 · 34%`. */
@Composable
fun ShareRow(rank: Int, label: String, value: Int, total: Int, max: Int, color: Color = Tokens.Primary) {
    val percent = if (total > 0) value * 100 / total else 0
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(rank.toString().padStart(2, '0'), color = Tokens.TextMuted, style = monoStyle(12, FontWeight.Medium))
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                color = Tokens.Text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(value.toString(), color = Color.White, style = monoStyle(13))
            Text("  $percent%", color = Tokens.TextMuted, style = monoStyle(12, FontWeight.Normal))
        }
        Spacer(Modifier.height(6.dp))
        ProgressTrack(
            fraction = if (max > 0) value.toFloat() / max else 0f,
            color = Brush.horizontalGradient(listOf(color, color.copy(alpha = 0.55f))),
            modifier = Modifier.padding(start = 28.dp)
        )
    }
}

/** Vertical bar chart with a dashed average guide; the peak bar is highlighted. */
@Composable
fun ColumnChart(
    points: List<InsightPoint>,
    modifier: Modifier = Modifier,
    height: Dp = 120.dp,
    labelEvery: Int = 1,
    showValues: Boolean = true
) {
    if (points.isEmpty()) return
    val max = points.maxOf { it.value }.coerceAtLeast(1)
    val peakIndex = points.indexOfFirst { it.value == max }
    val average = points.sumOf { it.value }.toFloat() / points.size

    Column(modifier.fillMaxWidth()) {
        if (showValues) {
            Row(Modifier.fillMaxWidth()) {
                points.forEachIndexed { index, point ->
                    Text(
                        if (point.value > 0 && (index == peakIndex || points.size <= 12)) point.value.toString() else "",
                        color = if (index == peakIndex) Color.White else Tokens.TextMuted,
                        style = monoStyle(10, FontWeight.Medium),
                        maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
        ) {
            val slot = size.width / points.size
            val barWidth = (slot * 0.62f).coerceAtMost(28.dp.toPx())
            val radius = CornerRadius(3.dp.toPx())
            points.forEachIndexed { index, point ->
                val barHeight = (point.value.toFloat() / max) * size.height
                val left = index * slot + (slot - barWidth) / 2
                drawRoundRect(
                    color = Tokens.BorderMuted,
                    topLeft = Offset(left, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = radius
                )
                if (barHeight > 0f) {
                    drawRoundRect(
                        brush = if (index == peakIndex) {
                            Brush.verticalGradient(listOf(Tokens.PrimaryLight, Tokens.Primary))
                        } else {
                            Brush.verticalGradient(listOf(Tokens.Primary.copy(alpha = 0.75f), Tokens.Primary.copy(alpha = 0.35f)))
                        },
                        topLeft = Offset(left, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = radius
                    )
                }
            }
            val avgY = size.height - (average / max) * size.height
            drawLine(
                color = Tokens.Accent,
                start = Offset(0f, avgY),
                end = Offset(size.width, avgY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            points.forEachIndexed { index, point ->
                Text(
                    if (index % labelEvery == 0) point.label else "",
                    color = Tokens.TextMuted,
                    style = monoStyle(10, FontWeight.Normal),
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** Thin daily-activity strip (one tick per day). Empty days render as a faint baseline dot. */
@Composable
fun ActivityStrip(points: List<InsightPoint>, modifier: Modifier = Modifier, height: Dp = 44.dp) {
    if (points.isEmpty()) return
    val max = points.maxOf { it.value }.coerceAtLeast(1)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val slot = size.width / points.size
        val barWidth = (slot * 0.55f).coerceAtLeast(2f)
        points.forEachIndexed { index, point ->
            val left = index * slot + (slot - barWidth) / 2
            if (point.value == 0) {
                drawRoundRect(
                    color = Tokens.Border,
                    topLeft = Offset(left, size.height - 2.dp.toPx()),
                    size = Size(barWidth, 2.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx())
                )
            } else {
                val barHeight = (point.value.toFloat() / max * size.height).coerceAtLeast(4.dp.toPx())
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Tokens.Accent, Tokens.Primary)),
                    topLeft = Offset(left, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(1.5.dp.toPx())
                )
            }
        }
    }
}

data class Segment(val label: String, val value: Int, val color: Color)

/** Single stacked bar plus a compact legend. */
@Composable
fun SegmentedBar(segments: List<Segment>, modifier: Modifier = Modifier) {
    val total = segments.sumOf { it.value }
    if (total == 0) return
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            segments.filter { it.value > 0 }.forEach { segment ->
                Box(
                    Modifier
                        .weight(segment.value.toFloat())
                        .fillMaxHeight()
                        .background(segment.color)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            segments.filter { it.value > 0 }.forEach { segment ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(segment.color)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(segment.label, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(6.dp))
                    Text("${segment.value * 100 / total}%", color = Color.White, style = monoStyle(12))
                }
            }
        }
    }
}

@Composable
fun KeyValueRow(key: String, value: String, note: String? = null, showDivider: Boolean = true) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(key, color = Tokens.TextSoft, style = MaterialTheme.typography.bodyMedium)
                if (note != null) Text(note, color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.width(12.dp))
            Text(value, color = Color.White, style = monoStyle(14), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showDivider) Hairline()
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Tokens.BorderMuted)
    )
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) Tokens.Primary.copy(alpha = 0.16f) else Tokens.Surface)
            .border(1.dp, if (selected) Tokens.Primary.copy(alpha = 0.7f) else Tokens.Border, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            color = if (selected) Color.White else Tokens.TextSoft,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
        )
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Text(count.toString(), color = if (selected) Tokens.Eyebrow else Tokens.TextMuted, style = monoStyle(12))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PillRow(content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) Tokens.PrimaryGradient else Brush.linearGradient(listOf(Tokens.Border, Tokens.Border)))
            .clickable(enabled = enabled, role = Role.Button) { onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp))
    }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    color: Color = Tokens.PrimaryLight
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, if (enabled) color.copy(alpha = 0.6f) else Tokens.Border, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button) { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val tint = if (enabled) color else Tokens.TextMuted
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = tint, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
    }
}

/** Square bordered icon button used in headers. */
@Composable
fun IconSquare(icon: ImageVector, contentDescription: String, onClick: () -> Unit, filled: Boolean = false, badge: Int = 0) {
    Box {
        Box(
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (filled) Tokens.PrimaryGradient else Brush.linearGradient(listOf(Tokens.Surface, Tokens.Surface)))
                .border(1.dp, if (filled) Color.Transparent else Tokens.Border, RoundedCornerShape(10.dp))
                .clickable(role = Role.Button) { onClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = contentDescription, tint = if (filled) Color.White else Tokens.TextSoft, modifier = Modifier.size(20.dp))
        }
        if (badge > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Tokens.Accent),
                contentAlignment = Alignment.Center
            ) {
                Text(badge.toString(), color = Color.White, style = monoStyle(10, FontWeight.Bold))
            }
        }
    }
}

/** Gradient icon tile, like the site's `.card-icon`. */
@Composable
fun IconTile(icon: ImageVector, size: Dp = 40.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(Tokens.IconGradient),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
    }
}

/** Small mono tag such as a line number: `[ 7A ]`. */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, color: Color = Tokens.PrimaryLight) {
    Text(
        text,
        color = color,
        style = monoStyle(12),
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Panel(contentPadding = PaddingValues(24.dp)) {
        IconTile(icon)
        Spacer(Modifier.height(14.dp))
        Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(4.dp))
        Text(subtitle, color = Tokens.TextMuted, style = MaterialTheme.typography.bodyMedium)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            PrimaryButton(action, onAction)
        }
    }
}

@Composable
fun telemetryFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Tokens.Primary,
    unfocusedBorderColor = Tokens.Border,
    focusedContainerColor = Tokens.Bg,
    unfocusedContainerColor = Tokens.Bg,
    focusedTextColor = Color.White,
    unfocusedTextColor = Tokens.Text,
    focusedLabelColor = Tokens.Eyebrow,
    unfocusedLabelColor = Tokens.TextMuted,
    cursorColor = Tokens.PrimaryLight,
    focusedPlaceholderColor = Tokens.TextMuted,
    unfocusedPlaceholderColor = Tokens.TextMuted,
    focusedTrailingIconColor = Tokens.TextSoft,
    unfocusedTrailingIconColor = Tokens.TextMuted
)
