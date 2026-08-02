package com.losmi.findmybus.util

import com.losmi.findmybus.model.Journal
import kotlinx.serialization.json.Json

object JournalCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeJournals(journals: List<Journal>): String = json.encodeToString(journals)

    fun decodeJournals(value: String): List<Journal> = json.decodeFromString(value)

    fun encodeJournal(journal: Journal): String = json.encodeToString(journal)

    fun decodeJournal(value: String): Journal = json.decodeFromString(value)
}
