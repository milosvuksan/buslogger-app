package com.losmi.findmybus.util

import com.losmi.findmybus.model.JournalEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RideStatsTest {
    private fun ride(date: String, start: String = "08:00", exit: String = "08:10", bus: String = "100", line: String = "4") =
        JournalEntry(garageNumber = bus, dateOfSighting = date, timeOfSighting = start, exitTime = exit, lineNumber = line, entryKind = "ride")

    @Test fun periodsUseMondayAndBoardingDateAcrossYears() {
        val data = listOf(
            ride("2024-02-29"), ride("2024-12-29"),
            ride("2024-12-30", "23:55", "00:05").copy(exitNextDay = true),
            ride("2024-12-31", "23:55", "00:05").copy(exitNextDay = true),
            ride("2025-01-01"), ride("2025-01-02"), ride("2024-02-30")
        )
        val periods = buildRidePeriods(data, "2025-01-01")
        assertEquals(listOf(3, 1, 1, 5), periods.map { it.rides })
        assertEquals(listOf(1800L, 600L, 600L, 3000L), periods.map { it.seconds })
        assertEquals("2024-12-30", periods.first().start)
        assertEquals(1, buildRidePeriods(data, "2024-12-30").first().rides)
        assertEquals(0, buildRidePeriods(data, "2024-12-29")[2].unconfirmed)
    }

    @Test fun onlyConfirmedPositiveSpansCountAndSecondsAreSummedBeforeRounding() {
        val d = "2024-02-29"
        val records = listOf(ride(d,"23:59:30","00:00").copy(exitNextDay = true),
            ride(d,"00:00","00:00:30"), ride(d,"09:30","09:15"), ride(d,"09:00","09:00"),
            ride(d,"","08:00"), ride(d,"24:00","09:10"), ride(d,"10:00",""),
            ride(d).copy(entryKind = "sighting"), ride(d).copy(entryKind = "unknown"))
        val period = buildRidePeriods(records, d).last()
        assertEquals(7, period.rides)
        assertEquals(2, period.timed)
        assertEquals(1, period.unconfirmed)
        assertEquals("1m", period.duration)
        assertEquals("30s", period.average)
        assertEquals("2 rides tied", period.longestDetail)
        assertEquals("", TravelInsights.durationLabel("23:50","00:15",false))
        assertEquals("", TravelInsights.durationLabel("09:00","09:15",true))
        assertEquals("25m", TravelInsights.durationLabel("23:50","00:15",true))
        assertTrue(records.first().rideTimesLabel.endsWith("(+1 day)"))
    }

    @Test fun rankingsSeparateFrequencyCumulativeTimeAndLongestRide() {
        val d = "2025-03-01"
        val data = listOf(ride(d),ride(d),ride(d,"07:10",""),
            ride(d,"11:00","11:25","222","7a"),ride(d,"11:00","11:30","222","7A"),
            ride(d,"15:00","15:40","333",""))
        val result = buildRidePeriods(data, d).last()
        assertEquals("#100 · 3 rides", result.mostRidden)
        assertEquals("#222 · 55m", result.mostTime)
        assertEquals("40m", result.longest)
        assertEquals("#333 · $d", result.longestDetail)
        assertEquals("7A", result.byLineTime.first().label)
        assertEquals(2, result.byLineTime.first().rides)
        assertEquals(1, result.activeDays)
        assertEquals("1h 55m", result.duration)
        assertEquals("23m", result.average)
        assertEquals("2 of 3 timed", result.buses.first().let { "${it.timed} of ${it.rides} timed" })
    }

    @Test fun unknownDurationsAreNeverShownAsZero() {
        val d = "2024-06-10"
        val p = buildRidePeriods(listOf(ride(d, exit = ""),ride(d, exit = "", bus = "200")), d).first()
        assertEquals("2 buses tied · 1 ride", p.mostRidden)
        assertTrue(p.byBusTime.isEmpty())
        assertEquals("—", p.duration)
        assertEquals("—", p.longest)
        assertEquals("—", p.average)
        assertEquals("—", p.mostTime)
        assertEquals(0, buildRidePeriods(emptyList(), d).first().rides)
        assertEquals("2500h 1s", durationText(9000001))
    }
}
