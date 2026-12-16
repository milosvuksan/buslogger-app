package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import kotlin.test.*

class CommutesTest {
    private val first = JournalEntry(
        id = "first", lineNumber = "3A", garageNumber = "1101", entryKind = "ride",
        boardingStation = RideStationSelection("a", "Pozorišni trg"), lineTitle = "Centar",
        dateOfSighting = "2026-12-15", timeOfSighting = "08:10:00", isOpen = true
    )
    private val next = first.copy(id = "next", lineNumber = "4", timeOfSighting = "08:35:00")
    private val completed = first.copy(isOpen = false, exitTime = "08:20:00")
    private val source = Journal("a", "Work", listOf(first))
    private val destination = Journal("b", "School", emptyList())
    private val target = EntryEditTarget("a", first)

    @Test fun boardingStopAppearsOnceEvenWithoutALineTitle() {
        val untitled = first.copy(lineTitle = "")
        assertEquals("Pozorišni trg", untitled.journeyName())
        assertFalse(untitled.openRideDetails().contains("Pozorišni trg"))
        assertTrue(first.openRideDetails().contains("Pozorišni trg"))
    }

    @Test fun repeatCommuteUsesOnlyFinishedRidesAndNeverCarriesOverTheVehicle() {
        val history = listOf(completed, completed.copy(id = "again"), completed.copy(id = "other", lineTitle = "Liman"),
            first, completed.copy(entryKind = "sighting"), completed.copy(boardingStation = null))
        val commutes = repeatCommutes(listOf(source.copy(entries = history)))
        assertEquals(listOf(2, 1), commutes.map { it.count })
        val route = commutes.first().prefill
        assertEquals(first.boardingStation, route.station)
        assertEquals("", route.garage)
        assertEquals("3A", route.line)
    }

    @Test fun transferSavesBothLegsInOneUpdateWithoutInventingAStation() {
        val result = assertNotNull(NewLog("b", next).saveInto(listOf(source, destination), target))
        assertEquals(first.copy(isOpen = false, exitTime = next.timeOfSighting), result.first().entries.single())
        assertEquals(next, result.last().entries.single())
        val same = assertNotNull(NewLog("a", next).saveInto(listOf(source), target))
        assertEquals(listOf(false, true), same.single().entries.map { it.isOpen })
        val parallel = assertNotNull(NewLog("a", next).saveInto(listOf(source)))
        assertEquals(listOf(first, next), parallel.single().entries)
    }

    @Test fun transferRejectsChangedOrUnavailableEntriesAndInvalidTimes() {
        val save = NewLog("a", next)
        assertNull(save.saveInto(listOf(source.copy(entries = listOf(completed))), target))
        assertNull(save.saveInto(emptyList(), target))
        assertFalse(first.canTransferTo(next.copy(timeOfSighting = "07:59:00")))
        assertFalse(first.canTransferTo(next.copy(dateOfSighting = "2026-12-16")))
        assertFalse(first.canTransferTo(next.copy(isOpen = false, entryKind = "sighting")))
        assertFalse(completed.canTransferTo(next))
    }
}
