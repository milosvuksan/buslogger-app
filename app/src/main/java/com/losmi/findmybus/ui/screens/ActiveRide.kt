package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.cloud.AppCloudServices
import com.losmi.findmybus.data.*
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.transit.TransitCatalog
import com.losmi.findmybus.ui.components.*
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.util.TravelInsights
import com.losmi.findmybus.util.currentRideDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal fun JournalEntry.journeyName(): String {
    val stops = listOfNotNull(boardingStation?.nameSnapshot, exitStation?.nameSnapshot)
    return when {
        stops.size == 2 -> stops.joinToString(" → ")
        lineTitle.isNotBlank() -> lineTitle
        stops.isNotEmpty() -> stops.first()
        else -> logHeading
    }
}

internal fun JournalEntry.openRideDetails(): String {
    val heading = journeyName()
    return listOfNotNull(
        garageNumber.takeIf { it.isNotBlank() }?.let { "#$it" },
        cityName(networkId), "Boarded $logTime", boardingStation?.nameSnapshot
    ).filterNot { it == heading }.distinct().joinToString("  ·  ")
}

@Composable
internal fun LineBadge(line: String) {
    if (line.isBlank()) return
    Box(Modifier.widthIn(min = 36.dp, max = 74.dp).clip(RoundedCornerShape(8.dp))
        .background(Tokens.Primary).padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center) {
        Text(line.removePrefix("BG Voz "), color = Color.White,
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun OpenRidePanel(
    active: List<EntryEditTarget>, onEdit: (EntryEditTarget) -> Unit, onClose: (EntryEditTarget) -> Unit
) {
    var selected by remember { mutableStateOf<String?>(null) }
    val target = active.firstOrNull { it.original.id == selected } ?: active.first()
    val entry = target.original
    var clock by remember { mutableStateOf(currentRideDateTime()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            clock = currentRideDateTime()
        }
    }
    val duration = if (entry.dateOfSighting == clock.first)
        TravelInsights.durationLabel(entry.timeOfSighting, clock.second, false) else ""
    Panel(contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (active.size > 1) {
                ChoiceMenu("${active.size} open rides", active,
                    { it.original.run { "$logHeading · $logTime · ${cityName(networkId)}" } }
                ) { selected = it.original.id }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tag("Ride in progress", color = Tokens.Success)
                Text(duration, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = { onEdit(target) }) { Text("Edit") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LineBadge(entry.lineNumber)
                Text(entry.journeyName(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text(entry.openRideDetails(), style = MaterialTheme.typography.bodySmall, color = Tokens.TextSoft)
            PrimaryButton("Close log", onClick = { onClose(target) })
        }
        key(entry) { RouteSketch(entry) { onClose(target) } }
    }
}

/** Only draw verified stop geometry. Never invent a path for a line with ambiguous directions. */
internal fun TransitCatalog.routeSketch(entry: JournalEntry): List<Offset> {
    if (entry.networkId != networkId || entry.lineNumber.isBlank()) return emptyList()
    val ids = matchingRoutes(entry.mode, entry.lineNumber).flatMap { it.variantIds }.toSet()
    val selected = entry.boardingStation?.routeVariantId
    val variant = routeVariants.singleOrNull { it.id in ids &&
        (selected == null || it.id == selected) &&
        (entry.routeId.isBlank() || entry.routeId == it.routeId)
    } ?: return emptyList()
    val byId = stations.associateBy { it.id }
    return variant.stops.mapNotNull { stop ->
        val point = byId[stop.stationId]?.coordinates ?: return@mapNotNull null
        if (point.size != 2) null else Offset(point[0].toFloat() * 0.71f, -point[1].toFloat())
    }
}

@Composable
private fun RouteSketch(entry: JournalEntry, close: () -> Unit) {
    if (entry.lineNumber.isBlank()) return
    val assets = LocalContext.current.assets
    var points by remember { mutableStateOf(emptyList<Offset>()) }
    LaunchedEffect(entry) {
        points = withContext(Dispatchers.IO) {
            val file = if (entry.networkId == BG) "belgrade/stations.json" else "stations.json"
            runCatching {
                val catalog = assets.open(file).bufferedReader().use {
                    AppCloudServices.catalog.bundledFor(entry.networkId, it.readText())
                }
                catalog?.routeSketch(entry)
            }.getOrNull().orEmpty()
        }
    }
    if (points.size < 2) return
    val palette = Tokens
    Box(Modifier.fillMaxWidth().background(palette.SurfaceAlt).clickable(onClickLabel = "Choose exit", onClick = close)) {
        Canvas(Modifier.fillMaxWidth().height(148.dp).padding(horizontal = 18.dp, vertical = 14.dp)) {
            val x = points.minOf { it.x }
            val y = points.minOf { it.y }
            val width = points.maxOf { it.x } - x
            val height = points.maxOf { it.y } - y
            val scale = minOf(size.width / width.coerceAtLeast(0.00001f), size.height / height.coerceAtLeast(0.00001f))
            val projected = points.map {
                Offset(size.width / 2 + (it.x - x - width / 2) * scale,
                    size.height / 2 + (it.y - y - height / 2) * scale)
            }
            projected.zipWithNext().forEach { (a, b) ->
                drawLine(palette.PrimaryLight, a, b, strokeWidth = 3.dp.toPx())
            }
            projected.forEachIndexed { index, point ->
                val radius = if (index == 0 || index == projected.lastIndex) 6.dp.toPx() else 3.dp.toPx()
                drawCircle(palette.PrimaryLight, radius, point)
                drawCircle(palette.Surface, radius * 0.55f, point)
            }
        }
        Text("Choose exit ›", Modifier.align(Alignment.BottomStart).padding(8.dp)
            .background(palette.Surface, RoundedCornerShape(8.dp)).padding(10.dp),
            color = Tokens.PrimaryLight, style = MaterialTheme.typography.labelLarge)
    }
}
