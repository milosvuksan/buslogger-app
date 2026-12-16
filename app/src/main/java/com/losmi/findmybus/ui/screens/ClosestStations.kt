package com.losmi.findmybus.ui.screens

import android.Manifest
import android.app.Activity
import android.location.Location
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.cloud.AppCloudServices
import com.losmi.findmybus.data.BG
import com.losmi.findmybus.model.RideStationSelection
import com.losmi.findmybus.transit.NearbyStation
import com.losmi.findmybus.transit.TransitCatalog
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ClosestStations(
    city: String, mode: String, line: String, onSelect: (RideStationSelection) -> Unit
) {
    // Reuse the same fix as the rider types. Never persist coordinates with the journal.
    var fix by remember { mutableStateOf<Location?>(null) }
    var locating by remember { mutableStateOf(true) }
    val locate = rememberStationLocator(precise = true) {
        fix = it
        locating = false
    }
    val activity = LocalActivityResultRegistryOwner.current as? Activity
    LaunchedEffect(Unit) {
        // After a denial, wait for the rider to explicitly try again.
        if (activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION) == true) {
            locating = false
        } else locate()
    }

    val assets = LocalContext.current.assets
    var catalog by remember(city) { mutableStateOf<TransitCatalog?>(null) }
    var missing by remember(city) { mutableStateOf(false) }
    LaunchedEffect(city) {
        catalog = withContext(Dispatchers.IO) {
            val path = if (city == BG) "belgrade/stations.json" else "stations.json"
            runCatching {
                assets.open(path).bufferedReader().use { AppCloudServices.catalog.bundledFor(city, it.readText()) }
            }.getOrNull()
        }
        missing = catalog == null
    }

    val number = line.trim()
    var choices by remember(city, mode, number, fix) { mutableStateOf<List<NearbyStation>?>(null) }
    LaunchedEffect(catalog, mode, number, fix) {
        val location = fix ?: return@LaunchedEffect
        val snapshot = catalog ?: return@LaunchedEffect
        choices = withContext(Dispatchers.Default) {
            snapshot.nearestStations(location.latitude, location.longitude, mode, number, 5)
        }
    }
    val info = when {
        missing -> "Offline stations unavailable. You can still save."
        !locating && fix == null -> "Location unavailable. Choose a station on the map or from the list."
        choices == null -> "Finding closest stations…"
        choices.isNullOrEmpty() -> "No matching stops. Try All stations in the list."
        else -> null
    }
    Panel(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (number.isEmpty()) "Closest stations" else "Closest on $number",
                Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (!locating && !missing) TextButton(onClick = {
                locating = true
                fix = null
                locate()
            }) { Text(if (fix == null) "Use location" else "Refresh") }
        }
        if (info != null) Text(info, Modifier.padding(vertical = 6.dp), color = Tokens.TextSoft,
            style = MaterialTheme.typography.bodySmall)
        choices.orEmpty().forEach { stop ->
            Hairline()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .clickable(onClickLabel = "Select station") { onSelect(stop.selection) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(stop.selection.label, style = MaterialTheme.typography.bodyMedium)
                    if (stop.lines.isNotEmpty()) Text(stop.lines.joinToString(" · "), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                }
                val meters = stop.distanceMeters
                Text(if (meters < 1000) "$meters m" else "%.1f km".format(meters / 1000.0),
                    color = Tokens.PrimaryLight, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
