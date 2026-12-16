package com.losmi.findmybus.util

import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.platform.currentDateIsoString
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

enum class LogbookSort(val label: String) {
    GARAGE_ASC("Garage no. ↑"),
    GARAGE_DESC("Garage no. ↓"),
    NEWEST("Newest entry"),
    OLDEST("Oldest entry"),
    MOST_SIGHTINGS("Most entries"),
    FEWEST_SIGHTINGS("Fewest entries")
}

enum class LogbookDateRange(val label: String, val days: Int?) {
    ALL("All time", null),
    LAST_7_DAYS("Last 7 days", 7),
    LAST_30_DAYS("Last 30 days", 30),
    LAST_90_DAYS("Last 90 days", 90),
    LAST_YEAR("Last 12 months", 365)
}

data class LogbookGroup(val garageNumber: String, val entries: List<JournalEntry>) {
    val vehicleKey: String get() = entries.first().let { entry -> entry.vehicleKey.ifEmpty { "entry:${entry.id}" } }
    val latestDate: String get() = entries.maxOfOrNull { it.dateOfSighting }.orEmpty()
    val latestSighting: String get() = entries.maxOfOrNull { it.sightingSortKey }.orEmpty()
    val earliestDate: String get() = entries.minOfOrNull { it.dateOfSighting }.orEmpty()
    val earliestSighting: String get() = entries.minOfOrNull { it.sightingSortKey }.orEmpty()
}

object LogbookView {
    private val garageOrder = compareBy<LogbookGroup>({ it.garageNumber.toIntOrNull() ?: Int.MAX_VALUE }, { it.garageNumber })

    /** [today] is an ISO `yyyy-MM-dd` date; entries with unparseable dates only match [LogbookDateRange.ALL]. */
    fun inDateRange(entry: JournalEntry, range: LogbookDateRange, today: String = currentDateIsoString()): Boolean {
        val days = range.days ?: return true
        val date = parseIsoDateOrNull(entry.dateOfSighting.take(10)) ?: return false
        val end = parseIsoDateOrNull(today.take(10)) ?: return false
        return date in end.minus(days - 1, DateTimeUnit.DAY)..end
    }

    /** Unidentified trains remain independent entries, even on the same scheduled service. */
    fun group(entries: List<JournalEntry>, sort: LogbookSort): List<LogbookGroup> {
        val groups = entries.groupBy { it.vehicleKey.ifBlank { "entry:${it.id}" } }
            .values.map { list ->
                val newest = list.sortedByDescending { it.sightingSortKey }
                LogbookGroup(newest.first().garageNumber, newest)
            }
        val comparator = when (sort) {
            LogbookSort.GARAGE_ASC -> garageOrder
            LogbookSort.GARAGE_DESC -> compareBy<LogbookGroup> { it.garageNumber.toIntOrNull() == null }
                .thenByDescending { it.garageNumber.toIntOrNull() ?: 0 }
                .thenBy { it.garageNumber }
            LogbookSort.NEWEST -> compareByDescending<LogbookGroup> { it.latestSighting }.then(garageOrder)
            LogbookSort.OLDEST -> compareBy<LogbookGroup> { it.earliestSighting }.then(garageOrder)
            LogbookSort.MOST_SIGHTINGS -> compareByDescending<LogbookGroup> { it.entries.size }.then(garageOrder)
            LogbookSort.FEWEST_SIGHTINGS -> compareBy<LogbookGroup> { it.entries.size }.then(garageOrder)
        }
        return groups.sortedWith(comparator)
    }
}
