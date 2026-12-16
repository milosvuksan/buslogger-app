package com.losmi.findmybus.data

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.losmi.findmybus.R
import com.losmi.findmybus.cloud.AppCloudServices
import com.losmi.findmybus.cloud.OfflineJournalStore
import com.losmi.findmybus.cloud.LocalSettings
import com.losmi.findmybus.cloud.JournalSnapshot
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.LineOption
import com.losmi.findmybus.model.StationInfo
import com.losmi.findmybus.util.JournalCodec
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class PreferencesRepository(private val context: Context) {

    private val sharedPreferences: SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context)

    fun loadJournals(): List<Journal> {
        return AppCloudServices.local.loadJournals(AppCloudServices.cloud.activeNamespace)
    }

    fun snapshot(): JournalSnapshot = AppCloudServices.local.snapshot(AppCloudServices.cloud.activeNamespace)

    fun saveJournals(original: JournalSnapshot, journals: List<Journal>): Boolean {
        try {
            AppCloudServices.local.saveSnapshot(AppCloudServices.cloud.activeNamespace, original, journals)
        } catch (e: Exception) {
            Toast.makeText(context, "Changes not saved. ${e.message}", Toast.LENGTH_LONG).show()
            return false
        }
        AppCloudServices.scheduleSync()
        return true
    }

    fun exportJournalAsJson(journal: Journal, destination: android.net.Uri? = null) {
        try {
            val fileName = "journal_${journal.name.replace(" ", "_")}_${System.currentTimeMillis()}.json"
            val jsonString = JournalCodec.encodeJournal(journal)

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val resolver = context.contentResolver
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 1)
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                    ?: throw IOException("Cannot create the download.")
                try {
                    val stream = resolver.openOutputStream(uri) ?: throw IOException("Cannot open the download.")
                    stream.use { it.write(jsonString.toByteArray()) }
                    val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    if (resolver.update(uri, published, null, null) != 1) throw IOException("Cannot publish the download.")
                } catch (error: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw error
                }
                Toast.makeText(context, "Collection exported to Downloads/$fileName", Toast.LENGTH_LONG).show()
            } else {
                // Android 7–9 grants access to the chosen document only.
                val uri = destination ?: throw IOException("Choose an export location.")
                val stream = context.contentResolver.openOutputStream(uri) ?: throw IOException("Cannot open the document.")
                stream.use { it.write(jsonString.toByteArray()) }
                Toast.makeText(context, "Collection exported", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to export collection: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun importJournalFromJson(jsonContent: String): Journal? {
        return try {
            JournalCodec.importJournal(jsonContent)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to import collection: ${e.message}", Toast.LENGTH_LONG).show()
            null
        }
    }

    fun networkPreferences() = NetworkPreferences.decode(
        AppCloudServices.local.loadSettings(AppCloudServices.cloud.activeNamespace)?.networkPreferences
    )

    fun saveNetworks(value: NetworkPreferences) = saveCloudSettings(networkPreferences = value.encode())

    fun needsSetup() = AppCloudServices.cloud.activeNamespace == OfflineJournalStore.GUEST_NAMESPACE &&
        !AppCloudServices.local.hasData(OfflineJournalStore.GUEST_NAMESPACE) &&
        !sharedPreferences.getBoolean("network_setup", false)

    fun finishSetup(value: NetworkPreferences) {
        saveNetworks(value)
        sharedPreferences.edit { putBoolean("network_setup", true) }
    }

    fun lastRouteCity(networks: NetworkPreferences) =
        sharedPreferences.getString("route_city_" + AppCloudServices.cloud.activeNamespace, null)
            ?.takeIf { it in networks.enabled } ?: networks.defaultNetwork

    fun rememberRouteCity(city: String) {
        sharedPreferences.edit { putString("route_city_" + AppCloudServices.cloud.activeNamespace, city) }
    }

    fun loadRoutes(city: String, mode: String, networks: NetworkPreferences): List<NetworkLine> {
        if (city == NS) return loadLineOptions().map { NetworkLine(it.number, it.title) }
        val scheduled = runCatching {
            context.assets.open("belgrade/lines.json").bufferedReader().use { Lines.decode(it.readText()) }
        }.getOrDefault(emptyList())
        return scheduled.filter { it.mode == mode } + networks.lines.map { NetworkLine(it.number, it.title, mode) }
    }

    fun loadLineOptions(): List<LineOption> =
        AppCloudServices.local.loadSettings(AppCloudServices.cloud.activeNamespace)
            ?.lineOptions?.takeIf { it.isNotEmpty() } ?: loadDefaultLineOptions()

    fun loadDefaultLineOptions(): List<LineOption> {
        return try {
            val inputStream = context.resources.openRawResource(R.raw.line_options)
            val jsonString = inputStream.bufferedReader().use { it.readText() }
            val linesArray = JSONObject(jsonString).getJSONArray("lines")
            (0 until linesArray.length()).map { i ->
                val obj = linesArray.getJSONObject(i)
                LineOption(number = obj.getString("number"), title = obj.getString("title"))
            }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun saveLineOptions(options: List<LineOption>) = saveCloudSettings(lineOptions = options)

    fun loadBusModels(): List<String> =
        AppCloudServices.local.loadSettings(AppCloudServices.cloud.activeNamespace)
            ?.busModels?.takeIf { it.isNotEmpty() } ?: loadDefaultBusModels()

    fun loadDefaultBusModels(): List<String> {
        return try {
            val inputStream = context.resources.openRawResource(R.raw.bus_models)
            val jsonString = inputStream.bufferedReader().use { it.readText() }
            val modelsArray = JSONObject(jsonString).getJSONArray("models")
            (0 until modelsArray.length()).map { modelsArray.getString(it) }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun saveBusModels(models: List<String>) = saveCloudSettings(busModels = models)

    fun saveStations(stations: List<StationInfo>) {
        val stationsJson = JSONArray()
        stations.forEach { station ->
            stationsJson.put(JSONObject().apply {
                put("stationName", station.stationName)
                put("stationsBetween", station.stationsBetween)
                put("stationGpsX", station.stationGpsX)
                put("stationGpsY", station.stationGpsY)
            })
        }
        sharedPreferences.edit { putString("cached_stations", stationsJson.toString()) }
    }

    fun getStationsVersion(): String? = sharedPreferences.getString("stations_version", null)

    fun setStationsVersion(version: String) {
        sharedPreferences.edit { putString("stations_version", version) }
    }

    fun getDefaultJournalId(): String? = AppCloudServices.local.loadSettings(AppCloudServices.cloud.activeNamespace)?.defaultJournalId

    fun setDefaultJournalId(id: String) = saveCloudSettings(defaultJournalId = id)

    private fun saveCloudSettings(
        defaultJournalId: String? = null,
        lineOptions: List<LineOption>? = null,
        busModels: List<String>? = null,
        networkPreferences: String? = null
    ) {
        val namespace = AppCloudServices.cloud.activeNamespace
        val current = AppCloudServices.local.loadSettings(namespace)
        val value = LocalSettings(
            defaultJournalId = defaultJournalId ?: current?.defaultJournalId,
            lineOptions = lineOptions ?: current?.lineOptions ?: emptyList(),
            busModels = busModels ?: current?.busModels ?: emptyList(),
            revision = current?.revision ?: 0,
            networkPreferences = networkPreferences ?: current?.networkPreferences.orEmpty()
        )
        AppCloudServices.local.saveSettings(
            namespace,
            value,
            namespace != OfflineJournalStore.GUEST_NAMESPACE
        )
        AppCloudServices.scheduleSync()
    }
}
