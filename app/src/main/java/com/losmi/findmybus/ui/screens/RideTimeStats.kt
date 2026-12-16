package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.ui.components.*
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle
import com.losmi.findmybus.util.RidePeriod
import com.losmi.findmybus.util.TravelSummary

@Composable
internal fun RideTimeStats(travel: TravelSummary) {
    if (travel.rides == 0) {
        SectionLabel("Time on board")
        Panel { Caption("Mark trips as rides in Logbook. Add boarding and exit times to see weekly, monthly and yearly totals.") }
        return
    }
    val periods = travel.periods
    var index by remember { mutableIntStateOf(periods.lastIndex) }
    val period = periods[index]

    SectionLabel("Time on board")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        periods.indices.chunked(2).forEach { pair ->
            AdaptiveChoices { cell ->
                pair.forEach { i ->
                    val item = periods[i]
                    val active = index == i
                    Panel(
                        modifier = cell.semantics { selected = active },
                        onClick = { index = i }, highlighted = active, contentPadding = PaddingValues(12.dp)
                    ) {
                        Eyebrow(item.label, color = if (active) Tokens.Eyebrow else Tokens.TextMuted)
                        Text(item.duration, color = if (active) Tokens.Accent else Tokens.Text,
                            style = monoStyle(19, FontWeight.Bold), modifier = Modifier.padding(vertical = 6.dp))
                        Caption(if (item.rides == 0) "No rides" else item.coverage)
                    }
                }
            }
        }
        Caption("Pick a period to see your ride records. Weeks start Monday. Overnight rides count on their boarding date.")
        if (travel.excludedDates > 0) Caption("Excluded ${travel.excludedDates} with future or invalid dates.")
        SectionLabel("Ride records · ${period.label}")
        Panel {
            Text("${period.rides} ${if (period.rides == 1) "ride" else "rides"} · ${period.activeDays} active ${if (period.activeDays == 1) "day" else "days"}",
                color = Tokens.Text, fontWeight = FontWeight.Bold)
            Caption("${period.start} – ${period.end}")
            if (period.rides > 0) {
                Record("Most ridden vehicle", period.mostRidden)
                Record("Most time on one vehicle", period.mostTime)
                Record("Average ride", period.average, period.coverage)
                Record("Longest ride", period.longest, period.longestDetail)
                if (period.timed < period.rides) {
                    Caption("Only rides with both times and a positive duration contribute to time totals.")
                }
                if (period.unconfirmed > 0) {
                    Caption("Earlier exits awaiting confirmation · ${period.unconfirmed}. Confirm overnight trips in the entry editor.")
                }
            } else Caption("Pick another period to see your ride records.")
        }
        if (period.rides > 0) Rankings(period)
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
private fun Rankings(period: RidePeriod) {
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
                    Text((if (lines) "Line " else if (row.label.startsWith("BG · ")) "" else "#") + row.label, color = Tokens.Text, fontWeight = FontWeight.Bold)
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
