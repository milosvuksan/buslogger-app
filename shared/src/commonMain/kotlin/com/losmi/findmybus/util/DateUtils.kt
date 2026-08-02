package com.losmi.findmybus.util

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus

fun parseIsoDateOrNull(value: String): LocalDate? =
    value.takeIf { it.isNotBlank() }?.let {
        runCatching { LocalDate.parse(it) }.getOrNull()
    }

fun monthLabel(date: LocalDate): String = "${date.year}-${date.month.number.toString().padStart(2, '0')}"

fun dayOfWeekShortName(date: LocalDate): String = when (date.dayOfWeek.name) {
    "MONDAY" -> "Mon"
    "TUESDAY" -> "Tue"
    "WEDNESDAY" -> "Wed"
    "THURSDAY" -> "Thu"
    "FRIDAY" -> "Fri"
    "SATURDAY" -> "Sat"
    else -> "Sun"
}

fun daysBetween(start: LocalDate, end: LocalDate): Int = start.daysUntil(end)

fun isConsecutiveDay(previous: LocalDate, current: LocalDate): Boolean = previous.plus(1, DateTimeUnit.DAY) == current
