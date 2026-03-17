package com.losmi.findmybus.ui.screens

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.DataCache
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.StatData
import com.losmi.findmybus.ui.components.BarChart
import com.losmi.findmybus.ui.components.HorizontalBarChart
import com.losmi.findmybus.ui.components.PieChart
import com.losmi.findmybus.ui.components.StatCard
import com.losmi.findmybus.util.getAllBusesInfo
import com.losmi.findmybus.util.getBusModelFromGarage
import com.losmi.findmybus.util.getGarageRange
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun StatisticsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))

    var selectedTab by remember { mutableStateOf(0) }
    var journals by remember { mutableStateOf(repo.loadJournals()) }
    var selectedJournalIndex by remember { mutableStateOf(if (journals.isNotEmpty()) -1 else null) }
    val scrollState = rememberScrollState()

    val chartColors = listOf(
        Color(0xFF4169E1), Color(0xFF2ECC71), Color(0xFFE74C3C), Color(0xFFF39C12),
        Color(0xFF9B59B6), Color(0xFF1ABC9C), Color(0xFFE91E63), Color(0xFF00BCD4),
        Color(0xFFFF5722), Color(0xFF8BC34A), Color(0xFF673AB7), Color(0xFFFFEB3B)
    )

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.padding(24.dp).fillMaxSize().verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Statistics", color = Color.White, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontFamily = segoe))
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF1A1A2E), RoundedCornerShape(12.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                listOf("Journal Stats", "Live API Stats").forEachIndexed { index, title ->
                    Surface(
                        modifier = Modifier.weight(1f).clickable { selectedTab = index },
                        color = if (selectedTab == index) Color(0xFF4169E1) else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            title, color = Color.White, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal),
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            when (selectedTab) {
                0 -> JournalStatsContent(journals = journals, selectedJournalIndex = selectedJournalIndex, onJournalSelected = { selectedJournalIndex = it }, chartColors = chartColors)
                1 -> LiveApiStatsContent(chartColors = chartColors)
            }
        }
    }
}

@Composable
fun JournalStatsContent(
    journals: List<Journal>,
    selectedJournalIndex: Int?,
    onJournalSelected: (Int?) -> Unit,
    chartColors: List<Color>
) {
    var showTop5Lines by remember { mutableStateOf(true) }

    if (journals.isEmpty()) {
        Text("No journals available", color = Color.Gray, style = MaterialTheme.typography.bodyLarge)
        return
    }

    var journalDropdownExpanded by remember { mutableStateOf(false) }
    val currentSelectionName = when (selectedJournalIndex) {
        -1 -> "All Journals"
        null -> "Select a journal"
        else -> if (selectedJournalIndex < journals.size) journals[selectedJournalIndex].name else "Select a journal"
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.fillMaxWidth().height(44.dp).clickable { journalDropdownExpanded = !journalDropdownExpanded },
            color = Color(0xFF0F0F1A), shape = RoundedCornerShape(8.dp), tonalElevation = 2.dp
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                Text(currentSelectionName, color = Color.White, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.align(Alignment.CenterStart))
                Icon(Icons.Filled.ArrowDropDown, null, tint = Color.White, modifier = Modifier.align(Alignment.CenterEnd))
            }
        }
        DropdownMenu(expanded = journalDropdownExpanded, onDismissRequest = { journalDropdownExpanded = false }, modifier = Modifier.background(Color(0xFF0F0F1A))) {
            DropdownMenuItem(
                text = { Text("All Journals", color = Color.White, fontWeight = if (selectedJournalIndex == -1) FontWeight.Bold else FontWeight.Normal) },
                onClick = { onJournalSelected(-1); journalDropdownExpanded = false }
            )
            journals.forEachIndexed { index, journal ->
                DropdownMenuItem(text = { Text(journal.name, color = Color.White) }, onClick = { onJournalSelected(index); journalDropdownExpanded = false })
            }
        }
    }

    Spacer(modifier = Modifier.height(24.dp))

    val entries = when (selectedJournalIndex) {
        -1 -> journals.flatMap { it.entries }
        null -> emptyList()
        else -> if (selectedJournalIndex < journals.size) journals[selectedJournalIndex].entries else emptyList()
    }

    if (entries.isEmpty()) {
        Text(if (selectedJournalIndex == -1) "No entries in any journal" else "No entries in this journal", color = Color.Gray)
        return
    }

    val totalBuses = entries.size
    val uniqueBuses = entries.map { it.garageNumber }.distinct().size
    val doubleBuses = entries.count { it.busSize.equals("Double", ignoreCase = true) }
    val singleBuses = entries.count { it.busSize.equals("Single", ignoreCase = true) }

    val modelCounts = entries.groupBy { getBusModelFromGarage(it.garageNumber) }.mapValues { it.value.size }.toList().sortedByDescending { it.second }
    val rangeCounts = entries.groupBy { getGarageRange(it.garageNumber) }.mapValues { it.value.size }.toList()
        .sortedBy { when (it.first) { "7xx" -> 1; "8xx" -> 2; "9xx" -> 3; "10xx" -> 4; "11xx" -> 5; else -> 6 } }
    val lineCounts = entries.filter { it.lineNumber.isNotBlank() }.groupBy { it.lineNumber }.mapValues { it.value.size }.toList().sortedByDescending { it.second }
    val monthlyCounts = entries.mapNotNull { entry ->
        try { val parts = entry.dateOfSighting.split("-"); if (parts.size >= 2) "${parts[0]}-${parts[1]}" else null } catch (_: Exception) { null }
    }.groupBy { it }.mapValues { it.value.size }.toList().sortedBy { it.first }

    val dayOfWeekCounts = entries.mapNotNull { entry ->
        try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val date = sdf.parse(entry.dateOfSighting)
            if (date != null) { val cal = Calendar.getInstance(); cal.time = date; cal.get(Calendar.DAY_OF_WEEK) } else null
        } catch (_: Exception) { null }
    }.groupBy { it }.mapValues { it.value.size }

    val dayNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    val orderedDays = (2..8).map { dayNum ->
        val actual = if (dayNum == 8) 1 else dayNum
        StatData(dayNames[actual - 1], dayOfWeekCounts[actual] ?: 0, chartColors[(actual - 1) % chartColors.size])
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("Unique Buses", uniqueBuses.toString(), Modifier.weight(1f))
        StatCard("Total Logged", totalBuses.toString(), Modifier.weight(1f))
    }

    Spacer(modifier = Modifier.height(24.dp))

    val sizeData = listOf(
        StatData("Single", singleBuses, Color(0xFF4169E1)),
        StatData("Double", doubleBuses, Color(0xFF2ECC71)),
        StatData("Unknown", totalBuses - singleBuses - doubleBuses, Color.Gray)
    ).filter { it.value > 0 }
    PieChart(data = sizeData, title = "Bus Size Distribution")

    Spacer(modifier = Modifier.height(24.dp))

    if (lineCounts.isNotEmpty()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Buses by Line Number", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Row(modifier = Modifier.background(Color(0xFF1A1A2E), RoundedCornerShape(8.dp)).padding(2.dp)) {
                Surface(modifier = Modifier.clickable { showTop5Lines = true }, color = if (showTop5Lines) Color(0xFF4169E1) else Color.Transparent, shape = RoundedCornerShape(6.dp)) {
                    Text("Top 5", color = Color.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
                Surface(modifier = Modifier.clickable { showTop5Lines = false }, color = if (!showTop5Lines) Color(0xFF4169E1) else Color.Transparent, shape = RoundedCornerShape(6.dp)) {
                    Text("All", color = Color.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        val displayed = if (showTop5Lines) lineCounts.take(5) else lineCounts
        HorizontalBarChart(data = displayed.mapIndexed { i, (line, count) -> StatData(line, count, chartColors[i % chartColors.size]) })
        Spacer(modifier = Modifier.height(24.dp))
    }

    HorizontalBarChart(data = modelCounts.mapIndexed { i, (m, c) -> StatData(m, c, chartColors[i % chartColors.size]) }, title = "Buses by Model")
    Spacer(modifier = Modifier.height(24.dp))
    BarChart(data = rangeCounts.mapIndexed { i, (r, c) -> StatData(r, c, chartColors[i % chartColors.size]) }, title = "Buses by Number Range")
    Spacer(modifier = Modifier.height(24.dp))
    BarChart(data = orderedDays, title = "Buses by Day of Week")
    Spacer(modifier = Modifier.height(24.dp))

    if (monthlyCounts.isNotEmpty()) {
        HorizontalBarChart(data = monthlyCounts.mapIndexed { i, (m, c) -> StatData(m.takeLast(5), c, chartColors[i % chartColors.size]) }, title = "Buses by Month")
    }
    Spacer(modifier = Modifier.height(32.dp))
}

@Composable
fun LiveApiStatsContent(chartColors: List<Color>) {
    val announcementsJson = DataCache.announcementsJson

    if (announcementsJson.isNullOrBlank()) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No API data loaded", color = Color.Gray, style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Go to Search or All tab and fetch data first", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    val allBuses = remember(announcementsJson) { getAllBusesInfo(announcementsJson) }
    val totalBuses = allBuses.size

    if (totalBuses == 0) {
        Text("No buses found in API data", color = Color.Gray, style = MaterialTheme.typography.bodyLarge)
        return
    }

    StatCard("Total Buses Online", totalBuses.toString(), Modifier.fillMaxWidth())
    Spacer(modifier = Modifier.height(24.dp))

    val lineCounts = allBuses.filter { it.actualLineNumber.isNotBlank() }.groupBy { it.actualLineNumber }.mapValues { it.value.size }.toList().sortedByDescending { it.second }
    if (lineCounts.isNotEmpty()) {
        PieChart(data = lineCounts.mapIndexed { i, (l, c) -> StatData(l, c, chartColors[i % chartColors.size]) }, title = "Buses by Line Number")
        Spacer(modifier = Modifier.height(24.dp))
    }

    val rangeCounts = allBuses.groupBy { getGarageRange(it.garageNo) }.mapValues { it.value.size }.toList()
        .sortedBy { when (it.first) { "7xx" -> 1; "8xx" -> 2; "9xx" -> 3; "10xx" -> 4; "11xx" -> 5; else -> 6 } }
        .filter { it.first != "Other" || it.second > 0 }
    if (rangeCounts.isNotEmpty()) {
        BarChart(data = rangeCounts.mapIndexed { i, (r, c) -> StatData(r, c, chartColors[i % chartColors.size]) }, title = "Buses by Garage Number Range")
    }
    Spacer(modifier = Modifier.height(32.dp))
}

