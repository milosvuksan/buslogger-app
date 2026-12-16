package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.data.*
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import com.losmi.findmybus.util.LogbookSort
import com.losmi.findmybus.util.LogbookView
import kotlin.test.*

class LogDetailTest {
    private val lineOnly = JournalEntry("1", "", "7", dateOfSighting = "2026-12-14", entryKind = "ride")

    @Test fun legacyAndUnknownLevelsUseRecommendedAndValidLevelsRoundTrip() {
        assertEquals("recommended", NetworkPreferences.decode(null).logDetail)
        assertEquals("recommended", NetworkPreferences.decode("""{"logDetail":"unsupported"}""").logDetail)
        for (detail in LogDetail.entries) {
            val prefs = NetworkPreferences(enabled = cities, defaultNetwork = BG, preferredMode = "tram",
                defaults = mapOf(NS to "collection"), models = listOf("Personal"), logDetail = detail.key)
            assertEquals(prefs, NetworkPreferences.decode(prefs.encode()))
            assertEquals(detail.key, prefs.withCities(listOf(NS)).logDetail)
        }
    }

    @Test fun minimumDefersStationSelectionUntilRequested() {
        for (kind in listOf("ride", "sighting")) {
            val fresh = lineOnly.copy(entryKind = kind, timeOfSighting = "12:34:00")
            assertFalse(LogDetail.MINIMUM.showStopUpFront(fresh))
            assertFalse(LogDetail.MINIMUM.showStopUpFront(fresh.copy(garageNumber = "1038")))
            assertTrue(LogDetail.RECOMMENDED.showStopUpFront(fresh))
            assertTrue(LogDetail.DETAILED.showStopUpFront(fresh))
            val prefilled = fresh.copy(boardingStation = RideStationSelection("s", "Centar"))
            assertTrue(LogDetail.MINIMUM.showStopUpFront(prefilled))
        }
    }

    @Test fun prefilledDetailsAlwaysOpenWhenEditing() {
        val saved = lineOnly.copy(garageNumber = "1038", timeOfSighting = "23:58:00", exitTime = "00:04:00",
            exitNextDay = true, boardingStation = RideStationSelection("a","Centar"), exitStation = RideStationSelection("b","Most"))
        assertFalse(LogDetail.MINIMUM.showNumber(lineOnly))
        assertTrue(LogDetail.RECOMMENDED.showNumber(lineOnly))
        for (detail in LogDetail.entries) {
            assertTrue(detail.showNumber(saved))
            assertTrue(detail.showJourney(saved))
            assertTrue(detail.showJourney(lineOnly.copy(exitTime = "13:10:00")))
            assertTrue(detail.showJourney(lineOnly.copy(boardingStation = saved.boardingStation)))
            assertTrue(detail.showJourney(lineOnly.copy(exitStation = saved.exitStation)))
            assertEquals(detail == LogDetail.DETAILED, detail.showJourney(lineOnly))
        }
        assertEquals("Ride · 2026-12-14", lineOnly.logWhen)
        assertEquals("23:58 → 00:04 (+1 day)", saved.logTime)
    }

    @Test fun newEntriesRequireOnlyALineOrNumberAndUnmarkedLegacyRailRemainsEditable() {
        for (mode in listOf("bus", "tram", "bg_voz")) {
            assertFalse(canLog(mode, " ", ""))
            assertTrue(canLog(mode, "", "7"))
            assertTrue(canLog(mode, "012", ""))
        }
        val legacy = lineOnly.copy(networkId = BG, mode = "bg_voz", lineNumber = "", serviceNumber = "100")
        assertTrue(canLog("bg_voz", "", "", legacy))
        assertFalse(canLog("bus", "", "", legacy))
        assertFalse(canLog("bg_voz", "", "", legacy.copy(lineNumber = "Rail")))
        assertEquals("BG Voz", legacy.logHeading)
        val corridor = legacy.copy(lineNumber = "BG Voz Batajnica–Ovča", lineTitle = "Batajnica–Ovča")
        assertEquals(corridor.lineNumber, corridor.logHeading)
        assertEquals(corridor.lineNumber, corridor.logRoute)
        assertTrue("Service 100" in legacy.logContext)
    }

    @Test fun individualTripsAndGroupedVehiclesKeepTheirOwnSortAndLineOnlyTripsStaySeparate() {
        val older = lineOnly.copy(id = "2", dateOfSighting = "2025-12-15")
        val repeated = listOf(lineOnly.copy(id = "3", garageNumber = "071"), older.copy(id = "4", garageNumber = "071"))
        val all = listOf(older, lineOnly) + repeated
        val defaults = LogbookDisplay()
        assertEquals(lineOnly, defaults.chronological(all).first())
        val byVehicle = defaults.withSort(LogbookSort.OLDEST).copy(byVehicle = true).withSort(LogbookSort.MOST_SIGHTINGS)
        val groups = LogbookView.group(all, byVehicle.sort)
        assertEquals(3, groups.size)
        assertEquals(repeated, groups.first().entries)
        assertEquals("Line 7", lineOnly.logHeading)
        assertEquals("Line 7", lineOnly.copy(networkId = BG).numberLabel)
        val individual = byVehicle.copy(byVehicle = false)
        assertEquals(LogbookSort.OLDEST, individual.sort)
        assertEquals(older, individual.chronological(all).first())
        assertEquals(LogbookSort.MOST_SIGHTINGS, individual.copy(byVehicle = true).sort)
    }
}
