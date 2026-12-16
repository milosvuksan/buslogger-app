package com.losmi.findmybus.util

import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry

object JournalMerge {
    /** Appends entries from [source] whose ids are not already in [target]; [target] wins for shared ids. */
    fun mergeEntries(target: List<JournalEntry>, source: List<JournalEntry>): List<JournalEntry> {
        val ids = target.mapTo(HashSet()) { it.id }
        return target + source.filter { ids.add(it.id) }
    }

    /** Folds [source] into [target], keeping the target's id and name. */
    fun mergeJournal(target: Journal, source: Journal): Journal =
        target.copy(entries = mergeEntries(target.entries, source.entries),
            networkId = if (target.networkId == source.networkId) target.networkId else "")

    /** Merges the journal with [sourceId] into the one with [targetId] and drops the source journal. */
    fun mergeJournals(journals: List<Journal>, sourceId: String, targetId: String): List<Journal> {
        if (sourceId == targetId) return journals
        val source = journals.firstOrNull { it.id == sourceId } ?: return journals
        if (journals.none { it.id == targetId }) return journals
        return journals.mapNotNull { journal ->
            when (journal.id) {
                sourceId -> null
                targetId -> mergeJournal(journal, source)
                else -> journal
            }
        }
    }

    /**
     * Combines offline journals into account journals. A journal is matched by id first, then by
     * name (case-insensitive), and its entries are unioned so nothing ends up in a duplicate journal.
     * Ids in [deletedJournalIds] / [deletedEntryIds] were deleted in the account and are not revived.
     */
    fun mergeCollections(
        target: List<Journal>,
        source: List<Journal>,
        deletedJournalIds: Set<String> = emptySet(),
        deletedEntryIds: Set<String> = emptySet(),
        newId: () -> String
    ): List<Journal> {
        val merged = target.toMutableList()
        for (incoming in source) {
            val entries = incoming.entries.filterNot { it.id in deletedEntryIds }
            val index = merged.indexOfFirst { it.id == incoming.id }
                .takeIf { it >= 0 }
                ?: merged.indexOfFirst { it.networkId == incoming.networkId && it.name.trim().equals(incoming.name.trim(), ignoreCase = true) }
            when {
                index >= 0 -> merged[index] = mergeJournal(merged[index], incoming.copy(entries = entries))
                incoming.id in deletedJournalIds -> {
                    // The journal was deleted elsewhere; only recreate it if it still holds unsynced logs.
                    if (entries.isNotEmpty()) merged += incoming.copy(id = newId(), entries = entries)
                }
                else -> merged += incoming.copy(entries = entries)
            }
        }
        return merged
    }
}
