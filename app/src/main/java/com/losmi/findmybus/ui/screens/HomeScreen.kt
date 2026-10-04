package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.ui.components.ActivityStrip
import com.losmi.findmybus.ui.components.EmptyState
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.Eyebrow
import com.losmi.findmybus.ui.components.IconSquare
import com.losmi.findmybus.ui.components.MetricTile
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.components.PrimaryButton
import com.losmi.findmybus.ui.components.ScreenHeader
import com.losmi.findmybus.ui.components.SectionLabel
import com.losmi.findmybus.ui.components.Tag
import com.losmi.findmybus.ui.components.TelemetryIcons
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle
import com.losmi.findmybus.util.buildDailyActivity
import com.losmi.findmybus.util.buildHomeStats
import com.losmi.findmybus.util.countNewBuses
import com.losmi.findmybus.util.getBusModelFromGarage

private const val ACTIVITY_DAYS = 30

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    journals: List<Journal>,
    defaultJournalId: String?,
    onAddEntry: () -> Unit,
    onOpenLogbook: () -> Unit,
    onOpenInsights: () -> Unit,
    onCreateJournal: () -> Unit
) {
    val entries = remember(journals) { journals.flatMap { it.entries } }
    val stats = remember(entries) { buildHomeStats(entries) }
    val newBuses = remember(entries) { countNewBuses(entries, ACTIVITY_DAYS) }
    val activity = remember(entries) { buildDailyActivity(entries, ACTIVITY_DAYS) }
    val lastWeek = activity.takeLast(7).sumOf { it.value }
    val recent = remember(entries) { entries.sortedByDescending { it.dateOfSighting }.take(6) }
    val picks = remember(entries) { topPicks(entries) }
    val logAction = if (journals.isEmpty()) onCreateJournal else onAddEntry

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        ScreenHeader(title = "Overview") {
            IconSquare(Icons.Filled.Add, contentDescription = "Log a ride", onClick = logAction, filled = true)
        }
        Spacer(Modifier.height(16.dp))

        if (entries.isEmpty()) {
            EmptyState(
                icon = TelemetryIcons.Bus,
                title = if (journals.isEmpty()) "Start tracking" else "No rides yet",
                subtitle = "Log every bus you ride — garage number, line and date. Stats about your choices build up automatically.",
                action = if (journals.isEmpty()) "Create collection" else "Log first ride",
                onAction = logAction
            )
            return@Column
        }

        Panel(highlighted = true) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Eyebrow("Total rides")
                    Spacer(Modifier.height(6.dp))
                    Text(stats.totalLogs.toString(), color = Color.White, style = monoStyle(44, FontWeight.Bold))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Tag("+$lastWeek / 7d", color = if (lastWeek > 0) Tokens.Accent else Tokens.TextMuted)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${stats.currentStreak}d streak",
                        color = Tokens.TextMuted,
                        style = monoStyle(12, FontWeight.Normal)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            ActivityStrip(activity)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("${ACTIVITY_DAYS}D AGO", color = Tokens.TextMuted, style = monoStyle(10, FontWeight.Normal), modifier = Modifier.weight(1f))
                Text("TODAY", color = Tokens.TextMuted, style = monoStyle(10, FontWeight.Normal))
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile("Buses", stats.uniqueBuses.toString(), Modifier.weight(1f))
            MetricTile("Lines", stats.uniqueLines.toString(), Modifier.weight(1f))
            MetricTile(
                "New · ${ACTIVITY_DAYS}d",
                newBuses.toString(),
                Modifier.weight(1f),
                valueColor = if (newBuses > 0) Tokens.Accent else Color.White
            )
        }

        Spacer(Modifier.height(14.dp))
        PrimaryButton("Log a ride", onClick = logAction, icon = Icons.Filled.Add, modifier = Modifier.fillMaxWidth())

        if (picks.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            SectionLabel("Your picks", action = "Stats", onAction = onOpenInsights)
            Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                picks.forEachIndexed { index, pick ->
                    PickRow(pick, total = entries.size, showDivider = index < picks.lastIndex)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        SectionLabel("Recent rides", action = "All", onAction = onOpenLogbook)
        Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            recent.forEachIndexed { index, entry ->
                RideRow(entry, showDivider = index < recent.lastIndex)
            }
        }

        if (journals.size > 1) {
            Spacer(Modifier.height(10.dp))
            SectionLabel("Collections")
            Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), onClick = onOpenLogbook) {
                journals.sortedByDescending { it.entries.size }.forEachIndexed { index, journal ->
                    CollectionRow(journal, isDefault = journal.id == defaultJournalId, total = entries.size, showDivider = index < journals.lastIndex)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private data class Pick(val label: String, val value: String, val count: Int)

private fun topPicks(entries: List<JournalEntry>): List<Pick> {
    fun top(selector: (JournalEntry) -> String) = entries.map(selector)
        .filter { it.isNotBlank() }
        .groupingBy { it }
        .eachCount()
        .maxByOrNull { it.value }

    return listOfNotNull(
        top { it.lineNumber }?.let { Pick("Favourite line", it.key, it.value) },
        top { it.busModel.ifBlank { getBusModelFromGarage(it.garageNumber) } }?.let { Pick("Favourite model", it.key, it.value) },
        top { it.garageNumber }?.takeIf { it.value > 1 }?.let { Pick("Most ridden bus", "#${it.key}", it.value) }
    )
}

@Composable
private fun PickRow(pick: Pick, total: Int, showDivider: Boolean) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(pick.label, color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
                Text(
                    pick.value,
                    color = Color.White,
                    style = monoStyle(16),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${pick.count}×", color = Color.White, style = monoStyle(14))
                Text("${pick.count * 100 / total.coerceAtLeast(1)}%", color = Tokens.TextMuted, style = monoStyle(11, FontWeight.Normal))
            }
        }
        if (showDivider) Hairline()
    }
}

@Composable
internal fun RideRow(entry: JournalEntry, showDivider: Boolean, trailing: String = entry.dateOfSighting) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                entry.garageNumber,
                color = Color.White,
                style = monoStyle(16, FontWeight.Bold),
                modifier = Modifier.widthIn(min = 52.dp)
            )
            Spacer(Modifier.width(10.dp))
            if (entry.lineNumber.isNotBlank()) {
                Tag(entry.lineNumber)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                entry.busModel.ifBlank { getBusModelFromGarage(entry.garageNumber) }.ifBlank { entry.lineTitle },
                color = Tokens.TextMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(trailing, color = Tokens.TextSoft, style = monoStyle(12, FontWeight.Normal))
        }
        if (showDivider) Hairline()
    }
}

@Composable
private fun CollectionRow(journal: Journal, isDefault: Boolean, total: Int, showDivider: Boolean) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isDefault) Tokens.Accent else Tokens.Border)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                journal.name,
                color = Tokens.Text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(journal.entries.size.toString(), color = Color.White, style = monoStyle(13))
            Text(
                "  ${journal.entries.size * 100 / total.coerceAtLeast(1)}%",
                color = Tokens.TextMuted,
                style = monoStyle(11, FontWeight.Normal)
            )
        }
        if (showDivider) Hairline()
    }
}
