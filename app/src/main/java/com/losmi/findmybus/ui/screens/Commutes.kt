package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.*
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.util.normalizeRideTime
import com.losmi.findmybus.util.sightingSortKey

internal data class Commute(val journalId: String, val prefill: MapPrefill, val count: Int)

internal fun repeatCommutes(journals: List<Journal>): List<Commute> =
    journals.flatMap { journal -> journal.entries.filter {
        it.entryKind == "ride" && !it.isOpen && it.lineNumber.isNotBlank() && it.boardingStation != null
    }.map { EntryEditTarget(journal.id, it) } }
        .sortedByDescending { it.original.sightingSortKey }
        .groupBy { (_, e) ->
            val stop = requireNotNull(e.boardingStation)
            listOf(e.networkId, e.mode, e.lineNumber.trim().uppercase(), stop.stationId,
                stop.routeVariantId ?: stop.directionId ?: e.routeId.ifBlank { e.lineTitle })
        }.values.sortedByDescending { it.size }.map { group ->
            val (id, e) = group.first()
            Commute(id, MapPrefill("", e.lineNumber, e.lineTitle, e.boardingStation,
                e.networkId, e.mode, e.routeId), group.size)
        }

/** Close exactly the selected ride at the new boarding time. Overnight transfers require manual confirmation. */
internal fun JournalEntry.canTransferTo(next: JournalEntry): Boolean {
    val start = normalizeRideTime(timeOfSighting)?.ifEmpty { null } ?: return false
    val end = normalizeRideTime(next.timeOfSighting)?.ifEmpty { null } ?: return false
    return entryKind == "ride" && isOpen && exitTime.isBlank() && exitStation == null &&
        next.isOpen && next.entryKind == "ride" && dateOfSighting == next.dateOfSighting && end >= start
}

internal data class NewLog(val journalId: String, val entry: JournalEntry) {
    /** One snapshot update for both rides, even when they belong to different collections. */
    fun saveInto(journals: List<Journal>, transfer: EntryEditTarget? = null): List<Journal>? {
        if (journals.none { it.id == journalId && it.accepts(entry.networkId) }) return null
        val base = if (transfer == null) journals else {
            val previous = transfer.original
            if (!previous.canTransferTo(entry)) return null
            transfer.updatedJournals(journals, previous.copy(
                isOpen = false, exitTime = entry.timeOfSighting, exitNextDay = false
            )) ?: return null
        }
        return base.map { if (it.id == journalId) it.copy(entries = it.entries + entry) else it }
    }
}

@Composable
internal fun TransferDialog(
    draft: NewLog, candidates: List<EntryEditTarget>,
    onBack: () -> Unit, onSave: (EntryEditTarget?) -> Unit
) {
    var previous by remember { mutableStateOf(candidates.first()) }
    val old = previous.original
    val valid = old.canTransferTo(draft.entry)
    AlertDialog(onDismissRequest = onBack,
        title = { Text("Transfer to a new ride?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Transfer from", style = MaterialTheme.typography.labelLarge)
                fun label(item: EntryEditTarget) = item.original.run { "$logHeading · ${cityName(networkId)} · $logTime" }
                if (candidates.size > 1) {
                    ChoiceMenu(label(previous), candidates, ::label) { previous = it }
                } else Text(label(previous))
                Text("New ride · ${draft.entry.logHeading} · ${draft.entry.logTime}")
                when {
                    !valid -> Text("The new ride needs to start on the same day, at or after the first boarding. Adjust the time or leave the rides open.")
                    old.timeOfSighting == draft.entry.timeOfSighting -> Text("Both rides start together. The first ride will have no recorded duration.")
                    else -> Text("Transfer ends the selected ride at ${draft.entry.logTime}. Other rides stay open.")
                }
                OutlinedButton({ onSave(null) }, Modifier.fillMaxWidth()) {
                    Text(if (candidates.size == 1) "Keep both open" else "Keep all open")
                }
            }
        },
        confirmButton = { Button({ onSave(previous) }, enabled = valid) { Text("Transfer") } },
        dismissButton = { TextButton(onBack) { Text("Back to entry") } }
    )
}
