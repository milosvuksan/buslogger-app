package com.losmi.findmybus.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.losmi.findmybus.cloud.AppCloudServices
import com.losmi.findmybus.transit.FleetCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class MobileFleet {
    val catalogs = mutableStateMapOf<String, FleetCatalog>()
    val status = mutableStateMapOf<String, String>()
    val refreshing = mutableStateMapOf<String, Boolean>()

    suspend fun refresh(city: String) {
        if (refreshing[city] == true) return
        refreshing[city] = true
        try {
            catalogs[city] = withContext(Dispatchers.IO) { AppCloudServices.catalog.refreshFleet(city) }
            status[city] = "Up to date"
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status[city] = "Update unavailable · Using offline suggestions"
        } finally {
            refreshing[city] = false
        }
    }
}

internal val LocalPresetsChanged = compositionLocalOf<() -> Unit> { {} }
internal val LocalFleet = compositionLocalOf { MobileFleet() }

/** Load public suggestions independently of account sync, including for guest journals. */
@Composable
internal fun rememberFleet(cities: List<String>): MobileFleet {
    val fleet = remember { MobileFleet() }
    val assets = LocalContext.current.assets
    for (city in cities) key(city) {
        LaunchedEffect(city) {
            val catalog = withContext(Dispatchers.IO) {
                val repo = AppCloudServices.catalog
                repo.cachedFleet(city) ?: runCatching {
                    assets.open("fleet-$city.json").bufferedReader().use { repo.bundledFleet(city, it.readText()) }
                }.getOrNull()
            }
            if (catalog != null) fleet.catalogs[city] = catalog
            fleet.refresh(city)
        }
    }
    return fleet
}
