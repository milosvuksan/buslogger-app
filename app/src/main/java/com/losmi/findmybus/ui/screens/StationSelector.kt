package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.losmi.findmybus.cloud.AppCloudServices
import com.losmi.findmybus.model.RideStationSelection
import com.losmi.findmybus.transit.TransitCatalog
import com.losmi.findmybus.transit.stationSearchText
import com.losmi.findmybus.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class PickerMode { MAP, LIST }

@Composable
internal fun StationSelector(
    endpoint: StationEndpoint,
    lineNumber: String,
    value: RideStationSelection?,
    otherStation: RideStationSelection?,
    networkId: String,
    transportMode: String,
    onChange: (RideStationSelection?) -> Unit
) {
    var mode by remember(endpoint) { mutableStateOf<PickerMode?>(null) }
    fun select(station: RideStationSelection) {
        onChange(station)
        mode = null
    }
    Surface(color = Tokens.SurfaceAlt, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f)
                    .clickable(onClickLabel = "Choose ${endpoint.title.lowercase()} on map") { mode = PickerMode.MAP }
                    .padding(12.dp)
            ) {
                Text(endpoint.label + " (optional)", color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                Text(value?.label ?: "Choose on map", color = Tokens.Eyebrow, style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = { mode = PickerMode.LIST }) { Text("List", color = Tokens.Eyebrow) }
            if (value != null) IconButton(onClick = { onChange(null) }) {
                Icon(Icons.Filled.Close, contentDescription = "Clear ${endpoint.title.lowercase()}")
            }
        }
    }
    when (mode) {
        PickerMode.MAP -> Dialog(
            onDismissRequest = { mode = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(color = Tokens.Surface, modifier = Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding().imePadding()) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(endpoint.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { mode = PickerMode.LIST }) { Text("List", color = Tokens.Eyebrow) }
                        IconButton(onClick = { mode = null }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close map")
                        }
                    }
                    BusMap(
                        modifier = Modifier.weight(1f),
                        picker = StationMapRequest(endpoint, lineNumber, value, otherStation?.routeVariantId,
                            networkId, transportMode, boardingStation = otherStation.takeIf { endpoint == StationEndpoint.EXIT }),
                        onStation = ::select,
                        onCancel = { mode = null }
                    )
                }
            }
        }
        PickerMode.LIST -> StationPicker(
            endpoint.title, networkId, transportMode, lineNumber, value?.routeVariantId ?: otherStation?.routeVariantId,
            boarding = otherStation.takeIf { endpoint == StationEndpoint.EXIT },
            onDismiss = { mode = null }, onSelect = ::select
        )
        null -> Unit
    }
}

@Composable
private fun StationPicker(
    title: String, networkId: String, transportMode: String, lineNumber: String, preferredVariant: String?,
    boarding: RideStationSelection?, onDismiss: () -> Unit, onSelect: (RideStationSelection) -> Unit
) {
    var catalog by remember { mutableStateOf<TransitCatalog?>(null) }
    var status by remember { mutableStateOf("Loading stations…") }
    var query by remember { mutableStateOf("") }
    // A null override follows the line, initially honoring a saved direction. Empty means All stations.
    var followDirection by remember { mutableStateOf(true) }
    var variantId by remember { mutableStateOf<String?>(null) }
    var routesOpen by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val assets = LocalContext.current.assets
    LaunchedEffect(attempt) {
        withContext(Dispatchers.IO) {
            AppCloudServices.catalog.cachedFor(networkId) ?: runCatching {
                assets.open(if (networkId == "belgrade") "belgrade/stations.json" else "stations.json").bufferedReader().use { AppCloudServices.catalog.bundledFor(networkId, it.readText()) }
            }.getOrNull()
        }?.let { catalog = it }
        try {
            catalog = withContext(Dispatchers.IO) { AppCloudServices.catalog.refreshFor(networkId) }
            status = ""
        } catch (e: Exception) {
            status = if (catalog == null) "Stations unavailable. You can still save your ride." else "Using offline stations."
        }
    }
    val current = catalog
    val list = remember(current, transportMode, lineNumber) {
        current?.let { StationList(it, transportMode, lineNumber) }
    }
    val options = list?.directions.orEmpty()
    val selected = if (variantId == null && followDirection) list?.initialDirection(preferredVariant)
        else options.firstOrNull { it.variant.id == variantId }
    val after = list?.boardingIndex(selected, boarding)
    val lineOnly = variantId == null && selected == null && lineNumber.isNotBlank()
    val choices = remember(list, query, selected, after, lineOnly) {
        list?.choices(query, selected, after, allStations = !lineOnly).orEmpty()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(query, { query = it }, label = { Text("Search name or code") }, modifier = Modifier.fillMaxWidth())
                Box {
                    TextButton(onClick = { routesOpen = true }) { Text(selected?.label ?: if (lineOnly) "Line ${lineNumber.trim()}" else "All stations") }
                    if (routesOpen) {
                        var search by remember { mutableStateOf("") }
                        val results = remember(search, options) {
                            val term = stationSearchText(search)
                            options.filter { term.isEmpty() || stationSearchText(it.label).contains(term) }
                                .sortedByDescending { it.label.substringBefore(" ").equals(search.trim(), true) }
                        }
                        AlertDialog(onDismissRequest = { routesOpen = false }, title = { Text("Choose a direction") },
                            text = {
                                Column {
                                    OutlinedTextField(search, { search = it }, label = { Text("Line or destination") }, singleLine = true)
                                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                                        if (lineNumber.isNotBlank()) item {
                                            DropdownMenuItem(text = { Text("Line ${lineNumber.trim()}") }, onClick = { variantId = null; followDirection = false; routesOpen = false })
                                        }
                                        item { DropdownMenuItem(text = { Text("All stations") }, onClick = { variantId = ""; routesOpen = false }) }
                                        if (results.isEmpty()) item { Text("No matching directions.") }
                                        items(results) { (variant, label) ->
                                            DropdownMenuItem(text = { Text(label) }, onClick = { variantId = variant.id; routesOpen = false })
                                        }
                                    }
                                }
                            }, confirmButton = { TextButton(onClick = { routesOpen = false }) { Text("Cancel") } })
                    }
                }
                Text(if (networkId == "belgrade") "Choose a direction to see stop order. Some stops are approximate."
                    else "Platform matches and route order are unverified. Choose a route for stop occurrences.", style = MaterialTheme.typography.bodySmall)
                if (after != null) {
                    Text("Stops after ${boarding?.nameSnapshot} appear first.", style = MaterialTheme.typography.bodySmall)
                } else if (lineOnly) {
                    TextButton(onClick = { variantId = "" }) { Text("Show all stations") }
                }
                if (status.isNotBlank()) {
                    Text(status, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { attempt++ }) { Text("Refresh stations") }
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    items(choices, key = { "${it.selection.stationId}:${it.selection.sequence}" }) { choice ->
                        TextButton(onClick = { onSelect(choice.selection) }) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(choice.station.name)
                                if (selected == null) list?.lineLabels?.get(choice.station.id)?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                }
                                val station = choice.station
                                val details = listOfNotNull(
                                    choice.selection.sequence?.let { "Stop ${it + 1}" },
                                    station.stopCode?.takeIf { it.isNotBlank() }?.let { "Code $it" },
                                    station.platformLabel, station.cityName,
                                    when (station.identityPrecision) {
                                        "approximate_point" -> "Approximate location"
                                        "scraper_name_collapsed" -> "Shared stop name"
                                        else -> null
                                    }
                                )
                                if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (current != null && choices.isEmpty()) item { Text("No matching stations. Try All stations.") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun StationOrderHint(boarding: RideStationSelection?, exit: RideStationSelection?) {
    if (boarding?.routeVariantId != null && exit != null && boarding.routeVariantId == exit.routeVariantId &&
        boarding.catalogVersion == exit.catalogVersion && (exit.sequence ?: 0) < (boarding.sequence ?: 0)) {
        Text("Exit appears before boarding in the unverified route order. Save to keep this order for a diversion or data error.", style = MaterialTheme.typography.bodySmall)
    }
}
