package com.losmi.findmybus

import android.os.Bundle
import android.graphics.Typeface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.losmi.findmybus.ui.theme.FindMyBusTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancel
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import org.json.JSONObject
import org.json.JSONArray
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.Context
import androidx.core.net.toUri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.size
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import java.io.IOException
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import java.util.Calendar
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material.icons.filled.Edit
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.focus.onFocusChanged

data class BusInfo(
    val garageNo: String,
    val actualLineNumber: String,
    val lineTitle: String,
    val stationName: String,
    val lat: String,
    val lon: String
)

data class StationInfo(
    val stationName: String,
    val stationsBetween: Int,
    val stationGpsX: String,
    val stationGpsY: String
)

data class LineGroup(
    val actualLineNumber: String,
    val lineTitle: String,
    val buses: List<BusInfo>
)

data class JournalEntry(
    val id: String = java.util.UUID.randomUUID().toString(),
    val garageNumber: String,
    val lineNumber: String = "",
    val lineTitle: String = "",
    val busModel: String = "",
    val busSize: String = "",
    val dateOfSighting: String = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
)

data class Journal(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val entries: List<JournalEntry> = emptyList()
)

data class LineOption(
    val number: String,
    val title: String
)

class MainActivity : ComponentActivity() {
    private lateinit var sharedPreferences: SharedPreferences
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this)

        activityScope.launch(Dispatchers.IO) {
            try {
                checkAndUpdateStations()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        setContent {
            FindMyBusTheme {
                Main()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        activityScope.coroutineContext.cancel()
    }

    fun checkAndUpdateStations() {
        activityScope.launch(Dispatchers.Main) {
            try {
                val currentVersion = sharedPreferences.getString("stations_version", null)
                val newVersion = fetchStationsVersion()

                if (newVersion != null && (currentVersion == null || currentVersion != newVersion)) {
                    val stations = fetchStations()
                    if (stations != null && stations.isNotEmpty()) {
                        saveStations(stations)
                        sharedPreferences.edit {
                            putString("stations_version", newVersion)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private suspend fun fetchStationsVersion(): String? {
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL("https://online.nsmart.rs/publicapi/v1/announcement/announcement.php?action=get_booking_version")
                connection = url.openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.requestMethod = "GET"
                connection.setRequestProperty("Connection", "close")

                if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val version = JSONObject(response).optString("version", "")
                    version.ifBlank { null }
                } else {
                    null
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            } finally {
                connection?.disconnect()
            }
        }
    }

    private suspend fun fetchStations(): List<StationInfo>? {
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL("https://online.nsmart.rs/publicapi/v1/announcement/announcement.php?action=get_stations")
                connection = url.openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.requestMethod = "GET"
                connection.setRequestProperty("Connection", "close")

                if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val stationsArray = JSONArray(response)
                    val stations = mutableListOf<StationInfo>()

                    for (i in 0 until stationsArray.length()) {
                        val station = stationsArray.getJSONObject(i)
                        stations.add(
                            StationInfo(
                                station.optString("stationName", ""),
                                station.optInt("stationsBetween", 0),
                                station.optString("stationGpsX", ""),
                                station.optString("stationGpsY", "")
                            )
                        )
                    }
                    stations
                } else {
                    null
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun saveStations(stations: List<StationInfo>) {
        val stationsJson = JSONArray()
        stations.forEach { station ->
            val stationObj = JSONObject().apply {
                put("stationName", station.stationName)
                put("stationsBetween", station.stationsBetween)
                put("stationGpsX", station.stationGpsX)
                put("stationGpsY", station.stationGpsY)
            }
            stationsJson.put(stationObj)
        }
        sharedPreferences.edit {
            putString("cached_stations", stationsJson.toString())
        }
    }

    fun loadJournals(): List<Journal> {
        val journalsJson = sharedPreferences.getString("journals", null) ?: return emptyList()
        return try {
            val jsonArray = JSONArray(journalsJson)
            val journals = mutableListOf<Journal>()
            for (i in 0 until jsonArray.length()) {
                val journalObj = jsonArray.getJSONObject(i)
                val entriesArray = journalObj.getJSONArray("entries")
                val entries = mutableListOf<JournalEntry>()
                for (j in 0 until entriesArray.length()) {
                    val entryObj = entriesArray.getJSONObject(j)
                    entries.add(
                        JournalEntry(
                            id = entryObj.optString("id", java.util.UUID.randomUUID().toString()),
                            garageNumber = entryObj.getString("garageNumber"),
                            lineNumber = entryObj.optString("lineNumber", ""),
                            lineTitle = entryObj.optString("lineTitle", ""),
                            busModel = entryObj.optString("busModel", ""),
                            busSize = entryObj.optString("busSize", ""),
                            dateOfSighting = entryObj.optString("dateOfSighting", "")
                        )
                    )
                }
                journals.add(
                    Journal(
                        id = journalObj.getString("id"),
                        name = journalObj.getString("name"),
                        entries = entries
                    )
                )
            }
            journals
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
                        val entryObj = JSONObject().apply {
                            put("id", entry.id)
                            put("garageNumber", entry.garageNumber)
                            put("lineNumber", entry.lineNumber)
                            put("lineTitle", entry.lineTitle)
                            put("busModel", entry.busModel)
                            put("busSize", entry.busSize)
                            put("dateOfSighting", entry.dateOfSighting)
                        }
                        entriesArray.put(entryObj)
                    }
                    put("entries", entriesArray)
                }
                jsonArray.put(journalObj)
            }
            sharedPreferences.edit {
                putString("journals", jsonArray.toString())
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun exportJournalAsJson(context: Context, journal: Journal) {
        try {
            val jsonObject = JSONObject().apply {
                put("id", journal.id)
                put("name", journal.name)
                val entriesArray = JSONArray()
                journal.entries.forEach { entry ->
                    val entryObj = JSONObject().apply {
                        put("id", entry.id)
                        put("garageNumber", entry.garageNumber)
                        put("lineNumber", entry.lineNumber)
                        put("lineTitle", entry.lineTitle)
                        put("busModel", entry.busModel)
                        put("busSize", entry.busSize)
                        put("dateOfSighting", entry.dateOfSighting)
                    }
                    entriesArray.put(entryObj)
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
                    resolver.openOutputStream(it)?.use { outputStream ->
                        outputStream.write(jsonString.toByteArray())
                    }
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

    fun importJournalFromJson(context: Context, jsonContent: String): Journal? {
        return try {
            val jsonObject = JSONObject(jsonContent)
            val name = jsonObject.optString("name", "Imported Journal")
            val entriesArray = jsonObject.optJSONArray("entries") ?: JSONArray()

            val entries = mutableListOf<JournalEntry>()
            for (i in 0 until entriesArray.length()) {
                val entryObj = entriesArray.getJSONObject(i)
                entries.add(
                    JournalEntry(
                        id = entryObj.optString("id", java.util.UUID.randomUUID().toString()),
                        garageNumber = entryObj.optString("garageNumber", ""),
                        lineNumber = entryObj.optString("lineNumber", ""),
                        lineTitle = entryObj.optString("lineTitle", ""),
                        busModel = entryObj.optString("busModel", ""),
                        busSize = entryObj.optString("busSize", ""),
                        dateOfSighting = entryObj.optString("dateOfSighting", SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()))
                    )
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
                val options = mutableListOf<LineOption>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    options.add(LineOption(
                        number = obj.getString("number"),
                        title = obj.getString("title")
                    ))
                }
                return options
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        try {
            val inputStream = resources.openRawResource(R.raw.line_options)
            val jsonString = inputStream.bufferedReader().use { it.readText() }
            val jsonObject = JSONObject(jsonString)
            val linesArray = jsonObject.getJSONArray("lines")
            val options = mutableListOf<LineOption>()
            for (i in 0 until linesArray.length()) {
                val obj = linesArray.getJSONObject(i)
                options.add(LineOption(
                    number = obj.getString("number"),
                    title = obj.getString("title")
                ))
            }
            saveLineOptions(options)
            return options
        } catch (e: Exception) {
            e.printStackTrace()
            return emptyList()
        }
    }

    fun saveLineOptions(options: List<LineOption>) {
        try {
            val jsonArray = JSONArray()
            options.forEach { option ->
                val obj = JSONObject().apply {
                    put("number", option.number)
                    put("title", option.title)
                }
                jsonArray.put(obj)
            }
            sharedPreferences.edit {
                putString("line_options", jsonArray.toString())
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun loadBusModels(): List<String> {
        val savedJson = sharedPreferences.getString("bus_models", null)
        if (savedJson != null) {
            try {
                val jsonArray = JSONArray(savedJson)
                val models = mutableListOf<String>()
                for (i in 0 until jsonArray.length()) {
                    models.add(jsonArray.getString(i))
                }
                return models
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        try {
            val inputStream = resources.openRawResource(R.raw.bus_models)
            val jsonString = inputStream.bufferedReader().use { it.readText() }
            val jsonObject = JSONObject(jsonString)
            val modelsArray = jsonObject.getJSONArray("models")
            val models = mutableListOf<String>()
            for (i in 0 until modelsArray.length()) {
                models.add(modelsArray.getString(i))
            }
            saveBusModels(models)
            return models
        } catch (e: Exception) {
            e.printStackTrace()
            return emptyList()
        }
    }

    fun saveBusModels(models: List<String>) {
        try {
            val jsonArray = JSONArray()
            models.forEach { model ->
                jsonArray.put(model)
            }
            sharedPreferences.edit {
                putString("bus_models", jsonArray.toString())
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

@Composable
fun MinimalDropdown(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val expanded = remember { mutableStateOf(false) }

    val anchorWidth = remember { mutableStateOf(0) }
    val density = LocalDensity.current

    Surface(
        modifier = modifier
            .fillMaxWidth(0.9f)
            .height(44.dp)
            .onGloballyPositioned { coords ->
                anchorWidth.value = coords.size.width
            },
        color = Color(0xFF0F0F1A),
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 2.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable { expanded.value = !expanded.value }
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = options[selectedIndex],
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.align(Alignment.Center),
                textAlign = TextAlign.Center
            )

            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.align(Alignment.CenterEnd)
            )

            val menuModifier = if (anchorWidth.value > 0) {
                Modifier.width((anchorWidth.value / density.density).dp)
            } else {
                Modifier
            }

            DropdownMenu(
                expanded = expanded.value,
                onDismissRequest = { expanded.value = false },
                modifier = menuModifier
                    .background(Color(0xFF0F0F1A))
            ) {
                val optionsLocal = options
                optionsLocal.forEachIndexed { idx, opt ->
                    DropdownMenuItem(
                        text = { Text(opt, color = Color.White) },
                        onClick = {
                            onSelected(idx)
                            expanded.value = false
                        }
                    )
                }
            }
        }
    }
}

//gracias buslogic
fun sanitizeGarageNumber(garageNo: String): String {
    val sb = StringBuilder()
    for (ch in garageNo) {
        val nv = Character.getNumericValue(ch)
        if (nv in 0..9) {
            sb.append(nv)
        }
    }
    return sb.toString().trim()
}

fun getLogoResourceForGarage(garageNo: String): Int {
    val cleaned = sanitizeGarageNumber(garageNo)

    val garageNum = cleaned.toIntOrNull() ?: return R.drawable.ikarbus
    return when (garageNum) {
        in 700..899 -> R.drawable.neobus
        in 900..948 -> R.drawable.irisbus
        in 949..990 -> R.drawable.ikarbus
        in 991..997 -> R.drawable.feniksbus
        in 998..1039 -> R.drawable.mercedes
        in 1040..1089 -> R.drawable.bmc
        in 1090..1099 -> R.drawable.solaris
        in 1100..1114 -> R.drawable.hess
        in 1115..1132 -> R.drawable.solaris
        in 1133..1140 -> R.drawable.ikarbus
        else -> R.drawable.ikarbus
    }
}

fun getLogoSizeForGarage(@Suppress("UNUSED_PARAMETER") garageNo: String): Int {
    return 48
}

fun httpGetRaw1(urlStr: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
    val url = URL(urlStr)
    val conn = url.openConnection() as HttpURLConnection
    try {
        conn.requestMethod = "GET"
        conn.connectTimeout = 40000
        conn.readTimeout = 40000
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

fun getAllBusesInfo(announcementsJson: String): List<BusInfo> {
    val busMap = mutableMapOf<String, BusInfo>()

    try {
        val root = JSONObject(announcementsJson)
        val stanice = mutableListOf<JSONObject>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = root.opt(k)
            if (v is JSONArray) {
                for (i in 0 until v.length()) {
                    val item = v.optJSONObject(i)
                    if (item != null) stanice.add(item)
                }
            }
        }

        for (item in stanice) {
            val rawGarageNo = item.optString("garage_no", "").ifBlank { item.optString("garageNo", "") }
            if (rawGarageNo.isBlank()) continue

            val garageNo = sanitizeGarageNumber(rawGarageNo)

            if (busMap.contains(garageNo)) continue

            val stationName = item.optString("station_name", "").ifBlank { item.optString("stationName", "") }
            val lineTitle = item.optString("line_title", "").ifBlank { item.optString("lineTitle", "") }
            val actualLineNumber = item.optString("actual_line_number", "")
                .ifBlank { item.optString("line_number", "") }
                .ifBlank { item.optString("actualLineNumber", "") }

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

            busMap[garageNo] = BusInfo(garageNo, actualLineNumber, lineTitle, stationName, lat, lon)
        }
    } catch (_: Exception) {
    }

    return busMap.values.sortedBy { it.garageNo.toIntOrNull() ?: Int.MAX_VALUE }
}

fun getLineGroups(announcementsJson: String, filterLineNumber: String? = null): List<LineGroup> {
    val allBuses = getAllBusesInfo(announcementsJson)

    val groupMap = mutableMapOf<String, MutableList<BusInfo>>()

    for (bus in allBuses) {
        val lineNum = bus.actualLineNumber.ifBlank { "Unknown" }

        if (filterLineNumber != null && !lineNum.equals(filterLineNumber, ignoreCase = true)) {
            continue
        }

        groupMap.getOrPut(lineNum) { mutableListOf() }.add(bus)
    }

    return groupMap.map { (lineNum, buses) ->
        val lineTitle = buses.firstOrNull { it.lineTitle.isNotBlank() }?.lineTitle ?: "Unknown"
        LineGroup(
            actualLineNumber = lineNum,
            lineTitle = lineTitle,
            buses = buses.sortedBy { it.garageNo.toIntOrNull() ?: Int.MAX_VALUE }
        )
    }.sortedWith(compareBy({ it.actualLineNumber.toIntOrNull() ?: Int.MAX_VALUE }, { it.actualLineNumber }))
}

fun getStationsForGarage(announcementsJson: String, garageNo: String): List<StationInfo> {
    val stationsMap = mutableMapOf<String, StationInfo>()

    try {
        val root = JSONObject(announcementsJson)
        val stanice = mutableListOf<JSONObject>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = root.opt(k)
            if (v is JSONArray) {
                for (i in 0 until v.length()) {
                    val item = v.optJSONObject(i)
                    if (item != null) stanice.add(item)
                }
            }
        }

        val targetGarage = sanitizeGarageNumber(garageNo)

        for (item in stanice) {
            val rawItemGarageNo = item.optString("garage_no", "").ifBlank { item.optString("garageNo", "") }
            val itemGarageNo = sanitizeGarageNumber(rawItemGarageNo)
            if (itemGarageNo != targetGarage) continue

            val stationName = item.optString("station_name", "").ifBlank { item.optString("stationName", "") }
            if (stationName.isNotBlank() && !stationsMap.contains(stationName)) {
                val stationGpsX = item.optString("stations_gpsx", "")
                val stationGpsY = item.optString("stations_gpsy", "")
                val stationsBetween = item.optInt("stations_between", 0)

                stationsMap[stationName] = StationInfo(
                    stationName = stationName,
                    stationsBetween = stationsBetween,
                    stationGpsX = stationGpsX,
                    stationGpsY = stationGpsY
                )
            }
        }
    } catch (_: Exception) {
    }

    return stationsMap.values.sortedBy { it.stationsBetween }
}

fun processAnnouncementsJson(announcementsJson: String, filterGarage: String? = null): Pair<List<String>, List<String>> {
    val displays = mutableListOf<String>()
    val garageNumbers = mutableListOf<String>()
    val printedGarages = mutableSetOf<String>()

    try {
        val root = JSONObject(announcementsJson)

        val stanice = mutableListOf<JSONObject>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = root.opt(k)
            if (v is JSONArray) {
                for (i in 0 until v.length()) {
                    val item = v.optJSONObject(i)
                    if (item != null) stanice.add(item)
                }
            }
        }

        val targetGarage = filterGarage?.let { sanitizeGarageNumber(it) }

        for (item in stanice) {
            val rawGarageNo = item.optString("garage_no", "").ifBlank { item.optString("garageNo", "") }
            if (rawGarageNo.isBlank()) continue

            val garageNo = sanitizeGarageNumber(rawGarageNo)

            if (printedGarages.contains(garageNo)) continue

            val lineTitle = item.optString("line_title", "").ifBlank { item.optString("lineTitle", "") }
            val actualLineNumber = item.optString("actual_line_number", "")
                .ifBlank { item.optString("line_number", "") }
                .ifBlank { item.optString("actualLineNumber", "") }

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

            val mapPart = if (lat.isNotBlank() && lon.isNotBlank()) {
                " | Map: https://www.google.com/maps?q=${lat},${lon}"
            } else {
                ""
            }

            val display = "${actualLineNumber.ifBlank { "X" }} ${lineTitle.ifBlank { "X" }} | Garage: ${garageNo.ifBlank { "X" }} | ${mapPart}"

            if (targetGarage == null) {
                displays.add(display)
                printedGarages.add(garageNo)
                garageNumbers.add(garageNo)
            } else {
                if (garageNo == targetGarage) {
                    displays.add(display)
                    printedGarages.add(garageNo)
                    garageNumbers.add(garageNo)
                    break
                } else {
                    continue
                }
            }
        }

    } catch (_: Exception) {
    }

    return Pair(displays, garageNumbers)
}

fun extractGarageNumber(display: String): String {
    val garageMarker = "Garage: "
    val startIdx = display.indexOf(garageMarker)
    if (startIdx < 0) return ""
    val endIdx = display.indexOf(" |", startIdx)
    val garageStr = if (endIdx > startIdx) {
        display.substring(startIdx + garageMarker.length, endIdx)
    } else {
        display.substring(startIdx + garageMarker.length)
    }
    return sanitizeGarageNumber(garageStr.trim())
}

fun extractMapUrl(display: String): Pair<String, String?> {
    val marker = " | Map: "
    val idx = display.indexOf(marker)
    return if (idx >= 0) {
        val main = display.substring(0, idx)
        val url = display.substring(idx + marker.length).trim()
        Pair(main, url.ifBlank { null })
    } else {
        Pair(display, null)
    }
}

fun openMapUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        val fallback = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallback)
    }
}

@Composable
fun Search(
    modifier: Modifier = Modifier,
    loading: Boolean,
    fetchDone: Boolean,
    announcementsJson: String,
    status: String,
    searchResult: List<String>,
    lineGroupResults: List<LineGroup>,
    onFetchData: () -> Unit,
    onSearch: (String, Int) -> Unit
) {
    val hasAnnouncements = announcementsJson.isNotBlank()
    if (hasAnnouncements) {
        Spacer(modifier = Modifier.height(0.dp))
    }

    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))
    val ctx = LocalContext.current
    val mainActivity = ctx as? MainActivity

    val options = listOf("Garage Number", "Line Number")
    val selected = remember { mutableStateOf(0) }
    val garageInputValue = remember { mutableStateOf("") }
    val selectedLineIndex = remember { mutableStateOf(0) }
    var selectedGarageFromSearch by remember { mutableStateOf<String?>(null) }
    var stationsListFromSearch by remember { mutableStateOf<List<StationInfo>>(emptyList()) }

    var showAddToJournalDialog by remember { mutableStateOf(false) }
    var addToJournalBus by remember { mutableStateOf<BusInfo?>(null) }
    var showJournalSelector by remember { mutableStateOf(false) }

    var showNoResultsMessage by remember { mutableStateOf(false) }
    var searchPerformed by remember { mutableStateOf(false) }
    var selectedJournalIdForAdd by remember { mutableStateOf<String?>(null) }

    val availableLines = remember(announcementsJson, selected.value) {
        if (selected.value == 1 && announcementsJson.isNotBlank()) {
            val lineGroups = getLineGroups(announcementsJson, null)
            lineGroups.map { "${it.actualLineNumber} - ${it.lineTitle}" }
        } else {
            emptyList()
        }
    }

    LaunchedEffect(selectedLineIndex.value, selected.value) {
        if (selected.value == 1 && availableLines.isNotEmpty() && announcementsJson.isNotBlank()) {
            val lineNumber = availableLines[selectedLineIndex.value].split(" - ").firstOrNull()?.trim() ?: ""
            if (lineNumber.isNotBlank()) {
                onSearch(lineNumber, 1)
            }
        }
    }

    if (selectedGarageFromSearch != null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Stations for Garage ${sanitizeGarageNumber(selectedGarageFromSearch ?: "")} ",
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = segoe
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        selectedGarageFromSearch = null
                        stationsListFromSearch = emptyList()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))
                ) {
                    Text("Back", color = Color.White)
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (stationsListFromSearch.isEmpty()) {
                    Text("No stations found for this garage.", color = Color.White)
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(stationsListFromSearch) { station ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = station.stationName,
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = "Stations between: ${station.stationsBetween}",
                                        color = Color.Gray,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (station.stationGpsX.isNotBlank() && station.stationGpsY.isNotBlank()) {
                                        Text(
                                            text = "Coordinates: ${station.stationGpsX}, ${station.stationGpsY}",
                                            color = Color.Gray,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                if (station.stationGpsX.isNotBlank() && station.stationGpsY.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Map",
                                        color = Color(0xFF4169E1),
                                        textDecoration = TextDecoration.Underline,
                                        modifier = Modifier
                                            .clickable {
                                                openMapUrl(ctx, "https://www.google.com/maps?q=${station.stationGpsX},${station.stationGpsY}")
                                            }
                                            .padding(start = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.padding(top = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Find My Bus",
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = segoe
                )
            )

            Spacer(modifier = Modifier.height(2.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(Color(0xFF4169E1))
            )
            Spacer(modifier = Modifier.height(12.dp))
            MinimalDropdown(
                options = options,
                selectedIndex = selected.value,
                onSelected = {
                    selected.value = it
                    showNoResultsMessage = false
                    searchPerformed = false
                },
                modifier = Modifier
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (selected.value == 0) {
                OutlinedTextField(
                    value = garageInputValue.value,
                    onValueChange = {
                        garageInputValue.value = it
                        showNoResultsMessage = false
                    },
                    placeholder = { Text("Enter garage number", color = Color.Gray) },
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(56.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White)
                )
            } else {
                if (availableLines.isEmpty()) {
                    Text(
                        text = "Please fetch data first to see available lines",
                        color = Color.Gray,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    MinimalDropdown(
                        options = availableLines,
                        selectedIndex = selectedLineIndex.value,
                        onSelected = { selectedLineIndex.value = it },
                        modifier = Modifier
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(0.9f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onFetchData() },
                    modifier = Modifier
                        .width(140.dp)
                        .height(44.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray)
                ) {
                    Text("Fetch Data", color = Color.White)
                }

                Spacer(modifier = Modifier.width(12.dp))

                if (selected.value == 0) {
                    Button(
                        onClick = {
                            val searchInput = sanitizeGarageNumber(garageInputValue.value)
                            searchPerformed = true
                            showNoResultsMessage = true
                            onSearch(searchInput, selected.value)
                        },
                        modifier = Modifier
                            .width(160.dp)
                            .height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1)),
                        enabled = fetchDone && sanitizeGarageNumber(garageInputValue.value).isNotBlank()
                    ) {
                        Text("Search", color = Color.White)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (loading) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = status.ifBlank { "Fetching from API" },
                        color = Color.White
                    )
                }
            }

            if (!loading && selected.value == 0 && searchPerformed && searchResult.isEmpty() && showNoResultsMessage) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "No matching garage number found",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(16.dp)
                )
            }

            if (selected.value == 0 && searchResult.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                for (r in searchResult) {
                    val (_, mapUrl) = extractMapUrl(r)
                    val garageNo = extractGarageNumber(r)
                    val logoRes = getLogoResourceForGarage(garageNo)
                    val logoSize = getLogoSizeForGarage(garageNo)

                    val busInfoFromResult = remember(r) {
                        getAllBusesInfo(announcementsJson).firstOrNull {
                            sanitizeGarageNumber(it.garageNo) == garageNo
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedGarageFromSearch = garageNo
                                    stationsListFromSearch = getStationsForGarage(announcementsJson, garageNo)
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = logoRes),
                                contentDescription = "Bus logo",
                                modifier = Modifier.size(logoSize.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))

                            Column(
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (busInfoFromResult != null) {
                                        "${busInfoFromResult.actualLineNumber.ifBlank { "X" }} ${busInfoFromResult.lineTitle.ifBlank { "X" }}"
                                    } else {
                                        "Line Info Unavailable"
                                    },
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = "Garage: $garageNo",
                                    color = Color.Gray,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }

                            if (mapUrl != null) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "Map",
                                    color = Color(0xFF4169E1),
                                    textDecoration = TextDecoration.Underline,
                                    modifier = Modifier
                                        .clickable { openMapUrl(ctx, mapUrl) }
                                        .padding(start = 6.dp)
                                )
                            }
                        }
                        Button(
                            onClick = {
                                addToJournalBus = busInfoFromResult
                                showJournalSelector = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2ECC71)),
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) {
                            Text("Add to Journal", color = Color.White, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }


            if (selected.value == 1 && lineGroupResults.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(lineGroupResults) { lineGroup ->
                        lineGroup.buses.forEach { bus ->
                            val logoRes = getLogoResourceForGarage(bus.garageNo)
                            val logoSize = getLogoSizeForGarage(bus.garageNo)

                            Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedGarageFromSearch = sanitizeGarageNumber(bus.garageNo)
                                            stationsListFromSearch = getStationsForGarage(announcementsJson, bus.garageNo)
                                        },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Image(
                                        painter = painterResource(id = logoRes),
                                        contentDescription = "Bus logo",
                                        modifier = Modifier.size(logoSize.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))

                                    Column(
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = "${bus.actualLineNumber.ifBlank { "X" }} ${bus.lineTitle.ifBlank { "X" }}",
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            text = "Garage: ${sanitizeGarageNumber(bus.garageNo)}",
                                            color = Color.Gray,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }

                                    if (bus.lat.isNotBlank() && bus.lon.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            "Map",
                                            color = Color(0xFF4169E1),
                                            textDecoration = TextDecoration.Underline,
                                            modifier = Modifier
                                                .clickable {
                                                    openMapUrl(ctx, "https://www.google.com/maps?q=${bus.lat},${bus.lon}")
                                                }
                                                .padding(start = 6.dp)
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        addToJournalBus = bus
                                        showJournalSelector = true
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2ECC71)),
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                                ) {
                                    Text("Add to Journal", color = Color.White, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showJournalSelector && addToJournalBus != null) {
        val journals = mainActivity?.loadJournals() ?: emptyList()

        AlertDialog(
            onDismissRequest = {
                showJournalSelector = false
                addToJournalBus = null
                selectedJournalIdForAdd = null
            },
            title = { Text("Select Journal") },
            text = {
                if (journals.isEmpty()) {
                    Text("No journals available. Please create a journal first in the Journal tab.")
                } else {
                    Column {
                        journals.forEach { journal ->
                            TextButton(
                                onClick = {
                                    selectedJournalIdForAdd = journal.id
                                    showJournalSelector = false
                                    showAddToJournalDialog = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(journal.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showJournalSelector = false
                    addToJournalBus = null
                    selectedJournalIdForAdd = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAddToJournalDialog && addToJournalBus != null && selectedJournalIdForAdd != null) {
        val bus = addToJournalBus!!
        AddEntryDialog(
            onDismiss = {
                showAddToJournalDialog = false
                addToJournalBus = null
                selectedJournalIdForAdd = null
            },
            onConfirm = { entry ->
                val journals = mainActivity?.loadJournals()?.toMutableList() ?: mutableListOf()
                val journalIndex = journals.indexOfFirst { it.id == selectedJournalIdForAdd }
                if (journalIndex >= 0) {
                    val updatedJournal = journals[journalIndex].copy(
                        entries = journals[journalIndex].entries + entry
                    )
                    journals[journalIndex] = updatedJournal
                    mainActivity?.saveJournals(journals)
                    Toast.makeText(ctx, "Added to journal", Toast.LENGTH_SHORT).show()
                }
                showAddToJournalDialog = false
                addToJournalBus = null
                selectedJournalIdForAdd = null
            },
            prefillGarageNumber = sanitizeGarageNumber(bus.garageNo),
            prefillLineNumber = bus.actualLineNumber,
            prefillLineTitle = bus.lineTitle,
            mainActivity = mainActivity
        )
    }
}


@Composable
fun All(modifier: Modifier = Modifier, announcementsJson: String, status: String, onFetchData: () -> Unit, loading: Boolean) {
    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))
    val ctx = LocalContext.current
    val mainActivity = ctx as? MainActivity

    var selectedGarage by remember { mutableStateOf<String?>(null) }
    var stationsList by remember { mutableStateOf<List<StationInfo>>(emptyList()) }

    var showAddToJournalDialog by remember { mutableStateOf(false) }
    var addToJournalBus by remember { mutableStateOf<BusInfo?>(null) }
    var showJournalSelector by remember { mutableStateOf(false) }
    var selectedJournalIdForAdd by remember { mutableStateOf<String?>(null) }

    var showExcludeFilterDialog by remember { mutableStateOf(false) }
    var journals by remember { mutableStateOf(mainActivity?.loadJournals() ?: emptyList()) }
    var selectedJournalsToExclude by remember { mutableStateOf<Set<String>>(emptySet()) }
    var excludeAllJournals by remember { mutableStateOf(false) }

    val excludedGarageNumbers = remember(selectedJournalsToExclude, excludeAllJournals, journals) {
        if (excludeAllJournals) {
            journals.flatMap { journal -> journal.entries.map { it.garageNumber } }.toSet()
        } else {
            journals.filter { it.id in selectedJournalsToExclude }
                .flatMap { journal -> journal.entries.map { it.garageNumber } }
                .toSet()
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (selectedGarage == null) "All" else "Stations for Garage ${sanitizeGarageNumber(selectedGarage ?: "")} ",
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = segoe
                )
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = { onFetchData() }, colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray)) {
                    Text("Fetch Data", color = Color.White)
                }

                if (selectedGarage != null) {
                    Button(
                        onClick = {
                            selectedGarage = null
                            stationsList = emptyList()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))
                    ) {
                        Text("Back", color = Color.White)
                    }
                } else {
                    Button(
                        onClick = {
                            journals = mainActivity?.loadJournals() ?: emptyList()
                            showExcludeFilterDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (excludedGarageNumbers.isNotEmpty()) Color(0xFFF39C12) else Color(0xFF4169E1)
                        )
                    ) {
                        Text("Filter", color = Color.White)
                    }
                }
            }

            if (excludedGarageNumbers.isNotEmpty() && selectedGarage == null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Excluding ${excludedGarageNumbers.size} garage(s) from journals",
                    color = Color(0xFFF39C12),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (loading) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = status.ifBlank { "Request in Progress..." }, color = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (announcementsJson.isNotBlank() && !loading) {
                if (selectedGarage == null) {
                    val allBuses = getAllBusesInfo(announcementsJson)
                    val buses = allBuses.filter { bus ->
                        sanitizeGarageNumber(bus.garageNo) !in excludedGarageNumbers
                    }
                    if (buses.isEmpty()) {
                        Text(if (allBuses.isEmpty()) "No buses found." else "All buses filtered out.", color = Color.White)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(buses) { bus ->
                                val logoRes = getLogoResourceForGarage(bus.garageNo)
                                val logoSize = getLogoSizeForGarage(bus.garageNo)

                                Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Image(
                                            painter = painterResource(id = logoRes),
                                            contentDescription = "Bus logo",
                                            modifier = Modifier.size(logoSize.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))

                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    selectedGarage = sanitizeGarageNumber(bus.garageNo)
                                                    stationsList = getStationsForGarage(announcementsJson, bus.garageNo)
                                                }
                                        ) {
                                            Text(
                                                text = "${bus.actualLineNumber.ifBlank { "X" }} ${bus.lineTitle.ifBlank { "X" }}",
                                                color = Color.White,
                                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                            )
                                            Text(
                                                text = "Garage: ${sanitizeGarageNumber(bus.garageNo)}",
                                                color = Color.Gray,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }

                                        if (bus.lat.isNotBlank() && bus.lon.isNotBlank()) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                "Map",
                                                color = Color(0xFF4169E1),
                                                textDecoration = TextDecoration.Underline,
                                                modifier = Modifier
                                                    .clickable {
                                                        openMapUrl(ctx, "https://www.google.com/maps?q=${bus.lat},${bus.lon}")
                                                    }
                                                    .padding(start = 6.dp)
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            addToJournalBus = bus
                                            showJournalSelector = true
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2ECC71)),
                                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                                    ) {
                                        Text("Add to Journal", color = Color.White, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (stationsList.isEmpty()) {
                        Text("No stations found for this garage.", color = Color.White)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(stationsList) { station ->
                                val ctx = LocalContext.current

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = station.stationName,
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            text = "Stations between: ${station.stationsBetween}",
                                            color = Color.Gray,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        if (station.stationGpsX.isNotBlank() && station.stationGpsY.isNotBlank()) {
                                            Text(
                                                text = "Coordinates: ${station.stationGpsX}, ${station.stationGpsY}",
                                                color = Color.Gray,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                    if (station.stationGpsX.isNotBlank() && station.stationGpsY.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            "Map",
                                            color = Color(0xFF4169E1),
                                            textDecoration = TextDecoration.Underline,
                                            modifier = Modifier
                                                .clickable {
                                                    openMapUrl(ctx, "https://www.google.com/maps?q=${station.stationGpsX},${station.stationGpsY}")
                                                }
                                                .padding(start = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

        }
    }

    if (showJournalSelector && addToJournalBus != null) {
        val journals = mainActivity?.loadJournals() ?: emptyList()

        AlertDialog(
            onDismissRequest = {
                showJournalSelector = false
                addToJournalBus = null
                selectedJournalIdForAdd = null
            },
            title = { Text("Select Journal") },
            text = {
                if (journals.isEmpty()) {
                    Text("No journals available. Please create a journal first in the Journal tab.")
                } else {
                    Column {
                        journals.forEach { journal ->
                            TextButton(
                                onClick = {
                                    selectedJournalIdForAdd = journal.id
                                    showJournalSelector = false
                                    showAddToJournalDialog = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(journal.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showJournalSelector = false
                    addToJournalBus = null
                    selectedJournalIdForAdd = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAddToJournalDialog && addToJournalBus != null && selectedJournalIdForAdd != null) {
        val bus = addToJournalBus!!
        AddEntryDialog(
            onDismiss = {
                showAddToJournalDialog = false
                addToJournalBus = null
                selectedJournalIdForAdd = null
            },
            onConfirm = { entry ->
                val journals = mainActivity?.loadJournals()?.toMutableList() ?: mutableListOf()
                val journalIndex = journals.indexOfFirst { it.id == selectedJournalIdForAdd }
                if (journalIndex >= 0) {
                    val updatedJournal = journals[journalIndex].copy(
                        entries = journals[journalIndex].entries + entry
                    )
                    journals[journalIndex] = updatedJournal
                    mainActivity?.saveJournals(journals)
                    Toast.makeText(ctx, "Added to journal", Toast.LENGTH_SHORT).show()
                }
                showAddToJournalDialog = false
                addToJournalBus = null
                selectedJournalIdForAdd = null
            },
            prefillGarageNumber = sanitizeGarageNumber(bus.garageNo),
            prefillLineNumber = bus.actualLineNumber,
            prefillLineTitle = bus.lineTitle,
            mainActivity = mainActivity
        )
    }

    if (showExcludeFilterDialog) {
        AlertDialog(
            onDismissRequest = { showExcludeFilterDialog = false },
            title = { Text("Exclude from Journals") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    if (journals.isEmpty()) {
                        Text("No journals available.", color = Color.Gray)
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    excludeAllJournals = !excludeAllJournals
                                    if (excludeAllJournals) {
                                        selectedJournalsToExclude = emptySet()
                                    }
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = excludeAllJournals,
                                onCheckedChange = {
                                    excludeAllJournals = it
                                    if (it) {
                                        selectedJournalsToExclude = emptySet()
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "All Journals",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Or select specific journals:", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(4.dp))

                        journals.forEach { journal ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !excludeAllJournals) {
                                        selectedJournalsToExclude = if (journal.id in selectedJournalsToExclude) {
                                            selectedJournalsToExclude - journal.id
                                        } else {
                                            selectedJournalsToExclude + journal.id
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = journal.id in selectedJournalsToExclude,
                                    onCheckedChange = { checked ->
                                        selectedJournalsToExclude = if (checked) {
                                            selectedJournalsToExclude + journal.id
                                        } else {
                                            selectedJournalsToExclude - journal.id
                                        }
                                    },
                                    enabled = !excludeAllJournals
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = journal.name,
                                        color = if (excludeAllJournals) Color.Gray else Color.Unspecified
                                    )
                                    Text(
                                        text = "${journal.entries.size} entries",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.Gray
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExcludeFilterDialog = false }) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    selectedJournalsToExclude = emptySet()
                    excludeAllJournals = false
                    showExcludeFilterDialog = false
                }) {
                    Text("Clear All")
                }
            }
        )
    }
}


@Composable
fun UpdateStationDataDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update Station Data") },
        text = { Text("Are you sure you want to fetch the latest station data?") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Yes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("No")
            }
        }
    )
}

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val mainActivity = context as? MainActivity
    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))

    val journals = remember { mutableStateOf(mainActivity?.loadJournals() ?: emptyList()) }

    val sharedPreferences = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var defaultJournalId by remember {
        mutableStateOf(sharedPreferences.getString("default_journal_id", null))
    }

    var dropdownExpanded by remember { mutableStateOf(false) }

    val selectedJournalName = when {
        defaultJournalId != null -> journals.value.find { it.id == defaultJournalId }?.name ?: "Select Journal"
        journals.value.isNotEmpty() -> journals.value.first().name.also {
            defaultJournalId = journals.value.first().id
            sharedPreferences.edit { putString("default_journal_id", journals.value.first().id) }
        }
        else -> "Select Journal"
    }

    val lineOptions = remember { mutableStateOf(mainActivity?.loadLineOptions() ?: emptyList()) }
    val busModels = remember { mutableStateOf(mainActivity?.loadBusModels() ?: emptyList()) }

    val defaultLineOptions = remember {
        mutableStateOf<List<LineOption>>(emptyList())
    }
    val defaultBusModels = remember {
        mutableStateOf<List<String>>(emptyList())
    }

    LaunchedEffect(Unit) {
        mainActivity?.let { activity ->
            try {
                val inputStream = activity.resources.openRawResource(R.raw.line_options)
                val jsonString = inputStream.bufferedReader().use { it.readText() }
                val jsonObject = JSONObject(jsonString)
                val linesArray = jsonObject.getJSONArray("lines")
                val options = mutableListOf<LineOption>()
                for (i in 0 until linesArray.length()) {
                    val obj = linesArray.getJSONObject(i)
                    options.add(LineOption(
                        number = obj.getString("number"),
                        title = obj.getString("title")
                    ))
                }
                defaultLineOptions.value = options
            } catch (e: Exception) {
                e.printStackTrace()
            }

            try {
                val inputStream = activity.resources.openRawResource(R.raw.bus_models)
                val jsonString = inputStream.bufferedReader().use { it.readText() }
                val jsonObject = JSONObject(jsonString)
                val modelsArray = jsonObject.getJSONArray("models")
                val models = mutableListOf<String>()
                for (i in 0 until modelsArray.length()) {
                    models.add(modelsArray.getString(i))
                }
                defaultBusModels.value = models
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    val customLines = lineOptions.value.filter { line ->
        defaultLineOptions.value.none { it.number == line.number && it.title == line.title }
    }
    val customModels = busModels.value.filter { model ->
        !defaultBusModels.value.contains(model)
    }

    Box(
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 48.dp, start = 24.dp, end = 24.dp, bottom = 16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "Settings",
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = segoe
                ),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(32.dp))

            Text(
                text = "Default Journal",
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = segoe
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = selectedJournalName,
                    onValueChange = { },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { dropdownExpanded = true },
                    readOnly = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.clickable { dropdownExpanded = true }
                        )
                    }
                )
                DropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false }
                ) {
                    journals.value.forEach { journal ->
                        DropdownMenuItem(
                            text = { Text(journal.name) },
                            onClick = {
                                defaultJournalId = journal.id
                                sharedPreferences.edit { putString("default_journal_id", journal.id) }
                                dropdownExpanded = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Text(
                text = "Custom Lines",
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = segoe
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (customLines.isEmpty()) {
                Text(
                    text = "No custom lines added",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = segoe
                    )
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF2C2C2C), RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    customLines.forEach { line ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${line.number} - ${line.title}",
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = segoe
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Delete",
                                tint = Color.Red,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clickable {
                                        val updatedLines = lineOptions.value.filter {
                                            it.number != line.number || it.title != line.title
                                        }
                                        mainActivity?.saveLineOptions(updatedLines)
                                        lineOptions.value = updatedLines
                                    }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Text(
                text = "Custom Bus Models",
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = segoe
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (customModels.isEmpty()) {
                Text(
                    text = "No custom bus models added",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = segoe
                    )
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF2C2C2C), RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    customModels.forEach { model ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = model,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = segoe
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Delete",
                                tint = Color.Red,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clickable {
                                        val updatedModels = busModels.value.filter { it != model }
                                        mainActivity?.saveBusModels(updatedModels)
                                        busModels.value = updatedModels
                                    }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "TraNSport Integration",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = segoe
                        )
                    )
                    Text(
                        text = "Coming Soon...",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = segoe
                        )
                    )
                }
                Switch(
                    checked = false,
                    onCheckedChange = null,
                    enabled = false,
                    colors = SwitchDefaults.colors(
                        disabledCheckedThumbColor = Color.Gray,
                        disabledUncheckedThumbColor = Color.Gray,
                        disabledCheckedTrackColor = Color.DarkGray,
                        disabledUncheckedTrackColor = Color.DarkGray
                    )
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(style = SpanStyle(fontWeight = FontWeight.ExtraBold)) {
                            append("Lošmi")
                        }
                        append(" Projects")
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = segoe
                    ),
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(Color(0xFF4169E1))
                )
            }
        }
    }
}

@Composable
fun AddEntryDialog(
    onDismiss: () -> Unit,
    onConfirm: (JournalEntry) -> Unit,
    prefillGarageNumber: String = "",
    prefillLineNumber: String = "",
    prefillLineTitle: String = "",
    mainActivity: MainActivity? = null
) {
    val context = LocalContext.current
    val activity = mainActivity ?: (context as? MainActivity)

    var garageNumber by remember { mutableStateOf(prefillGarageNumber) }
    var lineNumber by remember { mutableStateOf(prefillLineNumber) }
    var lineTitle by remember { mutableStateOf(prefillLineTitle) }
    var busModel by remember { mutableStateOf("") }
    var busSize by remember { mutableStateOf("") }
    val currentDate = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }
    var dateOfSighting by remember { mutableStateOf(currentDate) }

    val busSizeExpanded = remember { mutableStateOf(false) }
    val busSizeOptions = listOf("Single", "Double")
    var hasAutoFilled by remember { mutableStateOf(false) }

    val lineOptions = remember { activity?.loadLineOptions() ?: emptyList() }
    val busModelOptions = remember { activity?.loadBusModels() ?: emptyList() }

    var showSaveLinePrompt by remember { mutableStateOf(false) }
    var showSaveBusModelPrompt by remember { mutableStateOf(false) }
    var pendingLineOption by remember { mutableStateOf<LineOption?>(null) }
    var pendingBusModel by remember { mutableStateOf<String?>(null) }
    var pendingEntry by remember { mutableStateOf<JournalEntry?>(null) }

    fun findExistingEntry(garageNo: String): JournalEntry? {
        if (garageNo.isBlank() || activity == null) return null
        val journals = activity.loadJournals()
        for (journal in journals) {
            for (entry in journal.entries) {
                if (entry.garageNumber.equals(garageNo, ignoreCase = true)) {
                    return entry
                }
            }
        }
        return null
    }

    fun performAutofill() {
        if (!hasAutoFilled && garageNumber.isNotBlank()) {
            val existingEntry = findExistingEntry(garageNumber)
            if (existingEntry != null) {
                if (busModel.isBlank()) {
                    busModel = existingEntry.busModel
                }
                if (busSize.isBlank()) {
                    busSize = existingEntry.busSize
                }
                hasAutoFilled = true
            }
        }
    }

    LaunchedEffect(Unit) {
        if (prefillGarageNumber.isNotBlank()) {
            performAutofill()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Journal Entry") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = garageNumber,
                    onValueChange = {
                        garageNumber = sanitizeGarageNumber(it)
                        hasAutoFilled = false
                    },
                    label = { Text("Garage Number *") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            if (!focusState.isFocused) {
                                performAutofill()
                            }
                        },
                    singleLine = true
                )
                var lineNumberExpanded by remember { mutableStateOf(false) }
                var lineNumberCustomMode by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth()) {
                    if (lineNumberCustomMode) {
                        OutlinedTextField(
                            value = lineNumber,
                            onValueChange = { lineNumber = it },
                            label = { Text("Line Number (optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable {
                                        lineNumberCustomMode = false
                                        lineNumberExpanded = true
                                    }
                                )
                            }
                        )
                    } else {
                        OutlinedTextField(
                            value = lineNumber,
                            onValueChange = { },
                            label = { Text("Line Number (optional)") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { lineNumberExpanded = true },
                            readOnly = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable { lineNumberExpanded = true }
                                )
                            }
                        )
                    }
                    DropdownMenu(
                        expanded = lineNumberExpanded,
                        onDismissRequest = { lineNumberExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Custom...") },
                            onClick = {
                                lineNumberCustomMode = true
                                lineNumberExpanded = false
                            }
                        )
                        lineOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("${option.number} - ${option.title}") },
                                onClick = {
                                    lineNumber = option.number
                                    lineTitle = option.title
                                    lineNumberExpanded = false
                                    lineNumberCustomMode = false
                                }
                            )
                        }
                    }
                }

                var lineTitleExpanded by remember { mutableStateOf(false) }
                var lineTitleCustomMode by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth()) {
                    if (lineTitleCustomMode) {
                        OutlinedTextField(
                            value = lineTitle,
                            onValueChange = { lineTitle = it },
                            label = { Text("Line Title") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable {
                                        lineTitleCustomMode = false
                                        lineTitleExpanded = true
                                    }
                                )
                            }
                        )
                    } else {
                        OutlinedTextField(
                            value = lineTitle,
                            onValueChange = { },
                            label = { Text("Line Title") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { lineTitleExpanded = true },
                            readOnly = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable { lineTitleExpanded = true }
                                )
                            }
                        )
                    }
                    DropdownMenu(
                        expanded = lineTitleExpanded,
                        onDismissRequest = { lineTitleExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Custom...") },
                            onClick = {
                                lineTitleCustomMode = true
                                lineTitleExpanded = false
                            }
                        )
                        lineOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("${option.number} - ${option.title}") },
                                onClick = {
                                    lineNumber = option.number
                                    lineTitle = option.title
                                    lineTitleExpanded = false
                                    lineTitleCustomMode = false
                                }
                            )
                        }
                    }
                }

                var busModelExpanded by remember { mutableStateOf(false) }
                var busModelCustomMode by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth()) {
                    if (busModelCustomMode) {
                        OutlinedTextField(
                            value = busModel,
                            onValueChange = { busModel = it },
                            label = { Text("Bus Model") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable {
                                        busModelCustomMode = false
                                        busModelExpanded = true
                                    }
                                )
                            }
                        )
                    } else {
                        OutlinedTextField(
                            value = busModel,
                            onValueChange = { },
                            label = { Text("Bus Model") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { busModelExpanded = true },
                            readOnly = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable { busModelExpanded = true }
                                )
                            }
                        )
                    }
                    DropdownMenu(
                        expanded = busModelExpanded,
                        onDismissRequest = { busModelExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Custom...") },
                            onClick = {
                                busModelCustomMode = true
                                busModelExpanded = false
                            }
                        )
                        busModelOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    busModel = option
                                    busModelExpanded = false
                                    busModelCustomMode = false
                                }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = busSize,
                        onValueChange = { },
                        label = { Text("Bus Size") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { busSizeExpanded.value = true },
                        readOnly = true,
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.clickable { busSizeExpanded.value = true }
                            )
                        }
                    )
                    DropdownMenu(
                        expanded = busSizeExpanded.value,
                        onDismissRequest = { busSizeExpanded.value = false }
                    ) {
                        busSizeOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    busSize = option
                                    busSizeExpanded.value = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = dateOfSighting,
                    onValueChange = { dateOfSighting = it },
                    label = { Text("Date of Sighting") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("yyyy-MM-dd") }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (garageNumber.isNotBlank()) {
                        performAutofill()

                        val newEntry = JournalEntry(
                            garageNumber = garageNumber,
                            lineNumber = lineNumber,
                            lineTitle = lineTitle,
                            busModel = busModel,
                            busSize = busSize,
                            dateOfSighting = dateOfSighting
                        )

                        val lineExists = lineOptions.any { it.number == lineNumber && it.title == lineTitle }
                        val isCustomLine = lineNumber.isNotBlank() && lineTitle.isNotBlank() && !lineExists

                        val modelExists = busModelOptions.contains(busModel)
                        val isCustomModel = busModel.isNotBlank() && !modelExists

                        if (isCustomLine) {
                            pendingLineOption = LineOption(lineNumber, lineTitle)
                            pendingEntry = newEntry
                            showSaveLinePrompt = true
                        } else if (isCustomModel) {
                            pendingBusModel = busModel
                            pendingEntry = newEntry
                            showSaveBusModelPrompt = true
                        } else {
                            onConfirm(newEntry)
                        }
                    }
                },
                enabled = garageNumber.isNotBlank()
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showSaveLinePrompt && pendingLineOption != null && pendingEntry != null) {
        AlertDialog(
            onDismissRequest = {
                showSaveLinePrompt = false
                val modelExists = busModelOptions.contains(pendingEntry!!.busModel)
                val isCustomModel = pendingEntry!!.busModel.isNotBlank() && !modelExists
                if (isCustomModel) {
                    pendingBusModel = pendingEntry!!.busModel
                    showSaveBusModelPrompt = true
                } else {
                    onConfirm(pendingEntry!!)
                    pendingEntry = null
                }
                pendingLineOption = null
            },
            title = { Text("Save Line Option?") },
            text = { Text("Do you want to save '${pendingLineOption!!.number} - ${pendingLineOption!!.title}' to the line options list for future use?") },
            confirmButton = {
                TextButton(onClick = {
                    val updatedLineOptions = lineOptions.toMutableList()
                    updatedLineOptions.add(pendingLineOption!!)
                    activity?.saveLineOptions(updatedLineOptions)
                    showSaveLinePrompt = false

                    val modelExists = busModelOptions.contains(pendingEntry!!.busModel)
                    val isCustomModel = pendingEntry!!.busModel.isNotBlank() && !modelExists
                    if (isCustomModel) {
                        pendingBusModel = pendingEntry!!.busModel
                        showSaveBusModelPrompt = true
                    } else {
                        onConfirm(pendingEntry!!)
                        pendingEntry = null
                    }
                    pendingLineOption = null
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSaveLinePrompt = false
                    val modelExists = busModelOptions.contains(pendingEntry!!.busModel)
                    val isCustomModel = pendingEntry!!.busModel.isNotBlank() && !modelExists
                    if (isCustomModel) {
                        pendingBusModel = pendingEntry!!.busModel
                        showSaveBusModelPrompt = true
                    } else {
                        onConfirm(pendingEntry!!)
                        pendingEntry = null
                    }
                    pendingLineOption = null
                }) {
                    Text("Don't Save")
                }
            }
        )
    }

    if (showSaveBusModelPrompt && pendingBusModel != null && pendingEntry != null) {
        AlertDialog(
            onDismissRequest = {
                showSaveBusModelPrompt = false
                onConfirm(pendingEntry!!)
                pendingEntry = null
                pendingBusModel = null
            },
            title = { Text("Save Bus Model?") },
            text = { Text("Do you want to save '$pendingBusModel' to the bus models list for future use?") },
            confirmButton = {
                TextButton(onClick = {
                    val updatedBusModels = busModelOptions.toMutableList()
                    updatedBusModels.add(pendingBusModel!!)
                    activity?.saveBusModels(updatedBusModels)
                    showSaveBusModelPrompt = false
                    onConfirm(pendingEntry!!)
                    pendingEntry = null
                    pendingBusModel = null
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSaveBusModelPrompt = false
                    onConfirm(pendingEntry!!)
                    pendingEntry = null
                    pendingBusModel = null
                }) {
                    Text("Don't Save")
                }
            }
        )
    }
}

@Composable
fun EditEntryDialog(
    entry: JournalEntry,
    onDismiss: () -> Unit,
    onConfirm: (JournalEntry) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? MainActivity

    var garageNumber by remember { mutableStateOf(entry.garageNumber) }
    var lineNumber by remember { mutableStateOf(entry.lineNumber) }
    var lineTitle by remember { mutableStateOf(entry.lineTitle) }
    var busModel by remember { mutableStateOf(entry.busModel) }
    var busSize by remember { mutableStateOf(entry.busSize) }
    var dateOfSighting by remember { mutableStateOf(entry.dateOfSighting) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val busSizeExpanded = remember { mutableStateOf(false) }
    val busSizeOptions = listOf("Single", "Double")

    val lineOptions = remember { activity?.loadLineOptions() ?: emptyList() }
    val busModelOptions = remember { activity?.loadBusModels() ?: emptyList() }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Entry") },
            text = { Text("Are you sure you want to delete this entry?") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) {
                    Text("Delete", color = Color(0xFFE74C3C))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Journal Entry") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = garageNumber,
                    onValueChange = { garageNumber = sanitizeGarageNumber(it) },
                    label = { Text("Garage Number *") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                var lineNumberExpanded by remember { mutableStateOf(false) }
                var lineNumberCustomMode by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth()) {
                    if (lineNumberCustomMode) {
                        OutlinedTextField(
                            value = lineNumber,
                            onValueChange = { lineNumber = it },
                            label = { Text("Line Number (optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable {
                                        lineNumberCustomMode = false
                                        lineNumberExpanded = true
                                    }
                                )
                            }
                        )
                    } else {
                        OutlinedTextField(
                            value = lineNumber,
                            onValueChange = { },
                            label = { Text("Line Number (optional)") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { lineNumberExpanded = true },
                            readOnly = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable { lineNumberExpanded = true }
                                )
                            }
                        )
                    }
                    DropdownMenu(
                        expanded = lineNumberExpanded,
                        onDismissRequest = { lineNumberExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Custom...") },
                            onClick = {
                                lineNumberCustomMode = true
                                lineNumberExpanded = false
                            }
                        )
                        lineOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("${option.number} - ${option.title}") },
                                onClick = {
                                    lineNumber = option.number
                                    lineTitle = option.title
                                    lineNumberExpanded = false
                                    lineNumberCustomMode = false
                                }
                            )
                        }
                    }
                }

                var lineTitleExpanded by remember { mutableStateOf(false) }
                var lineTitleCustomMode by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth()) {
                    if (lineTitleCustomMode) {
                        OutlinedTextField(
                            value = lineTitle,
                            onValueChange = { lineTitle = it },
                            label = { Text("Line Title") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable {
                                        lineTitleCustomMode = false
                                        lineTitleExpanded = true
                                    }
                                )
                            }
                        )
                    } else {
                        OutlinedTextField(
                            value = lineTitle,
                            onValueChange = { },
                            label = { Text("Line Title") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { lineTitleExpanded = true },
                            readOnly = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable { lineTitleExpanded = true }
                                )
                            }
                        )
                    }
                    DropdownMenu(
                        expanded = lineTitleExpanded,
                        onDismissRequest = { lineTitleExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Custom...") },
                            onClick = {
                                lineTitleCustomMode = true
                                lineTitleExpanded = false
                            }
                        )
                        lineOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("${option.number} - ${option.title}") },
                                onClick = {
                                    lineNumber = option.number
                                    lineTitle = option.title
                                    lineTitleExpanded = false
                                    lineTitleCustomMode = false
                                }
                            )
                        }
                    }
                }

                var busModelExpanded by remember { mutableStateOf(false) }
                var busModelCustomMode by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth()) {
                    if (busModelCustomMode) {
                        OutlinedTextField(
                            value = busModel,
                            onValueChange = { busModel = it },
                            label = { Text("Bus Model") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable {
                                        busModelCustomMode = false
                                        busModelExpanded = true
                                    }
                                )
                            }
                        )
                    } else {
                        OutlinedTextField(
                            value = busModel,
                            onValueChange = { },
                            label = { Text("Bus Model") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { busModelExpanded = true },
                            readOnly = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.clickable { busModelExpanded = true }
                                )
                            }
                        )
                    }
                    DropdownMenu(
                        expanded = busModelExpanded,
                        onDismissRequest = { busModelExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Custom...") },
                            onClick = {
                                busModelCustomMode = true
                                busModelExpanded = false
                            }
                        )
                        busModelOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    busModel = option
                                    busModelExpanded = false
                                    busModelCustomMode = false
                                }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = busSize,
                        onValueChange = { },
                        label = { Text("Bus Size") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { busSizeExpanded.value = true },
                        readOnly = true,
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.clickable { busSizeExpanded.value = true }
                            )
                        }
                    )
                    DropdownMenu(
                        expanded = busSizeExpanded.value,
                        onDismissRequest = { busSizeExpanded.value = false }
                    ) {
                        busSizeOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    busSize = option
                                    busSizeExpanded.value = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = dateOfSighting,
                    onValueChange = { dateOfSighting = it },
                    label = { Text("Date of Sighting") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("yyyy-MM-dd") }
                )

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE74C3C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Delete Entry", color = Color.White)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (garageNumber.isNotBlank()) {
                        onConfirm(
                            entry.copy(
                                garageNumber = garageNumber,
                                lineNumber = lineNumber,
                                lineTitle = lineTitle,
                                busModel = busModel,
                                busSize = busSize,
                                dateOfSighting = dateOfSighting
                            )
                        )
                    }
                },
                enabled = garageNumber.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun JournalScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val mainActivity = context as? MainActivity
    val sharedPreferences = remember { PreferenceManager.getDefaultSharedPreferences(context) }

    var journals by remember { mutableStateOf(mainActivity?.loadJournals() ?: emptyList()) }

    val defaultJournalId = sharedPreferences.getString("default_journal_id", null)

    var selectedJournalIndex by remember {
        mutableStateOf(
            if (journals.isNotEmpty()) {
                if (defaultJournalId != null) {
                    val defaultIndex = journals.indexOfFirst { it.id == defaultJournalId }
                    if (defaultIndex >= 0) defaultIndex else 0
                } else {
                    0
                }
            } else {
                null
            }
        )
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showAddEntryDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showEntryDetailsDialog by remember { mutableStateOf(false) }
    var selectedGarageEntries by remember { mutableStateOf<List<JournalEntry>>(emptyList()) }
    var newJournalName by remember { mutableStateOf("") }

    var showEditEntryDialog by remember { mutableStateOf(false) }
    var entryToEdit by remember { mutableStateOf<JournalEntry?>(null) }

    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))

    LaunchedEffect(journals.size, defaultJournalId) {
        if (journals.isNotEmpty() && selectedJournalIndex == null) {
            if (defaultJournalId != null) {
                val defaultIndex = journals.indexOfFirst { it.id == defaultJournalId }
                selectedJournalIndex = if (defaultIndex >= 0) defaultIndex else 0
            } else {
                selectedJournalIndex = 0
            }
        } else if (journals.isEmpty()) {
            selectedJournalIndex = null
        } else if (selectedJournalIndex != null && selectedJournalIndex!! >= journals.size) {
            selectedJournalIndex = 0
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Journal",
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = segoe
                )
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (journals.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("No journals", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { showCreateDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))
                    ) {
                        Text("Create Journal", color = Color.White)
                    }
                }
            } else {
                var journalDropdownExpanded by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (selectedJournalIndex != null && selectedJournalIndex!! < journals.size) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clickable { journalDropdownExpanded = !journalDropdownExpanded },
                                color = Color(0xFF0F0F1A),
                                shape = RoundedCornerShape(8.dp),
                                tonalElevation = 2.dp
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = journals[selectedJournalIndex!!].name,
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.align(Alignment.CenterStart)
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.ArrowDropDown,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.align(Alignment.CenterEnd)
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = journalDropdownExpanded,
                                onDismissRequest = { journalDropdownExpanded = false },
                                modifier = Modifier.background(Color(0xFF0F0F1A))
                            ) {
                                journals.forEachIndexed { index, journal ->
                                    DropdownMenuItem(
                                        text = { Text(journal.name, color = Color.White) },
                                        onClick = {
                                            selectedJournalIndex = index
                                            journalDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = { showCreateDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))
                    ) {
                        Text("New", color = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (selectedJournalIndex != null && selectedJournalIndex!! < journals.size) {
                    val selectedJournal = journals[selectedJournalIndex!!]

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showAddEntryDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2ECC71)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Add Entry", color = Color.White)
                        }
                        Button(
                            onClick = { mainActivity?.exportJournalAsJson(context, selectedJournal) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3498DB)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Export", color = Color.White)
                        }
                        Button(
                            onClick = { showDeleteDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE74C3C)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Delete", color = Color.White)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (selectedJournal.entries.isEmpty()) {
                        Text("No entries in this journal", color = Color.Gray)
                    } else {
                        val groupedEntries = selectedJournal.entries
                            .groupBy { it.garageNumber }
                            .mapValues { entries ->
                                entries.value.sortedBy { it.dateOfSighting }
                            }
                            .toList()
                            .sortedBy { it.first.toIntOrNull() ?: Int.MAX_VALUE }

                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(groupedEntries) { (garageNo, entriesList) ->
                                val logoRes = getLogoResourceForGarage(garageNo)
                                val logoSize = getLogoSizeForGarage(garageNo)
                                val firstEntry = entriesList.first()
                                val count = entriesList.size

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedGarageEntries = entriesList
                                            showEntryDetailsDialog = true
                                        }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Image(
                                        painter = painterResource(id = logoRes),
                                        contentDescription = "Bus logo",
                                        modifier = Modifier.size(logoSize.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${firstEntry.garageNumber} ${firstEntry.busModel.ifBlank { "?" }} ${firstEntry.busSize.ifBlank { "?" }}",
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            text = "${firstEntry.lineNumber.ifBlank { "?" }} ${firstEntry.lineTitle}",
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = "${firstEntry.dateOfSighting} • $count sighting${if (count > 1) "s" else ""}",
                                            color = Color.Gray,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text("Select a journal", color = Color.Gray)
                }
            }
        }
    }

    if (showEntryDetailsDialog && selectedGarageEntries.isNotEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF0F0F1A)),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "All Sightings - Garage ${selectedGarageEntries.first().garageNumber}",
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = segoe
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        showEntryDetailsDialog = false
                        selectedGarageEntries = emptyList()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))
                ) {
                    Text("Back", color = Color.White)
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(selectedGarageEntries) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${entry.garageNumber} ${entry.busModel.ifBlank { "?" }} ${entry.busSize.ifBlank { "?" }}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = "${entry.lineNumber.ifBlank { "?" }} ${entry.lineTitle}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = entry.dateOfSighting,
                                    color = Color.Gray,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit entry",
                                tint = Color(0xFF4169E1),
                                modifier = Modifier
                                    .size(24.dp)
                                    .clickable {
                                        entryToEdit = entry
                                        showEditEntryDialog = true
                                    }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        val filePickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri ->
            uri?.let {
                try {
                    val inputStream = context.contentResolver.openInputStream(it)
                    val jsonContent = inputStream?.bufferedReader()?.use { reader -> reader.readText() }

                    if (jsonContent != null) {
                        val importedJournal = mainActivity?.importJournalFromJson(context, jsonContent)
                        if (importedJournal != null) {
                            journals = journals + importedJournal
                            mainActivity.saveJournals(journals)
                            selectedJournalIndex = journals.size - 1
                            showCreateDialog = false
                            newJournalName = ""
                            Toast.makeText(context, "Journal imported successfully", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    Toast.makeText(context, "Failed to read file: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                newJournalName = ""
            },
            title = { Text("Create New Journal") },
            text = {
                Column {
                    OutlinedTextField(
                        value = newJournalName,
                        onValueChange = { newJournalName = it },
                        label = { Text("Journal Name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Or import from JSON file:",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { filePickerLauncher.launch("application/json") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3498DB)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Import from JSON", color = Color.White)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newJournalName.isNotBlank()) {
                            val newJournal = Journal(name = newJournalName)
                            journals = journals + newJournal
                            mainActivity?.saveJournals(journals)
                            selectedJournalIndex = journals.size - 1
                            showCreateDialog = false
                            newJournalName = ""
                        }
                    },
                    enabled = newJournalName.isNotBlank()
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    newJournalName = ""
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAddEntryDialog && selectedJournalIndex != null) {
        AddEntryDialog(
            onDismiss = { showAddEntryDialog = false },
            onConfirm = { entry ->
                val updatedJournal = journals[selectedJournalIndex!!].copy(
                    entries = journals[selectedJournalIndex!!].entries + entry
                )
                journals = journals.toMutableList().apply {
                    set(selectedJournalIndex!!, updatedJournal)
                }
                mainActivity?.saveJournals(journals)
                showAddEntryDialog = false
            },
            mainActivity = mainActivity
        )
    }

    if (showDeleteDialog && selectedJournalIndex != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Journal") },
            text = { Text("Are you sure you want to delete this journal? This action cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        journals = journals.filterIndexed { index, _ -> index != selectedJournalIndex }
                        mainActivity?.saveJournals(journals)
                        selectedJournalIndex = if (journals.isNotEmpty()) 0 else null
                        showDeleteDialog = false
                    }
                ) {
                    Text("Delete", color = Color(0xFFE74C3C))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showEditEntryDialog && entryToEdit != null && selectedJournalIndex != null) {
        EditEntryDialog(
            entry = entryToEdit!!,
            onDismiss = {
                showEditEntryDialog = false
                entryToEdit = null
            },
            onConfirm = { updatedEntry ->
                val currentJournal = journals[selectedJournalIndex!!]
                val updatedEntries = currentJournal.entries.map {
                    if (it.id == updatedEntry.id) updatedEntry else it
                }
                val updatedJournal = currentJournal.copy(entries = updatedEntries)
                journals = journals.toMutableList().apply {
                    set(selectedJournalIndex!!, updatedJournal)
                }
                mainActivity?.saveJournals(journals)

                selectedGarageEntries = updatedEntries.filter {
                    it.garageNumber == updatedEntry.garageNumber
                }

                showEditEntryDialog = false
                entryToEdit = null
                Toast.makeText(context, "Entry updated", Toast.LENGTH_SHORT).show()
            },
            onDelete = {
                val currentJournal = journals[selectedJournalIndex!!]
                val updatedEntries = currentJournal.entries.filter { it.id != entryToEdit!!.id }
                val updatedJournal = currentJournal.copy(entries = updatedEntries)
                journals = journals.toMutableList().apply {
                    set(selectedJournalIndex!!, updatedJournal)
                }
                mainActivity?.saveJournals(journals)

                val deletedGarageNumber = entryToEdit!!.garageNumber
                selectedGarageEntries = updatedEntries.filter {
                    it.garageNumber == deletedGarageNumber
                }

                if (selectedGarageEntries.isEmpty()) {
                    showEntryDetailsDialog = false
                }

                showEditEntryDialog = false
                entryToEdit = null
                Toast.makeText(context, "Entry deleted", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

fun getBusModelFromGarage(garageNo: String): String {
    val cleaned = sanitizeGarageNumber(garageNo)
    val garageNum = cleaned.toIntOrNull() ?: return "Unknown"
    return when (garageNum) {
        in 700..899 -> "Neobus"
        in 900..948 -> "Irisbus"
        in 949..990 -> "Ikarbus"
        in 991..997 -> "Feniksbus"
        in 998..1039 -> "Mercedes"
        in 1040..1089 -> "BMC"
        in 1090..1099 -> "Solaris"
        in 1100..1114 -> "Hess"
        in 1115..1132 -> "Solaris"
        in 1133..1140 -> "Ikarbus"
        else -> "Unknown"
    }
}

fun getGarageRange(garageNo: String): String {
    val cleaned = sanitizeGarageNumber(garageNo)
    val garageNum = cleaned.toIntOrNull() ?: return "Other"
    return when (garageNum) {
        in 700..799 -> "7xx"
        in 800..899 -> "8xx"
        in 900..999 -> "9xx"
        in 1000..1099 -> "10xx"
        in 1100..1199 -> "11xx"
        else -> "Other"
    }
}

data class StatData(
    val label: String,
    val value: Int,
    val color: Color
)

@Composable
fun BarChart(
    data: List<StatData>,
    modifier: Modifier = Modifier,
    title: String = ""
) {
    val maxValue = data.maxOfOrNull { it.value } ?: 1

    Column(modifier = modifier.fillMaxWidth()) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .padding(start = 40.dp, end = 16.dp, top = 16.dp, bottom = 32.dp)
        ) {
            val barWidth = size.width / (data.size * 2f)

            data.forEachIndexed { index, stat ->
                val barHeight = if (maxValue > 0) (stat.value.toFloat() / maxValue) * size.height else 0f
                val x = index * (barWidth + barWidth) + barWidth / 2

                drawRect(
                    color = stat.color,
                    topLeft = Offset(x, size.height - barHeight),
                    size = Size(barWidth, barHeight)
                )

                drawIntoCanvas { canvas ->
                    val paint = android.graphics.Paint().apply {
                        color = android.graphics.Color.WHITE
                        textSize = 28f
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    canvas.nativeCanvas.drawText(
                        stat.value.toString(),
                        x + barWidth / 2,
                        size.height - barHeight - 10f,
                        paint
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 40.dp, end = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            data.forEach { stat ->
                Text(
                    text = stat.label,
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun PieChart(
    data: List<StatData>,
    modifier: Modifier = Modifier,
    title: String = ""
) {
    val total = data.sumOf { it.value }.toFloat()

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        if (total > 0) {
            Canvas(
                modifier = Modifier
                    .size(180.dp)
                    .padding(16.dp)
            ) {
                var startAngle = -90f

                data.forEach { stat ->
                    val sweepAngle = (stat.value / total) * 360f
                    drawArc(
                        color = stat.color,
                        startAngle = startAngle,
                        sweepAngle = sweepAngle,
                        useCenter = true,
                        size = Size(size.width, size.height)
                    )
                    startAngle += sweepAngle
                }
            }

            Column(
                modifier = Modifier.padding(top = 8.dp)
            ) {
                data.filter { it.value > 0 }.forEach { stat ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(stat.color, RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${stat.label}: ${stat.value} (${String.format(Locale.US, "%.1f", (stat.value / total) * 100)}%)",
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        } else {
            Text("No data", color = Color.Gray)
        }
    }
}

@Composable
fun HorizontalBarChart(
    data: List<StatData>,
    modifier: Modifier = Modifier,
    title: String = ""
) {
    val maxValue = data.maxOfOrNull { it.value } ?: 1

    Column(modifier = modifier.fillMaxWidth()) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        data.forEach { stat ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stat.label,
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.width(60.dp)
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp)
                        .background(Color(0xFF1A1A2E), RoundedCornerShape(4.dp))
                ) {
                    val widthFraction = if (maxValue > 0) stat.value.toFloat() / maxValue else 0f
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(widthFraction)
                            .background(stat.color, RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = stat.value.toString(),
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun StatCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color(0xFF1A1A2E),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = Color(0xFF4169E1),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = title,
                color = Color.Gray,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun StatisticsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val mainActivity = context as? MainActivity
    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))

    var selectedTab by remember { mutableStateOf(0) }

    var journals by remember { mutableStateOf(mainActivity?.loadJournals() ?: emptyList()) }
    var selectedJournalIndex by remember { mutableStateOf(if (journals.isNotEmpty()) -1 else null) }

    val scrollState = rememberScrollState()

    val chartColors = listOf(
        Color(0xFF4169E1), // Royal Blue
        Color(0xFF2ECC71), // Green
        Color(0xFFE74C3C), // Red
        Color(0xFFF39C12), // Orange
        Color(0xFF9B59B6), // Purple
        Color(0xFF1ABC9C), // Teal
        Color(0xFFE91E63), // Pink
        Color(0xFF00BCD4), // Cyan
        Color(0xFFFF5722), // Deep Orange
        Color(0xFF8BC34A), // Light Green
        Color(0xFF673AB7), // Deep Purple
        Color(0xFFFFEB3B)  // Yellow
    )

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .fillMaxSize()
                .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Statistics",
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = segoe
                )
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1A1A2E), RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                listOf("Journal Stats", "Live API Stats").forEachIndexed { index, title ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedTab = index },
                        color = if (selectedTab == index) Color(0xFF4169E1) else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = title,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal
                            ),
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            when (selectedTab) {
                0 -> JournalStatsContent(
                    journals = journals,
                    selectedJournalIndex = selectedJournalIndex,
                    onJournalSelected = { selectedJournalIndex = it },
                    chartColors = chartColors
                )
                1 -> LiveApiStatsContent(chartColors = chartColors)
            }
        }
    }
}

@Composable
fun JournalStatsContent(
    journals: List<Journal>,
    selectedJournalIndex: Int?,
    onJournalSelected: (Int?) -> Unit,
    chartColors: List<Color>
) {
    var showTop5Lines by remember { mutableStateOf(true) }

    if (journals.isEmpty()) {
        Text("No journals available", color = Color.Gray, style = MaterialTheme.typography.bodyLarge)
    } else {
        var journalDropdownExpanded by remember { mutableStateOf(false) }

        val currentSelectionName = when (selectedJournalIndex) {
            -1 -> "All Journals"
            null -> "Select a journal"
            else -> if (selectedJournalIndex < journals.size) journals[selectedJournalIndex].name else "Select a journal"
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clickable { journalDropdownExpanded = !journalDropdownExpanded },
                color = Color(0xFF0F0F1A),
                shape = RoundedCornerShape(8.dp),
                tonalElevation = 2.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp)
                ) {
                    Text(
                        text = currentSelectionName,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                }
            }
            DropdownMenu(
                expanded = journalDropdownExpanded,
                onDismissRequest = { journalDropdownExpanded = false },
                modifier = Modifier.background(Color(0xFF0F0F1A))
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            "All Journals",
                            color = Color.White,
                            fontWeight = if (selectedJournalIndex == -1) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    onClick = {
                        onJournalSelected(-1)
                        journalDropdownExpanded = false
                    }
                )

                journals.forEachIndexed { index, journal ->
                    DropdownMenuItem(
                        text = { Text(journal.name, color = Color.White) },
                        onClick = {
                            onJournalSelected(index)
                            journalDropdownExpanded = false
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        val entries = when (selectedJournalIndex) {
            -1 -> journals.flatMap { it.entries }
            null -> emptyList()
            else -> if (selectedJournalIndex < journals.size) journals[selectedJournalIndex].entries else emptyList()
        }

        if (entries.isEmpty()) {
            Text(
                if (selectedJournalIndex == -1) "No entries in any journal" else "No entries in this journal",
                color = Color.Gray
            )
        } else {
            val totalBuses = entries.size
            val uniqueBuses = entries.map { it.garageNumber }.distinct().size
            val doubleBuses = entries.count { it.busSize.equals("Double", ignoreCase = true) }
            val singleBuses = entries.count { it.busSize.equals("Single", ignoreCase = true) }

            val modelCounts = entries.groupBy { getBusModelFromGarage(it.garageNumber) }
                .mapValues { it.value.size }
                .toList()
                .sortedByDescending { it.second }

            val rangeCounts = entries.groupBy { getGarageRange(it.garageNumber) }
                .mapValues { it.value.size }
                .toList()
                .sortedBy {
                    when (it.first) {
                        "7xx" -> 1
                        "8xx" -> 2
                        "9xx" -> 3
                        "10xx" -> 4
                        "11xx" -> 5
                        else -> 6
                    }
                }

            val lineCounts = entries.filter { it.lineNumber.isNotBlank() }
                .groupBy { it.lineNumber }
                .mapValues { it.value.size }
                .toList()
                .sortedByDescending { it.second }

            val monthlyCounts = entries.mapNotNull { entry ->
                try {
                    val parts = entry.dateOfSighting.split("-")
                    if (parts.size >= 2) "${parts[0]}-${parts[1]}" else null
                } catch (e: Exception) { null }
            }.groupBy { it }
                .mapValues { it.value.size }
                .toList()
                .sortedBy { it.first }

            val dayOfWeekCounts = entries.mapNotNull { entry ->
                try {
                    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                    val date = sdf.parse(entry.dateOfSighting)
                    if (date != null) {
                        val cal = Calendar.getInstance()
                        cal.time = date
                        cal.get(Calendar.DAY_OF_WEEK)
                    } else null
                } catch (e: Exception) { null }
            }.groupBy { it }
                .mapValues { it.value.size }

            val dayNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
            val orderedDays = (2..8).map { dayNum ->
                val actualDayNum = if (dayNum == 8) 1 else dayNum
                StatData(
                    label = dayNames[actualDayNum - 1],
                    value = dayOfWeekCounts[actualDayNum] ?: 0,
                    color = chartColors[(actualDayNum - 1) % chartColors.size]
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    title = "Unique Buses",
                    value = uniqueBuses.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = "Total Logged",
                    value = totalBuses.toString(),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            val sizeData = listOf(
                StatData("Single", singleBuses, Color(0xFF4169E1)),
                StatData("Double", doubleBuses, Color(0xFF2ECC71)),
                StatData("Unknown", totalBuses - singleBuses - doubleBuses, Color.Gray)
            ).filter { it.value > 0 }

            PieChart(
                data = sizeData,
                title = "Bus Size Distribution"
            )

            Spacer(modifier = Modifier.height(24.dp))

            if (lineCounts.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Buses by Line Number",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Row(
                        modifier = Modifier
                            .background(Color(0xFF1A1A2E), RoundedCornerShape(8.dp))
                            .padding(2.dp)
                    ) {
                        Surface(
                            modifier = Modifier.clickable { showTop5Lines = true },
                            color = if (showTop5Lines) Color(0xFF4169E1) else Color.Transparent,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "Top 5",
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier.clickable { showTop5Lines = false },
                            color = if (!showTop5Lines) Color(0xFF4169E1) else Color.Transparent,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "All",
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                val displayedLineCounts = if (showTop5Lines) lineCounts.take(5) else lineCounts
                val lineData = displayedLineCounts.mapIndexed { index, (line, count) ->
                    StatData(line, count, chartColors[index % chartColors.size])
                }

                HorizontalBarChart(
                    data = lineData,
                    title = ""
                )

                Spacer(modifier = Modifier.height(24.dp))
            }

            val modelData = modelCounts.mapIndexed { index, (model, count) ->
                StatData(model, count, chartColors[index % chartColors.size])
            }

            HorizontalBarChart(
                data = modelData,
                title = "Buses by Model"
            )

            Spacer(modifier = Modifier.height(24.dp))

            val rangeData = rangeCounts.mapIndexed { index, (range, count) ->
                StatData(range, count, chartColors[index % chartColors.size])
            }

            BarChart(
                data = rangeData,
                title = "Buses by Number Range"
            )

            Spacer(modifier = Modifier.height(24.dp))

            BarChart(
                data = orderedDays,
                title = "Buses by Day of Week"
            )

            Spacer(modifier = Modifier.height(24.dp))

            if (monthlyCounts.isNotEmpty()) {
                val monthData = monthlyCounts.mapIndexed { index, (month, count) ->
                    StatData(month.takeLast(5), count, chartColors[index % chartColors.size])
                }

                HorizontalBarChart(
                    data = monthData,
                    title = "Buses by Month"
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
fun LiveApiStatsContent(chartColors: List<Color>) {
    val announcementsJson = DataCache.announcementsJson

    if (announcementsJson.isNullOrBlank()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "No API data loaded",
                color = Color.Gray,
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Go to Search or All tab and fetch data first",
                color = Color.Gray,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    } else {
        val allBuses = remember(announcementsJson) { getAllBusesInfo(announcementsJson) }
        val totalBuses = allBuses.size

        if (totalBuses == 0) {
            Text(
                text = "No buses found in API data",
                color = Color.Gray,
                style = MaterialTheme.typography.bodyLarge
            )
        } else {
            StatCard(
                title = "Total Buses Online",
                value = totalBuses.toString(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))

            val lineCounts = allBuses.filter { it.actualLineNumber.isNotBlank() }
                .groupBy { it.actualLineNumber }
                .mapValues { it.value.size }
                .toList()
                .sortedByDescending { it.second }

            if (lineCounts.isNotEmpty()) {
                val lineData = lineCounts.mapIndexed { index, (line, count) ->
                    StatData(line, count, chartColors[index % chartColors.size])
                }

                PieChart(
                    data = lineData,
                    title = "Buses by Line Number"
                )

                Spacer(modifier = Modifier.height(24.dp))
            }

            val rangeCounts = allBuses.groupBy { getGarageRange(it.garageNo) }
                .mapValues { it.value.size }
                .toList()
                .sortedBy {
                    when (it.first) {
                        "7xx" -> 1
                        "8xx" -> 2
                        "9xx" -> 3
                        "10xx" -> 4
                        "11xx" -> 5
                        else -> 6
                    }
                }
                .filter { it.first != "Other" || it.second > 0 }

            if (rangeCounts.isNotEmpty()) {
                val rangeData = rangeCounts.mapIndexed { index, (range, count) ->
                    StatData(range, count, chartColors[index % chartColors.size])
                }

                BarChart(
                    data = rangeData,
                    title = "Buses by Garage Number Range"
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
fun Main(modifier: Modifier = Modifier) {
    val selected = remember { mutableStateOf(0) }

    var loading by remember { mutableStateOf(false) }
    var fetchDone by remember { mutableStateOf(false) }
    var announcementsJson by remember { mutableStateOf("") }

    var status by remember { mutableStateOf("") }

    var showApiLoadedNotification by remember { mutableStateOf(false) }
    var apiNotificationMessage by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val cachedData = DataCache.announcementsJson
        if (cachedData != null && cachedData.isNotBlank()) {
            announcementsJson = cachedData
            fetchDone = true
            status = "Data loaded from cache"
        } else if (DataCache.isApiLoading) {
            status = "Request in Progress..."
        }
    }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    val searchResult = remember { mutableStateListOf<String>() }
    val lineGroupResults = remember { mutableStateListOf<LineGroup>() }

    val urlStations = "https://online.nsmart.rs/publicapi/v1/networkextended.php?action=get_cities_extended"
    val urlStationIdsBase = "https://online.nsmart.rs/publicapi/v1/announcement/announcement.php?ibfm=TM00000&station_uids="
    val apiKey = "REDACTED"

    fun performFetch(showNotification: Boolean = false, forceStart: Boolean = false) {
        if (loading && !forceStart) return
        loading = true
        fetchDone = false
        announcementsJson = ""
        status = "Request in Progress..."
        searchResult.clear()

        scope.launch {
            try {
                val headers = mapOf("X-Api-Authentication" to apiKey, "Content-Type" to "application/json")

                val stationRes = withContext(Dispatchers.IO) { httpGetRaw1(urlStations, headers) }
                val codeStations = stationRes.first
                val bodyStations = stationRes.second
                if (codeStations in 200..299) {
                    status = "Request in Progress..."
                    val stationIds = mutableListOf<String>()
                    try {
                        val jo = JSONObject(bodyStations)
                        if (jo.has("stations")) {
                            val arr = jo.getJSONArray("stations")
                            for (i in 0 until arr.length()) {
                                val st = arr.optJSONObject(i)
                                if (st != null && st.has("id")) {
                                    stationIds.add(st.get("id").toString())
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }

                    if (stationIds.isNotEmpty()) {
                        val allStationIds = stationIds.joinToString(separator = ";")
                        status = "Request in Progress..."
                        val annRes = withContext(Dispatchers.IO) {
                            val urlAnn = "$urlStationIdsBase$allStationIds&action=get_all_trips"
                            httpGetRaw1(urlAnn, headers)
                        }
                        val codeAnn = annRes.first
                        val bodyAnn = annRes.second
                        if (codeAnn in 200..299) {
                            announcementsJson = bodyAnn
                            DataCache.announcementsJson = bodyAnn
                            DataCache.isApiLoading = false
                            fetchDone = true
                            status = "Fetch complete"
                            if (showNotification) {
                                apiNotificationMessage = "API Loaded!"
                                showApiLoadedNotification = true
                            }
                        } else {
                            announcementsJson = ""
                            fetchDone = false
                            DataCache.isApiLoading = false
                            DataCache.apiLoadError = "Announcements request failed (code $codeAnn)"
                            status = "Announcements request failed (code $codeAnn)"
                            scope.launch { snackbarHostState.showSnackbar(status) }
                        }
                    } else {
                        announcementsJson = ""
                        fetchDone = false
                        DataCache.isApiLoading = false
                        status = "No station IDs found"
                        scope.launch { snackbarHostState.showSnackbar(status) }
                    }
                } else {
                    announcementsJson = ""
                    fetchDone = false
                    DataCache.isApiLoading = false
                    status = "Stations request failed (code $codeStations)"
                    scope.launch { snackbarHostState.showSnackbar(status) }
                }
            } catch (_: UnknownHostException) {
                announcementsJson = ""
                fetchDone = false
                DataCache.isApiLoading = false
                status = "Network error: unable to resolve host. Check your device/emulator network, DNS, or proxy/VPN."
                scope.launch {
                    snackbarHostState.showSnackbar(status)
                }
            } catch (_: SocketTimeoutException) {
                announcementsJson = ""
                fetchDone = false
                DataCache.isApiLoading = false
                status = "Network timeout while connecting to API. Try again or check network connectivity."
                scope.launch { snackbarHostState.showSnackbar(status) }
            } catch (ex: Exception) {
                announcementsJson = ""
                fetchDone = false
                DataCache.isApiLoading = false
                status = "Fetch error: ${ex.message ?: "unknown"}"
                scope.launch { snackbarHostState.showSnackbar(status) }
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (DataCache.isApiLoading && announcementsJson.isBlank()) {
            performFetch(showNotification = true, forceStart = true)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color(0xFF0F0F1A),
        snackbarHost = { androidx.compose.material3.SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF0F0F1A)) {
                NavigationBarItem(
                    selected = selected.value == 0,
                    onClick = { selected.value = 0 },
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search",
                            tint = Color.White
                        )
                    },
                    label = { Text("Search", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == 1,
                    onClick = { selected.value = 1 },
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.List,
                            contentDescription = "All",
                            tint = Color.White
                        )
                    },
                    label = { Text("All", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == 2,
                    onClick = { selected.value = 2 },
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Journal",
                            tint = Color.White
                        )
                    },
                    label = { Text("Journal", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == 3,
                    onClick = { selected.value = 3 },
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Statistics",
                            tint = Color.White
                        )
                    },
                    label = { Text("Stats", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == 4,
                    onClick = { selected.value = 4 },
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Settings",
                            tint = Color.White
                        )
                    },
                    label = { Text("Settings", color = Color.White) }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            val contentModifier = Modifier.padding(innerPadding)
            when (selected.value) {
                0 -> Search(
                    modifier = contentModifier,
                    loading = loading,
                    fetchDone = fetchDone,
                    announcementsJson = announcementsJson,
                    status = status,
                    searchResult = searchResult,
                    lineGroupResults = lineGroupResults,
                    onFetchData = { performFetch() },
                    onSearch = { input, searchMode ->
                        if (announcementsJson.isBlank()) {
                            scope.launch { snackbarHostState.showSnackbar("No data fetched yet. Please Fetch Data first.") }
                        } else if (input.isBlank()) {
                            scope.launch { snackbarHostState.showSnackbar("Enter a ${if (searchMode == 0) "garage" else "line"} number to search.") }
                        } else {
                            if (searchMode == 0) {
                                val pair = processAnnouncementsJson(announcementsJson, input)
                                val results = pair.first
                                if (results.isEmpty()) {
                                    searchResult.clear()
                                } else {
                                    searchResult.clear()
                                    searchResult.addAll(results)
                                }
                                lineGroupResults.clear()
                            } else {
                                val lineGroups = getLineGroups(announcementsJson, input)
                                if (lineGroups.isEmpty()) {
                                    scope.launch { snackbarHostState.showSnackbar("No buses found for line number $input") }
                                    lineGroupResults.clear()
                                } else {
                                    lineGroupResults.clear()
                                    lineGroupResults.addAll(lineGroups)
                                }
                                searchResult.clear()
                            }
                        }
                    }
                )
                1 -> All(modifier = contentModifier, announcementsJson = announcementsJson, status = status, onFetchData = { performFetch() }, loading = loading)
                2 -> JournalScreen(modifier = contentModifier)
                3 -> StatisticsScreen(modifier = contentModifier)
                4 -> SettingsScreen(modifier = contentModifier)
            }

            AnimatedVisibility(
                visible = showApiLoadedNotification,
                enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp)
            ) {
                Surface(
                    color = Color(0xFF2ECC71),
                    shape = RoundedCornerShape(12.dp),
                    shadowElevation = 8.dp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = apiNotificationMessage,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }

            LaunchedEffect(showApiLoadedNotification) {
                if (showApiLoadedNotification) {
                    kotlinx.coroutines.delay(3000)
                    showApiLoadedNotification = false
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0F0F1A)
@Composable
fun MainMenu() {
    FindMyBusTheme {
        Main()
    }
}

