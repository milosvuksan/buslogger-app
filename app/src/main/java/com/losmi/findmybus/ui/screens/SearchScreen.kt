package com.losmi.findmybus.ui.screens

import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.BusInfo
import com.losmi.findmybus.model.LineGroup
import com.losmi.findmybus.model.StationInfo
import com.losmi.findmybus.ui.components.MinimalDropdown
import com.losmi.findmybus.util.*

@Composable
fun SearchScreen(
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
    val repo = remember { PreferencesRepository(ctx) }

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
            getLineGroups(announcementsJson, null).map { "${it.actualLineNumber} - ${it.lineTitle}" }
        } else emptyList()
    }

    LaunchedEffect(selectedLineIndex.value, selected.value) {
        if (selected.value == 1 && availableLines.isNotEmpty() && announcementsJson.isNotBlank()) {
            val lineNumber = availableLines[selectedLineIndex.value].split(" - ").firstOrNull()?.trim() ?: ""
            if (lineNumber.isNotBlank()) onSearch(lineNumber, 1)
        }
    }

    if (selectedGarageFromSearch != null) {
        StationDetailView(
            garageNo = selectedGarageFromSearch!!,
            stationsList = stationsListFromSearch,
            segoe = segoe,
            onBack = {
                selectedGarageFromSearch = null
                stationsListFromSearch = emptyList()
            },
            modifier = modifier
        )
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
            Box(modifier = Modifier.fillMaxWidth().height(5.dp).background(Color(0xFF4169E1)))
            Spacer(modifier = Modifier.height(12.dp))

            MinimalDropdown(
                options = options,
                selectedIndex = selected.value,
                onSelected = {
                    selected.value = it
                    showNoResultsMessage = false
                    searchPerformed = false
                }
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
                    modifier = Modifier.fillMaxWidth(0.9f).height(56.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White)
                )
            } else {
                if (availableLines.isEmpty()) {
                    Text("Please fetch data first to see available lines", color = Color.Gray, modifier = Modifier.padding(16.dp))
                } else {
                    MinimalDropdown(
                        options = availableLines,
                        selectedIndex = selectedLineIndex.value,
                        onSelected = { selectedLineIndex.value = it }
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
                    modifier = Modifier.width(140.dp).height(44.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray)
                ) { Text("Fetch Data", color = Color.White) }

                Spacer(modifier = Modifier.width(12.dp))

                if (selected.value == 0) {
                    Button(
                        onClick = {
                            val searchInput = sanitizeGarageNumber(garageInputValue.value)
                            searchPerformed = true
                            showNoResultsMessage = true
                            onSearch(searchInput, selected.value)
                        },
                        modifier = Modifier.width(160.dp).height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1)),
                        enabled = fetchDone && sanitizeGarageNumber(garageInputValue.value).isNotBlank()
                    ) { Text("Search", color = Color.White) }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (loading) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = status.ifBlank { "Fetching from API" }, color = Color.White)
                }
            }

            if (!loading && selected.value == 0 && searchPerformed && searchResult.isEmpty() && showNoResultsMessage) {
                Spacer(modifier = Modifier.height(12.dp))
                Text("No matching garage number found", color = Color.Gray, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))
            }

            if (selected.value == 0 && searchResult.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                SearchResultsList(
                    searchResult = searchResult,
                    announcementsJson = announcementsJson,
                    onGarageSelected = { garageNo ->
                        selectedGarageFromSearch = garageNo
                        stationsListFromSearch = getStationsForGarage(announcementsJson, garageNo)
                    },
                    onAddToJournal = { bus ->
                        addToJournalBus = bus
                        showJournalSelector = true
                    }
                )
            }

            if (selected.value == 1 && lineGroupResults.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(lineGroupResults) { lineGroup ->
                        lineGroup.buses.forEach { bus ->
                            BusListItem(
                                bus = bus,
                                announcementsJson = announcementsJson,
                                onGarageSelected = { garageNo ->
                                    selectedGarageFromSearch = garageNo
                                    stationsListFromSearch = getStationsForGarage(announcementsJson, garageNo)
                                },
                                onAddToJournal = { b ->
                                    addToJournalBus = b
                                    showJournalSelector = true
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showJournalSelector && addToJournalBus != null) {
        val journals = repo.loadJournals()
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
                            ) { Text(journal.name) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showJournalSelector = false
                    addToJournalBus = null
                    selectedJournalIdForAdd = null
                }) { Text("Cancel") }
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
                val journals = repo.loadJournals().toMutableList()
                val journalIndex = journals.indexOfFirst { it.id == selectedJournalIdForAdd }
                if (journalIndex >= 0) {
                    journals[journalIndex] = journals[journalIndex].copy(entries = journals[journalIndex].entries + entry)
                    repo.saveJournals(journals)
                    Toast.makeText(ctx, "Added to journal", Toast.LENGTH_SHORT).show()
                }
                showAddToJournalDialog = false
                addToJournalBus = null
                selectedJournalIdForAdd = null
            },
            prefillGarageNumber = sanitizeGarageNumber(bus.garageNo),
            prefillLineNumber = bus.actualLineNumber,
            prefillLineTitle = bus.lineTitle
        )
    }
}

@Composable
private fun SearchResultsList(
    searchResult: List<String>,
    announcementsJson: String,
    onGarageSelected: (String) -> Unit,
    onAddToJournal: (BusInfo) -> Unit
) {
    val ctx = LocalContext.current
    for (r in searchResult) {
        val (_, mapUrl) = extractMapUrl(r)
        val garageNo = extractGarageNumber(r)
        val logoRes = getLogoResourceForGarage(garageNo)
        val logoSize = getLogoSizeForGarage(garageNo)
        val busInfoFromResult = remember(r) {
            getAllBusesInfo(announcementsJson).firstOrNull { sanitizeGarageNumber(it.garageNo) == garageNo }
        }

        Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onGarageSelected(garageNo) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(painter = painterResource(id = logoRes), contentDescription = "Bus logo", modifier = Modifier.size(logoSize.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (busInfoFromResult != null) "${busInfoFromResult.actualLineNumber.ifBlank { "X" }} ${busInfoFromResult.lineTitle.ifBlank { "X" }}"
                        else "Line Info Unavailable",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text("Garage: $garageNo", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
                }
                if (mapUrl != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Map", color = Color(0xFF4169E1), textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable { openMapUrl(ctx, mapUrl) }.padding(start = 6.dp)
                    )
                }
            }
            Button(
                onClick = { busInfoFromResult?.let { onAddToJournal(it) } },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2ECC71)),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            ) { Text("Add to Journal", color = Color.White, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
fun BusListItem(
    bus: BusInfo,
    announcementsJson: String,
    onGarageSelected: (String) -> Unit,
    onAddToJournal: (BusInfo) -> Unit
) {
    val ctx = LocalContext.current
    val logoRes = getLogoResourceForGarage(bus.garageNo)
    val logoSize = getLogoSizeForGarage(bus.garageNo)

    Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onGarageSelected(sanitizeGarageNumber(bus.garageNo)) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(painter = painterResource(id = logoRes), contentDescription = "Bus logo", modifier = Modifier.size(logoSize.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${bus.actualLineNumber.ifBlank { "X" }} ${bus.lineTitle.ifBlank { "X" }}",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text("Garage: ${sanitizeGarageNumber(bus.garageNo)}", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
            }
            if (bus.lat.isNotBlank() && bus.lon.isNotBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Map", color = Color(0xFF4169E1), textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { openMapUrl(ctx, "https://www.google.com/maps?q=${bus.lat},${bus.lon}") }.padding(start = 6.dp)
                )
            }
        }
        Button(
            onClick = { onAddToJournal(bus) },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2ECC71)),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        ) { Text("Add to Journal", color = Color.White, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
fun StationDetailView(
    garageNo: String,
    stationsList: List<StationInfo>,
    segoe: FontFamily,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Stations for Garage ${sanitizeGarageNumber(garageNo)} ",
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
                                    "Map", color = Color(0xFF4169E1), textDecoration = TextDecoration.Underline,
                                    modifier = Modifier.clickable { openMapUrl(ctx, "https://www.google.com/maps?q=${station.stationGpsX},${station.stationGpsY}") }.padding(start = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

