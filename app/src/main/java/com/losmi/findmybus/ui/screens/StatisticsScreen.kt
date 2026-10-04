package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.InsightPoint
import com.losmi.findmybus.model.InsightsSummary
import com.losmi.findmybus.ui.components.ColumnChart
import com.losmi.findmybus.ui.components.EmptyState
import com.losmi.findmybus.ui.components.Eyebrow
import com.losmi.findmybus.ui.components.KeyValueRow
import com.losmi.findmybus.ui.components.MetricTile
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.components.Pill
import com.losmi.findmybus.ui.components.PillRow
import com.losmi.findmybus.ui.components.ScreenHeader
import com.losmi.findmybus.ui.components.SectionLabel
import com.losmi.findmybus.ui.components.Segment
import com.losmi.findmybus.ui.components.SegmentedBar
import com.losmi.findmybus.ui.components.ShareRow
import com.losmi.findmybus.ui.components.Tag
import com.losmi.findmybus.ui.components.TelemetryIcons
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle
import com.losmi.findmybus.util.buildInsightsSummary

@Composable
fun StatisticsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    val journals = remember { repo.loadJournals() }
    var scopeId by remember { mutableStateOf<String?>(null) }

    val entries = remember(journals, scopeId) {
        if (scopeId == null) journals.flatMap { it.entries } else journals.firstOrNull { it.id == scopeId }?.entries.orEmpty()
    }
    val summary = remember(entries) { buildInsightsSummary(entries) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        ScreenHeader(eyebrow = "Analytics", title = "Stats")
        Spacer(Modifier.height(16.dp))

        if (journals.size > 1) {
            PillRow {
                Pill("All", selected = scopeId == null, onClick = { scopeId = null }, count = journals.sumOf { it.entries.size })
                journals.forEach { journal ->
                    Pill(journal.name, selected = scopeId == journal.id, onClick = { scopeId = journal.id }, count = journal.entries.size)
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        when {
            journals.isEmpty() -> EmptyState(
                TelemetryIcons.Stats,
                "No data yet",
                "Log a few rides and this page turns them into stats about the buses and lines you pick."
            )
            entries.isEmpty() -> EmptyState(
                TelemetryIcons.Stats,
                "No rides in this collection",
                "Pick another collection or log a ride to see its breakdown."
            )
            else -> StatsContent(summary)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatsContent(summary: InsightsSummary) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MetricTile("Rides", summary.totalLogs.toString(), Modifier.weight(1f), caption = "logged")
        MetricTile("Buses", summary.uniqueBuses.toString(), Modifier.weight(1f), caption = "distinct garage no.")
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MetricTile(
            "Repeat rate",
            "${summary.repeatRatePercent}%",
            Modifier.weight(1f),
            progress = summary.repeatRatePercent / 100f
        )
        MetricTile(
            "Streak",
            "${summary.currentStreak}d",
            Modifier.weight(1f),
            caption = "consecutive days",
            valueColor = if (summary.currentStreak > 1) Tokens.Accent else Color.White
        )
    }

    if (summary.topLines.isNotEmpty()) {
        SectionLabel("Line choices")
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Eyebrow("Most ridden", color = Tokens.TextMuted)
                    Spacer(Modifier.height(6.dp))
                    Text("Line ${summary.topLineLabel}", color = Color.White, style = monoStyle(22, FontWeight.Bold))
                }
                Tag("${summary.topLineCount * 100 / summary.totalLogs.coerceAtLeast(1)}% of rides")
            }
            Spacer(Modifier.height(10.dp))
            RankedRows(summary.topLines, summary.totalLogs, labelPrefix = "Line ")
        }
    }

    if (summary.topModels.isNotEmpty()) {
        SectionLabel("Model choices")
        Panel { RankedRows(summary.topModels, summary.totalLogs, color = Tokens.Accent) }
    }

    val unknownSize = (summary.totalLogs - summary.singleBuses - summary.doubleBuses).coerceAtLeast(0)
    if (summary.singleBuses + summary.doubleBuses > 0) {
        SectionLabel("Bus size")
        Panel {
            SegmentedBar(
                listOf(
                    Segment("Single", summary.singleBuses, Tokens.Primary),
                    Segment("Double", summary.doubleBuses, Tokens.Accent),
                    Segment("Unknown", unknownSize, Tokens.Border)
                )
            )
        }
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
        SectionLabel("Fleet ranges")
        Panel { RankedRows(summary.garageRanges, summary.totalLogs, color = Tokens.PrimaryLight) }
    }

    SectionLabel("Records")
    Panel(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        KeyValueRow("Busiest month", summary.busiestMonthLabel, "${summary.busiestMonthCount} rides")
        KeyValueRow("Top model", summary.topModelLabel, "${summary.topModelCount} rides")
        KeyValueRow("Longest break", "${summary.longestGapDays} days", "between two ride dates", showDivider = false)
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
