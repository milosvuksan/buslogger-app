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
import com.losmi.findmybus.cloud.AuthState
import com.losmi.findmybus.cloud.LocalSettings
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

    fun saveJournals(journals: List<Journal>) {
        try {
            val queue = AppCloudServices.cloud.authState.value is AuthState.SignedIn
            AppCloudServices.local.replaceJournals(AppCloudServices.cloud.activeNamespace, journals, queue)
            AppCloudServices.scheduleSync()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun exportJournalAsJson(journal: Journal) {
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
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                uri?.let {
                    resolver.openOutputStream(it)?.use { os -> os.write(jsonString.toByteArray()) }
                    Toast.makeText(context, "Collection exported to Downloads/$fileName", Toast.LENGTH_LONG).show()
                }
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val file = java.io.File(downloadsDir, fileName)
                file.writeText(jsonString)
                Toast.makeText(context, "Collection exported to Downloads/$fileName", Toast.LENGTH_LONG).show()
            }
        } catch (e: IOException) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to export collection: ${e.message}", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to export collection: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun importJournalFromJson(jsonContent: String): Journal? {
        return try {
            JournalCodec.decodeJournal(jsonContent)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to import collection: ${e.message}", Toast.LENGTH_LONG).show()
            null
        }
    }

    fun loadLineOptions(): List<LineOption> {
        AppCloudServices.local.loadSettings(AppCloudServices.cloud.activeNamespace)
            ?.lineOptions?.takeIf { it.isNotEmpty() }?.let { return it }
        val savedJson = sharedPreferences.getString("line_options", null)
        if (savedJson != null) {
            try {
                val jsonArray = JSONArray(savedJson)
                return (0 until jsonArray.length()).map { i ->
                    val obj = jsonArray.getJSONObject(i)
                    LineOption(number = obj.getString("number"), title = obj.getString("title"))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return loadDefaultLineOptions().also { saveLineOptions(it) }
    }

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

    fun saveLineOptions(options: List<LineOption>) {
        try {
            val jsonArray = JSONArray()
            options.forEach { option ->
                jsonArray.put(JSONObject().apply {
                    put("number", option.number)
                    put("title", option.title)
                })
            }
            sharedPreferences.edit { putString("line_options", jsonArray.toString()) }
            saveCloudSettings(lineOptions = options)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun loadBusModels(): List<String> {
        AppCloudServices.local.loadSettings(AppCloudServices.cloud.activeNamespace)
            ?.busModels?.takeIf { it.isNotEmpty() }?.let { return it }
        val savedJson = sharedPreferences.getString("bus_models", null)
        if (savedJson != null) {
            try {
                val jsonArray = JSONArray(savedJson)
                return (0 until jsonArray.length()).map { jsonArray.getString(it) }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return loadDefaultBusModels().also { saveBusModels(it) }
    }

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

    fun saveBusModels(models: List<String>) {
        try {
            val jsonArray = JSONArray()
            models.forEach { jsonArray.put(it) }
            sharedPreferences.edit { putString("bus_models", jsonArray.toString()) }
            saveCloudSettings(busModels = models)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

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
        ?: sharedPreferences.getString("default_journal_id", null)

    fun setDefaultJournalId(id: String) {
        sharedPreferences.edit { putString("default_journal_id", id) }
        saveCloudSettings(defaultJournalId = id)
    }

    private fun saveCloudSettings(
        defaultJournalId: String? = null,
        lineOptions: List<LineOption>? = null,
        busModels: List<String>? = null
    ) {
        val namespace = AppCloudServices.cloud.activeNamespace
        val current = AppCloudServices.local.loadSettings(namespace)
        val value = LocalSettings(
            defaultJournalId = defaultJournalId ?: current?.defaultJournalId
                ?: sharedPreferences.getString("default_journal_id", null),
            lineOptions = lineOptions ?: current?.lineOptions ?: emptyList(),
            busModels = busModels ?: current?.busModels ?: emptyList(),
            revision = current?.revision ?: 0
        )
        AppCloudServices.local.saveSettings(
            namespace,
            value,
            AppCloudServices.cloud.authState.value is AuthState.SignedIn
        )
        AppCloudServices.scheduleSync()
    }
}
