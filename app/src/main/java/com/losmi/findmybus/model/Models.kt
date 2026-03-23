package com.losmi.findmybus.model

import androidx.compose.ui.graphics.Color
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BusInfo(
    val garageNo: String,
    val actualLineNumber: String,
    val lineTitle: String,
    val stationName: String,
    val lat: String,
    val lon: String
)

data class StationInfo(
    val stationName: String,
    val stationsBetween: Int,
    val stationGpsX: String,
    val stationGpsY: String
)

data class LineGroup(
    val actualLineNumber: String,
    val lineTitle: String,
    val buses: List<BusInfo>
)

data class JournalEntry(
    val id: String = java.util.UUID.randomUUID().toString(),
    val garageNumber: String,
    val lineNumber: String = "",
    val lineTitle: String = "",
    val busModel: String = "",
    val busSize: String = "",
    val dateOfSighting: String = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
)

data class Journal(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val entries: List<JournalEntry> = emptyList()
)

data class LineOption(
    val number: String,
    val title: String
)

data class StatData(
    val label: String,
    val value: Int,
    val color: Color
)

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

