package com.losmi.findmybus.cloud

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.losmi.findmybus.db.FindMyBusDatabase
import com.losmi.findmybus.model.*
import com.losmi.findmybus.transit.*
import kotlinx.serialization.json.*
import kotlin.test.*

class StationStorageTest {
    private fun database(): Pair<JdbcSqliteDriver, FindMyBusDatabase> {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        FindMyBusDatabase.Schema.create(driver)
        return driver to FindMyBusDatabase(driver)
    }
    private val station = RideStationSelection("nsmart:station:1", "Old name", catalogVersion = "v1", routeVariantId = "v", sequence = 0)
    private val ride = JournalEntry(id = "e", garageNumber = "1234", dateOfSighting = "2020-01-01")

    @Test fun legacyDatabaseMigrationKeepsIdsRevisionsAndQueuedMutations() {
        val (driver, db) = database()
        try {
            // The schema before any of the optional time/station migrations.
            for (column in listOf("is_open", "service_number", "route_id", "vehicle_id", "operator_id", "mode", "network_id", "exit_next_day", "entry_kind", "boarding_station_json", "exit_station_json", "time_of_sighting", "exit_time")) {
                driver.execute(null, "ALTER TABLE local_entry DROP COLUMN $column", 0)
            }
            driver.execute(null, "DROP TABLE network_catalog_cache", 0)
            driver.execute(null, "ALTER TABLE local_settings DROP COLUMN network_preferences", 0)
            driver.execute(null, "ALTER TABLE local_journal DROP COLUMN network_id", 0)
            driver.execute(null, "INSERT INTO local_journal(namespace,id,name,revision) VALUES ('account:u','j','Legacy',8)", 0)
            driver.execute(null, "INSERT INTO local_entry(namespace,id,journal_id,garage_number,line_number,line_title,bus_model,bus_size,date_of_sighting,revision) VALUES ('account:u','e','j','1234','','','','','2020-01-01',7)", 0)
            db.findMyBusQueries.insertPendingMutation("old-mutation", "account:u", "entry", "e", "upsert", 7, """{"garageNumber":"1234"}""", "2020-01-01")
            FindMyBusDatabase.Schema.migrate(driver, 1, FindMyBusDatabase.Schema.version)
            val store = OfflineJournalStore(db)
            val entry = store.loadJournals("account:u").single().entries.single()
            assertEquals(ride, entry)
            assertEquals(7L, db.findMyBusQueries.selectEntryById("account:u", "e").executeAsOne().revision)
            val pending = store.pendingMutations("account:u").single()
            assertEquals("old-mutation", pending.mutationId)
            assertFalse(pending.payload.containsKey("boardingStation"))
            assertFalse(pending.payload.containsKey("entryKind"))
            assertFalse(pending.payload.containsKey("exitNextDay"))
            store.replaceJournals("account:u", store.loadJournals("account:u"), true)
            assertEquals(1, store.pendingMutations("account:u").size)
        } finally { driver.close() }
    }

    @Test fun endpointOnlyEditsClearsCloudChangesAndTombstonesRoundTrip() {
        val (driver, db) = database()
        try {
            val store = OfflineJournalStore(db)
            fun save(entry: JournalEntry) = store.replaceJournals("a", listOf(Journal("j", "Trips", listOf(entry))), true)
            save(ride)
            assertFalse(store.hasStationSelections("a"))
            store.markMutationsProcessed(store.pendingMutations("a").map { it.mutationId })
            save(ride.copy(boardingStation = station))
            assertTrue(store.hasStationSelections("a"))
            val edit = store.pendingMutations("a").single()
            assertEquals("entry", edit.entityType)
            assertEquals("Old name", edit.payload["boardingStation"]!!.jsonObject["nameSnapshot"]!!.jsonPrimitive.content)
            assertEquals(JsonNull, edit.payload["exitStation"])
            store.markMutationsProcessed(listOf(edit.mutationId))
            save(ride)
            assertEquals(JsonNull, store.pendingMutations("a").single().payload["boardingStation"])
            store.markMutationsProcessed(store.pendingMutations("a").map { it.mutationId })
            val payload = JsonObject(edit.payload + ("exitStation" to edit.payload.getValue("boardingStation")))
            store.applyChanges("a", listOf(SyncChange(1, "entry", "e", "upsert", 4, payload)))
            val loaded = store.loadJournals("a").single().entries.single()
            assertEquals(station, loaded.boardingStation)
            assertEquals(station, loaded.exitStation)
            assertFails { store.applyChanges("a", listOf(SyncChange(2, "entry", "e", "upsert", 5, JsonObject(payload + ("boardingStation" to JsonObject(emptyMap())))))) }
            assertEquals(loaded, store.loadJournals("a").single().entries.single())
            save(loaded)
            assertTrue(store.pendingMutations("a").isEmpty())
            store.replaceJournals("a", listOf(Journal("j", "Trips")), true)
            val deletion = store.pendingMutations("a").single()
            assertEquals("delete", deletion.operation)
            assertEquals(4L, deletion.baseRevision)
            assertEquals(edit.payload["boardingStation"], deletion.payload["boardingStation"])
        } finally { driver.close() }
    }

    @Test fun guestMergeAndFailedCatalogUpdateKeepSnapshots() {
        val (driver, db) = database()
        try {
            val store = OfflineJournalStore(db)
            store.replaceJournals("guest", listOf(Journal("j", "Trips", listOf(ride.copy(exitStation = station)))), false)
            store.mergeNamespace("guest", "account:u")
            assertEquals(station, store.loadJournals("account:u").single().entries.single().exitStation)
            assertFalse(store.hasData("guest"))
            val repository = TransitCatalogRepository(db, "https://invalid.example")
            val catalog = """{"schemaVersion":1,"version":"v1","stations":[{"id":"s","name":"Old","searchText":"old"}],"routes":[],"routeVariants":[]}"""
            repository.installValidated(catalog)
            assertFails { repository.installValidated(catalog.replace("\"schemaVersion\":1", "\"schemaVersion\":99")) }
            assertEquals(catalog, repository.cachedJson())
            repository.installValidated(catalog.replace("\"v1\"", "\"v2\"").replace("Old", "Renamed"))
            assertEquals(station, store.loadJournals("account:u").single().entries.single().exitStation)
        } finally { driver.close() }
    }
}
