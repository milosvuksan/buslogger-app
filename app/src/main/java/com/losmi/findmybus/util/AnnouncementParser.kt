package com.losmi.findmybus.util

import com.losmi.findmybus.model.BusInfo
import com.losmi.findmybus.model.LineGroup
import com.losmi.findmybus.model.StationInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses the announcements JSON into a flat list of [BusInfo] (one per unique garage number).
 */
fun getAllBusesInfo(announcementsJson: String): List<BusInfo> {
    val busMap = mutableMapOf<String, BusInfo>()
    try {
        val stanice = flattenStations(JSONObject(announcementsJson))
        for (item in stanice) {
            val rawGarageNo = item.optString("garage_no", "").ifBlank { item.optString("garageNo", "") }
            if (rawGarageNo.isBlank()) continue
            val garageNo = sanitizeGarageNumber(rawGarageNo)
            if (busMap.contains(garageNo)) continue

            val (lat, lon) = extractCoordinates(item)
            busMap[garageNo] = BusInfo(
                garageNo = garageNo,
                actualLineNumber = extractLineNumber(item),
                lineTitle = item.optString("line_title", "").ifBlank { item.optString("lineTitle", "") },
                stationName = item.optString("station_name", "").ifBlank { item.optString("stationName", "") },
                lat = lat,
                lon = lon
            )
        }
    } catch (_: Exception) {}
    return busMap.values.sortedBy { it.garageNo.toIntOrNull() ?: Int.MAX_VALUE }
}

/**
 * Groups buses by line number, optionally filtering for a specific line.
 */
fun getLineGroups(announcementsJson: String, filterLineNumber: String? = null): List<LineGroup> {
    val allBuses = getAllBusesInfo(announcementsJson)
    val groupMap = mutableMapOf<String, MutableList<BusInfo>>()

    for (bus in allBuses) {
        val lineNum = bus.actualLineNumber.ifBlank { "Unknown" }
        if (filterLineNumber != null && !lineNum.equals(filterLineNumber, ignoreCase = true)) continue
        groupMap.getOrPut(lineNum) { mutableListOf() }.add(bus)
    }

    return groupMap.map { (lineNum, buses) ->
        LineGroup(
            actualLineNumber = lineNum,
            lineTitle = buses.firstOrNull { it.lineTitle.isNotBlank() }?.lineTitle ?: "Unknown",
            buses = buses.sortedBy { it.garageNo.toIntOrNull() ?: Int.MAX_VALUE }
        )
    }.sortedWith(compareBy({ it.actualLineNumber.toIntOrNull() ?: Int.MAX_VALUE }, { it.actualLineNumber }))
}

/**
 * Retrieves station info for a specific garage number from the announcements JSON.
 */
fun getStationsForGarage(announcementsJson: String, garageNo: String): List<StationInfo> {
    val stationsMap = mutableMapOf<String, StationInfo>()
    try {
        val stanice = flattenStations(JSONObject(announcementsJson))
        val targetGarage = sanitizeGarageNumber(garageNo)

        for (item in stanice) {
            val rawItemGarageNo = item.optString("garage_no", "").ifBlank { item.optString("garageNo", "") }
            if (sanitizeGarageNumber(rawItemGarageNo) != targetGarage) continue

            val stationName = item.optString("station_name", "").ifBlank { item.optString("stationName", "") }
            if (stationName.isNotBlank() && !stationsMap.contains(stationName)) {
                stationsMap[stationName] = StationInfo(
                    stationName = stationName,
                    stationsBetween = item.optInt("stations_between", 0),
                    stationGpsX = item.optString("stations_gpsx", ""),
                    stationGpsY = item.optString("stations_gpsy", "")
                )
            }
        }
    } catch (_: Exception) {}
    return stationsMap.values.sortedBy { it.stationsBetween }
}

/**
 * Processes announcements JSON into display strings and garage numbers.
 */
fun processAnnouncementsJson(
    announcementsJson: String,
    filterGarage: String? = null
): Pair<List<String>, List<String>> {
    val displays = mutableListOf<String>()
    val garageNumbers = mutableListOf<String>()
    val printedGarages = mutableSetOf<String>()

    try {
        val stanice = flattenStations(JSONObject(announcementsJson))
        val targetGarage = filterGarage?.let { sanitizeGarageNumber(it) }

        for (item in stanice) {
            val rawGarageNo = item.optString("garage_no", "").ifBlank { item.optString("garageNo", "") }
            if (rawGarageNo.isBlank()) continue
            val garageNo = sanitizeGarageNumber(rawGarageNo)
            if (printedGarages.contains(garageNo)) continue

            val lineTitle = item.optString("line_title", "").ifBlank { item.optString("lineTitle", "") }
            val actualLineNumber = extractLineNumber(item)
            val (lat, lon) = extractCoordinates(item)

            val mapPart = if (lat.isNotBlank() && lon.isNotBlank()) {
                " | Map: https://www.google.com/maps?q=${lat},${lon}"
            } else ""

            val display = "${actualLineNumber.ifBlank { "X" }} ${lineTitle.ifBlank { "X" }} | Garage: ${garageNo.ifBlank { "X" }} | $mapPart"

            if (targetGarage == null) {
                displays.add(display)
                printedGarages.add(garageNo)
                garageNumbers.add(garageNo)
            } else if (garageNo == targetGarage) {
                displays.add(display)
                printedGarages.add(garageNo)
                garageNumbers.add(garageNo)
                break
            }
        }
    } catch (_: Exception) {}
    return Pair(displays, garageNumbers)
}

// ── Private helpers ──

private fun flattenStations(root: JSONObject): List<JSONObject> {
    val result = mutableListOf<JSONObject>()
    val keys = root.keys()
    while (keys.hasNext()) {
        val v = root.opt(keys.next())
        if (v is JSONArray) {
            for (i in 0 until v.length()) {
                v.optJSONObject(i)?.let { result.add(it) }
            }
        }
    }
    return result
}

private fun extractLineNumber(item: JSONObject): String =
    item.optString("actual_line_number", "")
        .ifBlank { item.optString("line_number", "") }
        .ifBlank { item.optString("actualLineNumber", "") }

private fun extractCoordinates(item: JSONObject): Pair<String, String> {
    var lat = item.optString("lat", "").ifBlank { item.optString("stations_gpsx", "") }
    var lon = item.optString("lng", "").ifBlank {
        item.optString("lon", "").ifBlank { item.optString("stations_gpsy", "") }
    }
    val vehiclesArr = item.optJSONArray("vehicles")
    if (vehiclesArr != null && vehiclesArr.length() > 0) {
        val firstVehicle = vehiclesArr.optJSONObject(0)
        if (firstVehicle != null) {
            val vehLat = firstVehicle.optString("lat", "")
            val vehLng = firstVehicle.optString("lng", "").ifBlank { firstVehicle.optString("lon", "") }
            if (vehLat.isNotBlank()) lat = vehLat
            if (vehLng.isNotBlank()) lon = vehLng
        }
    }
    return Pair(lat, lon)
}

