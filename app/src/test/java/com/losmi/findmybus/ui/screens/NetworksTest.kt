package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.data.*
import com.losmi.findmybus.model.*
import com.losmi.findmybus.transit.TransitCatalog
import kotlinx.serialization.json.*
import java.io.File
import kotlin.test.*

class NetworksTest {
    private val ns = JournalEntry("n","1038","7",dateOfSighting="2026-12-13",boardingStation=RideStationSelection("ns","Centar"))
    private val bg = JournalEntry("b","1038","7",networkId=BG,mode="tram",operatorId="GSP",dateOfSighting="2026-12-13")
    private val mixed = Journal("m","Both",listOf(ns,bg))
    private val restricted = Journal("s","Novi Sad",listOf(ns.copy(id="s")),NS)
    private val journals = listOf(mixed, restricted)

    @Test fun disabledCitiesAreOnlyHiddenAndEditingDoesNotDeleteHiddenRecords() {
        val visible = NetworkFilter(listOf(BG)).display(journals)
        assertEquals(listOf(mixed.copy(entries=listOf(bg))),visible)
        val update = EntryEditTarget("m",bg).updatedJournals(journals,bg.copy(busModel="CAF"))!!
        assertEquals(listOf(ns),NetworkFilter(cities,NS).display(update).first().entries)
        assertEquals(listOf("CAF"),NetworkFilter(cities,mode="tram").display(update).flatMap { it.entries }.map { it.busModel })
        assertEquals("Unknown",bg.displayModel)
        assertEquals(listOf(bg),LogbookSearch(mixed.entries).filter("belgrade tram gsp"))
    }

    @Test fun allCitiesWithBelgradeOnlyModeExcludesNoviSadOnlyTargets() {
        for (mode in Fleet.modes.keys - "bus") {
            val filter = NetworkFilter(cities, mode = mode)
            assertEquals(BG, filter.requiredCity)
            assertEquals(listOf(mixed.id), filter.display(journals).map { it.id })
        }
        assertEquals(journals.map { it.id }, NetworkFilter(cities, mode = "bus").display(journals).map { it.id })
    }

    @Test fun moveOnlySelectedRowsAndClearCrossNetworkStationSnapshots() {
        val moved = mixed.reassignToBelgrade(setOf(ns.id,bg.id),"bus")
        assertEquals(ns.copy(networkId=BG,boardingStation=null),moved.entries.first())
        assertEquals(bg,moved.entries.last())
        assertFails { restricted.reassignToBelgrade(setOf("s"),"bus") }
    }

    @Test fun networkPreferencesRespectLegacyDefaultsRestrictedCollectionsAndCustomPresets() {
        assertEquals(listOf(NS),NetworkPreferences.decode(null).enabled)
        val prefs = NetworkPreferences(cities,BG,"tram",mapOf(NS to "s",BG to "s"),
            listOf(LineOption("7A","Centar")),listOf("CAF"))
        assertEquals(prefs,NetworkPreferences.decode(prefs.encode()))
        assertEquals("s",prefs.preferredJournal(journals,NS,null))
        assertEquals("m",prefs.preferredJournal(journals,BG,"s"))
        assertEquals(NS,prefs.withCities(listOf(NS)).defaultNetwork)
    }

    @Test fun offlineMapsHaveTheirLocalScriptsAndStyles() {
        val root = File("../mobileAssets/network")
        for ((page, catalog) in listOf("index.html" to "catalog.js", "belgrade.html" to "belgrade/catalog.js")) {
            val html = File(root, page).readText()
            for (asset in listOf("network.css", "network.js", "picker.js", catalog)) {
                assertTrue(html.contains("\"" + asset + "\""), "$page must reference $asset")
                assertTrue(File(root, asset).length() > 0, "Missing map asset $asset")
            }
        }
    }

    @Test fun bothBundledCatalogsLoadAndBelgradePickerKeepsMode() {
        val json = Json { ignoreUnknownKeys = true }
        val root = File("../mobileAssets/network")
        for (city in cities) {
            val file = if (city == BG) "belgrade/stations.json" else "stations.json"
            val catalog = json.decodeFromString<TransitCatalog>(File(root,file).readText()).validate()
            assertEquals(city,catalog.networkId)
            assertTrue(catalog.stations.isNotEmpty())
        }
        val lines = Lines.decode(File(root,"belgrade/lines.json").readText())
        assertTrue(lines.all { it.routeId.startsWith("belgrade:") })
        assertEquals(Fleet.modes.keys,lines.map { it.mode }.toSet())
        val payload = StationMapRequest(StationEndpoint.BOARDING,"7",null,null,BG,"tram").payload()
        assertEquals("tram",payload["transportMode"]?.jsonPrimitive?.content)
        assertEquals(BG,payload["networkId"]?.jsonPrimitive?.content)
    }
}
