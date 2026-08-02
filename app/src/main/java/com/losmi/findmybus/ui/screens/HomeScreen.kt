package com.losmi.findmybus.ui.screens

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.util.getBusModelFromGarage
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

private val LoggerPanel = Color(0xFF11243A)
private val LoggerPanelSoft = Color(0xFF17304B)
private val LoggerAccent = Color(0xFFFF8A3D)
private val LoggerAccentSoft = Color(0xFFFFB067)
private val LoggerMint = Color(0xFF5ED6A7)
private val LoggerTextDim = Color(0xFFA7B6C9)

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
    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))
    val scrollState = rememberScrollState()
    val entries = remember(journals) { journals.flatMap { it.entries } }
    val sortedEntries = remember(entries) { entries.sortedByDescending { parseDate(it.dateOfSighting) ?: LocalDate.MIN } }
    val stats = remember(entries) { buildHomeStats(entries) }
    val defaultJournalName = journals.firstOrNull { it.id == defaultJournalId }?.name ?: journals.firstOrNull()?.name
    val topLines = remember(entries) {
        entries.filter { it.lineNumber.isNotBlank() }
            .groupingBy { it.lineNumber }
            .eachCount()
            .toList()
            .sortedByDescending { it.second }
            .take(4)
    }
    val latestEntries = sortedEntries.take(5)
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF06101D), Color(0xFF091828), Color(0xFF0C1B2B))
                )
            )
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Text(
            text = "Bus Logger",
            color = Color.White,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontWeight = FontWeight.Black,
                fontFamily = segoe
            )
        )
        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = if (journals.isEmpty()) onCreateJournal else onAddEntry,
                colors = ButtonDefaults.buttonColors(containerColor = LoggerAccent),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = Color(0xFF24160C))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (journals.isEmpty()) "Create Journal" else "Log Sighting", color = Color(0xFF24160C), fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onOpenInsights,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("View Insights", color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Surface(
            color = LoggerPanel.copy(alpha = 0.92f),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Overview", color = LoggerTextDim, style = MaterialTheme.typography.labelLarge)
                Text(
                    text = "${stats.currentStreak} day streak",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black)
                )
                Text(
                    text = "Coverage sits at ${stats.coveragePercent}% with ${stats.uniqueBuses} unique buses logged and ${stats.repeatRatePercent}% repeat activity.",
                    color = LoggerTextDim,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        SectionHeader("Snapshot", actionLabel = if (entries.isNotEmpty()) "Insights" else null, onAction = onOpenInsights)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HomeStatTile("Total logs", stats.totalLogs.toString(), "Across all journals", LoggerAccent, Modifier.weight(1f))
            HomeStatTile("Unique buses", stats.uniqueBuses.toString(), "Distinct garage numbers", LoggerMint, Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HomeStatTile("Fleet coverage", "${stats.coveragePercent}%", "Estimated archive progress", Color(0xFF78B4FF), Modifier.weight(1f))
            HomeStatTile("Top month", stats.busiestMonthLabel, "${stats.busiestMonthCount} sightings", Color(0xFFE3C46C), Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(20.dp))

        SectionHeader("Momentum", actionLabel = if (entries.isNotEmpty()) "Logbook" else null, onAction = onOpenLogbook)
        Spacer(modifier = Modifier.height(10.dp))
        Surface(color = LoggerPanel, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                MomentumRow("Current streak", "${stats.currentStreak} day${if (stats.currentStreak == 1) "" else "s"}", "Keep logging on consecutive dates")
                MomentumRow("Repeat rate", "${stats.repeatRatePercent}%", "How often sightings revisit a logged bus")
                MomentumRow("Line coverage", "${stats.uniqueLines}", "Distinct routes documented")
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        SectionHeader("Route Focus", actionLabel = if (topLines.isNotEmpty()) "Insights" else null, onAction = onOpenInsights)
        Spacer(modifier = Modifier.height(10.dp))
        if (topLines.isEmpty()) {
            EmptyPanel("No route data yet", "Add line numbers when logging sightings to unlock route trends.")
        } else {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                topLines.forEach { (line, count) ->
                    Surface(color = LoggerPanelSoft, shape = RoundedCornerShape(22.dp)) {
                        Column(modifier = Modifier.padding(16.dp).width(132.dp)) {
                            Text(line, color = Color.White, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black))
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("$count logs", color = LoggerAccentSoft, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold))
                            Text("Most-seen route", color = LoggerTextDim, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        SectionHeader("Recent Sightings", actionLabel = "Open Logbook", onAction = onOpenLogbook)
        Spacer(modifier = Modifier.height(10.dp))
        if (latestEntries.isEmpty()) {
            EmptyPanel("Nothing logged yet", "Create a journal and start saving bus sightings manually.")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                latestEntries.forEach { entry ->
                    RecentEntryCard(entry = entry)
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        SectionHeader("Journal Stack")
        Spacer(modifier = Modifier.height(10.dp))
        if (journals.isEmpty()) {
            EmptyPanel("No journals", "Create your first journal to separate school lines, depots, or special finds.")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                journals.sortedByDescending { it.entries.size }.forEach { journal ->
                    JournalSnapshotCard(journal = journal, isDefault = journal.id == defaultJournalId, onClick = onOpenLogbook)
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun HomeStatTile(title: String, value: String, subtitle: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(color = LoggerPanel, shape = RoundedCornerShape(22.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(value, color = accent, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black))
            Spacer(modifier = Modifier.height(4.dp))
            Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Text(subtitle, color = LoggerTextDim, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionHeader(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold))
        if (actionLabel != null && onAction != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onAction() }) {
                Text(actionLabel, color = LoggerAccentSoft, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = LoggerAccentSoft)
            }
        }
    }
}

@Composable
private fun MomentumRow(title: String, value: String, subtitle: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Text(subtitle, color = LoggerTextDim, style = MaterialTheme.typography.bodySmall)
        }
        Text(value, color = LoggerAccentSoft, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black))
    }
}

@Composable
private fun EmptyPanel(title: String, subtitle: String) {
    Surface(color = LoggerPanel, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(modifier = Modifier.height(6.dp))
            Text(subtitle, color = LoggerTextDim, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun RecentEntryCard(entry: JournalEntry) {
    Surface(color = LoggerPanel, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.garageNumber,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = listOf(entry.lineNumber, entry.lineTitle).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "Manual entry" },
                    color = LoggerAccentSoft,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = listOf(entry.busModel.ifBlank { getBusModelFromGarage(entry.garageNumber) }, entry.busSize, entry.dateOfSighting)
                        .filter { it.isNotBlank() }
                        .joinToString("  ·  "),
                    color = LoggerTextDim,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JournalSnapshotCard(journal: Journal, isDefault: Boolean, onClick: () -> Unit) {
    val lines = remember(journal.entries) {
        journal.entries.mapNotNull { it.lineNumber.takeIf(String::isNotBlank) }.distinct().take(4)
    }

    Surface(
        color = LoggerPanel,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(journal.name, color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text("${journal.entries.size} logs", color = LoggerTextDim, style = MaterialTheme.typography.bodySmall)
                }
                if (isDefault) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(LoggerAccent.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("Default", color = LoggerAccentSoft, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }
            if (lines.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    lines.forEach { line ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(LoggerPanelSoft)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(line, color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

private data class HomeStats(
    val totalLogs: Int,
    val uniqueBuses: Int,
    val uniqueLines: Int,
    val currentStreak: Int,
    val repeatRatePercent: Int,
    val coveragePercent: Int,
    val busiestMonthLabel: String,
    val busiestMonthCount: Int
)

private fun buildHomeStats(entries: List<JournalEntry>): HomeStats {
    val totalLogs = entries.size
    val uniqueBuses = entries.map { it.garageNumber }.filter { it.isNotBlank() }.distinct().size
    val uniqueLines = entries.map { it.lineNumber }.filter { it.isNotBlank() }.distinct().size
    val currentStreak = calculateCurrentStreak(entries)
    val repeatRatePercent = if (totalLogs == 0) 0 else (((totalLogs - uniqueBuses).coerceAtLeast(0)).toFloat() / totalLogs * 100).toInt()
    val coveragePercent = ((uniqueBuses / 450f) * 100).toInt().coerceIn(0, 100)
    val monthCounts = entries.mapNotNull { parseDate(it.dateOfSighting) }
        .groupingBy { "${it.year}-${it.monthValue.toString().padStart(2, '0')}" }
        .eachCount()
        .toList()
        .sortedByDescending { it.second }
    val busiestMonth = monthCounts.firstOrNull()

    return HomeStats(
        totalLogs = totalLogs,
        uniqueBuses = uniqueBuses,
        uniqueLines = uniqueLines,
        currentStreak = currentStreak,
        repeatRatePercent = repeatRatePercent,
        coveragePercent = coveragePercent,
        busiestMonthLabel = busiestMonth?.first ?: "No data",
        busiestMonthCount = busiestMonth?.second ?: 0
    )
}

private fun calculateCurrentStreak(entries: List<JournalEntry>): Int {
    val dates = entries.mapNotNull { parseDate(it.dateOfSighting) }.distinct().sortedDescending()
    if (dates.isEmpty()) return 0

    var streak = 1
    for (i in 0 until dates.lastIndex) {
        val current = dates[i]
        val next = dates[i + 1]
        if (ChronoUnit.DAYS.between(next, current) == 1L) {
            streak++
        } else {
            break
        }
    }
    return streak
}

private fun parseDate(raw: String): LocalDate? {
    return try {
        if (raw.isBlank()) null else LocalDate.parse(raw)
    } catch (_: DateTimeParseException) {
        null
    }
}
