package com.losmi.findmybus.util

import com.losmi.findmybus.model.JournalEntry
import kotlin.test.Test
import kotlin.test.assertEquals

class JournalAnalyticsTest {
    @Test
    fun dailyActivityCoversWindowOldestFirst() {
        val entries = listOf(
            JournalEntry(garageNumber = "1", dateOfSighting = "2026-03-01"),
            JournalEntry(garageNumber = "2", dateOfSighting = "2026-03-01"),
            JournalEntry(garageNumber = "3", dateOfSighting = "2026-02-27"),
            JournalEntry(garageNumber = "4", dateOfSighting = "2026-02-20"),
            JournalEntry(garageNumber = "5", dateOfSighting = "not a date")
        )

        val activity = buildDailyActivity(entries, days = 4, today = "2026-03-01")

        assertEquals(listOf("2026-02-26", "2026-02-27", "2026-02-28", "2026-03-01"), activity.map { it.label })
        assertEquals(listOf(0, 1, 0, 2), activity.map { it.value })
    }

    @Test
    fun dailyActivityHandlesBadInput() {
        assertEquals(emptyList(), buildDailyActivity(emptyList(), days = 0, today = "2026-03-01"))
        assertEquals(emptyList(), buildDailyActivity(emptyList(), days = 7, today = "garbage"))
    }

    @Test
    fun newBusesOnlyCountsFirstRidesInWindow() {
        val entries = listOf(
            JournalEntry(garageNumber = "1001", dateOfSighting = "2026-02-25"),
            JournalEntry(garageNumber = "1001", dateOfSighting = "2026-01-10"),
            JournalEntry(garageNumber = "1002", dateOfSighting = "2026-02-27"),
            JournalEntry(garageNumber = "1002", dateOfSighting = "2026-03-01"),
            JournalEntry(garageNumber = "1003", dateOfSighting = "2026-03-01"),
            JournalEntry(garageNumber = "1004", dateOfSighting = "2026-03-02")
        )

        assertEquals(2, countNewBuses(entries, days = 7, today = "2026-03-01"))
        assertEquals(0, countNewBuses(entries, days = 0, today = "2026-03-01"))
    }
}
