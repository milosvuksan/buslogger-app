package com.losmi.findmybus.ui.screens

import android.graphics.Typeface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.BusFilterState
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.ui.components.BusFilterBottomSheet
import com.losmi.findmybus.util.getLineGroups
import com.losmi.findmybus.util.getLogoResourceForGarage
import com.losmi.findmybus.util.getLogoSizeForGarage

@Composable
fun JournalScreen(modifier: Modifier = Modifier, announcementsJson: String = "") {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    val sharedPreferences = remember { PreferenceManager.getDefaultSharedPreferences(context) }

    var journals by remember { mutableStateOf(repo.loadJournals()) }
    val defaultJournalId = sharedPreferences.getString("default_journal_id", null)

    var selectedJournalIndex by remember {
        mutableStateOf(
            if (journals.isNotEmpty()) {
                if (defaultJournalId != null) {
                    val idx = journals.indexOfFirst { it.id == defaultJournalId }
                    if (idx >= 0) idx else 0
                } else 0
            } else null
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

    var journalFilterState by remember { mutableStateOf(BusFilterState()) }
    var showFilterSheet by remember { mutableStateOf(false) }

    val availableLines = remember(announcementsJson) {
        if (announcementsJson.isNotBlank()) {
            getLineGroups(announcementsJson, null).map { it.actualLineNumber to it.lineTitle }
        } else emptyList()
    }

    val availableModels = remember(journals) {
        journals.flatMap { j -> j.entries.map { it.busModel } }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val availableSizes = remember(journals) {
        journals.flatMap { j -> j.entries.map { it.busSize } }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))

    LaunchedEffect(journals.size, defaultJournalId) {
        if (journals.isNotEmpty() && selectedJournalIndex == null) {
            selectedJournalIndex = if (defaultJournalId != null) {
                val idx = journals.indexOfFirst { it.id == defaultJournalId }
                if (idx >= 0) idx else 0
            } else 0
        } else if (journals.isEmpty()) {
            selectedJournalIndex = null
        } else if (selectedJournalIndex != null && selectedJournalIndex!! >= journals.size) {
            selectedJournalIndex = 0
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.padding(24.dp).fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Journal", color = Color.White, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontFamily = segoe)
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
                    Button(onClick = { showCreateDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))) {
                        Text("Create Journal", color = Color.White)
                    }
                }
            } else {
                var journalDropdownExpanded by remember { mutableStateOf(false) }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (selectedJournalIndex != null && selectedJournalIndex!! < journals.size) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().height(44.dp)
                                    .clickable { journalDropdownExpanded = !journalDropdownExpanded },
                                color = Color(0xFF0F0F1A), shape = RoundedCornerShape(8.dp), tonalElevation = 2.dp
                            ) {
                                Box(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                                    Text(journals[selectedJournalIndex!!].name, color = Color.White, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.align(Alignment.CenterStart))
                                    Icon(Icons.Filled.ArrowDropDown, null, tint = Color.White, modifier = Modifier.align(Alignment.CenterEnd))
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
                                        onClick = { selectedJournalIndex = index; journalDropdownExpanded = false }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { showCreateDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))) {
                        Text("New", color = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (selectedJournalIndex != null && selectedJournalIndex!! < journals.size) {
                    val selectedJournal = journals[selectedJournalIndex!!]

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showAddEntryDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2ECC71)), modifier = Modifier.weight(1f)) {
                            Text("Add Entry", color = Color.White)
                        }
                        Button(onClick = { repo.exportJournalAsJson(selectedJournal) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3498DB)), modifier = Modifier.weight(1f)) {
                            Text("Export", color = Color.White)
                        }
                        Button(onClick = { showDeleteDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE74C3C)), modifier = Modifier.weight(1f)) {
                            Text("Delete", color = Color.White)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = { showFilterSheet = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (journalFilterState.activeFilterCount > 0) Color(0xFFF39C12) else Color(0xFF4169E1)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (journalFilterState.activeFilterCount > 0)
                                "Filters (${journalFilterState.activeFilterCount})"
                            else "Filter Entries",
                            color = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (selectedJournal.entries.isEmpty()) {
                        Text("No entries in this journal", color = Color.Gray)
                    } else {
                        val filteredEntries = selectedJournal.entries.filter { entry ->
                            val query = journalFilterState.searchQuery.trim().lowercase()
                            val matchesSearch = query.isBlank() ||
                                    entry.garageNumber.lowercase().contains(query) ||
                                    entry.lineNumber.lowercase().contains(query) ||
                                    entry.lineTitle.lowercase().contains(query) ||
                                    entry.busModel.lowercase().contains(query)
                            val matchesLine = journalFilterState.selectedLines.isEmpty() ||
                                    entry.lineNumber in journalFilterState.selectedLines
                            val matchesModel = journalFilterState.selectedModels.isEmpty() ||
                                    entry.busModel in journalFilterState.selectedModels
                            val matchesSize = journalFilterState.selectedSizes.isEmpty() ||
                                    entry.busSize in journalFilterState.selectedSizes
                            matchesSearch && matchesLine && matchesModel && matchesSize
                        }

                        val groupedEntries = filteredEntries
                            .groupBy { it.garageNumber }
                            .mapValues { entries -> entries.value.sortedBy { it.dateOfSighting } }
                            .toList()
                            .sortedBy { it.first.toIntOrNull() ?: Int.MAX_VALUE }

                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(groupedEntries) { (garageNo, entriesList) ->
                                val logoRes = getLogoResourceForGarage(garageNo)
                                val logoSize = getLogoSizeForGarage(garageNo)
                                val firstEntry = entriesList.first()
                                val count = entriesList.size

                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable { selectedGarageEntries = entriesList; showEntryDetailsDialog = true }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Image(painter = painterResource(id = logoRes), contentDescription = "Bus logo", modifier = Modifier.size(logoSize.dp))
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${firstEntry.garageNumber} ${firstEntry.busModel.ifBlank { "?" }} ${firstEntry.busSize.ifBlank { "?" }}",
                                            color = Color.White, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text("${firstEntry.lineNumber.ifBlank { "?" }} ${firstEntry.lineTitle}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                                        Text("${firstEntry.dateOfSighting} • $count sighting${if (count > 1) "s" else ""}", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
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
            modifier = modifier.fillMaxSize().background(Color(0xFF0F0F1A)),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "All Sightings - Garage ${selectedGarageEntries.first().garageNumber}",
                    color = Color.White, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontFamily = segoe)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { showEntryDetailsDialog = false; selectedGarageEntries = emptyList() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4169E1))
                ) { Text("Back", color = Color.White) }
                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(selectedGarageEntries) { entry ->
                        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${entry.garageNumber} ${entry.busModel.ifBlank { "?" }} ${entry.busSize.ifBlank { "?" }}",
                                    color = Color.White, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                )
                                Text("${entry.lineNumber.ifBlank { "?" }} ${entry.lineTitle}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                                Text(entry.dateOfSighting, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(
                                Icons.Filled.Edit, "Edit entry", tint = Color(0xFF4169E1),
                                modifier = Modifier.size(24.dp).clickable { entryToEdit = entry; showEditEntryDialog = true }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let {
                try {
                    val jsonContent = context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() }
                    if (jsonContent != null) {
                        val imported = repo.importJournalFromJson(jsonContent)
                        if (imported != null) {
                            journals = journals + imported
                            repo.saveJournals(journals)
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
            onDismissRequest = { showCreateDialog = false; newJournalName = "" },
            title = { Text("Create New Journal") },
            text = {
                Column {
                    OutlinedTextField(value = newJournalName, onValueChange = { newJournalName = it }, label = { Text("Journal Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Or import from JSON file:", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = { filePickerLauncher.launch("application/json") }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3498DB)), modifier = Modifier.fillMaxWidth()) {
                        Text("Import from JSON", color = Color.White)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newJournalName.isNotBlank()) {
                            val newJournal = com.losmi.findmybus.model.Journal(name = newJournalName)
                            journals = journals + newJournal
                            repo.saveJournals(journals)
                            selectedJournalIndex = journals.size - 1
                            showCreateDialog = false
                            newJournalName = ""
                        }
                    },
                    enabled = newJournalName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false; newJournalName = "" }) { Text("Cancel") } }
        )
    }

    if (showAddEntryDialog && selectedJournalIndex != null) {
        AddEntryDialog(
            onDismiss = { showAddEntryDialog = false },
            onConfirm = { entry ->
                val updated = journals[selectedJournalIndex!!].copy(entries = journals[selectedJournalIndex!!].entries + entry)
                journals = journals.toMutableList().apply { set(selectedJournalIndex!!, updated) }
                repo.saveJournals(journals)
                showAddEntryDialog = false
            }
        )
    }

    if (showDeleteDialog && selectedJournalIndex != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Journal") },
            text = { Text("Are you sure you want to delete this journal? This action cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    journals = journals.filterIndexed { index, _ -> index != selectedJournalIndex }
                    repo.saveJournals(journals)
                    selectedJournalIndex = if (journals.isNotEmpty()) 0 else null
                    showDeleteDialog = false
                }) { Text("Delete", color = Color(0xFFE74C3C)) }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } }
        )
    }

    if (showEditEntryDialog && entryToEdit != null && selectedJournalIndex != null) {
        EditEntryDialog(
            entry = entryToEdit!!,
            onDismiss = { showEditEntryDialog = false; entryToEdit = null },
            onConfirm = { updatedEntry ->
                val currentJournal = journals[selectedJournalIndex!!]
                val updatedEntries = currentJournal.entries.map { if (it.id == updatedEntry.id) updatedEntry else it }
                val updatedJournal = currentJournal.copy(entries = updatedEntries)
                journals = journals.toMutableList().apply { set(selectedJournalIndex!!, updatedJournal) }
                repo.saveJournals(journals)
                selectedGarageEntries = updatedEntries.filter { it.garageNumber == updatedEntry.garageNumber }
                showEditEntryDialog = false; entryToEdit = null
                Toast.makeText(context, "Entry updated", Toast.LENGTH_SHORT).show()
            },
            onDelete = {
                val currentJournal = journals[selectedJournalIndex!!]
                val updatedEntries = currentJournal.entries.filter { it.id != entryToEdit!!.id }
                val updatedJournal = currentJournal.copy(entries = updatedEntries)
                journals = journals.toMutableList().apply { set(selectedJournalIndex!!, updatedJournal) }
                repo.saveJournals(journals)
                val deletedGarageNumber = entryToEdit!!.garageNumber
                selectedGarageEntries = updatedEntries.filter { it.garageNumber == deletedGarageNumber }
                if (selectedGarageEntries.isEmpty()) showEntryDetailsDialog = false
                showEditEntryDialog = false; entryToEdit = null
                Toast.makeText(context, "Entry deleted", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showFilterSheet) {
        BusFilterBottomSheet(
            filterState = journalFilterState,
            onFilterChange = { journalFilterState = it },
            onDismiss = { showFilterSheet = false },
            availableLines = availableLines,
            journals = emptyList(),
            showProximity = false,
            showLoggedFilter = false,
            showJournalExclusion = false,
            showLineFilter = true,
            showModelFilter = true,
            showSizeFilter = true,
            availableModels = availableModels,
            availableSizes = availableSizes
        )
    }
}

