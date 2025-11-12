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
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException
import java.net.UnknownHostException

import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.filled.Search

import org.json.JSONObject
import org.json.JSONArray

import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.size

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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FindMyBusTheme {
                Main()
            }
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

fun getLogoResourceForGarage(garageNo: String): Int {
    val garageNum = garageNo.toIntOrNull() ?: return R.drawable.neobus
    return when (garageNum) {
        in 700..899 -> R.drawable.neobus
        in 900..948 -> R.drawable.irisbus
        in 949..990 -> R.drawable.ikarbus
        in 991..997 -> R.drawable.feniksbus
        in 998..1039 -> R.drawable.mercedes
        in 1040..1089 -> R.drawable.bmc
        in 1090..1099 -> R.drawable.solaris
        in 1100..1114 -> R.drawable.hess
        else -> R.drawable.neobus
    }
}

fun getLogoSizeForGarage(garageNo: String): Int {
    val garageNum = garageNo.toIntOrNull() ?: return 48
    return when (garageNum) {
        in 1100..1114 -> 48
        else -> 48
    }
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
            val garageNo = item.optString("garage_no", "").ifBlank { item.optString("garageNo", "") }
            if (garageNo.isBlank()) continue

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

        for (item in stanice) {
            val itemGarageNo = item.optString("garage_no", "").ifBlank { item.optString("garageNo", "") }
            if (itemGarageNo != garageNo) continue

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

        for (item in stanice) {
            var garageNo = item.optString("garage_no", "").ifBlank { item.optString("garageNo", "") }
            if (garageNo.isBlank()) continue

            if (printedGarages.contains(garageNo)) continue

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

            val latDisplay = if (lat.isNotBlank()) lat else "X"
            val lonDisplay = if (lon.isNotBlank()) lon else "X"

            val mapPart = if (lat.isNotBlank() && lon.isNotBlank()) {
                " | Map: https://www.google.com/maps?q=${lat},${lon}"
            } else {
                ""
            }

            val display = "${if (actualLineNumber.isNotBlank()) actualLineNumber else "X"} ${if (lineTitle.isNotBlank()) lineTitle else "X"} | Garage: ${if (garageNo.isNotBlank()) garageNo else "X"} | $mapPart"

            if (filterGarage == null) {
                displays.add(display)
                printedGarages.add(garageNo)
                garageNumbers.add(garageNo)
            } else {
                if (garageNo == filterGarage) {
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
    return garageStr.trim()
}

fun extractMapUrl(display: String): Pair<String, String?> {
    val marker = " | Map: "
    val idx = display.indexOf(marker)
    return if (idx >= 0) {
        val main = display.substring(0, idx)
        val url = display.substring(idx + marker.length).trim()
        Pair(main, if (url.isNotBlank()) url else null)
    } else {
        Pair(display, null)
    }
}

fun openMapUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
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
    onFetchData: () -> Unit,
    onSearch: (String) -> Unit
) {
    val hasAnnouncements = announcementsJson.isNotBlank()
    if (hasAnnouncements) {
        Spacer(modifier = Modifier.height(0.dp))
    }

    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))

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

            val options = listOf("Garage Number", "Line Number")
            val selected = remember { mutableStateOf(0) }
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
                onSelected = { selected.value = it },
                modifier = Modifier
            )

            val garageInput = remember { mutableStateOf("") }

            if (selected.value == 0) {
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = garageInput.value,
                    onValueChange = { garageInput.value = it },
                    placeholder = { Text("Enter garage number", color = Color.Gray) },
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(56.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White)
                )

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

                    Button(
                        onClick = { onSearch(garageInput.value.trim()) },
                        modifier = Modifier
                            .width(160.dp)
                            .height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1)),
                        enabled = fetchDone
                    ) {
                        Text("Search", color = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (loading) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (status.isNotBlank()) status else "Fetching from API",
                            color = Color.White
                        )
                    }
                }

                    if (searchResult.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Search result:", color = Color.White, fontWeight = FontWeight.SemiBold)
                        for (r in searchResult) {
                            val (mainText, mapUrl) = extractMapUrl(r)
                            val garageNo = extractGarageNumber(r)
                            val logoRes = getLogoResourceForGarage(garageNo)
                            val logoSize = getLogoSizeForGarage(garageNo)
                            val ctx = LocalContext.current
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    painter = painterResource(id = logoRes),
                                    contentDescription = "Bus logo",
                                    modifier = Modifier.size(logoSize.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    mainText,
                                    color = Color.White,
                                    modifier = Modifier.weight(1f)
                                )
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
                        }
                    }
                }
            }
        }
    }


@Composable
fun All(modifier: Modifier = Modifier, announcementsJson: String, status: String, onFetchData: () -> Unit, loading: Boolean) {
    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))
    var selectedGarage by remember { mutableStateOf<String?>(null) }
    var stationsList by remember { mutableStateOf<List<StationInfo>>(emptyList()) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (selectedGarage == null) "All" else "Stations for Garage $selectedGarage",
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
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (loading) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = if (status.isNotBlank()) status else "Fetching from API", color = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (announcementsJson.isNotBlank() && !loading) {
                if (selectedGarage == null) {
                    val buses = getAllBusesInfo(announcementsJson)
                    if (buses.isEmpty()) {
                        Text("No buses found.", color = Color.White)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(buses) { bus ->
                                val logoRes = getLogoResourceForGarage(bus.garageNo)
                                val logoSize = getLogoSizeForGarage(bus.garageNo)
                                val ctx = LocalContext.current

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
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
                                                selectedGarage = bus.garageNo
                                                stationsList = getStationsForGarage(announcementsJson, bus.garageNo)
                                            }
                                    ) {
                                        Text(
                                            text = "${if (bus.actualLineNumber.isNotBlank()) bus.actualLineNumber else "X"} ${if (bus.lineTitle.isNotBlank()) bus.lineTitle else "X"}",
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            text = "Garage: ${bus.garageNo}",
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
}
@Composable
fun Main(modifier: Modifier = Modifier) {
    val selected = remember { mutableStateOf(0) }

    var loading by remember { mutableStateOf(false) }
    var fetchDone by remember { mutableStateOf(false) }
    var announcementsJson by remember { mutableStateOf("") }

    var status by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val cachedData = DataCache.announcementsJson
        if (cachedData != null && cachedData.isNotBlank()) {
            announcementsJson = cachedData
            fetchDone = true
            status = "Data loaded from cache"
        }
    }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    val searchResult = remember { mutableStateListOf<String>() }

    val urlStations = "https://online.nsmart.rs/publicapi/v1/networkextended.php?action=get_cities_extended"
    val urlStationIdsBase = "https://online.nsmart.rs/publicapi/v1/announcement/announcement.php?ibfm=TM00000&station_uids="
    val apiKey = "REDACTED"

    fun performFetch() {
        if (loading) return
        loading = true
        fetchDone = false
        announcementsJson = ""
        status = "Requesting stations..."
        searchResult.clear()

        scope.launch {
            try {
                val headers = mapOf("X-Api-Authentication" to apiKey, "Content-Type" to "application/json")

                val stationRes = withContext(Dispatchers.IO) { httpGetRaw1(urlStations, headers) }
                val codeStations = stationRes.first
                val bodyStations = stationRes.second
                if (codeStations in 200..299) {
                    status = "Parsing station IDs..."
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
                        status = "Requesting announcements..."
                        val annRes = withContext(Dispatchers.IO) {
                            val urlAnn = urlStationIdsBase + allStationIds + "&action=get_all_trips"
                            httpGetRaw1(urlAnn, headers)
                        }
                        val codeAnn = annRes.first
                        val bodyAnn = annRes.second
                        if (codeAnn in 200..299) {
                            announcementsJson = bodyAnn
                            fetchDone = true
                            status = "Fetch complete"
                        } else {
                            announcementsJson = ""
                            fetchDone = false
                            status = "Announcements request failed (code $codeAnn)"
                            scope.launch { snackbarHostState.showSnackbar(status) }
                        }
                    } else {
                        announcementsJson = ""
                        fetchDone = false
                        status = "No station IDs found"
                        scope.launch { snackbarHostState.showSnackbar(status) }
                    }
                } else {
                    announcementsJson = ""
                    fetchDone = false
                    status = "Stations request failed (code $codeStations)"
                    scope.launch { snackbarHostState.showSnackbar(status) }
                }
            } catch (_: UnknownHostException) {
                announcementsJson = ""
                fetchDone = false
                status = "Network error: unable to resolve host. Check your device/emulator network, DNS, or proxy/VPN."
                scope.launch {
                    snackbarHostState.showSnackbar(status)
                }
            } catch (_: SocketTimeoutException) {
                announcementsJson = ""
                fetchDone = false
                status = "Network timeout while connecting to API. Try again or check network connectivity."
                scope.launch { snackbarHostState.showSnackbar(status) }
            } catch (ex: Exception) {
                announcementsJson = ""
                fetchDone = false
                status = "Fetch error: ${ex.message ?: "unknown"}"
                scope.launch { snackbarHostState.showSnackbar(status) }
            } finally {
                loading = false
            }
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
            }
        }
    ) { innerPadding ->
        val contentModifier = Modifier.padding(innerPadding)
        when (selected.value) {
            0 -> Search(modifier = contentModifier, loading = loading, fetchDone = fetchDone, announcementsJson = announcementsJson, status = status, searchResult = searchResult, onFetchData = { performFetch() }, onSearch = { garage ->
                if (announcementsJson.isBlank()) {
                    scope.launch { snackbarHostState.showSnackbar("No data fetched yet. Please Fetch Data first.") }
                } else if (garage.isBlank()) {
                    scope.launch { snackbarHostState.showSnackbar("Enter a garage number to search.") }
                } else {
                    val pair = processAnnouncementsJson(announcementsJson, garage)
                    val results = pair.first
                    if (results.isEmpty()) {
                        scope.launch { snackbarHostState.showSnackbar("No matching garage found") }
                        searchResult.clear()
                    } else {
                        searchResult.clear()
                        searchResult.addAll(results)
                    }
                }
            })
            1 -> All(modifier = contentModifier, announcementsJson = announcementsJson, status = status, onFetchData = { performFetch() }, loading = loading)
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


