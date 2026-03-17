package com.losmi.findmybus.network

import com.losmi.findmybus.model.StationInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

fun httpGet(
    urlStr: String,
    headers: Map<String, String> = emptyMap(),
    timeoutMs: Int = 40_000
): Pair<Int, String> {
    val url = URL(urlStr)
    val conn = url.openConnection() as HttpURLConnection
    try {
        conn.requestMethod = "GET"
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("Connection", "close")
        System.setProperty("networkaddress.cache.ttl", "60")
        System.setProperty("networkaddress.cache.negative.ttl", "10")
        for ((k, v) in headers) conn.setRequestProperty(k, v)
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        return Pair(code, text)
    } finally {
        conn.disconnect()
    }
}

object ApiService {

    private const val VERSION_URL = "https://online.nsmart.rs/publicapi/v1/announcement/announcement.php?action=get_booking_version"
    private const val STATIONS_URL = "https://online.nsmart.rs/publicapi/v1/announcement/announcement.php?action=get_stations"

    suspend fun fetchStationsVersion(): String? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(VERSION_URL)
            connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("Connection", "close")

            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                JSONObject(response).optString("version", "").ifBlank { null }
            } else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun fetchStations(): List<StationInfo>? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(STATIONS_URL)
            connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("Connection", "close")

            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(response)
                (0 until arr.length()).map { i ->
                    val s = arr.getJSONObject(i)
                    StationInfo(
                        stationName = s.optString("stationName", ""),
                        stationsBetween = s.optInt("stationsBetween", 0),
                        stationGpsX = s.optString("stationGpsX", ""),
                        stationGpsY = s.optString("stationGpsY", "")
                    )
                }
            } else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            connection?.disconnect()
        }
    }
    fun checkAndUpdateStations(
        scope: CoroutineScope,
        getCurrentVersion: () -> String?,
        onSave: (stations: List<StationInfo>, version: String) -> Unit
    ) {
        scope.launch(Dispatchers.Main) {
            try {
                val currentVersion = getCurrentVersion()
                val newVersion = fetchStationsVersion()
                if (newVersion != null && (currentVersion == null || currentVersion != newVersion)) {
                    val stations = fetchStations()
                    if (!stations.isNullOrEmpty()) {
                        onSave(stations, newVersion)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}

