package com.losmi.findmybus.util

import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class JournalNetworkImportTest {
    private val stop = RideStationSelection("belgrade:stop:1", "Centar", catalogVersion = "old",
        routeVariantId = "belgrade:variant:removed", sequence = 2)
    private val bg = JournalEntry("bg", "П22529", networkId = "belgrade", routeId = "belgrade:route:removed",
        boardingStation = stop, dateOfSighting = "2026-12-01")
    private val ns = JournalEntry("ns", "1000", boardingStation = RideStationSelection("historic:1", "Centar"),
        dateOfSighting = "2026-12-01")

    @Test fun acceptsHistoricStopsAndUnnumberedRailInMixedJournal() {
        val train = bg.copy(id = "rail", mode = "bg_voz", garageNumber = "", serviceNumber = "08012")
        val journal = Journal("j", "Both", listOf(ns, bg, train))
        assertEquals(journal, JournalCodec.decodeJournal(JournalCodec.encodeJournal(journal)))
        val imported = JournalCodec.importJournal(JournalCodec.encodeJournal(journal))
        assertEquals("П22529", imported.entries[1].garageNumber)
        assertEquals("08012", imported.entries[2].serviceNumber)
    }

    @Test fun rejectsInconsistentNetworksBeforeQueuingAnUnsyncableEdit() {
        for (entry in listOf(bg.copy(routeId = "jgsp:route:1"), ns.copy(exitStation = stop),
            bg.copy(boardingStation = ns.boardingStation), bg.copy(exitStation = stop.copy(routeVariantId = "jgsp:variant:1")),
            bg.copy(garageNumber = ""), bg.copy(operatorId = "x".repeat(201)), bg.copy(garageNumber = "1".repeat(51)))) {
            val journal = Journal("j", "Trips", listOf(entry))
            assertFailsWith<IllegalArgumentException> { JournalCodec.importJournal(JournalCodec.encodeJournal(journal)) }
            assertFailsWith<IllegalArgumentException> {
                JournalCodec.decodeJournals(JournalCodec.encodeJournals(listOf(journal)))
            }
        }
    }
}
