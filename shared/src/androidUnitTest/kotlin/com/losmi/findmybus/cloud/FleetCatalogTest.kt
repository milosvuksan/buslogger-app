package com.losmi.findmybus.cloud

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.losmi.findmybus.db.FindMyBusDatabase
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.transit.TransitCatalogRepository
import com.losmi.findmybus.util.buildInsightsSummary
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class FleetCatalogTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    private val database = FindMyBusDatabase(driver)
    private val bg = "belgrade"
    private val ns = "novi_sad"
    private val fixture = """{
      "schemaVersion":1,"networkId":"belgrade","version":"fleet-test","sizes":["Compact","Long"],
      "models":[
        {"mode":"bus","name":"Model One","size":"Compact","operatorId":"A","source":"","status":"documented"},
        {"mode":"bus","name":"Model One","size":"Long","operatorId":"B","source":"","status":"documented"},
        {"mode":"tram","name":"Tram One","size":"","operatorId":"","source":"","status":"preset"}],
      "vehicles":[
        {"mode":"bus","operatorId":"A","vehicleId":"П003","model":"Model One","size":"Compact","aliases":["P003"]},
        {"mode":"bus","operatorId":"B","vehicleId":"П003","model":"Model One","size":"Long","aliases":[]}]
    }"""
    @BeforeTest fun setup() { FindMyBusDatabase.Schema.create(driver) }
    @AfterTest fun close() { driver.close() }

    @Test fun publicFetchOfflineReuseAndRejectedUpdates() = runBlocking<Unit> {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/api/findmybus/networks/belgrade/fleet") { call ->
            val body = fixture.toByteArray()
            call.sendResponseHeaders(200, body.size.toLong())
            call.responseBody.use { it.write(body) }
        }
        http.start()
        try {
            val repo = TransitCatalogRepository(database, "http://127.0.0.1:${http.address.port}")
            assertEquals("fleet-test", repo.refreshFleet(bg).version)
            assertFails { repo.installFleet(ns, fixture) }
            assertFails { repo.installFleet(bg, fixture.replace("Compact\",\"Long", "Compact")) }
            assertFails { repo.installFleet(bg, fixture.replace("P003", "П003")) }
            assertFails { repo.installFleet(bg, "{}") }
            assertNull(repo.cachedFleet(ns))
            assertNull(repo.cachedJsonFor(bg))
            val offline = TransitCatalogRepository(database, "")
            assertFails { offline.refreshFleet(bg) }
            assertEquals("fleet-test", offline.cachedFleet(bg)?.version)
        } finally { http.stop(0) }
    }

    @Test fun modeOperatorSizeAndPersonalNames() {
        val catalog = TransitCatalogRepository(database, "").installFleet(bg, fixture)
        assertEquals(listOf("Model One", "My model"), catalog.modelNames("bus", listOf("model one", " My model ")))
        assertEquals(listOf("Tram One"), catalog.modelNames("tram", emptyList()))
        assertEquals("", catalog.sizeFor("bus", "Model One", ""))
        assertEquals("Long", catalog.sizeFor("bus", "Model One", "b"))
        assertNull(catalog.match("bus", "П003", ""))
        assertNull(catalog.match("bus", "П3", "A"))
        assertEquals("П003", catalog.match("bus", "p003", "a")?.vehicleId)
        assertNull(catalog.match("tram", "p003", "A"))
        val entry = JournalEntry("1", "010", busSize = "Long", dateOfSighting = "2026-02-03")
        val summary = buildInsightsSummary(listOf(entry, entry.copy(id="2", networkId=bg, mode="tram", busSize="")))
        assertEquals("Long", summary.sizeCounts.single().label)
    }

    @Test fun offlineSnapshotsUseSameDecoder() {
        val repo = TransitCatalogRepository(database, "")
        val dir = listOf(File("../mobileAssets/network"), File("mobileAssets/network")).first { it.isDirectory }
        for (city in listOf(ns, bg)) {
            val fleet = assertNotNull(repo.bundledFleet(city, File(dir, "fleet-$city.json").readText()))
            assertTrue(fleet.modelNames("bus", emptyList()).isNotEmpty())
            if (city == bg) {
                assertEquals("Solaris Urbino 18", fleet.match("bus", "93006", "")?.model)
                assertEquals("Double", fleet.sizeFor("bus", "Solaris Urbino 18", "GSP"))
            }
        }
    }
}
