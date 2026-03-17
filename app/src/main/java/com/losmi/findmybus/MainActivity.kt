package com.losmi.findmybus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.LineGroup
import com.losmi.findmybus.network.ApiService
import com.losmi.findmybus.network.httpGet
import com.losmi.findmybus.ui.screens.*
import com.losmi.findmybus.ui.theme.FindMyBusTheme
import com.losmi.findmybus.util.getLineGroups
import com.losmi.findmybus.util.processAnnouncementsJson
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class MainActivity : ComponentActivity() {
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repo = PreferencesRepository(this)

        ApiService.checkAndUpdateStations(
            scope = activityScope,
            getCurrentVersion = { repo.getStationsVersion() },
            onSave = { stations, version ->
                repo.saveStations(stations)
                repo.setStationsVersion(version)
            }
        )

        setContent {
            FindMyBusTheme {
                MainScreen()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        activityScope.coroutineContext.cancel()
    }
}

@Composable
fun MainScreen(modifier: Modifier = Modifier) {
    val selected = remember { mutableStateOf(0) }

    var loading by remember { mutableStateOf(false) }
    var fetchDone by remember { mutableStateOf(false) }
    var announcementsJson by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }

    var showApiLoadedNotification by remember { mutableStateOf(false) }
    var apiNotificationMessage by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val cachedData = DataCache.announcementsJson
        if (!cachedData.isNullOrBlank()) {
            announcementsJson = cachedData
            fetchDone = true
            status = "Data loaded from cache"
        } else if (DataCache.isApiLoading) {
            status = "Request in Progress..."
        }
    }

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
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
                val stationRes = withContext(Dispatchers.IO) { httpGet(urlStations, headers) }

                if (stationRes.first in 200..299) {
                    status = "Request in Progress..."
                    val stationIds = mutableListOf<String>()
                    try {
                        val jo = JSONObject(stationRes.second)
                        if (jo.has("stations")) {
                            val arr = jo.getJSONArray("stations")
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.let { st ->
                                    if (st.has("id")) stationIds.add(st.get("id").toString())
                                }
                            }
                        }
                    } catch (_: Exception) {}

                    if (stationIds.isNotEmpty()) {
                        val allStationIds = stationIds.joinToString(separator = ";")
                        status = "Request in Progress..."
                        val annRes = withContext(Dispatchers.IO) {
                            httpGet("$urlStationIdsBase$allStationIds&action=get_all_trips", headers)
                        }
                        if (annRes.first in 200..299) {
                            announcementsJson = annRes.second
                            DataCache.announcementsJson = annRes.second
                            DataCache.isApiLoading = false
                            fetchDone = true
                            status = "Fetch complete"
                            if (showNotification) {
                                apiNotificationMessage = "API Loaded!"
                                showApiLoadedNotification = true
                            }
                        } else {
                            handleFetchError("Announcements request failed (code ${annRes.first})", scope, snackbarHostState) { s -> status = s; fetchDone = false; announcementsJson = "" }
                        }
                    } else {
                        handleFetchError("No station IDs found", scope, snackbarHostState) { s -> status = s; fetchDone = false; announcementsJson = "" }
                    }
                } else {
                    handleFetchError("Stations request failed (code ${stationRes.first})", scope, snackbarHostState) { s -> status = s; fetchDone = false; announcementsJson = "" }
                }
            } catch (_: UnknownHostException) {
                handleFetchError("Network error: unable to resolve host. Check your device/emulator network, DNS, or proxy/VPN.", scope, snackbarHostState) { s -> status = s; fetchDone = false; announcementsJson = "" }
            } catch (_: SocketTimeoutException) {
                handleFetchError("Network timeout while connecting to API. Try again or check network connectivity.", scope, snackbarHostState) { s -> status = s; fetchDone = false; announcementsJson = "" }
            } catch (ex: Exception) {
                handleFetchError("Fetch error: ${ex.message ?: "unknown"}", scope, snackbarHostState) { s -> status = s; fetchDone = false; announcementsJson = "" }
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
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF0F0F1A)) {
                NavigationBarItem(
                    selected = selected.value == 0, onClick = { selected.value = 0 },
                    icon = { Icon(Icons.Filled.Search, "Search", tint = Color.White) },
                    label = { Text("Search", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == 1, onClick = { selected.value = 1 },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, "All", tint = Color.White) },
                    label = { Text("All", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == 2, onClick = { selected.value = 2 },
                    icon = { Icon(Icons.Filled.Add, "Journal", tint = Color.White) },
                    label = { Text("Journal", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == 3, onClick = { selected.value = 3 },
                    icon = { Icon(Icons.Filled.Info, "Statistics", tint = Color.White) },
                    label = { Text("Stats", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == 4, onClick = { selected.value = 4 },
                    icon = { Icon(Icons.Filled.Settings, "Settings", tint = Color.White) },
                    label = { Text("Settings", color = Color.White) }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            val contentModifier = Modifier.padding(innerPadding)
            when (selected.value) {
                0 -> SearchScreen(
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
                                searchResult.clear()
                                searchResult.addAll(pair.first)
                                lineGroupResults.clear()
                            } else {
                                val lineGroups = getLineGroups(announcementsJson, input)
                                if (lineGroups.isEmpty()) {
                                    scope.launch { snackbarHostState.showSnackbar("No buses found for line number $input") }
                                }
                                lineGroupResults.clear()
                                lineGroupResults.addAll(lineGroups)
                                searchResult.clear()
                            }
                        }
                    }
                )
                1 -> AllBusesScreen(modifier = contentModifier, announcementsJson = announcementsJson, status = status, onFetchData = { performFetch() }, loading = loading)
                2 -> JournalScreen(modifier = contentModifier)
                3 -> StatisticsScreen(modifier = contentModifier)
                4 -> SettingsScreen(modifier = contentModifier)
            }

            // API loaded notification banner
            AnimatedVisibility(
                visible = showApiLoadedNotification,
                enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp)
            ) {
                Surface(color = Color(0xFF2ECC71), shape = RoundedCornerShape(12.dp), shadowElevation = 8.dp, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Row(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(Icons.Filled.Info, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(apiNotificationMessage, color = Color.White, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }

            LaunchedEffect(showApiLoadedNotification) {
                if (showApiLoadedNotification) {
                    delay(3000)
                    showApiLoadedNotification = false
                }
            }
        }
    }
}

private fun handleFetchError(
    message: String,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    updateState: (String) -> Unit
) {
    DataCache.isApiLoading = false
    DataCache.apiLoadError = message
    updateState(message)
    scope.launch { snackbarHostState.showSnackbar(message) }
}

@Preview(showBackground = true, backgroundColor = 0xFF0F0F1A)
@Composable
fun MainMenu() {
    FindMyBusTheme {
        MainScreen()
    }
}

