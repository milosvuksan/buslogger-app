package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.util.sightingSortKey
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp
import com.losmi.findmybus.model.InsightPoint
import com.losmi.findmybus.ui.components.ColumnChart
import com.losmi.findmybus.util.TravelInsights
import com.losmi.findmybus.util.dayOfWeekShortName
import com.losmi.findmybus.util.parseIsoDateOrNull
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.ui.components.ActivityStrip
import com.losmi.findmybus.ui.components.EmptyState
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.components.ScreenHeader
import com.losmi.findmybus.ui.components.SectionLabel
import com.losmi.findmybus.ui.components.TelemetryIcons
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle
import com.losmi.findmybus.util.buildDailyActivity
import com.losmi.findmybus.util.buildHomeStats
import com.losmi.findmybus.util.countNewBuses
import com.losmi.findmybus.data.*

private const val ACTIVITY_DAYS = 30

@Composable
internal fun HomeScreen(
    modifier: Modifier = Modifier,
    journals: List<Journal>,
    defaultJournalId: String?,
    onSave: (List<Journal>) -> Boolean,
    onAddEntry: () -> Unit,
    onOpenLogbook: () -> Unit,
    onOpenInsights: (Boolean) -> Unit,
    onRepeat: (Commute) -> Unit,
    onCreateJournal: () -> Unit
) {
    val filter = LocalFilter.current
    val visible = remember(journals, filter) { filter.display(journals) }
    val entries = remember(visible) { visible.flatMap { it.entries } }
    val stats = remember(entries) { buildHomeStats(entries) }
    val newBuses = remember(entries) { countNewBuses(entries, ACTIVITY_DAYS) }
    val activity = remember(entries) { buildDailyActivity(entries, ACTIVITY_DAYS) }
    val lastWeek = activity.takeLast(7).sumOf { it.value }
    val recent = remember(entries) { entries.sortedByDescending { it.sightingSortKey }.take(6) }
    val picks = remember(entries) { topPicks(entries) }
    val commutes = remember(visible) { repeatCommutes(visible) }
    var choosing by remember { mutableStateOf(false) }
    val open = remember(journals) { openLogTargets(journals) }
    var closing by remember { mutableStateOf<EntryEditTarget?>(null) }
    val logAction = if (visible.isEmpty()) onCreateJournal else onAddEntry
    var edit by remember { mutableStateOf<EntryEditTarget?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        ScreenHeader(title = "Overview")
        NetworkBar()
        Spacer(Modifier.height(16.dp))

        if (open.isNotEmpty()) {
            OpenRidePanel(open, onEdit = { edit = it }, onClose = { closing = it })
            Spacer(Modifier.height(12.dp))
        }

        if (entries.isEmpty()) {
            EmptyState(
                icon = TelemetryIcons.Bus,
                title = if (visible.isEmpty()) "Start tracking" else "No entries yet",
                subtitle = "Log a ride or sighting in your selected city.",
                action = if (visible.isEmpty()) "Create collection" else "Log first entry",
                onAction = logAction
            )
            return@Column
        }

        if (commutes.isNotEmpty()) {
            Panel(onClick = { choosing = true }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(TelemetryIcons.Sync, null, tint = Tokens.PrimaryLight, modifier = Modifier.size(20.dp))
                    Text("Repeat commute", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    commutes.take(3).map { it.prefill.line }.filter { it.length <= 4 }.forEach { LineBadge(it) }
                    Text("›", color = Tokens.TextSoft, fontSize = 24.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            SectionLabel("Recent entries", action = "View all", onAction = onOpenLogbook)
            Hairline()
            recent.forEachIndexed { index, entry ->
                RideRow(entry, showDivider = index < recent.lastIndex) {
                    journals.firstOrNull { entry in it.entries }?.let { edit = EntryEditTarget(it.id, entry) }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        val rideActivity = remember(entries) { buildDailyActivity(entries.filter { it.entryKind == "ride" }, 7) }
        val week = remember(visible, rideActivity) {
            val dates = rideActivity.map { it.label }.toSet()
            TravelInsights.summarize(visible.map { journal ->
                journal.copy(entries = journal.entries.filter { it.dateOfSighting in dates })
            }, null).periods.first { it.label == "All time" }
        }
        Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            SectionLabel("Last 7 days", action = "Stats") { onOpenInsights(true) }
            AdaptiveChoices { item ->
                Column(item) {
                    Text(week.rides.toString(), style = monoStyle(25))
                    Text("Rides", color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
                }
                Column(item) {
                    Text(week.duration, style = monoStyle(25))
                    Text("On board", color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(16.dp))
            ColumnChart(rideActivity.map {
                InsightPoint(parseIsoDateOrNull(it.label)?.let(::dayOfWeekShortName).orEmpty(), it.value)
            }, height = 72.dp)
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(12.dp))
        Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            SectionLabel("Your logbook", action = "Stats") { onOpenInsights(false) }
            Text(listOf(countLabel(stats.totalLogs, "entry", "entries"),
                countLabel(stats.uniqueBuses, "vehicle"), countLabel(stats.uniqueLines, "line")).joinToString(" · "),
                style = MaterialTheme.typography.titleMedium)
            Text("+${countLabel(lastWeek, "entry", "entries")} in 7 days · ${stats.currentStreak}-day streak", color = Tokens.TextSoft,
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(16.dp))
            ActivityStrip(activity)
            Text("${countLabel(newBuses, "new vehicle")} in the last $ACTIVITY_DAYS days", color = Tokens.TextMuted,
                modifier = Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.bodySmall)
            picks.forEachIndexed { index, pick ->
                PickRow(pick, total = entries.size, showDivider = index < picks.lastIndex)
            }
        }

        if (visible.size > 1) {
            Spacer(Modifier.height(10.dp))
            SectionLabel("Collections")
            Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), onClick = onOpenLogbook) {
                visible.sortedByDescending { it.entries.size }.forEachIndexed { index, journal ->
                    CollectionRow(journal, isDefault = journal.id == defaultJournalId, total = entries.size, showDivider = index < visible.lastIndex)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    if (choosing && commutes.isNotEmpty()) {
        val options = commutes.map { commute ->
            val route = commute.prefill
            Choice("${route.line} · ${route.station?.nameSnapshot}",
                listOf(cityName(route.networkId), route.title, countLabel(commute.count, "ride")).filter(String::isNotBlank).joinToString(" · "))
        }
        ChoiceDialog("Repeat commute", options, -1, { choosing = false }) {
            choosing = false
            onRepeat(commutes[it])
        }
    }
    closing?.let { target ->
        EditEntryDialog(target, journals, onSave, onDismiss = { closing = null }, closing = true)
    }
    edit?.let { target ->
        EditEntryDialog(target, journals, onSave, onDismiss = { edit = null })
    }
}

internal fun countLabel(count: Int, singular: String, plural: String = "${singular}s"): String =
    "$count ${if (count == 1) singular else plural}"

private data class Pick(val label: String, val value: String, val count: Int)

private fun topPicks(entries: List<JournalEntry>): List<Pick> {
    fun top(selector: (JournalEntry) -> String) = entries.map(selector)
        .filter { it.isNotBlank() }
        .groupingBy { it }
        .eachCount()
        .maxByOrNull { it.value }

    return listOfNotNull(
        top { it.lineKey }?.let { Pick("Favourite line", it.key, it.value) },
        top { it.displayModel }?.let { Pick("Favourite model", it.key, it.value) },
        top { it.vehicleKey }?.takeIf { it.value > 1 }?.let { Pick("Most logged vehicle", it.key, it.value) }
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
                    color = Tokens.Text,
                    style = monoStyle(16),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${pick.count}×", color = Tokens.Text, style = monoStyle(14))
                Text("${pick.count * 100 / total.coerceAtLeast(1)}%", color = Tokens.TextMuted, style = monoStyle(11, FontWeight.Normal))
            }
        }
        if (showDivider) Hairline()
    }
}

@Composable
private fun RideRow(entry: JournalEntry, showDivider: Boolean, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Edit entry", onClick = onEdit)
        .padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LineBadge(entry.lineNumber)
        Column(Modifier.weight(1f)) {
            Text(entry.journeyName(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(entry.logKind, entry.garageNumber.takeIf { it.isNotBlank() }?.let { "#$it" }.orEmpty(),
                cityName(entry.networkId), entry.dateOfSighting).filter(String::isNotBlank).joinToString(" · "),
                color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(max = 110.dp)) {
            Text(entry.logTime, style = MaterialTheme.typography.labelMedium)
            if (entry.entryKind == "ride" && entry.exitTime.isNotBlank()) {
                Text(TravelInsights.durationLabel(entry.timeOfSighting, entry.exitTime, entry.exitNextDay),
                    color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (showDivider) Hairline()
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
                modifier = Modifier.weight(1f)
            )
            Text(journal.entries.size.toString(), color = Tokens.Text, style = monoStyle(13))
            Text(
                "  ${journal.entries.size * 100 / total.coerceAtLeast(1)}%",
                color = Tokens.TextMuted,
                style = monoStyle(11, FontWeight.Normal)
            )
        }
        if (showDivider) Hairline()
    }
}
