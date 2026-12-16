package com.losmi.findmybus.cloud

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.losmi.findmybus.db.FindMyBusDatabase
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import com.losmi.findmybus.util.JournalCodec
import kotlin.test.*

class JournalSnapshotTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    private val store = OfflineJournalStore(FindMyBusDatabase(driver))

    private val guest = OfflineJournalStore.GUEST_NAMESPACE
    private val account = OfflineJournalStore.accountNamespace("owner")
    private val entry = JournalEntry(
        id = "e", garageNumber = "101", dateOfSighting = "2026-12-02", timeOfSighting = "08:15:00",
        boardingStation = RideStationSelection("s1", "Centar")
    )
    private val journal = Journal("j", "Rides", listOf(entry))

    @BeforeTest fun setup() { FindMyBusDatabase.Schema.create(driver) }
    @AfterTest fun close() { driver.close() }

    @Test fun identicalContentsCannotBeSavedAfterSwitchingAccounts() {
        val guestSnapshot = store.snapshot(guest)
        val ownerSnapshot = store.snapshot(account)
        assertFailsWith<IllegalStateException> { store.saveSnapshot(account, guestSnapshot, listOf(journal)) }
        assertFailsWith<IllegalStateException> { store.saveSnapshot(guest, ownerSnapshot, listOf(journal)) }
        assertFailsWith<IllegalStateException> { store.saveSnapshot("account:other", ownerSnapshot, listOf(journal)) }
        assertTrue(store.pendingMutations(account).isEmpty())
        assertTrue(store.loadJournals(guest).isEmpty())
        assertTrue(store.loadJournals(account).isEmpty())
        assertTrue(store.loadJournals("account:other").isEmpty())
    }

    @Test fun staleEditCannotDeleteNewRidesOrOverwriteRemoteChanges() {
        store.replaceJournals(account, listOf(journal), false)
        val before = store.snapshot(account)
        val remote = journal.copy(entries = listOf(entry.copy(garageNumber = "202"), entry.copy(id = "second")))
        store.replaceJournals(account, listOf(remote), false)
        assertFailsWith<IllegalStateException> {
            store.saveSnapshot(account, before, listOf(journal.copy(name = "Mine")))
        }
        assertEquals(listOf(remote), store.loadJournals(account))
        assertTrue(store.pendingMutations(account).isEmpty())
        store.saveSnapshot(account, store.snapshot(account), listOf(remote.copy(name = "Mine")))
        assertEquals("journal", store.pendingMutations(account).single().entityType)
    }

    @Test fun importingAnExportAsACopyPreservesBothRidesWithoutReusingIds() {
        store.saveSnapshot(guest, store.snapshot(guest), listOf(journal))
        val original = store.snapshot(guest)
        assertEquals(original.journals, JournalCodec.decodeJournals(original.toJson()))
        val imported = JournalCodec.importJournal(JournalCodec.encodeJournal(journal))
        assertNotEquals(journal.id, imported.id)
        val copiedEntry = imported.entries.single()
        assertNotEquals(entry.id, copiedEntry.id)
        assertEquals(entry, copiedEntry.copy(id = entry.id))
        store.saveSnapshot(guest, original, original.journals + imported)
        assertEquals(setOf(journal, imported), store.loadJournals(guest).toSet())
        assertTrue(store.pendingMutations(guest).isEmpty())
    }
}
