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
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.LineOption
import com.losmi.findmybus.model.StationInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PreferencesRepository(private val context: Context) {

    private val sharedPreferences: SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context)

    fun loadJournals(): List<Journal> {
        val journalsJson = sharedPreferences.getString("journals", null) ?: return emptyList()
        return try {
            val jsonArray = JSONArray(journalsJson)
            (0 until jsonArray.length()).map { i ->
                val journalObj = jsonArray.getJSONObject(i)
                val entriesArray = journalObj.getJSONArray("entries")
                val entries = (0 until entriesArray.length()).map { j ->
                    val e = entriesArray.getJSONObject(j)
                    JournalEntry(
                        id = e.optString("id", java.util.UUID.randomUUID().toString()),
                        garageNumber = e.getString("garageNumber"),
                        lineNumber = e.optString("lineNumber", ""),
                        lineTitle = e.optString("lineTitle", ""),
                        busModel = e.optString("busModel", ""),
                        busSize = e.optString("busSize", ""),
                        dateOfSighting = e.optString("dateOfSighting", "")
                    )
                }
                Journal(
                    id = journalObj.getString("id"),
                    name = journalObj.getString("name"),
                    entries = entries
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun saveJournals(journals: List<Journal>) {
        try {
            val jsonArray = JSONArray()
            journals.forEach { journal ->
                val journalObj = JSONObject().apply {
                    put("id", journal.id)
                    put("name", journal.name)
                    val entriesArray = JSONArray()
                    journal.entries.forEach { entry ->
                        entriesArray.put(JSONObject().apply {
                            put("id", entry.id)
                            put("garageNumber", entry.garageNumber)
                            put("lineNumber", entry.lineNumber)
                            put("lineTitle", entry.lineTitle)
                            put("busModel", entry.busModel)
                            put("busSize", entry.busSize)
                            put("dateOfSighting", entry.dateOfSighting)
                        })
                    }
                    put("entries", entriesArray)
                }
                jsonArray.put(journalObj)
            }
            sharedPreferences.edit { putString("journals", jsonArray.toString()) }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun exportJournalAsJson(journal: Journal) {
        try {
            val jsonObject = JSONObject().apply {
                put("id", journal.id)
                put("name", journal.name)
                val entriesArray = JSONArray()
                journal.entries.forEach { entry ->
                    entriesArray.put(JSONObject().apply {
                        put("id", entry.id)
                        put("garageNumber", entry.garageNumber)
                        put("lineNumber", entry.lineNumber)
                        put("lineTitle", entry.lineTitle)
                        put("busModel", entry.busModel)
                        put("busSize", entry.busSize)
                        put("dateOfSighting", entry.dateOfSighting)
                    })
                }
                put("entries", entriesArray)
            }

            val fileName = "journal_${journal.name.replace(" ", "_")}_${System.currentTimeMillis()}.json"
            val jsonString = jsonObject.toString(2)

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
                    Toast.makeText(context, "Journal exported to Downloads/$fileName", Toast.LENGTH_LONG).show()
                }
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val file = java.io.File(downloadsDir, fileName)
                file.writeText(jsonString)
                Toast.makeText(context, "Journal exported to Downloads/$fileName", Toast.LENGTH_LONG).show()
            }
        } catch (e: IOException) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to export journal: ${e.message}", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to export journal: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun importJournalFromJson(jsonContent: String): Journal? {
        return try {
            val jsonObject = JSONObject(jsonContent)
            val name = jsonObject.optString("name", "Imported Journal")
            val entriesArray = jsonObject.optJSONArray("entries") ?: JSONArray()

            val entries = (0 until entriesArray.length()).map { i ->
                val e = entriesArray.getJSONObject(i)
                JournalEntry(
                    id = e.optString("id", java.util.UUID.randomUUID().toString()),
                    garageNumber = e.optString("garageNumber", ""),
                    lineNumber = e.optString("lineNumber", ""),
                    lineTitle = e.optString("lineTitle", ""),
                    busModel = e.optString("busModel", ""),
                    busSize = e.optString("busSize", ""),
                    dateOfSighting = e.optString("dateOfSighting",
                        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()))
                )
            }

            Journal(
                id = jsonObject.optString("id", java.util.UUID.randomUUID().toString()),
                name = name,
                entries = entries
            )
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to import journal: ${e.message}", Toast.LENGTH_LONG).show()
            null
        }
    }

    fun loadLineOptions(): List<LineOption> {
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
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun loadBusModels(): List<String> {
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

    fun getDefaultJournalId(): String? = sharedPreferences.getString("default_journal_id", null)

    fun setDefaultJournalId(id: String) {
        sharedPreferences.edit { putString("default_journal_id", id) }
    }
}

