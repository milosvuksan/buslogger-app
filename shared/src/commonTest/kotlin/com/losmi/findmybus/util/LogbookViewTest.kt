package com.losmi.findmybus.util

import com.losmi.findmybus.model.JournalEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogbookViewTest {
    private val entries = listOf(
        JournalEntry(id = "1", garageNumber = "10", dateOfSighting = "2026-03-01"),
        JournalEntry(id = "2", garageNumber = "2", dateOfSighting = "2026-01-15"),
        JournalEntry(id = "3", garageNumber = "2", dateOfSighting = "2026-02-20"),
        JournalEntry(id = "4", garageNumber = "P5", dateOfSighting = "2025-12-31")
    )

    private fun order(sort: LogbookSort) = LogbookView.group(entries, sort).map { it.garageNumber }

    @Test
    fun sortsByGarageNumberNumerically() {
        assertEquals(listOf("2", "10", "P5"), order(LogbookSort.GARAGE_ASC))
        assertEquals(listOf("10", "2", "P5"), order(LogbookSort.GARAGE_DESC))
    }

    @Test
    fun sortsByDateAndCount() {
        assertEquals(listOf("10", "2", "P5"), order(LogbookSort.NEWEST))
        assertEquals(listOf("P5", "2", "10"), order(LogbookSort.OLDEST))
        assertEquals(listOf("2", "10", "P5"), order(LogbookSort.MOST_SIGHTINGS))
        assertEquals(listOf("10", "P5", "2"), order(LogbookSort.FEWEST_SIGHTINGS))
    }

    @Test
    fun groupsKeepNewestSightingFirst() {
        assertEquals(listOf("3", "2"), LogbookView.group(entries, LogbookSort.GARAGE_ASC).first().entries.map { it.id })
    }

    @Test
    fun rangesMatchActivityChartIncludingTodayAndExcludingFutureDates() {
        val today = "2024-03-01"
        val rides = listOf("2024-02-23", "2024-02-24", "2024-02-29", today, "2024-03-02", "invalid")
            .map { JournalEntry(garageNumber = "1", dateOfSighting = it) }
        val week = rides.filter { LogbookView.inDateRange(it, LogbookDateRange.LAST_7_DAYS, today) }
        assertEquals(listOf("2024-02-24", "2024-02-29", today), week.map { it.dateOfSighting })
        assertEquals(buildDailyActivity(rides, 7, today).sumOf { it.value }, week.size)
        assertTrue(rides.all { LogbookView.inDateRange(it, LogbookDateRange.ALL, today) })
    }

    @Test
    fun filtersByDateRange() {
        val recent = JournalEntry(garageNumber = "1", dateOfSighting = "2026-02-25")
        val old = JournalEntry(garageNumber = "1", dateOfSighting = "2025-01-01")
        assertTrue(LogbookView.inDateRange(recent, LogbookDateRange.LAST_7_DAYS, today = "2026-03-01"))
        assertFalse(LogbookView.inDateRange(old, LogbookDateRange.LAST_YEAR, today = "2026-03-01"))
        assertTrue(LogbookView.inDateRange(old, LogbookDateRange.ALL, today = "2026-03-01"))
    }
}
