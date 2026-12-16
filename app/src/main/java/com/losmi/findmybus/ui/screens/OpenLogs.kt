package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.cityName
import com.losmi.findmybus.data.logHeading
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.util.*

internal fun canKeepOpen(
    kind: String, date: String?, boarding: String?, end: String?, exit: RideStationSelection?,
    startDate: String, original: JournalEntry?
) = kind == "ride" && !boarding.isNullOrBlank() && end == "" && exit == null &&
    if (original == null) date == startDate else original.isOpen

internal fun openLogTargets(journals: List<Journal>): List<EntryEditTarget> =
    journals.flatMap { journal ->
        journal.entries.filter { it.isOpen && it.entryKind == "ride" && it.exitTime.isBlank() && it.exitStation == null }
            .map { EntryEditTarget(journal.id, it) }
    }.sortedByDescending { it.original.sightingSortKey }

internal fun JournalEntry.isOvernightExit(date: String, end: String): Boolean {
    val boarded = parseIsoDateOrNull(dateOfSighting) ?: return false
    val exited = parseIsoDateOrNull(date) ?: return false
    return end < timeOfSighting && isConsecutiveDay(boarded, exited)
}

/** A saved confirmation applies only to the original closed ride and its exact times. */
internal fun JournalEntry.hasConfirmedOvernight(date: String?, start: String?, end: String?): Boolean =
    !isOpen && exitNextDay && date == dateOfSighting &&
        !start.isNullOrEmpty() && !end.isNullOrEmpty() && end < start &&
        start == normalizeRideTime(timeOfSighting) && end == normalizeRideTime(exitTime)

@Composable
internal fun OpenLogBar(journals: List<Journal>, onSave: (List<Journal>) -> Boolean) {
    val open = remember(journals) { openLogTargets(journals) }
    var choosing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<EntryEditTarget?>(null) }
    val latest = open.firstOrNull()?.original
    if (latest != null) {
        Row(Modifier.fillMaxWidth().background(Tokens.SurfaceAlt).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(if (open.size == 1) "Open log · ${latest.timeOfSighting}" else "${open.size} open logs",
                    style = MaterialTheme.typography.labelMedium, color = Tokens.PrimaryLight)
                Text(latest.logHeading, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(onClick = { if (open.size == 1) target = open.first() else choosing = true }) {
                Text("Close log")
            }
        }
        if (choosing) {
            val choices = remember(open, journals) {
                val names = journals.associate { it.id to it.name }
                open.map { (id, entry) -> Choice(entry.logHeading,
                    "${names[id]} · ${cityName(entry.networkId)} · ${entry.sightingLabel}") }
            }
            ChoiceDialog("Choose an open log", choices, -1, { choosing = false }) {
                choosing = false
                target = open[it]
            }
        }
    }
    target?.let {
        EditEntryDialog(it, journals, onSave, onDismiss = { target = null }, closing = true)
    }
}

@Composable
internal fun CloseLogDialog(entry: JournalEntry, onDismiss: () -> Unit, onSave: (JournalEntry) -> Unit) {
    val (today, now) = remember { currentRideDateTime() }
    var time by remember { mutableStateOf(now) }
    var exit by remember { mutableStateOf(entry.exitStation) }
    val end = normalizeRideTime(time)
    val earlier = !end.isNullOrEmpty() && end < entry.timeOfSighting
    var overnight by remember(entry, end) {
        mutableStateOf(entry.hasConfirmedOvernight(entry.dateOfSighting, normalizeRideTime(entry.timeOfSighting), end))
    }
    KeyboardSafeDialog(onDismiss) {
        Surface(Modifier.fillMaxSize(), color = Tokens.Bg) {
            EntryLayout(actions = { short ->
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!short) {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                        Text("Close log", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    }
                    Button(enabled = !end.isNullOrEmpty(), onClick = {
                        if (!end.isNullOrEmpty()) onSave(entry.copy(
                            isOpen = false, exitTime = end, exitNextDay = earlier && overnight, exitStation = exit
                        ))
                    }) { Text("Save") }
                }
            }) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(entry.logHeading, style = MaterialTheme.typography.titleLarge)
                    Text("${cityName(entry.networkId)} · ${entry.sightingLabel}", color = Tokens.TextSoft)
                    entry.boardingStation?.let { Text("Boarded at ${it.label}") }
                    RideTimeField("Exit time", time) { time = it }
                    if (earlier) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(overnight, role = Role.Switch, onValueChange = { overnight = it }),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Exit next day", Modifier.weight(1f))
                            Switch(checked = overnight, onCheckedChange = null)
                        }
                        if (!overnight) Text("Confirm a next-day exit to include this ride in time totals.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (today != entry.dateOfSighting && !entry.isOvernightExit(today, now)) {
                        Text("This log started on another date. Check the exit time before saving.",
                            color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                    }
                    StationSelector(StationEndpoint.EXIT, entry.lineNumber, exit, entry.boardingStation,
                        entry.networkId, entry.mode) { exit = it }
                    if (exit == null) ClosestStations(entry.networkId, entry.mode, entry.lineNumber) { exit = it }
                    StationOrderHint(entry.boardingStation, exit)
                }
            }
        }
    }
}
