package com.losmi.findmybus.util

import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RideTimeTest {
    @Test
    fun editorsRequireARealCalendarDate() {
        assertEquals("2024-02-29", normalizeRideDate(" 2024-02-29 "))
        listOf("", "2025-02-29", "2026-04-31", "2026-2-3", "0000-01-01", "2026-01-01T12:00:00").forEach {
            assertNull(normalizeRideDate(it), it)
        }
    }

    @Test
    fun validatesAndNormalizesManualTime() {
        assertEquals("00:00:00", normalizeRideTime("00:00"))
        assertEquals("23:59:59", normalizeRideTime(" 23:59:59 "))
        assertEquals("08:05:00", normalizeRideTime("08:05"))
        assertEquals("", normalizeRideTime("  "))
        listOf("24:00", "12:60", "12:30:60", "9:05", "12", "12:00 PM", "-1:05", "１２:００").forEach {
            assertNull(normalizeRideTime(it), it)
        }
    }

    @Test
    fun legacyImportsKeepTimeUnknownWhileExportsPreserveSeconds() {
        val old = JournalCodec.decodeJournal("""{"id":"j","name":"Old","entries":[{"id":"e","garageNumber":"1","dateOfSighting":"2026-11-06"}]}""")
        assertEquals("", old.entries.single().timeOfSighting)
        assertEquals("", old.entries.single().exitTime)
        assertEquals("2026-11-06", old.entries.single().sightingLabel)
        val updated = old.copy(entries = listOf(old.entries.single().copy(timeOfSighting = "14:02:03", exitTime = "14:45:06")))
        assertEquals(updated, JournalCodec.decodeJournal(JournalCodec.encodeJournal(updated)))
        assertEquals("2026-11-06 · Boarded 14:02:03 · Exited 14:45:06", updated.entries.single().sightingLabel)
    }

    @Test
    fun sortsSameDayByTimeAndPreservesDateFiltering() {
        fun ride(id: String, garage: String, time: String) = JournalEntry(
            id = id, garageNumber = garage, dateOfSighting = "2026-11-06", timeOfSighting = time
        )
        val rides = listOf(ride("early", "1", "08:01:02"), ride("late", "1", "19:00:01"), ride("unknown", "1", ""), ride("other", "2", "12:00:00"))
        val newest = LogbookView.group(rides, LogbookSort.NEWEST)
        assertEquals(listOf("1", "2"), newest.map { it.garageNumber })
        assertEquals(listOf("late", "early", "unknown"), newest.first().entries.map { it.id })
        assertTrue(LogbookView.inDateRange(rides.first(), LogbookDateRange.LAST_7_DAYS, "2026-11-06"))
        val journal = Journal(name = "Rides", entries = rides)
        assertEquals(journal, JournalCodec.decodeJournal(JournalCodec.encodeJournal(journal)))
    }

    @Test
    fun boardingAndExitAreIndependentAndAllowOvernightClockTimes() {
        val boarded = JournalEntry(garageNumber = "1", dateOfSighting = "2026-11-06", timeOfSighting = "23:55:00")
        assertEquals("", boarded.exitTime)
        val complete = boarded.copy(exitTime = "00:15:00")
        val restored = JournalCodec.decodeJournal(JournalCodec.encodeJournal(Journal(name = "Night ride", entries = listOf(complete)))).entries.single()
        assertEquals(complete, restored)
        assertEquals("Boarded 23:55:00 · Exited 00:15:00", restored.rideTimesLabel)
        assertEquals(boarded.sightingSortKey, complete.sightingSortKey)
        assertEquals("Exited 00:15:00", complete.copy(timeOfSighting = "").rideTimesLabel)
        assertEquals("Boarded 23:55:00", complete.copy(exitTime = "").rideTimesLabel)
        val previous = JournalCodec.decodeJournal("""{"name":"Previous","entries":[{"garageNumber":"1","dateOfSighting":"2026-11-06","timeOfSighting":"08:00:01"}]}""")
        assertEquals("08:00:01", previous.entries.single().timeOfSighting)
        assertEquals("", previous.entries.single().exitTime)
    }

    @Test
    fun automaticCaptureProducesOneLocalDateAndSecondPrecisionTime() {
        val (date, time) = currentRideDateTime()
        assertTrue(parseIsoDateOrNull(date) != null)
        assertTrue(time.length == 8)
        assertEquals(time, normalizeRideTime(time))
    }
}
