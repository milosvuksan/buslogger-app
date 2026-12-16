package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.model.RideStationSelection
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StationMapRequestTest {
    @Test fun onlyExitPickerReceivesTheBoardingOccurrence() {
        val stop = RideStationSelection("belgrade:stop:1", "Park", catalogVersion = "version",
            routeVariantId = "direction", directionId = "0", sequence = 3)
        val request = StationMapRequest(StationEndpoint.EXIT, "5", null, stop.routeVariantId,
            networkId = "belgrade", boardingStation = stop)
        assertEquals(stop, stationFromMap(request.payload().getValue("boardingStation").toString()))
        assertNull(request.copy(endpoint = StationEndpoint.BOARDING).payload()["boardingStation"])
        assertNull(request.copy(endpoint = StationEndpoint.SIGHTING).payload()["boardingStation"])
    }

    @Test fun pickerUsesTheCurrentLineAndKeepsFullOccurrenceDetails() {
        val station = RideStationSelection(
            stationId = "nsmart:station:6532", nameSnapshot = "Šekspirova \"A\"",
            stopCodeSnapshot = "6532", platformSnapshot = "A", catalogVersion = "saved",
            routeVariantId = "variant:4A", directionId = "outbound", sequence = 0
        )
        val payload = StationMapRequest(StationEndpoint.EXIT, " 4A ", station, "variant:4B").payload()
        assertEquals("picker", payload.getValue("type").jsonPrimitive.content)
        assertEquals("exit", payload.getValue("endpoint").jsonPrimitive.content)
        assertEquals("4A", payload.getValue("lineNumber").jsonPrimitive.content)
        assertEquals("variant:4B", payload.getValue("preferredVariantId").jsonPrimitive.content)
        assertEquals(station, stationFromMap(payload.getValue("value").toString()))
    }

    @Test fun newRequestsAcceptMissingContextWithoutMakingUpAStationOrLine() {
        for ((endpoint, key) in listOf(StationEndpoint.SIGHTING to "sighting", StationEndpoint.BOARDING to "boarding")) {
            val payload = StationMapRequest(endpoint, "", null, null).payload()
            assertEquals(key, payload.getValue("endpoint").jsonPrimitive.content)
            assertEquals("", payload.getValue("lineNumber").jsonPrimitive.content)
            assertNull(payload["value"])
            assertNull(payload["preferredVariantId"])
        }
        val station = stationFromMap("""{"stationId":"1","nameSnapshot":"Centar","sequence":null,"other":"ignored"}""")
        assertEquals(RideStationSelection("1", "Centar"), station)
    }

    @Test fun invalidSelectionsCannotOverwriteTheEditedStation() {
        assertNull(stationFromMap(null))
        assertNull(stationFromMap("""{"stationId":"1"}"""))
        assertNull(stationFromMap("""{"stationId":"1","nameSnapshot":"Centar","sequence":0}"""))
    }
}
