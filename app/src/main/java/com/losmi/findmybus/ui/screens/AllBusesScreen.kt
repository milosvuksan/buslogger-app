package com.losmi.findmybus.ui.screens

import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.losmi.findmybus.model.StationInfo
import com.losmi.findmybus.util.*

@Composable
fun AllBusesScreen(
    modifier: Modifier = Modifier,
    announcementsJson: String,
    status: String,
    onFetchData: () -> Unit,
    loading: Boolean
) {
    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))
    val ctx = LocalContext.current
    val repo = remember { PreferencesRepository(ctx) }

    var selectedGarage by remember { mutableStateOf<String?>(null) }
    var stationsList by remember { mutableStateOf<List<StationInfo>>(emptyList()) }

    var showAddToJournalDialog by remember { mutableStateOf(false) }
    var addToJournalBus by remember { mutableStateOf<BusInfo?>(null) }
    var showJournalSelector by remember { mutableStateOf(false) }
    var selectedJournalIdForAdd by remember { mutableStateOf<String?>(null) }

    var showExcludeFilterDialog by remember { mutableStateOf(false) }
    var journals by remember { mutableStateOf(repo.loadJournals()) }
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
        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (selectedGarage == null) "All" else "Stations for Garage ${sanitizeGarageNumber(selectedGarage ?: "")} ",
                color = Color.White, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontFamily = segoe)
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onFetchData() }, colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray)) {
                    Text("Fetch Data", color = Color.White)
                }
                if (selectedGarage != null) {
                    Button(
                        onClick = { selectedGarage = null; stationsList = emptyList() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))
                    ) { Text("Back", color = Color.White) }
                } else {
                    Button(
                        onClick = { journals = repo.loadJournals(); showExcludeFilterDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (excludedGarageNumbers.isNotEmpty()) Color(0xFFF39C12) else Color(0xFF4169E1)
                        )
                    ) { Text("Filter", color = Color.White) }
                }
            }

            if (excludedGarageNumbers.isNotEmpty() && selectedGarage == null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text("Excluding ${excludedGarageNumbers.size} garage(s) from journals", color = Color(0xFFF39C12), style = MaterialTheme.typography.bodySmall)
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
                    val buses = allBuses.filter { sanitizeGarageNumber(it.garageNo) !in excludedGarageNumbers }
                    if (buses.isEmpty()) {
                        Text(if (allBuses.isEmpty()) "No buses found." else "All buses filtered out.", color = Color.White)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(buses) { bus ->
                                BusListItem(
                                    bus = bus,
                                    announcementsJson = announcementsJson,
                                    onGarageSelected = { garageNo ->
                                        selectedGarage = garageNo
                                        stationsList = getStationsForGarage(announcementsJson, bus.garageNo)
                                    },
                                    onAddToJournal = { b ->
                                        addToJournalBus = b
                                        showJournalSelector = true
                                    }
                                )
                            }
                        }
                    }
                } else {
                    StationDetailView(
                        garageNo = selectedGarage!!,
                        stationsList = stationsList,
                        segoe = segoe,
                        onBack = { selectedGarage = null; stationsList = emptyList() }
                    )
                }
            }
        }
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
            onConfirm = { entry ->
                val jList = repo.loadJournals().toMutableList()
                val idx = jList.indexOfFirst { it.id == selectedJournalIdForAdd }
                if (idx >= 0) {
                    jList[idx] = jList[idx].copy(entries = jList[idx].entries + entry)
                    repo.saveJournals(jList)
                    Toast.makeText(ctx, "Added to journal", Toast.LENGTH_SHORT).show()
                }
                showAddToJournalDialog = false; addToJournalBus = null; selectedJournalIdForAdd = null
            },
            prefillGarageNumber = sanitizeGarageNumber(bus.garageNo),
            prefillLineNumber = bus.actualLineNumber,
            prefillLineTitle = bus.lineTitle
        )
    }

    if (showExcludeFilterDialog) {
        AlertDialog(
            onDismissRequest = { showExcludeFilterDialog = false },
            title = { Text("Exclude from Journals") },
            text = {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    if (journals.isEmpty()) {
                        Text("No journals available.", color = Color.Gray)
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clickable { excludeAllJournals = !excludeAllJournals; if (excludeAllJournals) selectedJournalsToExclude = emptySet() }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = excludeAllJournals, onCheckedChange = { excludeAllJournals = it; if (it) selectedJournalsToExclude = emptySet() })
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("All Journals", fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Or select specific journals:", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(4.dp))

                        journals.forEach { journal ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable(enabled = !excludeAllJournals) {
                                        selectedJournalsToExclude = if (journal.id in selectedJournalsToExclude)
                                            selectedJournalsToExclude - journal.id else selectedJournalsToExclude + journal.id
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = journal.id in selectedJournalsToExclude,
                                    onCheckedChange = { checked ->
                                        selectedJournalsToExclude = if (checked) selectedJournalsToExclude + journal.id else selectedJournalsToExclude - journal.id
                                    },
                                    enabled = !excludeAllJournals
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(journal.name, color = if (excludeAllJournals) Color.Gray else Color.Unspecified)
                                    Text("${journal.entries.size} entries", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExcludeFilterDialog = false }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { selectedJournalsToExclude = emptySet(); excludeAllJournals = false; showExcludeFilterDialog = false }) { Text("Clear All") }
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
        confirmButton = { TextButton(onClick = onConfirm) { Text("Yes") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("No") } }
    )
}

