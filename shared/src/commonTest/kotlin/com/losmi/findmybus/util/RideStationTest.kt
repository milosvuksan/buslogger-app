package com.losmi.findmybus.util

import com.losmi.findmybus.model.*
import com.losmi.findmybus.transit.*
import com.losmi.findmybus.cloud.*
import kotlinx.serialization.json.*
import kotlin.test.*

class RideStationTest {
    private val boarding = RideStationSelection("nsmart:station:1", "Železnička stanica", catalogVersion = "v1", routeVariantId = "variant:7A", sequence = 0)
    private val exit = boarding.copy(sequence = 4)

    @Test fun legacyExportsAndAllEndpointCombinationsRoundTrip() {
        val old = JournalCodec.decodeJournal("""{"id":"j1","name":"Old","entries":[{"id":"e1","garageNumber":"1234","dateOfSighting":"2020-01-01"}]}""")
        assertNull(old.entries.single().boardingStation)
        assertNull(old.entries.single().exitStation)
        for ((board, end) in listOf(null to null, boarding to null, null to exit, boarding to exit)) {
            val journal = old.copy(entries = listOf(old.entries.single().copy(boardingStation = board, exitStation = end)))
            assertEquals(journal, JournalCodec.decodeJournal(JournalCodec.encodeJournal(journal)))
            val rekeyed = journal.copy(id = "copy", entries = journal.entries.map { it.copy(id = "copy-entry") })
            assertEquals(board, rekeyed.entries.single().boardingStation)
            assertEquals(end, rekeyed.entries.single().exitStation)
        }
    }

    @Test fun occurrenceNeedsVersionVariantAndSequenceButNotDirection() {
        assertNull(boarding.directionId)
        assertFailsWith<IllegalArgumentException> { boarding.copy(stationId = " ") }
        assertFailsWith<IllegalArgumentException> { boarding.copy(nameSnapshot = "x".repeat(301)) }
        assertFailsWith<IllegalArgumentException> { boarding.copy(sequence = -1) }
        assertFailsWith<IllegalArgumentException> { boarding.copy(catalogVersion = null) }
        assertFailsWith<IllegalArgumentException> { boarding.copy(routeVariantId = null) }
        assertFailsWith<IllegalArgumentException> { boarding.copy(sequence = null) }
    }

    @Test fun repeatedStopsStayDistinctAndSearchSupportsSerbianScripts() {
        val station = TransitStation("nsmart:station:1", "Železnička stanica", "zeleznicka stanica", stopCode = "42")
        val catalog = TransitCatalog(1, "v1", listOf(station), listOf(TransitRoute("r", "7A", "Loop", listOf("v"))), listOf(TransitVariant("v", "r", stops = listOf(TransitOccurrence(station.id, 0), TransitOccurrence(station.id, 1))))).validate()
        assertEquals("zeleznicka stanica", stationSearchText("Железничка станица"))
        assertEquals("djordja", stationSearchText("Ђорђа"))
        assertEquals(1, catalog.choices("ЖЕЛЕЗНИЧКА").size)
        assertEquals(1, catalog.choices("42").size)
        val choices = catalog.choices("Železnička", "v")
        assertEquals(listOf(0, 1), choices.map { it.selection.sequence })
        assertTrue(choices.all { it.selection.directionId == null && it.selection.catalogVersion == "v1" })
        assertFailsWith<IllegalArgumentException> { catalog.copy(routeVariants = listOf(TransitVariant("v", "r", stops = listOf(TransitOccurrence("missing", 0))))).validate() }
        // A renamed catalog never rewrites the saved passenger snapshot.
        catalog.copy(stations = listOf(station.copy(name = "Renamed"))).validate()
        assertEquals("Železnička stanica", choices.first().selection.nameSnapshot)
    }

    @Test fun conflictShowsEndpointChangesIncludingClearAndRepeatedOccurrence() {
        val json = Json { encodeDefaults = true }
        val view = ConflictView.from(SyncConflict("c", "entry", "e", 1,
            buildJsonObject { put("boardingStation", JsonNull); put("exitStation", json.encodeToJsonElement(exit)) },
            buildJsonObject { put("boardingStation", json.encodeToJsonElement(boarding)); put("exitStation", json.encodeToJsonElement(exit.copy(sequence = 7))) }))
        assertContains(view.localSummary, "boarded at unknown")
        assertContains(view.cloudSummary, "Železnička stanica")
        assertContains(view.localSummary, "stop 5")
        assertContains(view.cloudSummary, "stop 8")
    }
}
