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

        assertEquals("Ride · bus 1234", view.title)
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
    fun settingsCannotBeDeleted() {
        assertFalse(ConflictView.from(conflict(JsonObject(emptyMap()), JsonObject(emptyMap()), type = "settings")).canDelete)
    }
}
