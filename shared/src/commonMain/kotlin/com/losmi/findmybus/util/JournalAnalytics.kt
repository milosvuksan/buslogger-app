package com.losmi.findmybus.util

import com.losmi.findmybus.model.Fleet
import com.losmi.findmybus.model.HomeStats
import com.losmi.findmybus.model.InsightPoint
import com.losmi.findmybus.model.InsightsSummary
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.platform.currentDateIsoString
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus

fun buildHomeStats(entries: List<JournalEntry>, fleetSizeEstimate: Int = 450): HomeStats {
    val totalLogs = entries.size
    val numbered = entries.map { it.vehicleKey }.filter { it.isNotBlank() }
    val uniqueBuses = numbered.distinct().size
    val uniqueLines = entries.map { it.lineKey }.filter { it.isNotBlank() }.distinct().size
    val currentStreak = calculateCurrentStreak(entries)
    val repeatRatePercent = if (numbered.isEmpty()) 0 else ((numbered.size - uniqueBuses) * 100L / numbered.size).toInt()
    val coveragePercent = if (fleetSizeEstimate <= 0 || entries.any { it.networkId != "novi_sad" }) 0 else ((uniqueBuses.toDouble() / fleetSizeEstimate) * 100).toInt().coerceIn(0, 100)
    val busiestMonth = entries.mapNotNull { parseIsoDateOrNull(it.dateOfSighting) }
        .groupingBy(::monthLabel)
        .eachCount()
        .maxByOrNull { it.value }

    return HomeStats(
        totalLogs = totalLogs,
        uniqueBuses = uniqueBuses,
        uniqueLines = uniqueLines,
        currentStreak = currentStreak,
        repeatRatePercent = repeatRatePercent,
        coveragePercent = coveragePercent,
        busiestMonthLabel = busiestMonth?.key ?: "No data",
        busiestMonthCount = busiestMonth?.value ?: 0
    )
}

fun buildInsightsSummary(entries: List<JournalEntry>): InsightsSummary {
    val totalLogs = entries.size
    val numbered = entries.map { it.vehicleKey }.filter { it.isNotBlank() }
    val uniqueBuses = numbered.distinct().size
    val currentStreak = calculateCurrentStreak(entries)
    val repeatRatePercent = if (numbered.isEmpty()) 0 else ((numbered.size - uniqueBuses) * 100L / numbered.size).toInt()
    val singleBuses = entries.count { it.busSize.equals("Single", ignoreCase = true) }
    val doubleBuses = entries.count { it.busSize.equals("Double", ignoreCase = true) }

    val topLines = entries.mapNotNull { it.lineKey.takeIf(String::isNotBlank) }
        .groupingBy { it }
        .eachCount()
        .toList()
        .sortedByDescending { it.second }
        .take(6)
        .map { InsightPoint(it.first, it.second) }

    val topModels = entries.map { entry ->
        entry.busModel.trim().ifBlank {
            if (entry.networkId == "novi_sad") getBusModelFromGarage(entry.garageNumber)
            else Fleet.lookup(entry.mode, entry.garageNumber, entry.operatorId)?.model ?: "Unknown"
        }
    }
        .filter { it.isNotBlank() }
        .groupingBy { it }
        .eachCount()
        .toList()
        .sortedByDescending { it.second }
        .take(6)
        .map { InsightPoint(it.first, it.second) }

    val garageRanges = entries.filter { it.vehicleKey.isNotBlank() }.map {
        if (it.networkId == "novi_sad") getGarageRange(it.garageNumber) else "BG · ${Fleet.modeLabel(it.mode)}"
    }
        .groupingBy { it }
        .eachCount()
        .toList()
        .sortedBy { rangeOrder(it.first) }
        .map { InsightPoint(it.first, it.second) }

    val dates = entries.mapNotNull { parseIsoDateOrNull(it.dateOfSighting) }.sorted()
    val weekdayOrder = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val weekdayCounts = dates.groupingBy(::dayOfWeekShortName).eachCount()
    val weekdayActivity = weekdayOrder.map { label -> InsightPoint(label, weekdayCounts[label] ?: 0) }

    val monthlyActivity = dates.groupingBy(::monthLabel)
        .eachCount()
        .toList()
        .sortedBy { it.first }
        .map { InsightPoint(it.first, it.second) }

    val longestGapDays = dates.zipWithNext().maxOfOrNull { (first, second) -> daysBetween(first, second) } ?: 0
    val busiestMonth = monthlyActivity.maxByOrNull { it.value }

    return InsightsSummary(
        totalLogs = totalLogs,
        uniqueBuses = uniqueBuses,
        currentStreak = currentStreak,
        repeatRatePercent = repeatRatePercent,
        singleBuses = singleBuses,
        doubleBuses = doubleBuses,
        topLineLabel = topLines.firstOrNull()?.label ?: "No route data",
        topLineCount = topLines.firstOrNull()?.value ?: 0,
        topModelLabel = topModels.firstOrNull()?.label ?: "Unknown",
        topModelCount = topModels.firstOrNull()?.value ?: 0,
        busiestMonthLabel = busiestMonth?.label ?: "No data",
        busiestMonthCount = busiestMonth?.value ?: 0,
        longestGapDays = longestGapDays,
        topLines = topLines,
        topModels = topModels,
        garageRanges = garageRanges,
        weekdayActivity = weekdayActivity,
        monthlyActivity = monthlyActivity,
        sizeCounts = entries.filter { it.mode != "bg_voz" && it.mode != "tram" }
            .groupingBy { it.busSize.trim().ifEmpty { "Unknown" } }.eachCount()
            .map { InsightPoint(it.key, it.value) }.sortedByDescending { it.value }
    )
}

/**
 * Ride counts for each of the [days] days ending on [today] (ISO `yyyy-MM-dd`), oldest first.
 * Labels are ISO dates; entries outside the window or with unparseable dates are ignored.
 */
fun buildDailyActivity(entries: List<JournalEntry>, days: Int, today: String = currentDateIsoString()): List<InsightPoint> {
    val end = parseIsoDateOrNull(today.take(10)) ?: return emptyList()
    if (days <= 0) return emptyList()
    val start = end.minus(days - 1, DateTimeUnit.DAY)
    val counts = entries.mapNotNull { parseIsoDateOrNull(it.dateOfSighting.take(10)) }
        .filter { it in start..end }
        .groupingBy { it }
        .eachCount()
    return (0 until days).map { offset ->
        val date = start.plus(offset, DateTimeUnit.DAY)
        InsightPoint(date.toString(), counts[date] ?: 0)
    }
}

/**
 * Number of distinct buses whose first ever ride falls within the [days] days ending on [today] (ISO `yyyy-MM-dd`).
 * Entries with unparseable dates are ignored.
 */
fun countNewBuses(entries: List<JournalEntry>, days: Int, today: String = currentDateIsoString()): Int {
    val end = parseIsoDateOrNull(today.take(10)) ?: return 0
    if (days <= 0) return 0
    val start = end.minus(days - 1, DateTimeUnit.DAY)
    return entries.filter { it.vehicleKey.isNotBlank() }
        .mapNotNull { entry -> parseIsoDateOrNull(entry.dateOfSighting.take(10))?.let { entry.vehicleKey to it } }
        .groupBy({ it.first }, { it.second })
        .count { (_, dates) -> dates.min() in start..end }
}

fun calculateCurrentStreak(entries: List<JournalEntry>): Int {
    val dates = entries.mapNotNull { parseIsoDateOrNull(it.dateOfSighting) }.distinct().sortedDescending()
    if (dates.isEmpty()) return 0

    var streak = 1
    for (i in 0 until dates.lastIndex) {
        if (isConsecutiveDay(dates[i + 1], dates[i])) {
            streak++
        } else {
            break
        }
    }
    return streak
}

private fun rangeOrder(range: String): Int = when (range) {
    "7xx" -> 1
    "8xx" -> 2
    "9xx" -> 3
    "10xx" -> 4
    "11xx" -> 5
    else -> 6
}
