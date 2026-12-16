package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.data.BG
import com.losmi.findmybus.model.RideStationSelection
import com.losmi.findmybus.transit.StationChoice
import com.losmi.findmybus.transit.TransitCatalog
import com.losmi.findmybus.transit.TransitVariant
import com.losmi.findmybus.transit.stationSearchText

internal data class StationDirection(val variant: TransitVariant, val label: String, val matchesLine: Boolean)

/** Keep directional visits distinct. Searching all stops never assigns a direction implicitly. */
internal class StationList(private val catalog: TransitCatalog, private val mode: String, lineNumber: String) {
    private val line = lineNumber.trim()
    val directions: List<StationDirection>
    val lineLabels: Map<String, String>
    private val codes = catalog.stations.mapNotNull { stop ->
        stop.stopCode?.let { stop.id to stationSearchText(it) }
    }.toMap()

    init {
        val variants = catalog.routeVariants.associateBy { it.id }
        val stops = catalog.stations.associateBy { it.id }
        val labels = mutableMapOf<String, MutableSet<String>>()
        val matching = catalog.matchingRoutes(mode, line).map { it.id }.toSet()
        directions = catalog.routes.filter { it.mode == mode }.flatMap { route ->
            val number = route.displayNumber
            val matches = line.isNotEmpty() && route.id in matching
            route.variantIds.mapNotNull { id ->
                val variant = variants[id] ?: return@mapNotNull null
                // Novi Sad paths can run backwards. Use the published route title there.
                val last = stops[variant.stops.lastOrNull()?.stationId]?.name
                val label = if (catalog.networkId == BG && last != null) "$number → $last"
                    else "$number · ${route.name}"
                if (matches) variant.stops.forEach { stop ->
                    labels.getOrPut(stop.stationId) { linkedSetOf() }.add(label)
                }
                StationDirection(variant, label, matches)
            }
        }.sortedByDescending { it.matchesLine }
        lineLabels = labels.mapValues { it.value.joinToString("\n") }
    }

    fun initialDirection(preferred: String?): StationDirection? =
        directions.firstOrNull { it.variant.id == preferred && (line.isBlank() || it.matchesLine) }

    fun boardingIndex(direction: StationDirection?, boarding: RideStationSelection?): Int? {
        val variant = direction?.variant ?: return null
        val index = boarding?.sequence ?: return null
        if (catalog.networkId != BG || mode == "bg_voz" || (line.isNotEmpty() && !direction.matchesLine) ||
            boarding.catalogVersion != catalog.version || boarding.routeVariantId != variant.id ||
            boarding.directionId != variant.directionId || variant.stops.getOrNull(index)?.stationId != boarding.stationId ||
            variant.stops.any { !it.stationId.startsWith("belgrade:stop:") || it.stationId.startsWith("belgrade:stop:local-") }
        ) return null
        return index.takeIf { it < variant.stops.lastIndex }
    }

    fun choices(query: String, direction: StationDirection?, after: Int?, allStations: Boolean = false): List<StationChoice> {
        val rows = catalog.choices(query, direction?.variant?.id)
        if (after != null) return rows.sortedByDescending { (it.selection.sequence ?: -1) > after }
        if (direction != null) return rows
        val term = stationSearchText(query)
        val matches = if (line.isBlank() || allStations) rows else rows.filter { it.station.id in lineLabels }
        if (term.isEmpty()) return matches
        return matches.sortedBy { row ->
            when {
                term.isNotEmpty() && codes[row.station.id] == term -> 0
                row.station.id in lineLabels -> 1
                else -> 2
            }
        }
    }
}
