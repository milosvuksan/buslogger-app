package com.losmi.findmybus.cloud

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConflictViewTest {
    private fun json(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { it.first to JsonPrimitive(it.second) })

    private fun conflict(local: JsonObject, cloud: JsonObject, type: String = "entry") =
        SyncConflict("c1", type, "e1", 1, local, cloud)

    @Test
    fun localDeleteAgainstCloudEditOffersDeleteOrKeep() {
        val view = ConflictView.from(conflict(
            json("garageNumber" to "1234", "deletedAt" to "2026-10-01T10:00:00Z"),
            json("garageNumber" to "1234", "lineNumber" to "7A", "dateOfSighting" to "2026-10-01")
        ))

        assertEquals("Entry · bus 1234", view.title)
        assertTrue(view.localDeleted)
        assertFalse(view.cloudDeleted)
        assertEquals("deleted", view.localSummary)
        assertEquals("line 7A · 2026-10-01", view.cloudSummary)
    }

    @Test
    fun missingCloudCopyCountsAsDeleted() {
        val view = ConflictView.from(conflict(json("name" to "Main"), JsonObject(emptyMap()), type = "journal"))

        assertEquals("Collection · Main", view.title)
        assertTrue(view.cloudDeleted)
        assertEquals("missing", view.cloudSummary)
    }

    @Test
    fun timeOnlyDifferencesAreVisible() {
        val view = ConflictView.from(conflict(
            json("dateOfSighting" to "2026-11-06", "timeOfSighting" to "08:15:32"),
            json("dateOfSighting" to "2026-11-06", "timeOfSighting" to "09:30:00")
        ))
        assertEquals("2026-11-06 · boarded 08:15:32", view.localSummary)
        assertEquals("2026-11-06 · boarded 09:30:00", view.cloudSummary)
    }

    @Test
    fun exitTimeOnlyDifferencesAreVisible() {
        val view = ConflictView.from(conflict(
            json("timeOfSighting" to "08:00:00", "exitTime" to "08:15:32"),
            json("timeOfSighting" to "08:00:00", "exitTime" to "08:30:00")
        ))
        assertEquals("boarded 08:00:00 · exited 08:15:32", view.localSummary)
        assertEquals("boarded 08:00:00 · exited 08:30:00", view.cloudSummary)
    }

    @Test
    fun overnightConfirmationIsVisibleEvenWithIdenticalClocks() {
        val clocks = json("timeOfSighting" to "23:59:00", "exitTime" to "00:15:32")
        val view = ConflictView.from(conflict(
            JsonObject(clocks + ("exitNextDay" to JsonPrimitive(false))),
            JsonObject(clocks + ("exitNextDay" to JsonPrimitive(true)))
        ))
        assertFalse(view.localSummary.contains("next day"))
        assertTrue(view.cloudSummary.contains("next day"))
    }

    @Test
    fun kindOnlyDifferencesAreVisible() {
        val view = ConflictView.from(conflict(json("entryKind" to "ride"), json("entryKind" to "sighting")))
        assertEquals("Ride", view.localSummary)
        assertEquals("Sighting", view.cloudSummary)
    }

    @Test
    fun settingsCannotBeDeleted() {
        assertFalse(ConflictView.from(conflict(JsonObject(emptyMap()), JsonObject(emptyMap()), type = "settings")).canDelete)
    }
}
