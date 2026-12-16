package com.losmi.findmybus.util

import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.platform.generateRandomId
import kotlinx.serialization.json.Json

object JournalCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeJournals(journals: List<Journal>): String = json.encodeToString(journals)

    fun decodeJournals(value: String): List<Journal> =
        json.decodeFromString<List<Journal>>(value).onEach(::validateNetwork)

    fun encodeJournal(journal: Journal): String = json.encodeToString(journal)

    fun decodeJournal(value: String): Journal = json.decodeFromString<Journal>(value).also(::validateNetwork)

    // Also covers Swift's full snapshot bridge. Historical stop IDs and route
    // versions remain usable even if a catalog is unavailable or has changed.
    private fun validateNetwork(journal: Journal) {
        for (entry in journal.entries) {
            require(!entry.isOpen || (entry.entryKind == "ride" && !normalizeRideTime(entry.timeOfSighting).isNullOrEmpty() &&
                entry.exitTime.isBlank() && entry.exitStation == null)) {
                "An open ride needs a boarding time and no exit."
            }
            require(journal.networkId.isEmpty() || journal.networkId == entry.networkId) {
                "This collection contains entries from another network."
            }
            require(entry.garageNumber.isNotBlank() || entry.lineNumber.isNotBlank() || entry.mode == "bg_voz") {
                "Enter a line or a vehicle number."
            }
            require(entry.garageNumber.length <= 50 &&
                listOf(entry.operatorId, entry.vehicleId, entry.routeId, entry.serviceNumber).all { it.length <= 200 }) {
                "This vehicle or service identifier is too long to sync."
            }
            val belgrade = entry.networkId == "belgrade"
            fun checkId(id: String?) {
                require(id.isNullOrEmpty() || id.startsWith("belgrade:") == belgrade) {
                    "This station or route belongs to another network."
                }
            }
            checkId(entry.routeId)
            for (selection in listOfNotNull(entry.boardingStation, entry.exitStation)) {
                checkId(selection.stationId)
                checkId(selection.routeVariantId)
            }
        }
    }

    /** Import a copy. IDs in an export may already identify local or synced records. */
    fun importJournal(value: String): Journal {
        val journal = decodeJournal(value)
        return journal.copy(id = generateRandomId(), entries = journal.entries.map { it.copy(id = generateRandomId()) })
    }
}
