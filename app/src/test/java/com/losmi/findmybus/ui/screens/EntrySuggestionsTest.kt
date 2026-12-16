package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.model.Fleet
import com.losmi.findmybus.transit.CatalogModel
import com.losmi.findmybus.transit.FleetCatalog
import com.losmi.findmybus.util.BusSuggestion
import kotlin.test.*

class EntrySuggestionsTest {
    private val fleet = FleetCatalog(1, "belgrade", "sample", listOf("Double", "Single"), listOf(
        CatalogModel("Solaris Urbino 18", "bus", "Double", "GSP", "", "documented"),
        CatalogModel("Regional", "bus", "Single", "GSP", "", "documented")
    ), emptyList())
    private val record = Fleet.lookup("bus", "93006")
    private val history = BusSuggestion("93006", "My bus", "Single", "1", "Centar")
    private fun resolve(values: EntryOverrides, catalog: FleetCatalog? = fleet, log: BusSuggestion? = history) =
        values.resolve(log, record, catalog, "bus", "GSP", listOf("My bus"))

    @Test fun historyAndPersonalModelsAreDistinguishedFromVehicleAndModelMatches() {
        val (model, size) = resolve(EntryOverrides())
        assertEquals(FieldValue("My bus", "Logbook · personal model"), model)
        assertEquals(FieldValue("Single", "Logbook"), size)
        val match = resolve(EntryOverrides(), log = null)
        assertEquals(FieldValue("Solaris Urbino 18", "Fleet match"), match.first)
        assertEquals(FieldValue("Double", "Fleet catalog"), match.second)
        val chosen = resolve(EntryOverrides(model = FieldValue("Regional", "Fleet picker")))
        assertEquals(FieldValue("Single", "Fleet catalog"), chosen.second)
        assertEquals("Personal model", resolve(EntryOverrides(model = FieldValue("My bus", "Fleet picker"))).first.source)
    }

    @Test fun manualEditsAndIntentionalBlankSurviveRefreshAndResetReturnsToHistory() {
        val manual = EntryOverrides(FieldValue("Correction", "Manual"), FieldValue("", "Manual"))
        assertEquals(resolve(manual, null, null), resolve(manual))
        assertEquals("Correction", resolve(manual).first.value)
        assertEquals("", resolve(manual).second.value)
        val saved = resolve(EntryOverrides.saved("Saved", "Long"))
        assertEquals(FieldValue("Saved", "Saved entry"), saved.first)
        assertEquals(FieldValue("Long", "Saved entry"), saved.second)
        assertEquals("Single", resolve(EntryOverrides()).second.value)
        assertEquals("Double", resolve(EntryOverrides(), log = null).second.value)
    }

    @Test fun resetRestoresOneSuggestionAndKeepsTheOtherSelection() {
        val chosen = EntryOverrides(FieldValue("Regional", "Fleet picker"), FieldValue("Double", "Manual"))
        val modelReset = resolve(chosen.resetModel())
        assertEquals(FieldValue("My bus", "Logbook · personal model"), modelReset.first)
        assertEquals(chosen.size, modelReset.second)
        val sizeReset = resolve(chosen.resetSize())
        assertEquals(chosen.model, sizeReset.first)
        assertEquals(FieldValue("Single", "Fleet catalog"), sizeReset.second)
        assertEquals(resolve(EntryOverrides()), resolve(chosen.resetSize().resetModel()))
    }

    @Test fun unnumberedRailHasDefaultAndNeverUsesPersonalBusName() {
        val train = EntryOverrides().resolve(null, null, fleet, "bg_voz", "Srbijavoz", listOf("My bus"))
        assertEquals(FieldValue("RVR 412/416", "Rail default"), train.first)
        assertEquals("", train.second.value)
    }

    @Test fun undoMergesCurrentListWithoutRestoringTwiceOrIntoAnotherAccountOrCity() {
        val removed = ModelRemoval("guest", "belgrade", "City", 1)
        val current = listOf("New", "Another")
        val restored = removed.restore("guest", "belgrade", current)
        assertEquals(listOf("New", "City", "Another"), restored)
        assertEquals(current, removed.restore("signed-in", "belgrade", current))
        assertEquals(current, removed.restore("guest", "novi_sad", current))
        assertEquals(restored, removed.restore("guest", "belgrade", restored))
        assertEquals(listOf("CITY"), removed.restore("guest", "belgrade", listOf("CITY")))
    }
}
