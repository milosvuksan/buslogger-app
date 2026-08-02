package com.losmi.findmybus.ui.screens

import android.graphics.Typeface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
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
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.ui.components.BusFilterBottomSheet
import com.losmi.findmybus.util.getLogoResourceForGarage
import com.losmi.findmybus.util.getLogoSizeForGarage

private val LogbookBg = Color(0xFF08111F)
private val LogbookPanel = Color(0xFF11243A)
private val LogbookPanelSoft = Color(0xFF17304B)
private val LogbookAccent = Color(0xFFFF8A3D)
private val LogbookTextDim = Color(0xFFA7B6C9)

@Composable
fun JournalScreen(
    modifier: Modifier = Modifier,
    onRequestAddEntry: (String?) -> Unit = {},
    onDataChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    val sharedPreferences = remember { PreferenceManager.getDefaultSharedPreferences(context) }

    var journals by remember { mutableStateOf(repo.loadJournals()) }
    val defaultJournalId = sharedPreferences.getString("default_journal_id", null)

    var selectedJournalIndex by remember {
        mutableStateOf(
            if (journals.isNotEmpty()) {
                if (defaultJournalId != null) journals.indexOfFirst { it.id == defaultJournalId }.takeIf { it != -1 } ?: 0 else 0
            } else null
        )
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showEntryDetailsDialog by remember { mutableStateOf(false) }
    var showEditEntryDialog by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var selectedGarageEntries by remember { mutableStateOf<List<JournalEntry>>(emptyList()) }
    var newJournalName by remember { mutableStateOf("") }
    var entryToEdit by remember { mutableStateOf<JournalEntry?>(null) }
    var journalFilterState by remember { mutableStateOf(BusFilterState()) }

    val availableModels = remember(journals) {
        journals.flatMap { journal -> journal.entries.map { it.busModel } }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val availableSizes = remember(journals) {
        journals.flatMap { journal -> journal.entries.map { it.busSize } }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))

    fun refresh(newJournals: List<Journal>) {
        journals = newJournals
        onDataChanged()
    }

    LaunchedEffect(journals.size, defaultJournalId) {
        if (journals.isEmpty()) {
            selectedJournalIndex = null
        } else if (selectedJournalIndex == null || selectedJournalIndex!! >= journals.size) {
            selectedJournalIndex = if (defaultJournalId != null) journals.indexOfFirst { it.id == defaultJournalId }.takeIf { it != -1 } ?: 0 else 0
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF07101D), Color(0xFF0B1828), Color(0xFF0C1A29))))
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
            Text(
                text = "Logbook",
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Black, fontFamily = segoe)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Manual sightings, grouped by collection and ready to edit.",
                color = LogbookTextDim,
                style = MaterialTheme.typography.bodyLarge
            )

            Spacer(modifier = Modifier.height(18.dp))

            if (journals.isEmpty()) {
                EmptyLogbook(
                    onCreateJournal = { showCreateDialog = true },
                    modifier = Modifier.weight(1f)
                )
            } else {
                var journalDropdownExpanded by remember { mutableStateOf(false) }
                val selectedJournal = selectedJournalIndex?.let { journals.getOrNull(it) }

                Surface(color = LogbookPanel, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { journalDropdownExpanded = true },
                                    color = LogbookPanelSoft,
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(selectedJournal?.name ?: "Choose journal", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = Color.White)
                                    }
                                }
                                DropdownMenu(expanded = journalDropdownExpanded, onDismissRequest = { journalDropdownExpanded = false }) {
                                    journals.forEachIndexed { index, journal ->
                                        DropdownMenuItem(
                                            text = { Text(journal.name) },
                                            onClick = {
                                                selectedJournalIndex = index
                                                journalDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.size(10.dp))
                            Button(
                                onClick = { showCreateDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = LogbookAccent),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("New", color = Color(0xFF24160C), fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onRequestAddEntry(selectedJournal?.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = LogbookAccent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Add Entry", color = Color(0xFF24160C), fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = { showFilterSheet = true },
                                colors = ButtonDefaults.buttonColors(containerColor = if (journalFilterState.activeFilterCount > 0) Color(0xFFE3C46C) else LogbookPanelSoft),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (journalFilterState.activeFilterCount > 0) "Filters (${journalFilterState.activeFilterCount})" else "Filters", color = Color.White)
                            }
                            Button(
                                onClick = { selectedJournal?.let(repo::exportJournalAsJson) },
                                colors = ButtonDefaults.buttonColors(containerColor = LogbookPanelSoft),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Export", color = Color.White)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Button(
                            onClick = { showDeleteDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7A2430)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Delete Journal", color = Color.White)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val entries = selectedJournal?.entries.orEmpty()
                val filteredEntries = entries.filter { entry ->
                    val query = journalFilterState.searchQuery.trim().lowercase()
                    val matchesSearch = query.isBlank() ||
                        entry.garageNumber.lowercase().contains(query) ||
                        entry.lineNumber.lowercase().contains(query) ||
                        entry.lineTitle.lowercase().contains(query) ||
                        entry.busModel.lowercase().contains(query)
                    val matchesLine = journalFilterState.selectedLines.isEmpty() || entry.lineNumber in journalFilterState.selectedLines
                    val matchesModel = journalFilterState.selectedModels.isEmpty() || entry.busModel in journalFilterState.selectedModels
                    val matchesSize = journalFilterState.selectedSizes.isEmpty() || entry.busSize in journalFilterState.selectedSizes
                    matchesSearch && matchesLine && matchesModel && matchesSize
                }

                val groupedEntries = filteredEntries
                    .groupBy { it.garageNumber }
                    .mapValues { it.value.sortedByDescending { entry -> entry.dateOfSighting } }
                    .toList()
                    .sortedBy { it.first.toIntOrNull() ?: Int.MAX_VALUE }

                if (entries.isEmpty()) {
                    EmptyLogbook(
                        title = "This journal is empty",
                        subtitle = "Start logging sightings to build a clean archive of buses, routes, and dates.",
                        cta = "Add first entry",
                        onCreateJournal = { onRequestAddEntry(selectedJournal?.id) },
                        modifier = Modifier.weight(1f)
                    )
                } else if (groupedEntries.isEmpty()) {
                    EmptyLogbook(
                        title = "No entries match those filters",
                        subtitle = "Try a broader search or clear the active model, size, or route filters.",
                        cta = "Clear filters",
                        onCreateJournal = { journalFilterState = BusFilterState() },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text(
                        text = "${filteredEntries.size} sightings across ${groupedEntries.size} buses",
                        color = LogbookTextDim,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(groupedEntries) { (garageNo, entriesList) ->
                            FleetCard(
                                garageNo = garageNo,
                                entries = entriesList,
                                onClick = {
                                    selectedGarageEntries = entriesList
                                    showEntryDetailsDialog = true
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEntryDetailsDialog && selectedGarageEntries.isNotEmpty()) {
        EntryDetailsSheet(
            entries = selectedGarageEntries,
            onBack = {
                showEntryDetailsDialog = false
                selectedGarageEntries = emptyList()
            },
            onEdit = { entry ->
                entryToEdit = entry
                showEditEntryDialog = true
            }
        )
    }

    if (showCreateDialog) {
        val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let {
                try {
                    val jsonContent = context.contentResolver.openInputStream(it)?.bufferedReader()?.use { reader -> reader.readText() }
                    if (jsonContent != null) {
                        val imported = repo.importJournalFromJson(jsonContent)
                        if (imported != null) {
                            val updated = journals + imported
                            repo.saveJournals(updated)
                            refresh(updated)
                            selectedJournalIndex = updated.lastIndex
                            showCreateDialog = false
                            newJournalName = ""
                            Toast.makeText(context, "Journal imported successfully", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Failed to read file: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false; newJournalName = "" },
            title = { Text("Create journal") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newJournalName,
                        onValueChange = { newJournalName = it },
                        label = { Text("Journal name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Text("Or import an existing JSON export.", color = LogbookTextDim, style = MaterialTheme.typography.bodyMedium)
                    Button(
                        onClick = { filePickerLauncher.launch("application/json") },
                        colors = ButtonDefaults.buttonColors(containerColor = LogbookPanelSoft),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Import from JSON", color = Color.White)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newJournalName.trim()
                        if (trimmed.isNotBlank()) {
                            val newJournal = Journal(name = trimmed)
                            val updated = journals + newJournal
                            repo.saveJournals(updated)
                            refresh(updated)
                            selectedJournalIndex = updated.lastIndex
                            showCreateDialog = false
                            newJournalName = ""
                        }
                    },
                    enabled = newJournalName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false; newJournalName = "" }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteDialog && selectedJournalIndex != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete journal") },
            text = { Text("This removes the journal and every saved sighting inside it.") },
            confirmButton = {
                TextButton(onClick = {
                    val updated = journals.filterIndexed { index, _ -> index != selectedJournalIndex }
                    repo.saveJournals(updated)
                    refresh(updated)
                    selectedJournalIndex = if (updated.isNotEmpty()) 0 else null
                    showDeleteDialog = false
                }) {
                    Text("Delete", color = Color(0xFFE76F74))
                }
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
                val updatedJournals = journals.toMutableList().apply { set(selectedJournalIndex!!, updatedJournal) }
                repo.saveJournals(updatedJournals)
                refresh(updatedJournals)
                selectedGarageEntries = updatedEntries.filter { it.garageNumber == updatedEntry.garageNumber }
                showEditEntryDialog = false
                entryToEdit = null
                Toast.makeText(context, "Entry updated", Toast.LENGTH_SHORT).show()
            },
            onDelete = {
                val currentJournal = journals[selectedJournalIndex!!]
                val updatedEntries = currentJournal.entries.filter { it.id != entryToEdit!!.id }
                val updatedJournal = currentJournal.copy(entries = updatedEntries)
                val updatedJournals = journals.toMutableList().apply { set(selectedJournalIndex!!, updatedJournal) }
                repo.saveJournals(updatedJournals)
                refresh(updatedJournals)
                val deletedGarageNumber = entryToEdit!!.garageNumber
                selectedGarageEntries = updatedEntries.filter { it.garageNumber == deletedGarageNumber }
                if (selectedGarageEntries.isEmpty()) showEntryDetailsDialog = false
                showEditEntryDialog = false
                entryToEdit = null
                Toast.makeText(context, "Entry deleted", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showFilterSheet) {
        BusFilterBottomSheet(
            filterState = journalFilterState,
            onFilterChange = { journalFilterState = it },
            onDismiss = { showFilterSheet = false },
            availableLines = journals.flatMap { it.entries }.mapNotNull { entry ->
                entry.lineNumber.takeIf { it.isNotBlank() }?.let { line -> line to entry.lineTitle }
            }.distinct().sortedBy { it.first },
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

@Composable
private fun EmptyLogbook(
    title: String = "No journals yet",
    subtitle: String = "Create a journal for depots, favorites, or route-specific logging sessions.",
    cta: String = "Create journal",
    onCreateJournal: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(color = LogbookPanel, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black), textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(8.dp))
                Text(subtitle, color = LogbookTextDim, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onCreateJournal, colors = ButtonDefaults.buttonColors(containerColor = LogbookAccent)) {
                    Text(cta, color = Color(0xFF24160C), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun FleetCard(garageNo: String, entries: List<JournalEntry>, onClick: () -> Unit) {
    val firstEntry = entries.first()
    val logoRes = getLogoResourceForGarage(garageNo)
    val logoSize = getLogoSizeForGarage(garageNo)

    Surface(color = LogbookPanel, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = logoRes),
                contentDescription = null,
                modifier = Modifier.size(logoSize.dp)
            )
            Spacer(modifier = Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(garageNo, color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black))
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    listOf(firstEntry.busModel, firstEntry.busSize).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "Bus details not set" },
                    color = Color(0xFFFFB067),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    listOf(firstEntry.lineNumber, firstEntry.lineTitle).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "No route captured" },
                    color = LogbookTextDim,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text("${entries.size}", color = LogbookAccent, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black))
        }
    }
}

@Composable
private fun EntryDetailsSheet(
    entries: List<JournalEntry>,
    onBack: () -> Unit,
    onEdit: (JournalEntry) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF08111F))
            .padding(20.dp)
    ) {
        Column {
            Text(
                text = "Garage ${entries.first().garageNumber}",
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text("Every saved sighting for this bus.", color = LogbookTextDim, style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = LogbookPanelSoft)) {
                Text("Back", color = Color.White)
            }
            Spacer(modifier = Modifier.height(12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(entries) { entry ->
                    Surface(color = LogbookPanel, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    listOf(entry.lineNumber, entry.lineTitle).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "Manual entry" },
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    listOf(entry.busModel, entry.busSize, entry.dateOfSighting).filter { it.isNotBlank() }.joinToString("  ·  "),
                                    color = LogbookTextDim,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit entry",
                                tint = LogbookAccent,
                                modifier = Modifier.size(24.dp).clickable { onEdit(entry) }
                            )
                        }
                    }
                }
            }
        }
    }
}
