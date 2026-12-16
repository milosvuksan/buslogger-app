package com.losmi.findmybus.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.android.gms.location.LocationServices
import com.losmi.findmybus.R
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.BusFilterState
import com.losmi.findmybus.model.BusInfo
import com.losmi.findmybus.model.StationInfo
import com.losmi.findmybus.ui.components.BusFilterBottomSheet
import com.losmi.findmybus.util.applyBusFilter
import com.losmi.findmybus.util.getAllBusesInfo
import com.losmi.findmybus.util.getLineGroups
import com.losmi.findmybus.util.getStationsForGarage
import com.losmi.findmybus.util.sanitizeGarageNumber
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource

private const val BUS_SOURCE_ID = "bus-source"
private const val BUS_LAYER_ID = "bus-layer"
private const val BUS_MARKER_ICON = "bus-marker-icon"
private const val STATION_SOURCE_ID = "station-source"
private const val STATION_LAYER_ID = "station-layer"
private const val STATION_MARKER_ICON = "station-marker-icon"

private val DEFAULT_POSITION = LatLng(45.2671, 19.8335)

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun MapScreen(
    modifier: Modifier = Modifier,
    announcementsJson: String,
    focusLat: Double? = null,
    focusLon: Double? = null,
    focusGarageNo: String? = null,
    onFocusConsumed: () -> Unit = {},
    filterState: BusFilterState = BusFilterState(),
    onFilterChange: (BusFilterState) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val repo = remember { PreferencesRepository(context) }

    val locationPermissions = rememberMultiplePermissionsState(
        permissions = listOf(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        )
    )

    val allBuses = remember(announcementsJson) {
        if (announcementsJson.isNotBlank()) getAllBusesInfo(announcementsJson) else emptyList()
    }

    var journals by remember { mutableStateOf(repo.loadJournals()) }
    var showFilterSheet by remember { mutableStateOf(false) }

    var userLat by remember { mutableStateOf<Double?>(null) }
    var userLon by remember { mutableStateOf<Double?>(null) }

    LaunchedEffect(filterState.proximityEnabled) {
        if (filterState.proximityEnabled && locationPermissions.allPermissionsGranted) {
            getLastKnownLocation(context) { lat, lon ->
                userLat = lat
                userLon = lon
            }
        }
    }

    val filteredBuses = remember(allBuses, filterState, journals, userLat, userLon) {
        applyBusFilter(allBuses, filterState, journals, userLat, userLon)
    }

    val availableLines = remember(announcementsJson) {
        if (announcementsJson.isNotBlank()) {
            getLineGroups(announcementsJson, null).map { it.actualLineNumber to it.lineTitle }
        } else emptyList()
    }

    var selectedBus by remember { mutableStateOf<BusInfo?>(null) }
    var selectedStations by remember { mutableStateOf<List<StationInfo>>(emptyList()) }

    var mapView by remember { mutableStateOf<MapView?>(null) }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var styleLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(focusLat, focusLon, focusGarageNo, styleLoaded) {
        if (styleLoaded && focusLat != null && focusLon != null) {
            mapLibreMap?.animateCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(LatLng(focusLat, focusLon))
                        .zoom(16.0)
                        .build()
                ),
                1000
            )
            if (focusGarageNo != null) {
                val bus = allBuses.firstOrNull {
                    sanitizeGarageNumber(it.garageNo) == sanitizeGarageNumber(focusGarageNo)
                }
                if (bus != null) {
                    selectedBus = bus
                    selectedStations = if (announcementsJson.isNotBlank())
                        getStationsForGarage(announcementsJson, bus.garageNo) else emptyList()
                    loadedStyle?.let { style ->
                        style.getSourceAs<GeoJsonSource>(BUS_SOURCE_ID)
                            ?.setGeoJson(buildBusGeoJson(listOf(bus)))
                        updateStationSource(style, selectedStations)
                    }
                }
            }
            onFocusConsumed()
        }
    }

    LaunchedEffect(Unit) {
        if (!locationPermissions.allPermissionsGranted) {
            locationPermissions.launchMultiplePermissionRequest()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapView(ctx).also { mv ->
                    mapView = mv
                    mv.onCreate(null)

                    val styleJson = ctx.resources.openRawResource(R.raw.custom_dark_style)
                        .bufferedReader().use { it.readText() }

                    mv.getMapAsync { map ->
                        mapLibreMap = map

                        map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                            loadedStyle = style
                            allBuses.forEach { bus ->
                                val garageNo = sanitizeGarageNumber(bus.garageNo)
                                val iconId = "$BUS_MARKER_ICON-$garageNo"
                                style.addImage(iconId, createBusMarkerBitmap(ctx, garageNo))
                            }
                            style.addImage(STATION_MARKER_ICON, createStationMarkerBitmap(ctx))

                            val busGeoJson = buildBusGeoJson(filteredBuses)
                            style.addSource(GeoJsonSource(BUS_SOURCE_ID, busGeoJson))
                            style.addLayer(
                                SymbolLayer(BUS_LAYER_ID, BUS_SOURCE_ID)
                                    .withProperties(
                                        PropertyFactory.iconImage(Expression.get("iconImage")),
                                        PropertyFactory.iconSize(1.0f),
                                        PropertyFactory.iconAllowOverlap(true),
                                        PropertyFactory.textAllowOverlap(true)
                                    )
                            )

                            style.addSource(GeoJsonSource(STATION_SOURCE_ID, buildEmptyFeatureCollection()))
                            style.addLayer(
                                SymbolLayer(STATION_LAYER_ID, STATION_SOURCE_ID)
                                    .withProperties(
                                        PropertyFactory.iconImage(STATION_MARKER_ICON),
                                        PropertyFactory.iconSize(1.0f),
                                        PropertyFactory.iconAllowOverlap(true),
                                        PropertyFactory.iconIgnorePlacement(true)
                                    )
                            )

                            styleLoaded = true
                        }

                        map.cameraPosition = CameraPosition.Builder()
                            .target(DEFAULT_POSITION)
                            .zoom(12.0)
                            .build()

                        map.addOnMapClickListener { latLng ->
                            val screenPoint = map.projection.toScreenLocation(latLng)
                            val features = map.queryRenderedFeatures(
                                PointF(screenPoint.x, screenPoint.y),
                                BUS_LAYER_ID
                            )
                            if (features.isNotEmpty()) {
                                val feature = features[0]
                                val garageNo = feature.getStringProperty("garageNo")
                                if (garageNo != null) {
                                    val bus = allBuses.firstOrNull {
                                        sanitizeGarageNumber(it.garageNo) == garageNo
                                    }
                                    if (bus != null) {
                                        selectedBus = bus
                                        selectedStations = if (announcementsJson.isNotBlank())
                                            getStationsForGarage(announcementsJson, bus.garageNo) else emptyList()
                                        loadedStyle?.let { style ->
                                            style.getSourceAs<GeoJsonSource>(BUS_SOURCE_ID)
                                                ?.setGeoJson(buildBusGeoJson(listOf(bus)))
                                            updateStationSource(style, selectedStations)
                                        }
                                    }
                                }
                                true
                            } else {
                                if (selectedBus != null) {
                                    selectedBus = null
                                    selectedStations = emptyList()
                                    loadedStyle?.let { style ->
                                        style.getSourceAs<GeoJsonSource>(BUS_SOURCE_ID)
                                            ?.setGeoJson(buildBusGeoJson(filteredBuses))
                                        updateStationSource(style, emptyList())
                                    }
                                }
                                false
                            }
                        }
                    }
                }
            },
            update = { _ -> }
        )

        LaunchedEffect(filteredBuses, styleLoaded) {
            if (styleLoaded) {
                loadedStyle?.let { style ->
                    if (selectedBus == null) {
                        filteredBuses.forEach { bus ->
                            val garageNo = sanitizeGarageNumber(bus.garageNo)
                            val iconId = "$BUS_MARKER_ICON-$garageNo"
                            if (style.getImage(iconId) == null) {
                                style.addImage(iconId, createBusMarkerBitmap(context, garageNo))
                            }
                        }
                        val source = style.getSourceAs<GeoJsonSource>(BUS_SOURCE_ID)
                        source?.setGeoJson(buildBusGeoJson(filteredBuses))
                    }
                }
            }
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> mapView?.onStart()
                    Lifecycle.Event.ON_RESUME -> mapView?.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapView?.onPause()
                    Lifecycle.Event.ON_STOP -> mapView?.onStop()
                    Lifecycle.Event.ON_DESTROY -> mapView?.onDestroy()
                    else -> {}
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        FloatingActionButton(
            onClick = {
                journals = repo.loadJournals()
                showFilterSheet = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = if (selectedBus != null) 390.dp else 80.dp),
            containerColor = if (filterState.activeFilterCount > 0) Color(0xFFF39C12) else Color(0xFF1A1A2E),
            contentColor = Color.White,
            shape = CircleShape
        ) {
            BadgedBox(
                badge = {
                    if (filterState.activeFilterCount > 0) {
                        Badge(containerColor = Color(0xFFE74C3C)) {
                            Text("${filterState.activeFilterCount}", color = Color.White)
                        }
                    }
                }
            ) {
                Icon(
                    painter = painterResource(id = android.R.drawable.ic_menu_sort_by_size),
                    contentDescription = "Filter"
                )
            }
        }

        FloatingActionButton(
            onClick = {
                if (locationPermissions.allPermissionsGranted) {
                    getLastKnownLocation(context) { lat, lon ->
                        mapLibreMap?.animateCamera(
                            CameraUpdateFactory.newCameraPosition(
                                CameraPosition.Builder()
                                    .target(LatLng(lat, lon))
                                    .zoom(15.0)
                                    .build()
                            ),
                            1000
                        )
                    }
                } else {
                    locationPermissions.launchMultiplePermissionRequest()
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = if (selectedBus != null) 320.dp else 16.dp),
            containerColor = Color(0xFF1A1A2E),
            contentColor = Color.White,
            shape = CircleShape
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_my_location),
                contentDescription = "My Location"
            )
        }

        AnimatedVisibility(
            visible = selectedBus != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            selectedBus?.let { bus ->
                BusDetailCard(
                    bus = bus,
                    stations = selectedStations,
                    onClose = {
                        selectedBus = null
                        selectedStations = emptyList()
                        loadedStyle?.let { style ->
                            style.getSourceAs<GeoJsonSource>(BUS_SOURCE_ID)
                                ?.setGeoJson(buildBusGeoJson(filteredBuses))
                            updateStationSource(style, emptyList())
                        }
                    },
                    onStationClick = { station ->
                        val lat = station.stationGpsX.toDoubleOrNull()
                        val lon = station.stationGpsY.toDoubleOrNull()
                        if (lat != null && lon != null) {
                            mapLibreMap?.animateCamera(
                                CameraUpdateFactory.newCameraPosition(
                                    CameraPosition.Builder()
                                        .target(LatLng(lat, lon))
                                        .zoom(16.0)
                                        .build()
                                ),
                                500
                            )
                        }
                    }
                )
            }
        }
    }

    if (showFilterSheet) {
        BusFilterBottomSheet(
            filterState = filterState,
            onFilterChange = onFilterChange,
            onDismiss = { showFilterSheet = false },
            availableLines = availableLines,
            journals = journals,
            showProximity = true,
            showLoggedFilter = true,
            showJournalExclusion = true,
            showLineFilter = true
        )
    }
}

@Composable
private fun BusDetailCard(
    bus: BusInfo,
    stations: List<StationInfo>,
    onClose: () -> Unit,
    onStationClick: (StationInfo) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Garage: ${sanitizeGarageNumber(bus.garageNo)}",
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Line ${bus.actualLineNumber.ifBlank { "N/A" }} — ${bus.lineTitle.ifBlank { "Unknown" }}",
                        color = Color(0xFF4169E1),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            if (bus.stationName.isNotBlank()) {
                Text(
                    text = "Current station: ${bus.stationName}",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = Color(0xFF2A2A3E)
            )

            if (stations.isEmpty()) {
                Text("No station data available", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    "Stations (${stations.size})",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                LazyColumn {
                    items(stations) { station ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(Color(0xFF4169E1), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = station.stationName,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                                )
                                if (station.stationGpsX.isNotBlank() && station.stationGpsY.isNotBlank()) {
                                    Text(
                                        text = "${station.stationGpsX}, ${station.stationGpsY}",
                                        color = Color.Gray,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                            if (station.stationGpsX.isNotBlank() && station.stationGpsY.isNotBlank()) {
                                TextButton(onClick = { onStationClick(station) }) {
                                    Text("Go to", color = Color(0xFF4169E1), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


private fun buildBusGeoJson(buses: List<BusInfo>): String {
    val features = JSONArray()
    for (bus in buses) {
        val lat = bus.lat.toDoubleOrNull() ?: continue
        val lon = bus.lon.toDoubleOrNull() ?: continue
        val garageNo = sanitizeGarageNumber(bus.garageNo)

        val geometry = JSONObject().apply {
            put("type", "Point")
            put("coordinates", JSONArray().apply {
                put(lon)
                put(lat)
            })
        }
        val properties = JSONObject().apply {
            put("garageNo", garageNo)
            put("iconImage", "$BUS_MARKER_ICON-$garageNo")
            put("lineNumber", bus.actualLineNumber)
            put("lineTitle", bus.lineTitle)
        }
        val feature = JSONObject().apply {
            put("type", "Feature")
            put("geometry", geometry)
            put("properties", properties)
        }
        features.put(feature)
    }
    val collection = JSONObject().apply {
        put("type", "FeatureCollection")
        put("features", features)
    }
    return collection.toString()
}

private fun buildStationGeoJson(stations: List<StationInfo>): String {
    val features = JSONArray()
    for (station in stations) {
        val lat = station.stationGpsX.toDoubleOrNull() ?: continue
        val lon = station.stationGpsY.toDoubleOrNull() ?: continue

        val geometry = JSONObject().apply {
            put("type", "Point")
            put("coordinates", JSONArray().apply {
                put(lon)
                put(lat)
            })
        }
        val properties = JSONObject().apply {
            put("stationName", station.stationName)
        }
        val feature = JSONObject().apply {
            put("type", "Feature")
            put("geometry", geometry)
            put("properties", properties)
        }
        features.put(feature)
    }
    val collection = JSONObject().apply {
        put("type", "FeatureCollection")
        put("features", features)
    }
    return collection.toString()
}

private fun buildEmptyFeatureCollection(): String {
    return """{"type":"FeatureCollection","features":[]}"""
}

private fun updateStationSource(style: Style, stations: List<StationInfo>) {
    val source = style.getSourceAs<GeoJsonSource>(STATION_SOURCE_ID)
    source?.setGeoJson(buildStationGeoJson(stations))
}


private fun createBusMarkerBitmap(context: Context, garageNo: String): Bitmap {
    val width = 64
    val height = 64
    val bitmap = createBitmap(width, height)
    val canvas = Canvas(bitmap)

    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#0068a7".toColorInt()
        style = Paint.Style.FILL
    }
    canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), 10f, 10f, bgPaint)

    val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 28f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    canvas.drawText("BUS", width / 2f, height * 0.45f + 10f, logoPaint)

    val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 14f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    canvas.drawText(garageNo, width / 2f, height * 0.85f + 4f, numPaint)

    return bitmap
}

private fun createStationMarkerBitmap(context: Context): Bitmap {
    val targetSize = 36
    val raw = BitmapFactory.decodeResource(context.resources, R.drawable.busstop)
    return Bitmap.createScaledBitmap(raw, targetSize, targetSize, true)
}

@SuppressLint("MissingPermission")
private fun getLastKnownLocation(context: android.content.Context, onLocation: (Double, Double) -> Unit) {
    val fusedClient = LocationServices.getFusedLocationProviderClient(context)
    fusedClient.lastLocation.addOnSuccessListener { location ->
        if (location != null) {
            onLocation(location.latitude, location.longitude)
        }
    }
}

