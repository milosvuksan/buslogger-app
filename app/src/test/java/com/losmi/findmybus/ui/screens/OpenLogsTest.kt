package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import kotlin.test.*

class OpenLogsTest {
    private val ride = JournalEntry(id = "ride", garageNumber = "", lineNumber = "4", entryKind = "ride",
        dateOfSighting = "2026-12-31", timeOfSighting = "23:55:00", isOpen = true)
    private val stop = RideStationSelection("a", "Centar")
    private fun eligible(entry: JournalEntry, original: JournalEntry? = null) =
        canKeepOpen(entry.entryKind, entry.dateOfSighting, entry.timeOfSighting, entry.exitTime, entry.exitStation,
            "2026-12-31", original)

    @Test fun onlyCurrentRidesWithBoardingAndNoExitStartOpen() {
        assertTrue(eligible(ride))
        assertTrue(eligible(ride.copy(boardingStation = stop)))
        assertFalse(eligible(ride.copy(entryKind = "sighting")))
        assertFalse(eligible(ride.copy(dateOfSighting = "2026-12-30")))
        assertFalse(eligible(ride.copy(exitStation = stop)))
        assertFalse(eligible(ride.copy(exitTime = "23:59:00")))
        assertFalse(eligible(ride.copy(timeOfSighting = "")))
        assertFalse(eligible(ride, ride.copy(isOpen = false)))
        assertTrue(eligible(ride, ride))
    }

    @Test fun closePinnedTargetOnceAcrossCollectionsAndRejectAStaleEdit() {
        val older = ride.copy(id = "older", dateOfSighting = "2026-12-30")
        val oldIncomplete = ride.copy(id = "legacy", isOpen = false)
        val journals = listOf(Journal("other", "Old", listOf(older, oldIncomplete)), Journal("today", "Recent", listOf(ride)))
        val targets = openLogTargets(journals)
        assertEquals(listOf(ride, older), targets.map { it.original })
        val replacement = ride.copy(exitTime = "00:07:00", exitNextDay = true, exitStation = stop, isOpen = false)
        val result = assertNotNull(targets.first().updatedJournals(journals, replacement))
        assertEquals(listOf(replacement), result.last().entries)
        assertEquals(journals.first(), result.first())
        assertEquals(older, openLogTargets(result).single().original)
        assertNull(targets.first().updatedJournals(result, replacement))
    }

    @Test fun overnightIsNeverAssumedForYesterdayAndOnlyTheOriginalTimesRetainConfirmation() {
        val day = ride.dateOfSighting
        val start = ride.timeOfSighting
        val end = "00:10:00"
        assertTrue(ride.isOvernightExit("2027-01-01", end))
        assertFalse(ride.hasConfirmedOvernight(day, start, end))
        val closed = ride.copy(isOpen = false, exitTime = end)
        assertFalse(closed.hasConfirmedOvernight(day, start, end))
        val confirmed = closed.copy(exitNextDay = true)
        assertTrue(confirmed.hasConfirmedOvernight(day, start, end))
        assertFalse(confirmed.hasConfirmedOvernight(day, start, "00:12:00"))
        assertFalse(confirmed.hasConfirmedOvernight(day, "23:35:00", end))
        assertFalse(confirmed.hasConfirmedOvernight("2027-01-01", start, end))
    }

    @Test fun overnightRequiresConsecutiveDatesAndEarlierClock() {
        assertTrue(ride.isOvernightExit("2027-01-01", "00:07:00"))
        assertFalse(ride.isOvernightExit("2027-01-01", "23:57:00"))
        assertFalse(ride.isOvernightExit("2026-12-31", "00:07:00"))
        assertFalse(ride.isOvernightExit("2027-01-02", "00:07:00"))
    }
}
