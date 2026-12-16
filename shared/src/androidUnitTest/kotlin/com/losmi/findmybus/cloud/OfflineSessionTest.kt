package com.losmi.findmybus.cloud

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.losmi.findmybus.db.FindMyBusDatabase
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.util.JournalCodec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.*

class OfflineSessionTest {
    private val owner = CloudUser("a", "a@example.com", true)
    private val ns = "account:a"
    private val ride = JournalEntry("e", "120", dateOfSighting = "2026-11-06", entryKind = "ride")
    private val journal = Journal("j", "Trips", listOf(ride))
    private val credentials = object : SecureTokenStore {
        val data = mutableMapOf<String, String>()
        override fun read(key: String) = data[key]
        override fun write(key: String, value: String) { data[key] = value }
        override fun remove(key: String) { data.remove(key) }
    }
    private val api = FakeApi()
    private lateinit var store: OfflineJournalStore
    private lateinit var driver: JdbcSqliteDriver

    @BeforeTest fun setup() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        FindMyBusDatabase.Schema.create(driver)
        store = OfflineJournalStore(FindMyBusDatabase(driver))
        credentials.write("pocketbase_auth_token", "a")
        credentials.write("pocketbase_auth_user", Json.encodeToString(owner))
        store.replaceJournals(ns, listOf(journal), false)
    }

    @AfterTest fun close() { driver.close() }

    private fun client() = CloudSyncRepository(api, store, credentials, "test", "android").also {
        it.restoreCachedSession()
    }

    @Test fun offlineStartupPreservesAccountAndSyncsWhenBackOnline() = runBlocking<Unit> {
        val cloud = client()
        assertEquals(ns, cloud.activeNamespace)
        assertEquals(listOf(journal), store.loadJournals(cloud.activeNamespace))
        api.refreshError = IllegalStateException("offline")
        assertFalse(cloud.restoreSession())
        assertIs<SyncStatus.Error>(cloud.syncStatus.value)
        assertEquals(ns, cloud.activeNamespace)
        val edited = journal.copy(entries = listOf(ride.copy(entryKind = "sighting")))
        store.replaceJournals(cloud.activeNamespace, listOf(edited), true)
        assertFails { cloud.sync() }
        assertTrue(api.sent.isEmpty())
        assertTrue(cloud.hasPendingChanges())
        assertFalse(store.hasData("guest"))

        api.refreshError = null
        cloud.sync()
        assertEquals("sighting", api.sent.single().payload["entryKind"]?.jsonPrimitive?.content)
        assertFalse(cloud.hasPendingChanges())
        assertIs<SyncStatus.Synced>(cloud.syncStatus.value)
        assertNull(credentials.read("pocketbase_auth_token"))
        assertNull(credentials.read("pocketbase_auth_user"))
        val rebooted = client()
        assertEquals(ns, rebooted.activeNamespace)
        assertEquals(listOf(edited), store.loadJournals(rebooted.activeNamespace))
        rebooted.signOut()
        assertEquals("guest", client().activeNamespace)
        assertFalse(store.hasData(ns))
    }

    @Test fun expiredRefreshHidesAccountAndOnlyItsOwnerCanReplayTheQueue() = runBlocking<Unit> {
        val cloud = client()
        store.replaceJournals(ns, listOf(journal.copy(name = "Private")), true)
        api.refreshError = PocketBaseException(401, "Expired")
        assertFalse(cloud.restoreSession())
        assertEquals("guest", cloud.activeNamespace)
        assertEquals("guest", client().activeNamespace)
        assertTrue(store.loadJournals("guest").isEmpty())
        assertTrue(store.pendingMutations(ns).isNotEmpty())
        api.refreshError = null
        cloud.signIn("b", "password")
        assertTrue(store.loadJournals(cloud.activeNamespace).isEmpty())
        assertTrue(api.sent.isEmpty())
        cloud.signOut()
        cloud.signIn("a", "password")
        assertEquals("Private", api.sent.single().payload["name"]?.jsonPrimitive?.content)
        assertFalse(cloud.hasPendingChanges())
    }

    @Test fun accountMismatchAndRejectedSyncNeverMoveChangesToGuest() = runBlocking<Unit> {
        val cloud = client()
        api.identity = "b"
        assertFalse(cloud.restoreSession())
        assertIs<AuthState.Guest>(cloud.authState.value)
        assertTrue(api.sent.isEmpty())
        api.identity = "a"
        cloud.signIn("a", "password")
        store.replaceJournals(ns, listOf(journal.copy(name = "Offline edits")), true)
        api.syncError = PocketBaseException(403, "Denied")
        assertFailsWith<PocketBaseException> { cloud.sync() }
        assertEquals("guest", cloud.activeNamespace)
        assertFalse(store.hasData("guest"))
        assertEquals(1, store.pendingMutations(ns).size)
    }

    @Test fun staleRepliesAfterSignOutCannotRestorePrivateState() = runBlocking<Unit> {
        val cloud = client()
        val start = CompletableDeferred<Unit>()
        val end = CompletableDeferred<Unit>()
        api.beforeRefresh = { start.complete(Unit); end.await() }
        val job = launch { cloud.sync() }
        start.await()
        cloud.signOut()
        end.complete(Unit)
        job.join()
        assertEquals("guest", client().activeNamespace)
        assertEquals("guest", cloud.activeNamespace)
        assertIs<SyncStatus.Disabled>(cloud.syncStatus.value)
        assertFalse(store.hasData(ns))
    }

    @Test fun reconnectPullsQueuedChangesAndNotifiesTheUi() = runBlocking<Unit> {
        val cloud = client()
        assertTrue(cloud.restoreSession())
        val updated = journal.copy(name = "Awaiting reconnect")
        store.replaceJournals(ns, listOf(updated), true)
        val changed = CompletableDeferred<Unit>()
        val job = launch { cloud.watchRealtime { changed.complete(Unit) } }
        withTimeout(2_000) { changed.await() }
        job.cancelAndJoin()
        assertEquals("Awaiting reconnect", api.sent.single().payload["name"]?.jsonPrimitive?.content)
        assertEquals(listOf(updated), store.loadJournals(ns))
        assertFalse(cloud.hasPendingChanges())
    }

    @Test fun rejectedOrLatePullCannotRecreateSignedOutData() = runBlocking<Unit> {
        val cloud = client()
        assertTrue(cloud.restoreSession())
        val start = CompletableDeferred<Unit>()
        val end = CompletableDeferred<Unit>()
        api.beforeSync = { start.complete(Unit); end.await() }
        store.replaceJournals(ns, listOf(journal.copy(name = "Pending")), true)
        val job = launch { cloud.sync() }
        withTimeout(2_000) { start.await() }
        cloud.signOut()
        end.complete(Unit)
        job.join()
        assertFalse(store.hasData(ns))
        assertFalse(store.hasData("guest"))
        assertEquals("guest", cloud.activeNamespace)
        assertIs<SyncStatus.Disabled>(cloud.syncStatus.value)
    }

    @Test fun legacyImportsPreserveUnknownAndOldServersCannotAcknowledgeKindChanges() = runBlocking<Unit> {
        val imported = JournalCodec.decodeJournal("""{"id":"j","name":"Trips","entries":[{"id":"e","garageNumber":"120"}]}""")
        assertEquals("unknown", imported.entries.single().entryKind)
        assertEquals(journal, JournalCodec.decodeJournal(JournalCodec.encodeJournal(journal)))
        assertFails { JournalCodec.decodeJournal(JournalCodec.encodeJournal(journal).replace("\"ride\"", "\"bad\"")) }
        val cloud = client()
        val unknown = journal.copy(entries = listOf(ride.copy(entryKind = "unknown")))
        store.replaceJournals(ns, listOf(unknown), true)
        api.supportsKind = false
        assertFails { cloud.sync() }
        assertTrue(api.sent.isEmpty())
        assertTrue(cloud.hasPendingChanges())
        assertEquals(listOf(unknown), store.loadJournals(ns))
        api.supportsKind = true
        cloud.sync()
        assertEquals("unknown", api.sent.single().payload["entryKind"]?.jsonPrimitive?.content)
    }

    @Test fun startAndFinishOfflineReplayInOrderAfterServerUpdate() = runBlocking<Unit> {
        val cloud = client()
        val open = ride.copy(timeOfSighting = "13:12:00", isOpen = true)
        val ended = open.copy(isOpen = false, exitTime = "13:27:00")
        for (edit in listOf(open, ended)) {
            val changed = journal.copy(entries = listOf(edit))
            assertEquals(changed, JournalCodec.decodeJournal(JournalCodec.encodeJournal(changed)))
            store.replaceJournals(ns, listOf(changed), true)
            assertEquals(edit, store.loadJournals(ns).single().entries.single())
        }
        assertFails { cloud.sync() }
        assertTrue(api.sent.isEmpty())
        api.supportsOpenLogs = true
        cloud.sync()
        assertEquals(listOf(true, false).map { JsonPrimitive(it) }, api.sent.map { it.payload["isOpen"] })
        assertFalse(cloud.hasPendingChanges())
        assertEquals(ended, store.loadJournals(ns).single().entries.single())
    }

    @Test fun nextDayConfirmationAndClearSurviveOfflineEditsAndOlderServers() = runBlocking<Unit> {
        val legacy = JournalCodec.decodeJournal("""{"id":"j","name":"Trips","entries":[{"id":"e","garageNumber":"120","timeOfSighting":"23:55:01","exitTime":"00:04:05"}]}""")
        assertFalse(legacy.entries.single().exitNextDay)
        val cloud = client()
        val clocks = ride.copy(timeOfSighting = "23:55:01", exitTime = "00:04:05")
        val unconfirmed = journal.copy(entries = listOf(clocks))
        store.replaceJournals(ns, listOf(unconfirmed), true)
        cloud.sync()
        assertFalse("exitNextDay" in api.sent.single().payload)
        assertEquals(listOf(unconfirmed), store.loadJournals(ns))

        for (confirmed in listOf(true, false)) {
            val edited = journal.copy(entries = listOf(clocks.copy(exitNextDay = confirmed)))
            assertEquals(edited, JournalCodec.decodeJournal(JournalCodec.encodeJournal(edited)))
            store.replaceJournals(ns, listOf(edited), true)
            api.sent.clear()
            api.supportsNextDay = false
            assertFails { cloud.sync() }
            assertTrue(api.sent.isEmpty())
            assertEquals(JsonPrimitive(confirmed), store.pendingMutations(ns).single().payload["exitNextDay"])
            assertEquals(listOf(edited), store.loadJournals(ns))
            api.supportsNextDay = true
            cloud.sync()
            assertEquals(JsonPrimitive(confirmed), api.sent.single().payload["exitNextDay"])
            assertFalse(cloud.hasPendingChanges())
            assertEquals(listOf(edited), store.loadJournals(ns))
        }
    }

    @Test fun serverRollbackCannotAcknowledgeNetworkEditsOrReplaceMixedSnapshots() = runBlocking<Unit> {
        val cloud = client()
        val changed = journal.copy(entries = listOf(ride.copy(networkId = "belgrade")))
        store.replaceJournals(ns, listOf(changed), true)
        api.supportsNetworks = false
        assertFails { cloud.sync() }
        assertTrue(cloud.hasPendingChanges())
        assertTrue(api.sent.isEmpty())
        api.supportsNetworks = true
        cloud.sync()
        assertFalse(cloud.hasPendingChanges())
        assertEquals(listOf(changed), store.loadJournals(ns))
        api.supportsNetworks = false
        assertFails { cloud.sync() }
        assertEquals("The server needs the network update.", assertFails { cloud.restoreVersion("v1") }.message)
        assertEquals("The server needs the network update.", assertFails { cloud.resolveConflict("c1", "local") }.message)
        assertEquals(listOf(changed), store.loadJournals(ns))
    }

    @Test fun publicNetworksRequireExplicitSupportAndPreserveLatestWebBio() = runBlocking<Unit> {
        val cloud = client()
        val bridge = JournalSyncBridge(store, cloud)
        val initial = Json.decodeFromString<PublicSettings>(bridge.publicSettingsJson())
        assertEquals(listOf("novi_sad"), initial.publicNetworks)
        val edited = initial.copy(username = "Spotter", isPublic = true, publicNetworks = listOf("belgrade"))
        val request = Json.encodeToString(edited)
        api.publicProfile = JsonObject(api.publicProfile - "publicNetworks")
        assertFails { bridge.publicSettingsJson() }
        assertFails { bridge.savePublicSettingsJson(request) }
        assertEquals(0, api.profileWrites)
        val latest = initial.copy(bio = "Edited online", displayName = "New display name")
        api.publicProfile = Json.encodeToJsonElement(PublicSettings.serializer(), latest).jsonObject
        assertFails { bridge.savePublicSettingsJson(Json.encodeToString(edited.copy(publicNetworks = emptyList()))) }
        assertFails { bridge.savePublicSettingsJson(Json.encodeToString(edited.copy(publicNetworks = listOf("other")))) }
        assertFails { bridge.savePublicSettingsJson(Json.encodeToString(edited.copy(username = ""))) }
        assertEquals(0, api.profileWrites)
        val result = Json.decodeFromString<PublicSettings>(bridge.savePublicSettingsJson(request))
        assertEquals(edited.copy(username = "spotter", bio = latest.bio, displayName = latest.displayName), result)
        assertEquals(1, api.profileWrites)
        assertFalse(cloud.savePublicSettings(result.copy(isPublic = false, publicNetworks = emptyList())).isPublic)
        assertEquals(2, api.profileWrites)
        cloud.signOut()
        assertFails { bridge.savePublicSettingsJson(request) }
        assertEquals(2, api.profileWrites)
    }

    @Test fun sharingRequiresVerifiedCurrentSession() = runBlocking<Unit> {
        val cloud = client()
        api.verified = false
        assertFails { cloud.publicSettings() }
        assertEquals(0, api.profileReads)
        api.verified = true
        cloud.sync()
        val profile = cloud.publicSettings()
        api.beforeProfileRead = { cloud.signOut() }
        assertFails { cloud.savePublicSettings(profile) }
        assertEquals(0, api.profileWrites)
    }

    private class FakeApi : CloudApi {
        var verified = true
        var profileWrites = 0
        var profileReads = 0
        var beforeProfileRead: () -> Unit = {}
        var publicProfile = Json.parseToJsonElement(
            """{"username":"","displayName":"Name","bio":"Bio","isPublic":false,"publicNetworks":["novi_sad"]}"""
        ).jsonObject
        override suspend fun publicSettings(token: String): JsonObject {
            profileReads++
            beforeProfileRead()
            return publicProfile
        }
        override suspend fun savePublicSettings(token: String, settings: PublicSettings): JsonObject {
            profileWrites++
            publicProfile = Json.encodeToJsonElement(PublicSettings.serializer(), settings).jsonObject
            return publicProfile
        }

        var identity = "a"
        var beforeRefresh: suspend () -> Unit = {}
        var beforeSync: suspend () -> Unit = {}
        var refreshError: Exception? = null
        var syncError: Exception? = null
        var supportsNetworks = true
        var supportsKind = true
        var supportsNextDay = false
        var supportsOpenLogs = false
        val sent = mutableListOf<SyncMutation>()

        override suspend fun refresh(token: String): AuthResponse {
            beforeRefresh()
            refreshError?.let { throw it }
            return AuthResponse(token, CloudUser(identity, verified = verified))
        }
        override suspend fun signIn(email: String, password: String) = AuthResponse(email, CloudUser(email, verified = true))
        override suspend fun sync(token: String, body: SyncRequest): SyncResponse {
            beforeSync()
            syncError?.let { throw it }
            sent.addAll(body.mutations)
            val current = body.cursor + body.mutations.size
            return SyncResponse(
                cursor = current, supportsNetworks = supportsNetworks, supportsOpenLogs = supportsOpenLogs, supportsEntryKind = supportsKind, supportsExitNextDay = supportsNextDay,
                results = body.mutations.map { MutationResult(revision = 1) },
                changes = body.mutations.map { SyncChange(current, it.entityType, it.entityId, it.operation, 1, it.payload) }
            )
        }

        override suspend fun register(email: String, password: String, displayName: String, logDetail: String): CloudUser = error("unused")
        override suspend fun requestVerification(email: String) = error("unused")
        override suspend fun requestPasswordReset(email: String) = error("unused")
        override suspend fun history(token: String, journalId: String, page: Int): HistoryResponse = error("unused")
        override suspend fun restore(token: String, versionId: String, deviceId: String) = error("unused")
        override suspend fun resolveConflict(token: String, conflictId: String, choice: String, deviceId: String) = error("unused")
        override suspend fun watchSyncEvents(token: String, onInvalidated: suspend () -> Unit) {
            onInvalidated()
            awaitCancellation()
        }
    }
}
