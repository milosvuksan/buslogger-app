package com.losmi.findmybus.data

import com.losmi.findmybus.model.*
import com.losmi.findmybus.util.getBusModelFromGarage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val NS = "novi_sad"
const val BG = "belgrade"
val cities = listOf(NS, BG)
fun cityName(id: String) = when (id) { NS -> "Novi Sad"; BG -> "Belgrade"; else -> "All cities" }

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Serializable
data class NetworkPreferences(
    val enabled: List<String> = listOf(NS),
    val defaultNetwork: String = NS,
    val preferredMode: String = "bus",
    val defaults: Map<String, String> = emptyMap(),
    val lines: List<LineOption> = emptyList(),
    val models: List<String> = emptyList(),
    val logDetail: String = "recommended"
) {
    fun withCities(selection: List<String>): NetworkPreferences {
        val valid = cities.filter { it in selection }.ifEmpty { listOf(NS) }
        return copy(enabled = valid, defaultNetwork = defaultNetwork.takeIf { it in valid } ?: valid.first(),
            preferredMode = preferredMode.takeIf { it in Fleet.modes } ?: "bus",
            logDetail = LogDetail.of(logDetail).key)
    }

    fun encode() = json.encodeToString(this)

    fun preferredJournal(journals: List<Journal>, network: String, fallback: String?): String? {
        val eligible = journals.filter { it.accepts(network) }
        return listOf(defaults[network], fallback).firstOrNull { id -> eligible.any { it.id == id } }
            ?: eligible.firstOrNull()?.id
    }

    companion object {
        fun decode(raw: String?) = runCatching {
            json.decodeFromString<NetworkPreferences>(raw.orEmpty()).let { it.withCities(it.enabled) }
        }.getOrElse { NetworkPreferences() }
    }
}

@Serializable
data class NetworkLine(val number: String, val title: String, val mode: String = "bus", val routeId: String = "")

@Serializable
internal data class Lines(val lines: List<NetworkLine>) {
    companion object {
        fun decode(raw: String) = json.decodeFromString<Lines>(raw).lines
    }
}

fun Journal.accepts(network: String) = networkId.isEmpty() || networkId == network

/** Read-only projection. Always edit by ID in the complete snapshot. */
data class NetworkFilter(val cities: List<String>, val city: String = "", val mode: String = "") {
    val requiredCity: String?
        get() = city.ifBlank { if (mode.isNotBlank() && mode != "bus") BG else "" }.ifEmpty { null }

    fun includes(entry: JournalEntry): Boolean =
        entry.networkId in cities && (city.isEmpty() || entry.networkId == city) && (mode.isEmpty() || entry.mode == mode)

    fun display(journals: List<Journal>) = journals
        .filter { it.networkId.isBlank() || (it.networkId in cities && (requiredCity == null || it.networkId == requiredCity)) }
        .map { it.copy(entries = it.entries.filter(::includes)) }
}

val JournalEntry.displayModel: String get() = busModel.ifBlank {
    if (networkId == NS) getBusModelFromGarage(garageNumber)
    else Fleet.lookup(mode, garageNumber, operatorId)?.model ?: "Unknown"
}

val JournalEntry.numberLabel: String get() = garageNumber.ifBlank {
    when {
        mode == "bg_voz" && serviceNumber.isNotBlank() -> "Service $serviceNumber"
        mode == "bg_voz" -> "BG Voz"
        lineNumber.isNotBlank() -> "Line $lineNumber"
        else -> Fleet.modeLabel(mode)
    }
}
val JournalEntry.networkLabel: String get() = listOf(
    cityName(networkId), Fleet.modeLabel(mode), operatorId, serviceNumber.takeIf { garageNumber.isNotBlank() }?.let {
        if (it.isNotBlank()) "Service $it" else ""
    }.orEmpty()
).filter { it.isNotBlank() }.joinToString(" · ")

fun Journal.reassignToBelgrade(ids: Set<String>, mode: String): Journal {
    require(accepts(BG) && mode in Fleet.modes)
    return copy(entries = entries.map { entry ->
        if (entry.id !in ids || entry.networkId != NS) entry
        else entry.copy(networkId = BG, mode = mode, routeId = "", vehicleId = "", serviceNumber = "",
            operatorId = if (mode == "bg_voz") "Srbijavoz" else "",
            boardingStation = null, exitStation = null)
    })
}
