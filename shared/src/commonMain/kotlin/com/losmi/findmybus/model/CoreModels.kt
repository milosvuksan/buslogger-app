package com.losmi.findmybus.model

import com.losmi.findmybus.platform.currentDateIsoString
import com.losmi.findmybus.platform.generateRandomId
import kotlinx.serialization.Serializable

@Serializable
data class BusInfo(
    val garageNo: String,
    val actualLineNumber: String,
    val lineTitle: String,
    val stationName: String,
    val lat: String,
    val lon: String
)

@Serializable
data class StationInfo(
    val stationName: String,
    val stationsBetween: Int,
    val stationGpsX: String,
    val stationGpsY: String
)

@Serializable
data class LineGroup(
    val actualLineNumber: String,
    val lineTitle: String,
    val buses: List<BusInfo>
)

@Serializable
data class JournalEntry(
    val id: String = generateRandomId(),
    val garageNumber: String,
    val lineNumber: String = "",
    val lineTitle: String = "",
    val busModel: String = "",
    val busSize: String = "",
    val dateOfSighting: String = currentDateIsoString(),
    /** Boarding time in local HH:mm:ss; legacy field name retained for existing journals/clients. */
    val timeOfSighting: String = "",
    /** Exit time in local HH:mm:ss; blank until entered, independently of boarding time. */
    val exitTime: String = "",
    val boardingStation: RideStationSelection? = null,
    val exitStation: RideStationSelection? = null,
    /** Existing entries may have been observed or ridden. Only classify by explicit choice. */
    val entryKind: String = "unknown",
    /** Explicit confirmation only. A reversed pair of clocks is ambiguous in legacy data. */
    val exitNextDay: Boolean = false,
    val networkId: String = "novi_sad",
    val mode: String = "bus",
    val operatorId: String = "",
    val vehicleId: String = "",
    val routeId: String = "",
    val serviceNumber: String = "",
    /** Explicit lifecycle state. A missing exit on a historical entry does not imply an open log. */
    val isOpen: Boolean = false
) {
    init {
        require(networkId == "novi_sad" || networkId == "belgrade") { "Unknown transport network." }
        require(mode in Fleet.modes && (networkId == "belgrade" || mode == "bus")) { "Invalid transport mode." }
        require(entryKind == "unknown" || entryKind == "ride" || entryKind == "sighting") {
            "Entry type must be ride, sighting or unknown."
        }
    }

    /** A service number identifies a departure. It never identifies the train that ran it. */
    val vehicleKey: String get() {
        val garage = garageNumber.trim()
        if (networkId == "novi_sad") return garage
        if (garage.isBlank()) return ""
        val record = Fleet.lookup(mode, garage, operatorId)
        val operator = record?.operatorId ?: operatorId.trim()
        val identity = vehicleId.ifBlank { record?.vehicleId ?: garage.uppercase() }
        return listOf("BG", Fleet.modeLabel(mode), operator, identity)
            .filter { it.isNotEmpty() }.joinToString(" · ")
    }

    val lineKey: String get() {
        val line = lineNumber.trim()
        return if (networkId == "novi_sad" || line.isEmpty()) line else "BG · ${Fleet.modeLabel(mode)} · ${line.uppercase()}"
    }
}

@Serializable
data class RideStationSelection(
    val stationId: String,
    val nameSnapshot: String,
    val stopCodeSnapshot: String? = null,
    val platformSnapshot: String? = null,
    val catalogVersion: String? = null,
    val routeVariantId: String? = null,
    val directionId: String? = null,
    val sequence: Int? = null
) {
    init {
        require(stationId.isNotBlank() && stationId.length <= 200)
        require(nameSnapshot.isNotBlank() && nameSnapshot.length <= 300)
        require(listOf(stopCodeSnapshot, platformSnapshot, catalogVersion, routeVariantId, directionId).all { it == null || (it.isNotBlank() && it.length <= 200) })
        require((routeVariantId == null) == (sequence == null))
        require(sequence == null || (sequence >= 0 && catalogVersion != null))
        require(directionId == null || routeVariantId != null)
    }

    val label: String get() = listOfNotNull(nameSnapshot, platformSnapshot, stopCodeSnapshot).joinToString(" · ")
}

val JournalEntry.stationSummary: String?
    get() = when {
        boardingStation != null && exitStation != null -> "${boardingStation.label} → ${exitStation.label}"
        boardingStation != null -> "Boarded at ${boardingStation.label}"
        exitStation != null -> "Exited at ${exitStation.label}"
        else -> null
    }

@Serializable
data class Journal(
    val id: String = generateRandomId(),
    val name: String,
    val entries: List<JournalEntry> = emptyList(),
    /** Empty means a collection can hold both networks. */
    val networkId: String = ""
) {
    init {
        require(networkId == "" || networkId == "novi_sad" || networkId == "belgrade") { "Invalid collection network." }
    }
}

@Serializable
data class LineOption(
    val number: String,
    val title: String
)

@Serializable
enum class LoggedFilter { ALL, LOGGED, UNLOGGED }

data class BusFilterState(
    val searchQuery: String = "",
    val selectedLines: Set<String> = emptySet(),
    val loggedFilter: LoggedFilter = LoggedFilter.ALL,
    val proximityEnabled: Boolean = false,
    val proximityRadiusKm: Float = 2f,
    val excludeJournalIds: Set<String> = emptySet(),
    val excludeAllJournals: Boolean = false,
    val selectedModels: Set<String> = emptySet(),
    val selectedSizes: Set<String> = emptySet()
) {
    val activeFilterCount: Int
        get() {
            var count = 0
            if (searchQuery.isNotBlank()) count++
            if (selectedLines.isNotEmpty()) count++
            if (loggedFilter != LoggedFilter.ALL) count++
            if (proximityEnabled) count++
            if (excludeJournalIds.isNotEmpty() || excludeAllJournals) count++
            if (selectedModels.isNotEmpty()) count++
            if (selectedSizes.isNotEmpty()) count++
            return count
        }
}
