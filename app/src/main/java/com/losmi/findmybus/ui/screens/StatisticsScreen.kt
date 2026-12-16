package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.losmi.findmybus.util.TravelInsights
import com.losmi.findmybus.util.TravelSummary
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.util.LogbookDateRange
import com.losmi.findmybus.util.LogbookView
import com.losmi.findmybus.ui.components.Pill
import com.losmi.findmybus.ui.components.PillRow
import com.losmi.findmybus.model.InsightPoint
import com.losmi.findmybus.model.InsightsSummary
import com.losmi.findmybus.ui.components.ColumnChart
import com.losmi.findmybus.ui.components.EmptyState
import com.losmi.findmybus.ui.components.Eyebrow
import com.losmi.findmybus.ui.components.KeyValueRow
import com.losmi.findmybus.ui.components.MetricTile
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.components.ScreenHeader
import com.losmi.findmybus.ui.components.SectionLabel
import com.losmi.findmybus.ui.components.ShareRow
import com.losmi.findmybus.ui.components.Tag
import com.losmi.findmybus.ui.components.TelemetryIcons
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle
import com.losmi.findmybus.util.buildInsightsSummary
import com.losmi.findmybus.util.normalizeRideDate

@Composable
fun StatisticsScreen(modifier: Modifier = Modifier, journals: List<Journal>, lastSevenDays: Boolean = false) {
    var scopeId by remember(journals.map { it.id }) { mutableStateOf<String?>(null) }

    val collection = remember(journals, scopeId) {
        if (scopeId == null) journals.flatMap { it.entries } else journals.firstOrNull { it.id == scopeId }?.entries.orEmpty()
    }
    val calendar = remember(collection) { TravelInsights.summarizeEntries(collection) }
    var range by remember(lastSevenDays) { mutableStateOf(if (lastSevenDays) "Last 7 days" else "All time") }
    val period = calendar.periods.firstOrNull { it.label == range }
    val entries = remember(collection, range, period) {
        val filtered = collection.filter { entry ->
            val date = normalizeRideDate(entry.dateOfSighting) ?: return@filter false
            when {
                period == null -> LogbookView.inDateRange(entry, LogbookDateRange.LAST_7_DAYS)
                range == "All time" -> date <= period.end
                else -> date in period.start..period.end
            }
        }
        if (filtered.size == collection.size) collection else filtered
    }
    val travel = remember(entries, calendar) {
        if (entries === collection) calendar else TravelInsights.summarizeEntries(entries)
    }
    val summary = remember(entries) { buildInsightsSummary(entries) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        ScreenHeader(title = "Stats")
        NetworkBar()
        Spacer(Modifier.height(16.dp))

        if (journals.size > 1) {
            CollectionChoice(journals, scopeId, includeAll = true) { scopeId = it.ifBlank { null } }
            Spacer(Modifier.height(16.dp))
        }

        if (collection.isNotEmpty()) {
            PillRow {
                listOf("All time", "Last 7 days", "This week", "This month", "This year").forEach { option ->
                    Pill(option, range == option, { range = option })
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (range == "All time" && entries.size < collection.size) {
            Text("Excluded ${countLabel(collection.size - entries.size, "entry", "entries")} with future or invalid dates.",
                color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
        }
        when {
            journals.isEmpty() -> EmptyState(
                TelemetryIcons.Stats,
                "No data yet",
                "Log a ride to see your stats."
            )
            entries.isEmpty() -> EmptyState(
                TelemetryIcons.Stats,
                "No entries in this selection",
                "Try a different period or collection."
            )
            else -> StatsContent(summary, travel, collection, range)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatsContent(summary: InsightsSummary, travel: TravelSummary, collection: List<JournalEntry>, range: String) {
    RideTimeStats(travel, collection, range)
    PrivateTravelStats(travel)
    SectionLabel("Logbook · $range")
    AdaptiveChoices { item ->
        MetricTile("Entries", summary.totalLogs.toString(), item, caption = "logged")
        MetricTile("Vehicles", summary.uniqueBuses.toString(), item, caption = "numbered only")
    }
    Spacer(Modifier.height(10.dp))
    AdaptiveChoices { item ->
        MetricTile(
            "Repeat rate",
            "${summary.repeatRatePercent}%",
            item,
            progress = summary.repeatRatePercent / 100f
        )
        MetricTile(
            "Latest streak",
            "${summary.currentStreak}d",
            item,
            caption = "consecutive days",
            valueColor = if (summary.currentStreak > 1) Tokens.Accent else Tokens.Text
        )
    }

    if (summary.topLines.isNotEmpty()) {
        SectionLabel("Line choices")
        Panel {
            AdaptiveChoices { item ->
                Column(item) {
                    Eyebrow("Most logged", color = Tokens.TextMuted)
                    Spacer(Modifier.height(6.dp))
                    Text("Line ${summary.topLineLabel}", color = Tokens.Text, style = monoStyle(22, FontWeight.Bold))
                }
                Tag("${summary.topLineCount * 100 / summary.totalLogs.coerceAtLeast(1)}% of entries")
            }
            Spacer(Modifier.height(10.dp))
            RankedRows(summary.topLines, summary.totalLogs, labelPrefix = "Line ")
        }
    }

    if (summary.topModels.isNotEmpty()) {
        SectionLabel("Model choices")
        Panel { RankedRows(summary.topModels, summary.totalLogs, color = Tokens.Accent) }
    }

    if (summary.sizeCounts.any { it.label != "Unknown" }) {
        SectionLabel("Vehicle size")
        Panel { RankedRows(summary.sizeCounts, summary.sizeCounts.sumOf { it.value }) }
    }

    if (summary.weekdayActivity.any { it.value > 0 }) {
        SectionLabel("Weekly rhythm")
        Panel { ColumnChart(summary.weekdayActivity, height = 110.dp) }
    }

    if (summary.monthlyActivity.isNotEmpty()) {
        val months = summary.monthlyActivity.takeLast(12).map { InsightPoint(shortMonth(it.label), it.value) }
        SectionLabel("Monthly volume")
        Panel {
            ColumnChart(months, height = 110.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                "Dashed line = average · ${months.size} most recent active months",
                color = Tokens.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (summary.garageRanges.isNotEmpty()) {
        SectionLabel("Fleet ranges and modes")
        Panel { RankedRows(summary.garageRanges, summary.totalLogs, color = Tokens.PrimaryLight) }
    }

    SectionLabel("Records")
    Panel(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        KeyValueRow("Busiest month", summary.busiestMonthLabel, countLabel(summary.busiestMonthCount, "entry", "entries"))
        KeyValueRow("Top model", summary.topModelLabel, countLabel(summary.topModelCount, "entry", "entries"))
        KeyValueRow("Longest break", countLabel(summary.longestGapDays, "day"), "between two entry dates", showDivider = false)
    }
}

@Composable
private fun RankedRows(points: List<InsightPoint>, total: Int, color: Color = Tokens.Primary, labelPrefix: String = "") {
    val max = points.maxOfOrNull { it.value } ?: 0
    points.forEachIndexed { index, point ->
        ShareRow(index + 1, labelPrefix + point.label, point.value, total, max, color)
    }
}

private val MonthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** `2026-03` → `Mar`. */
private fun shortMonth(label: String): String =
    label.substringAfter('-').toIntOrNull()?.let { MonthNames.getOrNull(it - 1) } ?: label

@Composable
private fun PrivateTravelStats(data: TravelSummary) {
    var exact by remember { mutableStateOf(false) }
    var stopView by remember { mutableStateOf("Visits") }
    var allStops by remember(stopView, data) { mutableStateOf(false) }
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    SectionLabel("Your travel")
    Panel {
        Text(countLabel(data.rides, "ride"), color = Tokens.Text)
        if (data.sightings + data.unknown > 0) {
            Text(countLabel(data.sightings + data.unknown, "historical entry", "historical entries") + " excluded", color = Tokens.TextMuted)
        }
        if (data.unknown > 0) {
            Text("Only rides count below. In Logbook, filter the entries you want to update and choose Mark as rides.",
                color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
    }
    if (data.rides == 0) return

    SectionLabel("Boarding hours")
    Panel {
        if (data.peakHours.isNotEmpty()) {
            Text("Peak · " + data.peakHours, color = Tokens.PrimaryLight, style = monoStyle(16, FontWeight.Bold))
            Spacer(Modifier.height(8.dp))
        }
        Text(data.timed.toString() + " timed · " + (data.rides - data.timed) + " unknown · local time", color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
        if (data.missingDate > 0) Text(data.missingDate.toString() + " timed rides have no valid date.", color = Tokens.TextMuted)
        if (data.maxCell > 0) {
            val dayWidth = if (LocalDensity.current.fontScale >= 1.4f) 52.dp else 38.dp
            Row(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                Spacer(Modifier.width(dayWidth))
                for (hour in 0..20 step 4) Text(hour.toString().padStart(2, '0'), color = Tokens.TextMuted, style = monoStyle(11), modifier = Modifier.weight(1f))
            }
            days.forEachIndexed { day, name ->
                Row(Modifier.padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = Tokens.TextSoft, style = monoStyle(11), modifier = Modifier.width(dayWidth))
                    repeat(24) { hour ->
                        val count = data.count(day, hour)
                        val tint = if (count == 0) Tokens.BorderMuted else Tokens.Accent.copy(alpha = 0.25f + 0.75f * count / data.maxCell)
                        Spacer(Modifier.weight(1f).height(17.dp).padding(horizontal = 1.dp)
                            .background(tint, RoundedCornerShape(2.dp))
                            .semantics { contentDescription = "$name $hour:00, $count rides" })
                    }
                }
            }
            Text("Brighter cells mean more rides · max " + data.maxCell, color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
        if (data.timed > 0) {
            TextButton(onClick = { exact = !exact }) { Text(if (exact) "Hide hourly counts" else "Show hourly counts") }
            if (exact) repeat(24) { hour ->
                val count = data.hourlyTotal(hour)
                Text(hour.toString().padStart(2, '0') + ":00 · " + count, style = monoStyle(13), color = Tokens.Text)
                val details = days.mapIndexedNotNull { day, name -> data.count(day, hour).takeIf { it > 0 }?.let { "$name $it" } }
                if (details.isNotEmpty()) Text(details.joinToString(" · "), color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    SectionLabel("Most visited stations")
    Panel {
        Text(countLabel(data.withStations, "ride") + " with stations · " + (data.rides - data.withStations) + " unknown", color = Tokens.Text)
        Text(data.boarded.toString() + " boarding · " + data.exited + " exit · each stop counted once per ride",
            color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        PillRow {
            listOf("Visits", "Boarding", "Exit", "Pairs").forEach { label ->
                Pill(label, stopView == label, { stopView = label })
            }
        }
        val ranked = remember(data, stopView) {
            if (stopView == "Pairs") data.stationPairs.map { it.label to it.rides }
            else data.stations.map { station ->
                val count = when (stopView) {
                    "Boarding" -> station.boardings
                    "Exit" -> station.exits
                    else -> station.visits
                }
                station.label to count
            }.filter { it.second > 0 }.sortedByDescending { it.second }
        }
        if (ranked.isEmpty()) Text(
            if (stopView == "Pairs") "Record both stops on a ride to see frequent journeys." else "No stops recorded for this selection.",
            color = Tokens.TextMuted, modifier = Modifier.padding(top = 12.dp)
        )
        ranked.take(if (allStops) ranked.size else 5).forEach { (name, count) ->
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(name, color = Tokens.Text, modifier = Modifier.weight(1f))
                Text("${count}×", color = Tokens.Accent, style = monoStyle(16, FontWeight.Bold))
            }
        }
        if (ranked.size > 5) TextButton(onClick = { allStops = !allStops }) {
            Text(if (allStops) "Show top five" else "Show all " + ranked.size)
        }
    }
}
