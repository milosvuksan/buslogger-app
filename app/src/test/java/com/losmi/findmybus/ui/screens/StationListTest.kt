package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.data.BG
import com.losmi.findmybus.data.NS
import com.losmi.findmybus.transit.*
import kotlin.test.*

class StationListTest {
    private fun catalog(city: String = BG, mode: String = "bus", local: Boolean = false): TransitCatalog {
        val prefix = if (city == BG) "belgrade:stop:" else "nsmart:station:"
        val stations = listOf("Zebra", "Most", "Trg", "Ada").mapIndexed { i, name ->
            val id = if (local && i == 1) "local-1" else i.toString()
            TransitStation(prefix + id, name, name.lowercase(), if (i == 3) "0102AT1" else "0102AT10")
        }
        val route = TransitRoute("route", if (city == BG) "860Š" else "4A", "Liman 4 - Železnička stanica", listOf("v"), mode)
        val stops = listOf(0, 1, 0, 2).mapIndexed { i, index -> TransitOccurrence(stations[index].id, i) }
        return TransitCatalog(1, "snapshot", stations, listOf(route), listOf(TransitVariant("v", "route", "0", stops)), city)
    }

    @Test fun filterByLineWithoutAssigningAnOccurrenceAndRespectAllStationsOverride() {
        val list = StationList(catalog(NS), "bus", "4")
        assertEquals("v", list.initialDirection("v")?.variant?.id)
        assertNull(StationList(catalog(NS), "bus", "5").initialDirection("v"))
        assertTrue(list.directions.single().matchesLine)
        assertEquals("4A · Liman 4 - Železnička stanica", list.directions.single().label)
        val rows = list.choices("", null, null)
        assertEquals(listOf("Most", "Trg", "Zebra"), rows.map { it.station.name })
        assertTrue(list.choices("Ada", null, null).isEmpty())
        assertTrue(StationList(catalog(NS), "bus", "40").choices("", null, null).isEmpty())
        assertEquals(4, list.choices("", null, null, allStations = true).size)
        assertTrue(rows.all { it.selection.routeVariantId == null })
        assertEquals("Ada", list.choices("0102АТ1", null, null, allStations = true).first().station.name)
        assertTrue(StationList(catalog(), "bus", "860S").lineLabels.isEmpty())
        assertTrue(StationList(catalog(), "tram", "860Š").directions.isEmpty())
    }

    @Test fun promoteLaterVisitsAndRetainEarlierOccurrencesForDetours() {
        val list = StationList(catalog(), "bus", "860Š")
        val direction = list.directions.single()
        val boarding = list.choices("", direction, null)[1].selection
        val after = list.boardingIndex(direction, boarding)
        assertEquals(1, after)
        assertEquals(listOf(2, 3, 0, 1), list.choices("", direction, after).map { it.selection.sequence })
        assertEquals(listOf(2, 0), list.choices("Zebra", direction, after).map { it.selection.sequence })
        assertNull(list.boardingIndex(direction, boarding.copy(catalogVersion = "old")))
        assertNull(list.boardingIndex(direction, boarding.copy(stationId = "belgrade:stop:0")))
        assertNull(list.boardingIndex(direction, boarding.copy(routeVariantId = "other")))
        assertNull(list.boardingIndex(direction, boarding.copy(directionId = "1")))
    }

    @Test fun neverRankUnverifiedOrUnrelatedPathsByBoardingSequence() {
        for (list in listOf(
            StationList(catalog(NS), "bus", "4A"),
            StationList(catalog(local = true), "bus", "860Š"),
            StationList(catalog(mode = "bg_voz"), "bg_voz", "860Š"),
            StationList(catalog(), "bus", "860S")
        )) {
            val direction = list.directions.single()
            val boarding = list.choices("", direction, null)[1].selection
            assertNull(list.boardingIndex(direction, boarding))
        }
    }
}
