package com.losmi.findmybus.data

import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.Fleet

/** A starting view for a new entry. Hidden sections never discard their values. */
enum class LogDetail(val key: String, val label: String, val summary: String) {
    MINIMUM("minimum", "Minimum", "Line, make or model, and size"),
    RECOMMENDED("recommended", "Recommended", "Also show garage number and boarding stop"),
    DETAILED("detailed", "Detailed", "Also expand times and exit stop");

    /** An explicit Routes selection stays visible, even with Minimum selected. */
    fun showStopUpFront(entry: JournalEntry) = this != MINIMUM || entry.boardingStation != null

    fun showNumber(entry: JournalEntry) = this != MINIMUM || entry.garageNumber.isNotBlank()

    fun showJourney(entry: JournalEntry) = this == DETAILED ||
        entry.timeOfSighting.isNotBlank() || entry.exitTime.isNotBlank() ||
        entry.boardingStation != null || entry.exitStation != null

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: RECOMMENDED
    }
}

internal fun canLog(mode: String, garage: String, line: String, original: JournalEntry? = null): Boolean =
    garage.isNotBlank() || line.isNotBlank() || (mode == "bg_voz" && original?.mode == "bg_voz" &&
        original.lineNumber.isBlank() && original.garageNumber.isBlank())

internal val JournalEntry.logKind: String get() = when (entryKind) {
    "ride" -> if (isOpen) "Open ride" else "Ride"
    "sighting" -> "Sighting"
    else -> "Unclassified"
}

/** GTFS rail identifiers already include the complete corridor name. */
internal fun routeSubtitle(number: String, title: String): String =
    title.takeUnless { number.removePrefix("BG Voz ").equals(it, ignoreCase = true) }.orEmpty()

internal val JournalEntry.logRoute: String get() = listOf(
    lineNumber.takeIf { it.isNotBlank() }?.let { if (mode == "bg_voz") it else "Line $it" }.orEmpty(),
    routeSubtitle(lineNumber, lineTitle)
).filter(String::isNotBlank).joinToString(" · ")

internal val JournalEntry.logTime: String get() {
    val start = timeOfSighting.removeSuffix(":00").takeIf { timeOfSighting.length == 8 } ?: timeOfSighting
    val end = exitTime.removeSuffix(":00").takeIf { exitTime.length == 8 } ?: exitTime
    return when {
        end.isBlank() -> start
        start.isBlank() -> "Exit $end"
        else -> "$start → $end" + if (exitNextDay) " (+1 day)" else ""
    }
}

internal val JournalEntry.logWhen: String get() =
    listOf(logKind, dateOfSighting, logTime).filter(String::isNotBlank).joinToString(" · ")

internal val JournalEntry.logHeading: String get() {
    val vehicle = if (garageNumber.isBlank()) "" else "#$garageNumber"
    val line = when {
        mode == "bg_voz" && lineNumber.startsWith("BG Voz", ignoreCase = true) -> lineNumber
        mode == "bg_voz" -> listOf("BG Voz", lineNumber).filter(String::isNotBlank).joinToString(" · ")
        lineNumber.isNotBlank() -> "Line $lineNumber"
        else -> ""
    }
    return listOf(line, vehicle).filter(String::isNotBlank).joinToString(" · ").ifBlank { numberLabel }
}

internal val JournalEntry.logContext: String get() = listOf(
    cityName(networkId),
    if (mode == "bg_voz") "" else Fleet.modeLabel(mode),
    operatorId,
    serviceNumber.takeIf { it.isNotBlank() }?.let { "Service $it" }.orEmpty()
).filter(String::isNotBlank).joinToString(" · ")

internal val JournalEntry.logModel: String get() = listOf(
    displayModel.takeUnless { it == "Unknown" }.orEmpty(), busSize
).filter(String::isNotBlank).joinToString(" · ")
