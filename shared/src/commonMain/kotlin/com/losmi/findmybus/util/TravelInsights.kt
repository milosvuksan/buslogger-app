package com.losmi.findmybus.util

import com.losmi.findmybus.model.InsightPoint
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.platform.currentDateIsoString
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection

data class BusSuggestion(
    val garageNumber: String,
    val model: String,
    val size: String,
    val lineNumber: String,
    val lineTitle: String,
    val networkId: String = "novi_sad",
    val mode: String = "bus",
    val operatorId: String = "",
    val vehicleId: String = "",
    val routeId: String = "",
    val vehicleKey: String = garageNumber
)

data class StationVisits(
    val stationId: String,
    val label: String,
    val visits: Int,
    val boardings: Int,
    val exits: Int,
    val networkId: String = "novi_sad"
)

class LogbookActivity internal constructor(
    val days: List<InsightPoint>,
    val topLines: List<InsightPoint>,
    val duration: String
) {
    val total = days.sumOf { it.value }
}

data class StationPair(val label: String, val rides: Int)

class TravelSummary internal constructor(
    val periods: List<RidePeriod>,
    val excludedDates: Int,
    val rides: Int,
    val sightings: Int,
    val unknown: Int,
    val timed: Int,
    val missingDate: Int,
    val boarded: Int,
    val exited: Int,
    val withStations: Int,
    val stations: List<StationVisits>,
    val stationPairs: List<StationPair>,
    private val hours: IntArray,
    private val cells: IntArray
) {
    val maxCell: Int = cells.maxOrNull() ?: 0
    val peakHours: String = hours.indices.filter { hours[it] > 0 && hours[it] == hours.maxOrNull() }
        .joinToString(", ") { it.toString().padStart(2, '0') + ":00" }
    fun hourlyTotal(hour: Int): Int = hours[hour]
    fun count(weekday: Int, hour: Int): Int = cells[weekday * 24 + hour]
}

/** Both mobile clients use the same private journal data and local calendar rules. */
object TravelInsights {
    fun durationLabel(boarding: String, exit: String, nextDay: Boolean): String =
        rideSeconds(boarding, exit, nextDay)?.let { durationText(it.toLong()) }.orEmpty()

    fun classifyUnknown(journal: Journal, selectedIds: Set<String>, kind: String): Journal {
        require(kind == "ride" || kind == "sighting")
        return journal.copy(entries = journal.entries.map {
            if (it.entryKind == "unknown" && it.id in selectedIds) it.copy(entryKind = kind) else it
        })
    }

    fun suggestions(journals: List<Journal>): List<BusSuggestion> =
        journals.flatMap { it.entries }.filter { it.vehicleKey.isNotBlank() }
            // The journal already supplies newest-first insertion order on untimed days.
            .sortedByDescending { it.sightingSortKey }
            .groupBy { it.vehicleKey }.map { (key, history) ->
                val newest = history.first()
                // The most recent model and size may come from different entries.
                val line = history.firstOrNull { it.lineNumber.isNotBlank() }
                BusSuggestion(
                    newest.garageNumber.trim(), history.firstOrNull { it.busModel.isNotBlank() }?.busModel.orEmpty(),
                    history.firstOrNull { it.busSize.isNotBlank() }?.busSize.orEmpty(),
                    line?.lineNumber.orEmpty(), line?.lineTitle.orEmpty(),
                    newest.networkId, newest.mode, newest.operatorId, newest.vehicleId, line?.routeId.orEmpty(), key
                )
            }

    fun summarize(journals: List<Journal>, journalId: String?): TravelSummary = summarizeFor(journals, journalId, "")

    fun summarizeFor(journals: List<Journal>, journalId: String?, networkId: String): TravelSummary =
        summarizeScoped(journals, journalId, networkId, "")

    private fun scopedEntries(journals: List<Journal>, journalId: String?, networkId: String, mode: String) =
        journals.filter { journalId == null || it.id == journalId }.flatMap { it.entries }
            .filter { (networkId.isBlank() || it.networkId == networkId) && (mode.isBlank() || it.mode == mode) }

    fun summarizeScoped(journals: List<Journal>, journalId: String?, networkId: String, mode: String): TravelSummary =
        summarizeEntries(scopedEntries(journals, journalId, networkId, mode))

    fun overviewScoped(journals: List<Journal>, networkId: String, mode: String): LogbookActivity =
        overview(scopedEntries(journals, null, networkId, mode))

    /** Count every entry in the chart and ranks. Only confirmed ride durations add time. */
    fun overview(entries: List<JournalEntry>, today: String = currentDateIsoString()): LogbookActivity {
        val days = buildDailyActivity(entries, 7, today)
        val week = days.map { it.label }.toSet()
        val counts = mutableMapOf<String, Int>()
        var seconds = 0L
        for (entry in entries) {
            val date = entry.dateOfSighting.take(10)
            if (date > today || parseIsoDateOrNull(date) == null) continue
            val line = if (entry.networkId == "novi_sad") entry.lineKey.uppercase() else entry.lineKey
            if (line.isNotBlank()) counts[line] = (counts[line] ?: 0) + 1
            if (entry.entryKind == "ride" && entry.dateOfSighting in week) {
                seconds += rideSeconds(entry.timeOfSighting, entry.exitTime, entry.exitNextDay) ?: 0
            }
        }
        val top = counts.map { InsightPoint(it.key, it.value) }
            .sortedWith(compareByDescending<InsightPoint> { it.value }.thenBy { it.label }).take(3)
        return LogbookActivity(days, top, if (seconds > 0) durationText(seconds) else "—")
    }

    fun summarizeEntries(entries: List<JournalEntry>): TravelSummary {
        val rides = entries.filter { it.entryKind == "ride" }
        val sightings = entries.count { it.entryKind == "sighting" }
        val hours = IntArray(24)
        val cells = IntArray(7 * 24)
        var missingDate = 0
        val pairs = mutableMapOf<Triple<String, String, String>, StationPair>()
        val stations = mutableMapOf<Pair<String, String>, StationVisits>()
        fun visit(city: String, station: RideStationSelection, boarding: Boolean, exit: Boolean) {
            val key = city to station.stationId
            val previous = stations[key]
            stations[key] = StationVisits(
                station.stationId, previous?.label ?: if (city == "belgrade") "BG · ${station.label}" else station.label,
                (previous?.visits ?: 0) + 1,
                (previous?.boardings ?: 0) + (if (boarding) 1 else 0),
                (previous?.exits ?: 0) + (if (exit) 1 else 0), city
            )
        }
        for (ride in rides.sortedByDescending { it.sightingSortKey }) {
            val hour = normalizeRideTime(ride.timeOfSighting)?.take(2)?.toIntOrNull()
            if (hour != null) {
                hours[hour]++
                val day = parseIsoDateOrNull(ride.dateOfSighting)?.dayOfWeek
                if (day == null) missingDate++ else cells[day.ordinal * 24 + hour]++
            }
            val start = ride.boardingStation
            val end = ride.exitStation
            if (start != null && end != null) {
                val key = Triple(ride.networkId, start.stationId, end.stationId)
                val prefix = if (ride.networkId == "belgrade") "BG · " else ""
                val pair = pairs[key] ?: StationPair("$prefix${start.label} → ${end.label}", 0)
                pairs[key] = pair.copy(rides = pair.rides + 1)
            }
            if (start != null) visit(ride.networkId, start, boarding = true, exit = end?.stationId == start.stationId)
            if (end != null && end.stationId != start?.stationId) visit(ride.networkId, end, boarding = false, exit = true)
        }
        val periods = buildRidePeriods(rides)
        return TravelSummary(
            periods, rides.size - periods.last().rides,
            rides.size, sightings, entries.size - rides.size - sightings, hours.sum(), missingDate,
            rides.count { it.boardingStation != null }, rides.count { it.exitStation != null },
            rides.count { it.boardingStation != null || it.exitStation != null },
            stations.values.sortedWith(compareByDescending<StationVisits> { it.visits }.thenBy { it.label }.thenBy { it.stationId }),
            pairs.values.sortedWith(compareByDescending<StationPair> { it.rides }.thenBy { it.label }),
            hours, cells
        )
    }
}
