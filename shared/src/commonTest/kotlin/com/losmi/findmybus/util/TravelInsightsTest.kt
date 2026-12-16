package com.losmi.findmybus.util

import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import kotlin.test.*

class TravelInsightsTest {
    private val ride = JournalEntry(id = "e", garageNumber = "1043", dateOfSighting = "2024-02-29", entryKind = "ride")
    private fun group(vararg entries: JournalEntry) = Journal("j", "Trips", entries.toList())

    @Test fun untimedSuggestionsFollowJournalOrderInsteadOfRandomIds() {
        val recent = ride.copy(id = "a", lineNumber = "9", busModel = "New")
        val earlier = ride.copy(id = "z", lineNumber = "4", busModel = "Old", busSize = "Single")
        val result = TravelInsights.suggestions(listOf(group(recent, earlier))).single()
        assertEquals(BusSuggestion("1043", "New", "Single", "9", ""), result)
    }

    @Test fun suggestionsChooseNewestNonblankValuesIndependentlyAcrossJournals() {
        val old = ride.copy(id = "old", lineNumber = "3", lineTitle = "Old", busSize = "Single", busModel = "Previous")
        val newer = ride.copy(id = "new", timeOfSighting = "08:00:00", lineNumber = "7A", busModel = "BMC", busSize = " ")
        val latest = ride.copy(id = "latest", dateOfSighting = "2024-03-01", garageNumber = "8")
        val values = TravelInsights.suggestions(listOf(group(old, latest), group(newer, ride).copy(id = "j2")))
        assertEquals(listOf("8", "1043"), values.map { it.garageNumber })
        assertEquals(BusSuggestion("1043", "BMC", "Single", "7A", ""), values.last())
    }

    @Test fun onlyRidesCountAndRepeatedStationsAreDeduplicatedPerRideById() {
        val a = RideStationSelection("a", "Centar")
        val b = RideStationSelection("b", "Centar")
        val trip = ride.copy(boardingStation = a, exitStation = a, timeOfSighting = "00:00:00")
        val summary = TravelInsights.summarize(listOf(group(
            trip, trip.copy(id = "2", boardingStation = b, timeOfSighting = "12:59"),
            trip.copy(id = "3", entryKind = "unknown"), trip.copy(id = "4", entryKind = "sighting"),
            ride.copy(id = "5", exitTime = "17:00:00")
        ), group(trip).copy(id = "other")), "j")
        assertEquals(3, summary.rides)
        assertEquals(1, summary.unknown)
        assertEquals(1, summary.sightings)
        assertEquals("00:00, 12:00", summary.peakHours)
        assertEquals(1, summary.count(3, 0)) // Thursday, 29 February 2024
        assertEquals(0, summary.hourlyTotal(17))
        assertEquals(2, summary.timed)
        assertEquals(2, summary.withStations)
        assertEquals(listOf(StationVisits("a", "Centar", 2, 1, 2), StationVisits("b", "Centar", 1, 1, 0)), summary.stations)
    }

    @Test fun bulkClassificationTouchesOnlyVisibleUnknownEntriesAndPreservesFields() {
        val original = ride.copy(id = "old", entryKind = "unknown", exitStation = RideStationSelection("s", "Centar"))
        val hidden = original.copy(id = "hidden")
        val journal = group(ride, original, hidden)
        val updated = TravelInsights.classifyUnknown(journal, setOf(ride.id, original.id), "sighting")
        assertEquals(listOf(ride, original.copy(entryKind = "sighting"), hidden), updated.entries)
        assertEquals("unknown", journal.entries[1].entryKind)
        assertFailsWith<IllegalArgumentException> { TravelInsights.classifyUnknown(journal, emptySet(), "guess") }
    }

    @Test fun invalidDatesAndClockTimesAreExcludedOnlyFromAffectedCharts() {
        val summary = TravelInsights.summarize(listOf(group(
            ride.copy(timeOfSighting = "11:00", dateOfSighting = ""),
            ride.copy(id = "2", timeOfSighting = "24:00")
        )), null)
        assertEquals(1, summary.timed)
        assertEquals(1, summary.missingDate)
        assertEquals(0, summary.maxCell)
        assertEquals(1, summary.hourlyTotal(11))
        assertEquals("", TravelInsights.summarize(emptyList(), null).peakHours)
    }
}
