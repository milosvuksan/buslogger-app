package com.losmi.findmybus.util

import com.losmi.findmybus.model.JournalEntry
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

private fun clockSeconds(raw: String): Int? {
    val time = normalizeRideTime(raw)?.takeIf { it.isNotEmpty() } ?: return null
    return time.substring(0, 2).toInt() * 3600 + time.substring(3, 5).toInt() * 60 + time.substring(6).toInt()
}

/** Local wall-clock span. A reversed clock needs explicit next-day confirmation. */
internal fun rideSeconds(boarding: String, exit: String, nextDay: Boolean): Int? {
    val start = clockSeconds(boarding) ?: return null
    val end = clockSeconds(exit) ?: return null
    if (start == end || nextDay != (end < start)) return null
    return end - start + if (nextDay) 86400 else 0
}

internal fun durationText(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = seconds / 60 % 60
    val rest = seconds % 60
    return listOfNotNull(
        if (hours > 0) "${hours}h" else null,
        if (minutes > 0) "${minutes}m" else null,
        if (rest > 0) "${rest}s" else null
    ).joinToString(" ").ifEmpty { "0m" }
}

class RideRank internal constructor(val label: String, val rides: Int, val timed: Int, val seconds: Long) {
    val duration = if (timed == 0) "—" else durationText(seconds)
}

class RidePeriod internal constructor(
    val label: String,
    val start: String,
    val end: String,
    val rides: Int,
    val activeDays: Int,
    val seconds: Long,
    val timed: Int,
    val unconfirmed: Int,
    val longest: String,
    val longestDetail: String,
    val buses: List<RideRank>,
    val lines: List<RideRank>
) {
    val duration = if (timed > 0) durationText(seconds) else "—"
    val average = if (timed > 0) durationText((seconds + timed / 2) / timed) else "—"
    val coverage = "$timed of $rides timed"
    val byBusTime = byTime(buses)
    val byLineTime = byTime(lines)
    val mostRidden = leaders(buses, false)
    val mostTime = leaders(byBusTime, true)

    private fun byTime(rows: List<RideRank>) = rows.filter { it.timed > 0 }.sortedByDescending { it.seconds }

    private fun leaders(rows: List<RideRank>, time: Boolean): String {
        val top = rows.firstOrNull() ?: return "—"
        val ties = rows.takeWhile { if (time) it.seconds == top.seconds else it.rides == top.rides }
        val label = when {
            ties.size == 1 -> vehicleLabel(top.label)
            ties.any { it.label.startsWith("BG · ") } -> "${ties.size} vehicles tied"
            else -> "${ties.size} buses tied"
        }
        val value = if (time) top.duration else if (top.rides == 1) "1 ride" else "${top.rides} rides"
        return "$label · $value"
    }
}

private fun vehicleLabel(key: String) = if (key.startsWith("BG · ")) key else "#$key"

private class Counter {
    var rides = 0
    var timed = 0
    var seconds = 0L

    fun add(span: Int?) {
        rides++
        if (span != null) {
            timed++
            seconds += span
        }
    }
}

private class PeriodBuilder(val label: String, val start: String, val end: String) {
    private val dates = mutableSetOf<String>()
    private val totals = Counter()
    private val buses = mutableMapOf<String, Counter>()
    private val lines = mutableMapOf<String, Counter>()
    private var unconfirmed = 0
    private var longest = 0
    private var longestDetail = ""
    private var longestCount = 0

    fun add(entry: JournalEntry, date: String, span: Int?, needsConfirmation: Boolean) {
        if (date < start) return
        dates += date
        totals.add(span)
        if (needsConfirmation) unconfirmed++
        val bus = entry.vehicleKey
        val line = if (entry.networkId == "novi_sad") entry.lineKey.uppercase() else entry.lineKey
        if (bus.isNotEmpty()) buses.getOrPut(bus, ::Counter).add(span)
        if (line.isNotEmpty()) lines.getOrPut(line, ::Counter).add(span)
        if (span == null || span < longest) return
        if (span == longest) { longestCount++; return }
        longestCount = 1
        longest = span
        longestDetail = listOfNotNull(bus.takeIf { it.isNotEmpty() }?.let(::vehicleLabel),
            line.takeIf { it.isNotEmpty() }?.let { "Line $it" }, date).joinToString(" · ")
    }

    private fun rank(rows: Map<String, Counter>) = rows.map { (key, value) ->
        RideRank(key, value.rides, value.timed, value.seconds)
    }.sortedWith(compareByDescending<RideRank> { it.rides }.thenBy { it.label })

    fun finish() = RidePeriod(label, start.ifEmpty { dates.minOrNull().orEmpty() }, end,
        totals.rides, dates.size, totals.seconds, totals.timed, unconfirmed,
        if (longest > 0) durationText(longest.toLong()) else "—",
        if (longestCount > 1) "$longestCount rides tied" else longestDetail,
        rank(buses), rank(lines))
}

/** Calendar totals follow the saved boarding date, including an overnight ride in full. */
internal fun buildRidePeriods(entries: List<JournalEntry>, today: String = currentRideDateTime().first): List<RidePeriod> {
    val end = requireNotNull(parseIsoDateOrNull(today))
    val periods = listOf(
        PeriodBuilder("This week", end.minus(end.dayOfWeek.ordinal, DateTimeUnit.DAY).toString(), today),
        PeriodBuilder("This month", today.take(7) + "-01", today),
        PeriodBuilder("This year", today.take(4) + "-01-01", today),
        PeriodBuilder("All time", "", today)
    )
    for (entry in entries) {
        if (entry.entryKind != "ride") continue
        val date = normalizeRideDate(entry.dateOfSighting) ?: continue
        if (date > today) continue
        val span = rideSeconds(entry.timeOfSighting, entry.exitTime, entry.exitNextDay)
        val needsConfirmation = !entry.exitNextDay && span == null &&
            (clockSeconds(entry.exitTime) ?: 86400) < (clockSeconds(entry.timeOfSighting) ?: 0)
        periods.forEach { it.add(entry, date, span, needsConfirmation) }
    }
    return periods.map { it.finish() }
}
