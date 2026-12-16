package com.losmi.findmybus.cloud

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.losmi.findmybus.db.FindMyBusDatabase
import com.losmi.findmybus.model.*
import com.losmi.findmybus.transit.TransitCatalogRepository
import com.losmi.findmybus.util.*
import kotlinx.serialization.json.*
import kotlin.test.*

class NetworkStorageTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    private val database = FindMyBusDatabase(driver)
    private val local = OfflineJournalStore(database)
    private val ns = JournalEntry("n", "1000", "7", entryKind = "ride", dateOfSighting = "2025-03-01")
    private val bg = ns.copy(id = "b", networkId = "belgrade", mode = "tram", operatorId = "GSP", routeId = "belgrade:route:7")
    private val rail = bg.copy(id = "r", garageNumber = "", lineNumber = "Ovča", mode = "bg_voz", serviceNumber = "8010", operatorId = "Srbijavoz", routeId = "")

    @BeforeTest fun setup() { FindMyBusDatabase.Schema.create(driver) }
    @AfterTest fun close() { driver.close() }

    @Test fun registrationSeedsOnlyLogDetailDuringFirstGuestMerge() {
        val guest = LocalSettings(null, emptyList(), emptyList(), networkPreferences =
            """{"enabled":["belgrade"],"models":["My model"],"logDetail":"minimum"}""")
        local.saveSettings("guest", guest, false)
        local.saveSettings("user", guest.copy(networkPreferences = """{"logDetail":"detailed"}"""), false)
        local.mergeNamespace("guest", "user")
        val raw = local.loadSettings("user")!!.networkPreferences
        assertEquals(guest.networkPreferences.replace("minimum", "detailed"), raw)
        assertEquals(raw, local.pendingMutations("user").single().payload["networkPreferences"]?.jsonPrimitive?.content)
        local.saveSettings("guest", guest, false)
        local.mergeNamespace("guest", "user")
        assertEquals(raw, local.loadSettings("user")!!.networkPreferences)
    }

    @Test fun existingAccountKeepsHiddenCitiesAndCollectsGuestPresetsOnce() {
        val account = LocalSettings(null, emptyList(), emptyList(), networkPreferences =
            """{"enabled":["novi_sad"],"defaults":{"novi_sad":"j"},"logDetail":"minimum","models":["Higer"],"lines":[{"number":"860S","title":"Branch"}]}""")
        val guest = account.copy(networkPreferences =
            """{"enabled":["belgrade"],"logDetail":"detailed","models":["higer","Guest","guest"],"lines":[{"title":"Branch","number":"860s"},{"number":"860Š","title":"Branch"}]}""")
        local.saveSettings("user", account, false)
        repeat(2) {
            local.saveSettings("guest", guest, false)
            local.mergeNamespace("guest", "user")
        }
        val merged = local.loadSettings("user")!!.networkPreferences
        assertEquals(
            """{"enabled":["novi_sad"],"defaults":{"novi_sad":"j"},"logDetail":"minimum","models":["Higer","Guest"],"lines":[{"number":"860S","title":"Branch"},{"number":"860Š","title":"Branch"}]}""",
            merged
        )
        assertEquals(merged, local.pendingMutations("user").single().payload["networkPreferences"]?.jsonPrimitive?.content)
        assertNull(local.loadSettings("guest"))
    }

    @Test fun newestUntimedLogRemainsFirstAfterAnEdit() {
        val older = ns.copy(id = "a", garageNumber = "")
        val latest = ns.copy(id = "z", lineNumber = "")
        fun save(vararg entries: JournalEntry) {
            local.replaceJournals("guest", listOf(Journal("j", "Quick", entries.toList())), false)
        }
        save(older)
        save(older, latest)
        assertEquals(latest, local.loadJournals("guest").single().entries.first())
        val updated = older.copy(busModel = "Custom")
        save(latest, updated)
        assertEquals(listOf(latest, updated), local.loadJournals("guest").single().entries)
    }

    @Test fun lineOnlyLogsRoundTripSeparatelyWithoutInventingVehicles() {
        val trips = listOf(ns.copy(garageNumber=""), ns.copy(garageNumber="", id="other"), bg.copy(garageNumber=""))
        val journal = Journal("j", "Quick", trips)
        val snapshot = JournalCodec.decodeJournal(JournalCodec.encodeJournal(journal))
        local.replaceJournals("user", listOf(snapshot), true)
        assertEquals(trips.toSet(), local.loadJournals("user").single().entries.toSet())
        assertEquals(3, LogbookView.group(trips, LogbookSort.NEWEST).size)
        assertEquals(2, buildHomeStats(trips).uniqueLines)
        assertEquals(0, buildHomeStats(trips).uniqueBuses)
        assertTrue(TravelInsights.suggestions(listOf(journal)).isEmpty())
        assertFails { JournalCodec.decodeJournal(JournalCodec.encodeJournal(
            journal.copy(entries = listOf(ns.copy(garageNumber=" ", lineNumber=" ")))
        )) }
    }

    @Test fun syncedSettingsAndIdentityRoundTripWithoutLosingHiddenRows() {
        val journal = Journal("j", "Both", listOf(ns, bg, rail))
        val prefs = LocalSettings("j", emptyList(), emptyList(), networkPreferences = """{"enabled":["belgrade"]}""")
        local.replaceJournals("a", listOf(journal), true)
        local.saveSettings("a", prefs, true)
        val changes = local.pendingMutations("a").map { SyncChange(1, it.entityType, it.entityId, it.operation, 1, it.payload) }
        local.commitSyncPage("b", emptyList(), SyncResponse(1, fullResync = true, changes = changes, supportsNetworks = true))
        assertEquals(prefs.copy(revision = 1), local.loadSettings("b"))
        val snapshot = local.snapshot("b")
        val loaded = snapshot.journals.single()
        assertEquals(journal.entries.toSet(), loaded.entries.toSet())
        assertEquals(loaded, JournalCodec.decodeJournal(JournalCodec.encodeJournal(loaded)))
        local.saveSnapshot("b", snapshot, listOf(loaded.copy(entries = loaded.entries.map {
            if (it.id == bg.id) it.copy(vehicleId = "99") else it
        })))
        assertEquals("99", local.pendingMutations("b").single().payload["vehicleId"]?.jsonPrimitive?.content)
        assertEquals(3, local.loadJournals("b").single().entries.size)
        assertTrue(Json.encodeToJsonElement(SyncRequest("device", "ios")).jsonObject.getValue("supportsNetworks").jsonPrimitive.boolean)
    }

    @Test fun guestMergeSeparatesRestrictedCollectionsEvenWithTheSameName() {
        val a = Journal("a", "Trips", listOf(ns), "novi_sad")
        val b = Journal("b", "Trips", listOf(bg), "belgrade")
        local.replaceJournals("owner", listOf(a), false)
        local.replaceJournals("guest", listOf(b), false)
        local.mergeNamespace("guest", "owner")
        assertEquals(setOf(a,b), local.loadJournals("owner").toSet())
        assertFails { local.replaceJournals("owner", listOf(b.copy(entries = listOf(ns))), true) }
        assertEquals(setOf(a,b), local.loadJournals("owner").toSet())
        assertEquals("", JournalMerge.mergeJournal(a, b).networkId)
    }

    @Test fun catalogRefreshAndValidationAreIndependentPerNetwork() {
        val repo = TransitCatalogRepository(database, "https://invalid.example")
        val nsRaw = """{"schemaVersion":1,"version":"novi-sad-v1","stations":[{"id":"s","name":"Old","searchText":"old"}],"routes":[],"routeVariants":[]}"""
        val bgRaw = """{"schemaVersion":1,"networkId":"belgrade","version":"belgrade-v1","stations":[{"id":"belgrade:stop:1","name":"Centar","searchText":"centar"}],"routes":[{"mode":"tram","id":"belgrade:route:1","displayNumber":"1","name":"Centar","variantIds":[]}],"routeVariants":[]}"""
        repo.installValidated(nsRaw)
        repo.installValidated(bgRaw, "belgrade")
        assertFails { repo.installValidated(nsRaw, "belgrade") }
        assertFails { repo.installValidated(bgRaw) }
        assertEquals("tram", repo.cachedFor("belgrade")?.routes?.single()?.mode)
        assertEquals(nsRaw, repo.cachedJson())
    }

    @Test fun sameNumbersDoNotMixModesOperatorsOrNetworksAndUnknownTrainsNeverCountAsVehicles() {
        val trips = listOf(ns, bg, bg.copy(id="2",mode="bus"), bg.copy(id="3",operatorId="Other"), rail)
        val journal = Journal("j","Trips",trips)
        assertEquals(4, buildHomeStats(trips).uniqueBuses)
        assertEquals(4, buildHomeStats(trips).uniqueLines)
        assertEquals(0, buildHomeStats(trips).repeatRatePercent)
        assertEquals(4, countNewBuses(trips, 1, "2025-03-01"))
        assertEquals(4, TravelInsights.suggestions(listOf(journal)).size)
        assertEquals(4, TravelInsights.summarizeFor(listOf(journal), null, "belgrade").rides)
        assertEquals(5, LogbookView.group(trips, LogbookSort.NEWEST).size)
        assertEquals(4, buildRidePeriods(trips, "2025-03-01").last().buses.size)
        assertEquals("Unknown", buildInsightsSummary(listOf(bg)).topModelLabel)
        assertEquals(bg.copy(garageNumber="1506").vehicleKey, bg.copy(garageNumber="81506").vehicleKey)
    }
}
