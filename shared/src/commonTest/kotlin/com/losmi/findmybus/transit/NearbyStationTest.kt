package com.losmi.findmybus.transit

import kotlin.test.*

class NearbyStationTest {
    private fun station(id: String, lat: Double?) =
        TransitStation(id, id, id, coordinates = lat?.let { listOf(19.8, it) })
    private fun variant(id: String, vararg stops: String) =
        TransitVariant(id, id, stops = stops.mapIndexed { i, stop -> TransitOccurrence(stop, i) })
    private val catalog = TransitCatalog(1, "v1",
        listOf(station("near", 45.0), station("far", 45.01), station("mid", 45.001), station("unknown", null)),
        listOf(TransitRoute("4A", "4A", "", listOf("4A"), groups = listOf("4")),
            TransitRoute("4B", "4B", "", listOf("4B"), groups = listOf("4")),
            TransitRoute("40", "40", "", listOf("40")),
            TransitRoute("tram", "4", "", listOf("tram"), mode = "tram")),
        listOf(variant("4A", "far", "far", "unknown"), variant("4B", "mid"),
            variant("40", "near"), variant("tram", "near")))

    @Test fun filtersBeforeLimitAndDoesNotInferDirection() {
        fun nearest(line: String) = catalog.nearestStations(45.0, 19.8, "bus", line, 1).single()
        assertEquals("near", nearest("").selection.stationId)
        assertEquals("mid", nearest("4").selection.stationId)
        assertEquals(111, nearest("4").distanceMeters)
        assertEquals("far", nearest(" 4a ").selection.stationId)
        assertEquals(listOf("4A"), nearest("4A").lines)
        assertNull(nearest("4A").selection.routeVariantId)
        assertEquals(1, catalog.nearestStations(45.0, 19.8, "bus", "4A", 5).size)
    }

    @Test fun unknownLineAndBadFixNeverSuggestUnrelatedStops() {
        assertTrue(catalog.nearestStations(45.0, 19.8, "bus", "404", 5).isEmpty())
        assertTrue(catalog.nearestStations(Double.NaN, 19.8, "bus", "4", 5).isEmpty())
        val bg = catalog.copy(networkId = "belgrade")
        assertTrue(bg.nearestStations(45.0, 19.8, "bus", "4", 5).isEmpty())
        assertEquals("near", bg.nearestStations(45.0, 19.8, "tram", "4", 5).single().selection.stationId)
    }
}
