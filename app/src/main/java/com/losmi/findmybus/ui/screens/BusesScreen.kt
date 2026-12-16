package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.util.sightingSortKey
import android.annotation.SuppressLint
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.android.gms.location.LocationServices
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.BusFilterState
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.BusInfo
import com.losmi.findmybus.model.StationInfo
import com.losmi.findmybus.ui.components.BusFilterBottomSheet
import com.losmi.findmybus.util.*

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun BusesScreen(
    modifier: Modifier = Modifier,
    announcementsJson: String,
    status: String,
    onFetchData: () -> Unit,
    loading: Boolean,
    filterState: BusFilterState,
    onFilterChange: (BusFilterState) -> Unit,
    onNavigateToMap: (Double, Double, String?) -> Unit = { _, _, _ -> }
) {
    val segoe = FontFamily.SansSerif
    val ctx = LocalContext.current
    val repo = remember { PreferencesRepository(ctx) }

    var selectedGarage by remember { mutableStateOf<String?>(null) }
    var stationsList by remember { mutableStateOf<List<StationInfo>>(emptyList()) }

    var showAddToJournalDialog by remember { mutableStateOf(false) }
    var addToJournalBus by remember { mutableStateOf<BusInfo?>(null) }
    var showJournalSelector by remember { mutableStateOf(false) }
    var selectedJournalIdForAdd by remember { mutableStateOf<String?>(null) }

    var showFilterSheet by remember { mutableStateOf(false) }
    var journals by remember { mutableStateOf(repo.loadJournals()) }

    val locationPermissions = rememberMultiplePermissionsState(
        permissions = listOf(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        )
    )
    var userLat by remember { mutableStateOf<Double?>(null) }
    var userLon by remember { mutableStateOf<Double?>(null) }

    LaunchedEffect(filterState.proximityEnabled) {
        if (filterState.proximityEnabled && locationPermissions.allPermissionsGranted) {
            getLastLocation(ctx) { lat, lon ->
                userLat = lat
                userLon = lon
            }
        }
    }

    val availableLines = remember(announcementsJson) {
        if (announcementsJson.isNotBlank()) {
            getLineGroups(announcementsJson, null).map { it.actualLineNumber to it.lineTitle }
        } else emptyList()
    }

    val allBuses = remember(announcementsJson) {
        if (announcementsJson.isNotBlank()) getAllBusesInfo(announcementsJson) else emptyList()
    }

    val filteredBuses = remember(allBuses, filterState, journals, userLat, userLon) {
        applyBusFilter(allBuses, filterState, journals, userLat, userLon)
    }

    if (selectedGarage != null) {
        StationDetailView(
            garageNo = selectedGarage!!,
            stationsList = stationsList,
            segoe = segoe,
            onBack = { selectedGarage = null; stationsList = emptyList() },
            onNavigateToMap = onNavigateToMap,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Bus Logger",
                    color = Color.White,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 16.dp),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = segoe
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(Color(0xFF4169E1))
                )
                Spacer(modifier = Modifier.height(12.dp))

                DisclaimerCard(modifier = Modifier.padding(horizontal = 20.dp))

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = filterState.searchQuery,
                    onValueChange = { onFilterChange(filterState.copy(searchQuery = it)) },
                    placeholder = { Text("Search garage number, line title...", color = Color(0xFF6A6A8A)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF4169E1),
                        unfocusedBorderColor = Color(0xFF3A3A5A),
                        cursorColor = Color(0xFF4169E1),
                        focusedContainerColor = Color(0xFF232340),
                        unfocusedContainerColor = Color(0xFF232340)
                    ),
                    singleLine = true,
                    trailingIcon = {
                        if (filterState.searchQuery.isNotBlank()) {
                            IconButton(onClick = { onFilterChange(filterState.copy(searchQuery = "")) }) {
                                Icon(Icons.Filled.Close, "Clear", tint = Color(0xFF6A6A8A), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { onFetchData() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("Fetch Data", color = Color.White)
                    }
                    Button(
                        onClick = {
                            journals = repo.loadJournals()
                            showFilterSheet = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (filterState.activeFilterCount > 0) Color(0xFFF39C12) else Color(0xFF4169E1)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text(
                            if (filterState.activeFilterCount > 0)
                                "Filters (${filterState.activeFilterCount})"
                            else "Filters",
                            color = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (loading) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = status.ifBlank { "Request in Progress..." },
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (announcementsJson.isNotBlank() && !loading) {
                    if (filteredBuses.isEmpty()) {
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            if (allBuses.isEmpty()) "No buses found. Tap 'Fetch Data' to load."
                            else "No buses match your filters.",
                            color = Color(0xFF6A6A8A),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(32.dp)
                        )
                    } else {
                        Text(
                            "${filteredBuses.size} bus${if (filteredBuses.size != 1) "es" else ""}",
                            color = Color(0xFF6A6A8A),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )

                        LazyColumn(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                            items(filteredBuses) { bus ->
                                BusListItem(
                                    bus = bus,
                                    journals = journals,
                                    announcementsJson = announcementsJson,
                                    onGarageSelected = { garageNo ->
                                        selectedGarage = garageNo
                                        stationsList = getStationsForGarage(announcementsJson, bus.garageNo)
                                    },
                                    onAddToJournal = { b ->
                                        addToJournalBus = b
                                        showJournalSelector = true
                                    },
                                    onNavigateToMap = onNavigateToMap
                                )
                            }
                        }
                    }
                } else if (!loading && announcementsJson.isBlank()) {
                    Spacer(modifier = Modifier.height(32.dp))
                    Text(
                        "No data loaded.\nTap 'Fetch Data' to get started.",
                        color = Color(0xFF6A6A8A),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(32.dp)
                    )
                }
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

    if (showJournalSelector && addToJournalBus != null) {
        val dialogJournals = repo.loadJournals()
        AlertDialog(
            onDismissRequest = { showJournalSelector = false; addToJournalBus = null; selectedJournalIdForAdd = null },
            title = { Text("Select Journal") },
            text = {
                if (dialogJournals.isEmpty()) {
                    Text("No journals available. Please create a journal first in the Journal tab.")
                } else {
                    Column {
                        dialogJournals.forEach { journal ->
                            TextButton(
                                onClick = {
                                    selectedJournalIdForAdd = journal.id
                                    showJournalSelector = false
                                    showAddToJournalDialog = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(journal.name) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showJournalSelector = false; addToJournalBus = null; selectedJournalIdForAdd = null }) { Text("Cancel") }
            }
        )
    }

    if (showAddToJournalDialog && addToJournalBus != null && selectedJournalIdForAdd != null) {
        val bus = addToJournalBus!!
        AddEntryDialog(
            onDismiss = { showAddToJournalDialog = false; addToJournalBus = null; selectedJournalIdForAdd = null },
            journals = journals, initialJournalId = selectedJournalIdForAdd.orEmpty(),
            onConfirm = { entry, targetId ->
                val snapshot = repo.snapshot()
                val jList = snapshot.journals.toMutableList()
                val idx = jList.indexOfFirst { it.id == targetId }
                if (idx >= 0) {
                    jList[idx] = jList[idx].copy(entries = jList[idx].entries + entry)
                    if (!repo.saveJournals(snapshot, jList)) return@AddEntryDialog
                    journals = jList
                    Toast.makeText(ctx, "Added to journal", Toast.LENGTH_SHORT).show()
                }
                showAddToJournalDialog = false; addToJournalBus = null; selectedJournalIdForAdd = null
            },
            prefillGarageNumber = sanitizeGarageNumber(bus.garageNo),
            prefillLineNumber = bus.actualLineNumber,
            prefillLineTitle = bus.lineTitle
        )
    }
}

@Composable
fun BusListItem(
    bus: BusInfo,
    journals: List<Journal> = emptyList(),
    announcementsJson: String,
    onGarageSelected: (String) -> Unit,
    onAddToJournal: (BusInfo) -> Unit,
    onNavigateToMap: (Double, Double, String?) -> Unit = { _, _, _ -> }
) {
    val logoRes = getLogoResourceForGarage(bus.garageNo)
    val logoSize = getLogoSizeForGarage(bus.garageNo)

    val sanitizedGarage = sanitizeGarageNumber(bus.garageNo)
    val loggedEntry = remember(journals, sanitizedGarage) {
        journals.flatMap { it.entries }
            .filter { it.garageNumber == sanitizedGarage }
            .maxByOrNull { it.sightingSortKey }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable { onGarageSelected(sanitizeGarageNumber(bus.garageNo)) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(painter = painterResource(id = logoRes), contentDescription = "Bus logo", modifier = Modifier.size(logoSize.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    "${bus.actualLineNumber.ifBlank { "X" }} ${bus.lineTitle.ifBlank { "X" }}",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text("Garage: ${sanitizeGarageNumber(bus.garageNo)}", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
                if (loggedEntry != null) {
                    val model = loggedEntry.busModel.ifBlank { null }
                    val size = loggedEntry.busSize.ifBlank { null }
                    val label = listOfNotNull(model, size).joinToString(" ")
                    if (label.isNotBlank()) {
                        Text(label, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { onAddToJournal(bus) },
                modifier = Modifier
                    .size(48.dp)
                    .background(Color(0xFF2ECC71), shape = RoundedCornerShape(12.dp))
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add to Journal",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }

            if (bus.lat.isNotBlank() && bus.lon.isNotBlank()) {
                IconButton(
                    onClick = {
                        val lat = bus.lat.toDoubleOrNull()
                        val lon = bus.lon.toDoubleOrNull()
                        if (lat != null && lon != null) {
                            onNavigateToMap(lat, lon, sanitizeGarageNumber(bus.garageNo))
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFF4169E1), shape = RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = "Show on Map",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun StationDetailView(
    garageNo: String,
    stationsList: List<StationInfo>,
    segoe: FontFamily,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToMap: (Double, Double, String?) -> Unit = { _, _, _ -> }
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Stations for Garage ${sanitizeGarageNumber(garageNo)}",
                color = Color.White, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontFamily = segoe)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))) {
                Text("Back", color = Color.White)
            }
            Spacer(modifier = Modifier.height(12.dp))

            if (stationsList.isEmpty()) {
                Text("No stations found for this garage.", color = Color.White)
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(stationsList) { station ->
                        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(station.stationName, color = Color.White, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold))
                                Text("Stations between: ${station.stationsBetween}", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                                if (station.stationGpsX.isNotBlank() && station.stationGpsY.isNotBlank()) {
                                    Text("Coordinates: ${station.stationGpsX}, ${station.stationGpsY}", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (station.stationGpsX.isNotBlank() && station.stationGpsY.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "Show on Map", color = Color(0xFF4169E1), textDecoration = TextDecoration.Underline,
                                    modifier = Modifier.clickable {
                                        val lat = station.stationGpsX.toDoubleOrNull()
                                        val lon = station.stationGpsY.toDoubleOrNull()
                                        if (lat != null && lon != null) {
                                            onNavigateToMap(lat, lon, null)
                                        }
                                    }.padding(start = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun getLastLocation(context: android.content.Context, onLocation: (Double, Double) -> Unit) {
    val fusedClient = LocationServices.getFusedLocationProviderClient(context)
    fusedClient.lastLocation.addOnSuccessListener { location ->
        if (location != null) {
            onLocation(location.latitude, location.longitude)
        }
    }
}

@Composable
fun DisclaimerCard(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Disclaimer",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }

            Text(
                text = "This project is an independent, non-commercial open-source initiative developed for educational and research purposes only.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFCCCCCC)
            )

            DisclaimerBullet(
                title = "No Affiliation:",
                content = "Not affiliated with JGSP Novi Sad, NSMART, BusLogic, or any of their affiliates."
            )

            DisclaimerBullet(
                title = "Data Ownership:",
                content = "All trademarks, service marks, and transit data remain the property of their respective owners."
            )

            DisclaimerBullet(
                title = "Use at Your Own Risk:",
                content = "This software is provided \"as is,\" without warranty of any kind."
            )

            DisclaimerBullet(
                title = "Compliance:",
                content = "Users are encouraged to respect the official Terms of Service of the transit provider."
            )
        }
    }
}

@Composable
fun DisclaimerBullet(title: String, content: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "•",
            color = Color(0xFF4169E1),
            style = MaterialTheme.typography.bodySmall
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFF4169E1)
            )
            Text(
                text = content,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFAAAAAA),
                lineHeight = MaterialTheme.typography.bodySmall.lineHeight
            )
        }
    }
}
