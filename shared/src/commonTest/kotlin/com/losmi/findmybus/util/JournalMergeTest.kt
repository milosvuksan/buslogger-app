package com.losmi.findmybus.util

import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import kotlin.test.Test
import kotlin.test.assertEquals

class JournalMergeTest {
    private fun entry(id: String, garage: String = id, date: String = "2026-01-01") =
        JournalEntry(id = id, garageNumber = garage, dateOfSighting = date)

    @Test
    fun sameJournalIdIsCombinedInsteadOfCopied() {
        val cloud = listOf(Journal("j1", "Main", listOf(entry("a"), entry("b"))))
        val offline = listOf(Journal("j1", "Main", listOf(entry("a"), entry("c"))))

        val merged = JournalMerge.mergeCollections(cloud, offline) { "new" }

        assertEquals(1, merged.size)
        assertEquals(listOf("a", "b", "c"), merged.single().entries.map { it.id })
    }

    @Test
    fun journalWithSameNameIsCombined() {
        val cloud = listOf(Journal("j1", "Main", listOf(entry("a"))))
        val offline = listOf(Journal("j2", " main ", listOf(entry("b"))))

        val merged = JournalMerge.mergeCollections(cloud, offline) { "new" }

        assertEquals(listOf("j1"), merged.map { it.id })
        assertEquals(listOf("a", "b"), merged.single().entries.map { it.id })
    }

    @Test
    fun cloudVersionWinsForSharedEntryIds() {
        val cloud = listOf(Journal("j1", "Main", listOf(entry("a", garage = "edited"))))
        val offline = listOf(Journal("j1", "Main", listOf(entry("a", garage = "stale"))))

        val merged = JournalMerge.mergeCollections(cloud, offline) { "new" }

        assertEquals("edited", merged.single().entries.single().garageNumber)
    }

    @Test
    fun deletedEntriesAndEmptyDeletedJournalsAreNotRevived() {
        val offline = listOf(
            Journal("j1", "Main", listOf(entry("gone"), entry("kept"))),
            Journal("j2", "Old", listOf(entry("gone2")))
        )

        val merged = JournalMerge.mergeCollections(
            target = emptyList(),
            source = offline,
            deletedJournalIds = setOf("j2"),
            deletedEntryIds = setOf("gone", "gone2")
        ) { "new" }

        assertEquals(listOf("j1"), merged.map { it.id })
        assertEquals(listOf("kept"), merged.single().entries.map { it.id })
    }

    @Test
    fun deletedJournalWithNewLogsIsRecreatedUnderNewId() {
        val offline = listOf(Journal("j2", "Old", listOf(entry("fresh"))))

        val merged = JournalMerge.mergeCollections(emptyList(), offline, deletedJournalIds = setOf("j2")) { "new" }

        assertEquals(listOf("new"), merged.map { it.id })
    }

    @Test
    fun mergeJournalsMovesEntriesAndDropsSource() {
        val journals = listOf(
            Journal("a", "A", listOf(entry("1"), entry("2"))),
            Journal("b", "B", listOf(entry("2"), entry("3"))),
            Journal("c", "C")
        )

        val merged = JournalMerge.mergeJournals(journals, sourceId = "a", targetId = "b")

        assertEquals(listOf("b", "c"), merged.map { it.id })
        assertEquals(listOf("2", "3", "1"), merged.first().entries.map { it.id })
    }
}
