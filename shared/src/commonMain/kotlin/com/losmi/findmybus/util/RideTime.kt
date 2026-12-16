package com.losmi.findmybus.util

import com.losmi.findmybus.model.JournalEntry
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Capture once when the ride editor opens; never use as a decoding default. */
fun currentRideDateTime(): Pair<String, String> {
    val local = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    val time = listOf(local.hour, local.minute, local.second).joinToString(":") { it.toString().padStart(2, '0') }
    return local.date.toString() to time
}

/** Require a real local calendar day in the editor. Preserve legacy values during decoding. */
fun normalizeRideDate(value: String): String? {
    val date = value.trim()
    if (date.length != 10) return null
    val parsed = parseIsoDateOrNull(date) ?: return null
    return date.takeIf { parsed.year in 1..9999 && parsed.toString() == date }
}

/** Accept 24-hour HH:mm or HH:mm:ss. Blank explicitly means unknown. */
fun normalizeRideTime(value: String): String? {
    val time = value.trim()
    if (time.isEmpty()) return ""
    if (!Regex("[0-9]{2}:[0-9]{2}(:[0-9]{2})?").matches(time)) return null
    val parts = time.split(":").map { it.toInt() }
    if (parts[0] > 23 || parts[1] > 59 || parts.getOrElse(2) { 0 } > 59) return null
    return if (parts.size == 2) "$time:00" else time
}

/** ISO date and normalized time sort chronologically; unknown time precedes known times that day. */
val JournalEntry.sightingSortKey: String get() = "$dateOfSighting $timeOfSighting"
val JournalEntry.rideTimesLabel: String get() = listOfNotNull(
    timeOfSighting.takeIf { it.isNotBlank() }?.let { if (entryKind == "sighting") "Seen $it" else "Boarded $it" },
    exitTime.takeIf { it.isNotBlank() }?.let { "Exited $it" + if (exitNextDay) " (+1 day)" else "" }
).joinToString(" · ")

val JournalEntry.sightingLabel: String get() =
    listOf(dateOfSighting, rideTimesLabel).filter { it.isNotBlank() }.joinToString(" · ")
