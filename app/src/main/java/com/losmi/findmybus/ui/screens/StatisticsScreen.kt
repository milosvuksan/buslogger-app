package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.InsightPoint
import com.losmi.findmybus.model.InsightsSummary
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.StatData
import com.losmi.findmybus.ui.components.BarChart
import com.losmi.findmybus.ui.components.HorizontalBarChart
import com.losmi.findmybus.ui.components.PieChart
import com.losmi.findmybus.ui.components.StatCard
import com.losmi.findmybus.util.buildInsightsSummary

private val InsightBg = Color(0xFF08111F)
private val InsightPanel = Color(0xFF11243A)
private val InsightAccent = Color(0xFFFF8A3D)
private val InsightTextDim = Color(0xFFA7B6C9)
private val InsightChartColors = listOf(
    Color(0xFFFF8A3D), Color(0xFF5ED6A7), Color(0xFF78B4FF), Color(0xFFE3C46C),
    Color(0xFFEE7D8A), Color(0xFF9F86FF), Color(0xFF32C5D2), Color(0xFFFFB067)
)

@Composable
fun StatisticsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    val journals = remember { repo.loadJournals() }
    val segoe = FontFamily.SansSerif
    val scrollState = rememberScrollState()

    var selectedJournalIndex by remember { mutableStateOf(if (journals.isNotEmpty()) -1 else null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(InsightBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(20.dp)
        ) {
            Text(
                text = "Insights",
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Black, fontFamily = segoe)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Fleet patterns, route concentration, and logging cadence from your saved journals.",
                color = InsightTextDim,
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(18.dp))

            InsightJournalPicker(
                journals = journals,
                selectedJournalIndex = selectedJournalIndex,
                onJournalSelected = { selectedJournalIndex = it }
            )

            Spacer(modifier = Modifier.height(18.dp))

            JournalInsightsContent(
                journals = journals,
                selectedJournalIndex = selectedJournalIndex
            )
        }
    }
}

@Composable
private fun InsightJournalPicker(
    journals: List<Journal>,
    selectedJournalIndex: Int?,
    onJournalSelected: (Int?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val currentSelectionName = when (selectedJournalIndex) {
        -1 -> "All journals"
        null -> "Select journal"
        else -> journals.getOrNull(selectedJournalIndex)?.name ?: "Select journal"
    }

    Surface(
        color = InsightPanel,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Scope", color = InsightTextDim, style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = Color(0xFF17304B),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(currentSelectionName, color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = Color.White)
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text("All journals") }, onClick = { onJournalSelected(-1); expanded = false })
                journals.forEachIndexed { index, journal ->
                    DropdownMenuItem(text = { Text(journal.name) }, onClick = { onJournalSelected(index); expanded = false })
                }
            }
        }
    }
}

@Composable
private fun JournalInsightsContent(
    journals: List<Journal>,
    selectedJournalIndex: Int?
) {
    if (journals.isEmpty()) {
        EmptyInsights("No journals available", "Create a journal and log a few sightings to unlock logger statistics.")
        return
    }

    val entries = when (selectedJournalIndex) {
        -1 -> journals.flatMap { it.entries }
        null -> emptyList()
        else -> journals.getOrNull(selectedJournalIndex)?.entries.orEmpty()
    }

    if (entries.isEmpty()) {
        EmptyInsights("No sightings in this scope", "Add entries to see trends for routes, models, months, and repeat sightings.")
        return
    }

    val summary = remember(entries) { buildInsightsSummary(entries) }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("Unique buses", summary.uniqueBuses.toString(), Modifier.weight(1f))
        StatCard("Total logs", summary.totalLogs.toString(), Modifier.weight(1f))
    }
    Spacer(modifier = Modifier.height(12.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("Current streak", summary.currentStreak.toString(), Modifier.weight(1f))
        StatCard("Repeat rate", "${summary.repeatRatePercent}%", Modifier.weight(1f))
    }

    Spacer(modifier = Modifier.height(20.dp))

    Surface(color = InsightPanel, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Highlights", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black))
            InsightLine("Top route", summary.topLineLabel, "${summary.topLineCount} sightings")
            InsightLine("Top model", summary.topModelLabel, "${summary.topModelCount} sightings")
            InsightLine("Busiest month", summary.busiestMonthLabel, "${summary.busiestMonthCount} sightings")
            InsightLine("Longest break", "${summary.longestGapDays} days", "Largest gap between logged dates")
        }
    }

    Spacer(modifier = Modifier.height(20.dp))

    val sizeData = listOf(
        StatData("Single", summary.singleBuses, InsightChartColors[0]),
        StatData("Double", summary.doubleBuses, InsightChartColors[1]),
        StatData("Unknown", (summary.totalLogs - summary.singleBuses - summary.doubleBuses).coerceAtLeast(0), InsightChartColors[2])
    ).filter { it.value > 0 }
    PieChart(data = sizeData, title = "Bus size mix")

    Spacer(modifier = Modifier.height(20.dp))

    if (summary.topLines.isNotEmpty()) {
        HorizontalBarChart(
            data = chartData(summary.topLines),
            title = "Most logged routes"
        )
        Spacer(modifier = Modifier.height(20.dp))
    }

    if (summary.topModels.isNotEmpty()) {
        HorizontalBarChart(
            data = chartData(summary.topModels),
            title = "Most logged models"
        )
        Spacer(modifier = Modifier.height(20.dp))
    }

    if (summary.garageRanges.isNotEmpty()) {
        BarChart(
            data = chartData(summary.garageRanges),
            title = "Garage number ranges"
        )
        Spacer(modifier = Modifier.height(20.dp))
    }

    if (summary.weekdayActivity.any { it.value > 0 }) {
        BarChart(data = chartData(summary.weekdayActivity), title = "Activity by weekday")
        Spacer(modifier = Modifier.height(20.dp))
    }

    if (summary.monthlyActivity.isNotEmpty()) {
        HorizontalBarChart(
            data = chartData(summary.monthlyActivity),
            title = "Monthly cadence"
        )
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun EmptyInsights(title: String, subtitle: String) {
    Surface(color = InsightPanel, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black), textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(8.dp))
            Text(subtitle, color = InsightTextDim, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun InsightLine(label: String, value: String, note: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = InsightTextDim, style = MaterialTheme.typography.bodyMedium)
            Text(note, color = Color.White, style = MaterialTheme.typography.bodySmall)
        }
        Text(value, color = InsightAccent, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black))
    }
}

private fun chartData(points: List<InsightPoint>): List<StatData> =
    points.mapIndexed { index, point -> StatData(point.label, point.value, InsightChartColors[index % InsightChartColors.size]) }
