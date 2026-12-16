package com.losmi.findmybus.util

import com.losmi.findmybus.model.BusFilterState
import com.losmi.findmybus.model.BusInfo
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.LoggedFilter
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private fun Double.toRadians(): Double = this * PI / 180.0

fun applyBusFilter(
    buses: List<BusInfo>,
    filter: BusFilterState,
    journals: List<Journal>,
    userLat: Double? = null,
    userLon: Double? = null
): List<BusInfo> {
    val loggedGarageNumbers = journals.flatMap { journal -> journal.entries.filter { it.networkId == "novi_sad" }.map { it.garageNumber } }.toSet()

    val excludedGarageNumbers = if (filter.excludeAllJournals) {
        loggedGarageNumbers
    } else {
        journals.filter { it.id in filter.excludeJournalIds }
            .flatMap { journal -> journal.entries.filter { it.networkId == "novi_sad" }.map { it.garageNumber } }
            .toSet()
    }

    return buses.filter { bus ->
        val garageNo = sanitizeGarageNumber(bus.garageNo)

        if (filter.searchQuery.isNotBlank()) {
            val query = filter.searchQuery.trim().lowercase()
            val matchesGarage = garageNo.contains(query)
            val matchesLine = bus.actualLineNumber.lowercase().contains(query)
            val matchesTitle = bus.lineTitle.lowercase().contains(query)
            if (!matchesGarage && !matchesLine && !matchesTitle) return@filter false
        }

        if (filter.selectedLines.isNotEmpty() && bus.actualLineNumber !in filter.selectedLines) {
            return@filter false
        }

        when (filter.loggedFilter) {
            LoggedFilter.LOGGED -> if (garageNo !in loggedGarageNumbers) return@filter false
            LoggedFilter.UNLOGGED -> if (garageNo in loggedGarageNumbers) return@filter false
            LoggedFilter.ALL -> Unit
        }

        if (filter.proximityEnabled && userLat != null && userLon != null) {
            val busLat = bus.lat.toDoubleOrNull()
            val busLon = bus.lon.toDoubleOrNull()
            if (busLat == null || busLon == null) return@filter false
            val distance = haversineDistance(userLat, userLon, busLat, busLon)
            if (distance > filter.proximityRadiusKm) return@filter false
        }

        if (excludedGarageNumbers.isNotEmpty() && garageNo in excludedGarageNumbers) {
            return@filter false
        }

        true
    }
}

fun haversineDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = (lat2 - lat1).toRadians()
    val dLon = (lon2 - lon1).toRadians()
    val a = sin(dLat / 2).pow(2) +
        cos(lat1.toRadians()) * cos(lat2.toRadians()) * sin(dLon / 2).pow(2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return r * c
}
