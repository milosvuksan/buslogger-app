package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LogbookTest {
    private val ride = JournalEntry(
        id = "ride", garageNumber = "1038", lineNumber = "7A", busModel = "BMC", entryKind = "ride",
        dateOfSighting = "2026-12-10", timeOfSighting = "23:58:00",
        boardingStation = RideStationSelection("board", "Železnička stanica", "6532", "Peron A"),
        exitStation = RideStationSelection("exit", "Ђорђа Јовановића")
    )
    private val sighting = JournalEntry(
        id = "sighting", garageNumber = "855", lineTitle = "Centar", entryKind = "sighting",
        dateOfSighting = "2026-12-11"
    )
    private val journals = listOf(
        Journal("default", "Work", listOf(sighting)),
        Journal("other", "Weekend", listOf(ride))
    )

    @Test fun stationSearchCombinesFieldsOnTheSameEntryInEitherAlphabet() {
        val search = LogbookSearch(listOf(sighting, ride))
        listOf("zeleznicka", "ЖЕЛЕЗНИЧКА", "6532 peron", "7a djordja", "1038 bmc jovanovica").forEach {
            assertEquals(listOf(ride), search.filter(it), it)
        }
        assertEquals(listOf(sighting), search.filter("центар"))
        assertEquals(listOf(sighting, ride), search.filter("   "))
        assertTrue(search.filter("855 bmc").isEmpty())
        assertTrue(search.filter("!!!").isEmpty())
    }

    @Test fun completeAnOvernightRideInItsOwnCollectionAndPreserveOtherEdits() {
        val target = EntryEditTarget("other", ride)
        val finished = ride.copy(exitTime = "00:12:00", exitNextDay = true)
        val synced = journals.map { it.copy(name = it.name + "!") }
        assertEquals(listOf(synced.first(), synced.last().copy(entries = listOf(finished))), target.updatedJournals(synced, finished))
        assertEquals(listOf(synced.first(), synced.last().copy(entries = emptyList())), target.updatedJournals(synced, null))
    }

    @Test fun rejectChangesToAnEntryUpdatedMovedOrRemovedBySync() {
        val target = EntryEditTarget("other", ride)
        val moved = listOf(journals.first().copy(entries = listOf(ride)))
        val updated = listOf(journals.last().copy(entries = listOf(ride.copy(exitTime = "23:59:45"))))
        listOf(moved, updated, emptyList()).forEach { snapshot ->
            assertNull(target.updatedJournals(snapshot, ride.copy(busSize = "Single")))
            assertNull(target.updatedJournals(snapshot, null))
        }
    }
}
