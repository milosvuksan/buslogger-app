package com.losmi.findmybus.cloud

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.losmi.findmybus.db.FindMyBusDatabase
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class SyncPageTest {
    private val ns = "account:a"
    private val ride = JournalEntry("e", "123", dateOfSighting = "2026-05-24")
    private val trips = Journal("j", "Trips", listOf(ride))

    private fun withStore(test: (OfflineJournalStore) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            FindMyBusDatabase.Schema.create(driver)
            test(OfflineJournalStore(FindMyBusDatabase(driver)))
        } finally {
            driver.close()
        }
    }

    @Test fun malformedFullPageAndMissingAcknowledgmentsLeaveDataAndQueueIntact() = withStore { store ->
        assertFails { Json.decodeFromString<SyncResponse>("""{"cursor":13,"fullResync":true}""") }
        store.replaceJournals(ns, listOf(trips), true)
        store.updateSyncMetadata(ns, 12)
        val sent = store.pendingMutations(ns)
        val broken = SyncChange(13, "entry", "e", "upsert", 1, buildJsonObject {
            put("journalId", "j")
            put("boardingStation", JsonObject(emptyMap()))
        })
        val ack = MutationResult(revision = 1)
        for (page in listOf(
            SyncResponse(13, fullResync = true, changes = listOf(broken), results = listOf(ack, ack)),
            SyncResponse(13, fullResync = true, changes = listOf(broken.copy(payload = JsonObject(emptyMap()))), results = listOf(ack, ack)),
            SyncResponse(13, fullResync = true, changes = emptyList(), results = listOf(ack)),
            SyncResponse(13, fullResync = true, changes = emptyList(), results = listOf(ack, MutationResult()))
        )) {
            assertFails { store.commitSyncPage(ns, sent, page) }
            assertEquals(listOf(trips), store.loadJournals(ns))
            assertEquals(sent, store.pendingMutations(ns))
            assertEquals(12L, store.cursor(ns))
        }
    }

    @Test fun newerLocalEditsSurviveSnapshotsAndIncrementalPages() = withStore { store ->
        store.replaceJournals(ns, listOf(trips), true)
        val sent = store.pendingMutations(ns)
        val changes = sent.map { SyncChange(2, it.entityType, it.entityId, "upsert", 1, it.payload) }
        val edited = trips.copy(name = "Renamed", entries = listOf(ride.copy(lineNumber = "3A")))
        store.replaceJournals(ns, listOf(edited), true)
        val preferences = LocalSettings("j", emptyList(), listOf("Model"))
        store.saveSettings(ns, preferences, true)
        val remote = changes + SyncChange(3, "settings", "a", "upsert", 1)
        store.commitSyncPage(ns, sent, SyncResponse(
            3, fullResync = true, changes = remote,
            results = sent.map { MutationResult(duplicate = true, revision = 1) }
        ))
        assertEquals(listOf(edited), store.loadJournals(ns))
        assertEquals(preferences, store.loadSettings(ns))
        assertEquals(3L, store.cursor(ns))
        store.commitSyncPage(ns, emptyList(), SyncResponse(4, changes = remote))
        assertEquals(listOf(edited), store.loadJournals(ns))
        assertEquals(preferences, store.loadSettings(ns))
        val remaining = store.pendingMutations(ns)
        assertEquals(3, remaining.size)
        assertTrue(remaining.filter { it.entityType != "settings" }.all { it.baseRevision == 1L })
        val final = remaining.map { SyncChange(5, it.entityType, it.entityId, "upsert", 2, it.payload) }
        store.commitSyncPage(ns, remaining, SyncResponse(
            5, changes = final, results = remaining.map { MutationResult(revision = 2) }
        ))
        assertTrue(store.pendingMutations(ns).isEmpty())
        assertEquals(listOf(edited), store.loadJournals(ns))
        assertEquals(preferences.copy(revision = 2), store.loadSettings(ns))
        assertEquals(5L, store.cursor(ns))
    }

    @Test fun olderServerOnlyRetainsKnownOpenRidesUntilExit() = withStore { store ->
        val open = ride.copy(entryKind = "ride", timeOfSighting = "10:00:00", isOpen = true)
        store.replaceJournals(ns, listOf(trips.copy(entries = listOf(open))), false)
        fun page(cursor: Long, exit: String) = SyncResponse(cursor, fullResync = true, changes = listOf(
            SyncChange(1, "journal", "j", "upsert", 1, buildJsonObject { put("name", "Trips") }),
            SyncChange(cursor, "entry", "e", "upsert", cursor, buildJsonObject {
                put("journalId", "j")
                put("garageNumber", "123")
                put("entryKind", "ride")
                put("timeOfSighting", open.timeOfSighting)
                put("exitTime", exit)
            })
        ))
        store.commitSyncPage(ns, emptyList(), page(1, ""))
        assertTrue(store.loadJournals(ns).single().entries.single().isOpen)
        store.commitSyncPage(ns, emptyList(), page(2, "10:25:00"))
        assertEquals(false, store.loadJournals(ns).single().entries.single().isOpen)
    }

    @Test fun olderServerSnapshotsKeepOvernightConfirmationUntilExplicitClear() = withStore { store ->
        val overnight = ride.copy(timeOfSighting = "23:30:00", exitTime = "00:01:00", exitNextDay = true)
        store.replaceJournals(ns, listOf(trips.copy(entries = listOf(overnight))), false)
        val journal = SyncChange(1, "journal", "j", "upsert", 1, buildJsonObject { put("name", "Trips") })
        fun page(cursor: Long, nextDay: Boolean?) = SyncResponse(cursor, fullResync = true,
            supportsExitNextDay = nextDay != null, changes = listOf(journal,
                SyncChange(cursor, "entry", "e", "upsert", cursor, buildJsonObject {
                    put("journalId", "j")
                    put("garageNumber", "123")
                    put("timeOfSighting", overnight.timeOfSighting)
                    put("exitTime", overnight.exitTime)
                    if (nextDay != null) put("exitNextDay", nextDay)
                })
            ))
        store.commitSyncPage(ns, emptyList(), page(1, null))
        assertTrue(store.loadJournals(ns).single().entries.single().exitNextDay)
        store.commitSyncPage(ns, emptyList(), page(2, false))
        assertEquals(false, store.loadJournals(ns).single().entries.single().exitNextDay)
    }
}
