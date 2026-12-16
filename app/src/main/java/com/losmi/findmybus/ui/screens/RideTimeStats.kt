package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.data.logWhen
import com.losmi.findmybus.data.logRoute
import com.losmi.findmybus.util.sightingSortKey
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.ui.components.*
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle
import com.losmi.findmybus.util.RidePeriod
import com.losmi.findmybus.util.TravelSummary

@Composable
internal fun RideTimeStats(travel: TravelSummary, collection: List<JournalEntry>, range: String) {
    if (travel.rides == 0) {
        SectionLabel("Time on board")
        Panel { Caption("Mark trips as rides in Logbook. Add boarding and exit times to see weekly, monthly and yearly totals.") }
        return
    }
    val period = travel.periods.last()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AdaptiveChoices { cell ->
            MetricTile("Rides", period.rides.toString(), cell, caption = range)
            MetricTile("Time on board", period.duration, cell, caption = period.coverage)
        }
        AdaptiveChoices { cell ->
            MetricTile("Active days", period.activeDays.toString(), cell)
            MetricTile("Average ride", period.average, cell)
        }
        if (period.rides > 0) {
            SectionLabel("Most frequent")
            Panel {
                KeyValueRow("Line", period.topLine)
                KeyValueRow("Month", period.busiestMonth)
                KeyValueRow("Day of the week", period.busiestWeekday)
                KeyValueRow("Boarding hour", travel.peakHours.ifEmpty { "—" }, showDivider = false)
            }
        }
        Caption("Weeks start Monday. Overnight rides count on their boarding date.")
        if (travel.excludedDates > 0) Caption("Excluded ${travel.excludedDates} with future or invalid dates.")
        SectionLabel("Ride records · $range")
        Panel {
            Text("${period.rides} ${if (period.rides == 1) "ride" else "rides"} · ${period.activeDays} active ${if (period.activeDays == 1) "day" else "days"}",
                color = Tokens.Text, fontWeight = FontWeight.Bold)
            Caption("${period.start} – ${period.end}")
            if (period.rides > 0) {
                Record("Most ridden vehicle", period.mostRidden)
                Record("Most time on one vehicle", period.mostTime)
                Record("Median ride", period.median, period.coverage)
                Record("Longest ride", period.longest, period.longestDetail)
                if (period.timed < period.rides) {
                    Caption("Only rides with both times and a positive duration contribute to time totals.")
                }
                if (period.unconfirmed > 0) {
                    Caption("Earlier exits awaiting confirmation · ${period.unconfirmed}. Confirm overnight trips in the entry editor.")
                }
            } else Caption("Pick another period to see your ride records.")
        }
        if (period.rides > 0) {
            SectionLabel("Rankings")
            Rankings(period, collection)
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun Caption(label: String) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = Tokens.TextMuted)
}

@Composable
private fun Record(label: String, value: String, detail: String = "") {
    HorizontalDividerForRecord()
    Caption(label)
    Text(value, color = Tokens.Text, style = monoStyle(16, FontWeight.Bold))
    if (detail.isNotBlank()) Caption(detail)
}

@Composable
private fun HorizontalDividerForRecord() {
    Spacer(Modifier.height(10.dp))
    Hairline()
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Rankings(period: RidePeriod, collection: List<JournalEntry>) {
    var selectedVehicle by remember(collection) { mutableStateOf<String?>(null) }
    selectedVehicle?.let { id ->
        val history = remember(collection, id) {
            collection.filter { it.vehicleKey == id }.sortedByDescending { it.sightingSortKey }
        }
        var visible by remember(id) { mutableIntStateOf(20) }
        AlertDialog(
            onDismissRequest = { selectedVehicle = null },
            title = { Text(if (id.startsWith("BG · ")) id else "Vehicle #$id") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Caption("All dates in the selected collections")
                    history.take(visible).forEach { entry ->
                        HorizontalDividerForRecord()
                        Text(entry.logRoute.ifEmpty { "No line recorded" }, fontWeight = FontWeight.Bold)
                        Caption(entry.logWhen)
                        val stops = listOfNotNull(entry.boardingStation?.label, entry.exitStation?.label)
                        if (stops.isNotEmpty()) Caption(stops.joinToString(" → "))
                    }
                    if (history.size > visible) TextButton(onClick = { visible += 20 }) { Text("Show more") }
                }
            },
            confirmButton = { TextButton(onClick = { selectedVehicle = null }) { Text("Back to Stats") } }
        )
    }
    var lines by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf(false) }
    var limit by remember(period, lines, time) { mutableIntStateOf(5) }
    val rows = when {
        lines && time -> period.byLineTime
        lines -> period.lines
        time -> period.byBusTime
        else -> period.buses
    }
    Panel {
        PillRow {
            Pill("Vehicles", !lines, { lines = false })
            Pill("Lines", lines, { lines = true })
        }
        Spacer(Modifier.height(8.dp))
        PillRow {
            Pill("Most rides", !time, { time = false })
            Pill("Most time", time, { time = true })
        }
        if (rows.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            Caption("No ${if (time) "timed " else ""}rides with a recorded ${if (lines) "line" else "garage number"}.")
        }
        rows.take(limit).forEach { row ->
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    val caption = (if (row.label.startsWith("BG · ")) "" else if (lines) "Line " else "#") + row.label
                    if (lines) Text(caption, color = Tokens.Text, fontWeight = FontWeight.Bold)
                    else TextButton(onClick = { selectedVehicle = row.label }, contentPadding = PaddingValues(0.dp)) {
                        Text("$caption ›", color = Tokens.PrimaryLight, fontWeight = FontWeight.Bold)
                    }
                    Caption("${row.timed} of ${row.rides} timed")
                }
                Text("${row.rides} ${if (row.rides == 1) "ride" else "rides"}", style = monoStyle(14),
                    color = if (time) Tokens.TextSoft else Tokens.Accent)
                Text(row.duration, style = monoStyle(14), color = if (time) Tokens.Accent else Tokens.TextSoft)
            }
            ProgressTrack(if (time) row.seconds.toFloat() / rows.first().seconds else row.rides.toFloat() / rows.first().rides,
                modifier = Modifier.padding(top = 6.dp))
        }
        Row {
            if (rows.size > limit) TextButton(onClick = { limit += 10 }) { Text("Show more") }
            if (limit > 5) TextButton(onClick = { limit = 5 }) { Text("Show top five") }
        }
    }
}
