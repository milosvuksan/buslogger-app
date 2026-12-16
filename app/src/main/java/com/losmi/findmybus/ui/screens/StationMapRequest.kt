package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.model.RideStationSelection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal enum class StationEndpoint(val key: String, val label: String, val title: String) {
    BOARDING("boarding", "Boarded at", "Boarding station"),
    EXIT("exit", "Exited at", "Exit station"),
    SIGHTING("sighting", "Seen at", "Sighting station")
}

private val stationJson = Json { ignoreUnknownKeys = true }

internal data class StationMapRequest(
    val endpoint: StationEndpoint,
    val lineNumber: String,
    val value: RideStationSelection?,
    val preferredVariantId: String?,
    val networkId: String = "novi_sad",
    val transportMode: String = "bus",
    val boardingStation: RideStationSelection? = null
) {
    fun payload() = buildJsonObject {
        put("type", "picker")
        put("networkId", networkId)
        put("transportMode", transportMode)
        put("endpoint", endpoint.key)
        put("lineNumber", lineNumber.trim())
        preferredVariantId?.let { put("preferredVariantId", it) }
        value?.let { put("value", stationJson.encodeToJsonElement(RideStationSelection.serializer(), it)) }
        if (endpoint == StationEndpoint.EXIT && boardingStation != null) {
            put("boardingStation", stationJson.encodeToJsonElement(RideStationSelection.serializer(), boardingStation))
        }
    }
}

internal fun stationFromMap(payload: String?): RideStationSelection? {
    if (payload == null) return null
    return runCatching { stationJson.decodeFromString(RideStationSelection.serializer(), payload) }.getOrNull()
}
