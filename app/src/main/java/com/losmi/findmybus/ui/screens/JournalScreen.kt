package com.losmi.findmybus.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.BusFilterState
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.ui.components.BusFilterBottomSheet
import com.losmi.findmybus.ui.components.EmptyState
import com.losmi.findmybus.ui.components.Eyebrow
import com.losmi.findmybus.ui.components.GhostButton
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.IconSquare
import com.losmi.findmybus.ui.components.KeyValueRow
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.components.Pill
import com.losmi.findmybus.ui.components.PillRow
import com.losmi.findmybus.ui.components.ScreenHeader
import com.losmi.findmybus.ui.components.SectionLabel
import com.losmi.findmybus.ui.components.Tag
import com.losmi.findmybus.ui.components.TelemetryIcons
import com.losmi.findmybus.ui.components.telemetryFieldColors
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle
import com.losmi.findmybus.util.JournalMerge
import com.losmi.findmybus.util.LogbookDateRange
import com.losmi.findmybus.util.LogbookSort
import com.losmi.findmybus.util.LogbookView
import com.losmi.findmybus.util.getBusModelFromGarage
import com.losmi.findmybus.util.getLogoResourceForGarage

@Composable
fun JournalScreen(
    modifier: Modifier = Modifier,
    onRequestAddEntry: (String?) -> Unit = {},
    onDataChanged: () -> Unit = {},
    /** Changes whenever journals are modified outside this screen (e.g. a ride added from the shell). */
    externalData: Any? = null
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
    var showMergeDialog by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf(LogbookSort.GARAGE_ASC) }
    var dateRange by remember { mutableStateOf(LogbookDateRange.ALL) }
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

    fun refresh(newJournals: List<Journal>) {
        journals = newJournals
        onDataChanged()
    }

    LaunchedEffect(externalData) {
        if (externalData != null) journals = repo.loadJournals()
    }

    LaunchedEffect(journals.size, defaultJournalId) {
        if (journals.isEmpty()) {
            selectedJournalIndex = null
        } else if (selectedJournalIndex == null || selectedJournalIndex!! >= journals.size) {
            selectedJournalIndex = if (defaultJournalId != null) journals.indexOfFirst { it.id == defaultJournalId }.takeIf { it != -1 } ?: 0 else 0
        }
    }

    val selectedJournal = selectedJournalIndex?.let { journals.getOrNull(it) }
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
        val matchesDate = LogbookView.inDateRange(entry, dateRange)
        matchesSearch && matchesLine && matchesModel && matchesSize && matchesDate
    }
    val groupedEntries = LogbookView.group(filteredEntries, sortOrder)
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.Bg)
            .padding(start = 16.dp, end = 16.dp, top = 20.dp)
    ) {
        ScreenHeader(eyebrow = "Ride log", title = "Rides") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (journals.isNotEmpty()) {
                    Box {
                        IconSquare(Icons.Filled.MoreVert, contentDescription = "Collection actions", onClick = { menuExpanded = true })
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(text = { Text("New collection") }, onClick = { menuExpanded = false; showCreateDialog = true })
                            DropdownMenuItem(text = { Text("Export JSON") }, onClick = { menuExpanded = false; selectedJournal?.let(repo::exportJournalAsJson) })
                            DropdownMenuItem(
                                text = { Text("Merge into…") },
                                enabled = journals.size > 1,
                                onClick = { menuExpanded = false; showMergeDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete collection", color = Tokens.Danger) },
                                onClick = { menuExpanded = false; showDeleteDialog = true }
                            )
                        }
                    }
                }
                IconSquare(
                    Icons.Filled.Add,
                    contentDescription = "Log a ride",
                    onClick = { if (journals.isEmpty()) showCreateDialog = true else onRequestAddEntry(selectedJournal?.id) },
                    filled = true
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (journals.isEmpty()) {
            EmptyState(
                icon = TelemetryIcons.Bus,
                title = "No collections yet",
                subtitle = "Rides live in collections — one for everything, or split by city, depot or season.",
                action = "Create collection",
                onAction = { showCreateDialog = true }
            )
            return@Column
        }

        if (journals.size > 1) {
            PillRow {
                journals.forEachIndexed { index, journal ->
                    Pill(journal.name, selected = index == selectedJournalIndex, onClick = { selectedJournalIndex = index }, count = journal.entries.size)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = journalFilterState.searchQuery,
                onValueChange = { journalFilterState = journalFilterState.copy(searchQuery = it) },
                placeholder = { Text("Garage no., line or model") },
                leadingIcon = { Icon(TelemetryIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = telemetryFieldColors(),
                textStyle = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
            )
            Spacer(modifier = Modifier.size(8.dp))
            IconSquare(
                TelemetryIcons.Filter,
                contentDescription = "Filters",
                onClick = { showFilterSheet = true },
                badge = journalFilterState.activeFilterCount
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LogbookOptionChip(
                label = "Sort",
                options = LogbookSort.entries,
                selected = sortOrder,
                optionLabel = { it.label },
                onSelected = { sortOrder = it },
                modifier = Modifier.weight(1f)
            )
            LogbookOptionChip(
                label = "Range",
                options = LogbookDateRange.entries,
                selected = dateRange,
                optionLabel = { it.label },
                onSelected = { dateRange = it },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Eyebrow("${filteredEntries.size} rides · ${groupedEntries.size} buses", color = Tokens.TextMuted, modifier = Modifier.weight(1f))
            if (journalFilterState.activeFilterCount > 0 || dateRange != LogbookDateRange.ALL) {
                Eyebrow(
                    "Clear ×",
                    color = Tokens.PrimaryLight,
                    modifier = Modifier.clickable { journalFilterState = BusFilterState(); dateRange = LogbookDateRange.ALL }
                )
            }
        }

        if (entries.isEmpty()) {
            EmptyState(
                icon = TelemetryIcons.Bus,
                title = "No rides in ${selectedJournal?.name ?: "this collection"}",
                subtitle = "Every ride you log shows up here, grouped by bus.",
                action = "Log first ride",
                onAction = { onRequestAddEntry(selectedJournal?.id) }
            )
        } else if (groupedEntries.isEmpty()) {
            EmptyState(
                icon = TelemetryIcons.Filter,
                title = "Nothing matches",
                subtitle = "Try a broader search or clear the line, model, size or date filters.",
                action = "Clear filters",
                onAction = { journalFilterState = BusFilterState(); dateRange = LogbookDateRange.ALL }
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)
            ) {
                items(groupedEntries, key = { it.garageNumber }) { group ->
                    FleetCard(
                        garageNo = group.garageNumber,
                        entries = group.entries,
                        onClick = {
                            selectedGarageEntries = group.entries
                            showEntryDetailsDialog = true
                        }
                    )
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
                            Toast.makeText(context, "Collection imported", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Failed to read file: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false; newJournalName = "" },
            title = { Text("New collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newJournalName,
                        onValueChange = { newJournalName = it },
                        label = { Text("Collection name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = telemetryFieldColors()
                    )
                    Text("Or import an existing JSON export.", color = Tokens.TextMuted, style = MaterialTheme.typography.bodyMedium)
                    GhostButton(
                        "Import from JSON",
                        onClick = { filePickerLauncher.launch("application/json") },
                        modifier = Modifier.fillMaxWidth()
                    )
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
            title = { Text("Delete collection") },
            text = { Text("This removes the collection and every ride inside it.") },
            confirmButton = {
                TextButton(onClick = {
                    val updated = journals.filterIndexed { index, _ -> index != selectedJournalIndex }
                    repo.saveJournals(updated)
                    refresh(updated)
                    selectedJournalIndex = if (updated.isNotEmpty()) 0 else null
                    showDeleteDialog = false
                }) {
                    Text("Delete", color = Tokens.Danger)
                }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } }
        )
    }

    val mergeSource = selectedJournalIndex?.let { journals.getOrNull(it) }
    if (showMergeDialog && mergeSource != null) {
        MergeJournalDialog(
            source = mergeSource,
            targets = journals.filter { it.id != mergeSource.id },
            onDismiss = { showMergeDialog = false },
            onMerge = { target ->
                val updated = JournalMerge.mergeJournals(journals, sourceId = mergeSource.id, targetId = target.id)
                repo.saveJournals(updated)
                if (repo.getDefaultJournalId() == mergeSource.id) repo.setDefaultJournalId(target.id)
                refresh(updated)
                selectedJournalIndex = updated.indexOfFirst { it.id == target.id }.takeIf { it >= 0 } ?: 0
                showMergeDialog = false
                Toast.makeText(context, "Merged into ${target.name}", Toast.LENGTH_SHORT).show()
            }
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
                Toast.makeText(context, "Ride updated", Toast.LENGTH_SHORT).show()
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
                Toast.makeText(context, "Ride deleted", Toast.LENGTH_SHORT).show()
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
private fun MergeJournalDialog(
    source: Journal,
    targets: List<Journal>,
    onDismiss: () -> Unit,
    onMerge: (Journal) -> Unit
) {
    var target by remember(source.id) { mutableStateOf(targets.firstOrNull()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Merge collection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Move all ${source.entries.size} rides from \"${source.name}\" into another collection, then remove \"${source.name}\". Duplicate rides are skipped.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().height((targets.size.coerceAtMost(5) * 48).dp)) {
                    items(targets, key = { it.id }) { journal ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(48.dp).clickable { target = journal },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = target?.id == journal.id, onClick = { target = journal })
                            Text("${journal.name} (${journal.entries.size})")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { target?.let(onMerge) }, enabled = target != null) { Text("Merge") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun <T> LogbookOptionChip(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Tokens.Surface)
                .border(1.dp, Tokens.Border, RoundedCornerShape(10.dp))
                .clickable { expanded = true }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Eyebrow(label, color = Tokens.TextMuted)
                Text(optionLabel(selected), color = Tokens.Text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = Tokens.TextMuted)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            optionLabel(option),
                            color = if (option == selected) Tokens.PrimaryLight else Tokens.Text,
                            fontWeight = if (option == selected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun FleetCard(garageNo: String, entries: List<JournalEntry>, onClick: () -> Unit) {
    val latest = entries.maxByOrNull { it.dateOfSighting } ?: entries.first()
    val model = latest.busModel.ifBlank { getBusModelFromGarage(garageNo) }
    val lines = entries.mapNotNull { it.lineNumber.takeIf(String::isNotBlank) }.distinct()

    Panel(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.92f))
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(painter = painterResource(id = getLogoResourceForGarage(garageNo)), contentDescription = null)
            }
            Spacer(modifier = Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(garageNo, color = Color.White, style = monoStyle(17, FontWeight.Bold))
                    lines.take(3).forEach { line ->
                        Spacer(modifier = Modifier.size(6.dp))
                        Tag(line)
                    }
                    if (lines.size > 3) {
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("+${lines.size - 3}", color = Tokens.TextMuted, style = monoStyle(11, FontWeight.Normal))
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    listOf(model, latest.busSize).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Unknown model" },
                    color = Tokens.TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${entries.size}×", color = if (entries.size > 1) Tokens.Accent else Tokens.Text, style = monoStyle(16, FontWeight.Bold))
                Text(latest.dateOfSighting, color = Tokens.TextMuted, style = monoStyle(11, FontWeight.Normal))
            }
        }
    }
}

@Composable
private fun EntryDetailsSheet(
    entries: List<JournalEntry>,
    onBack: () -> Unit,
    onEdit: (JournalEntry) -> Unit
) {
    BackHandler(onBack = onBack)
    val garageNo = entries.first().garageNumber
    val sorted = entries.sortedByDescending { it.dateOfSighting }
    val latest = sorted.first()
    val lineCounts = entries.mapNotNull { it.lineNumber.takeIf(String::isNotBlank) }
        .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Tokens.Bg)
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        ScreenHeader(eyebrow = "Bus", title = "#$garageNo") {
            IconSquare(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", onClick = onBack)
        }
        Spacer(modifier = Modifier.height(14.dp))

        Panel(highlighted = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.92f))
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(painter = painterResource(id = getLogoResourceForGarage(garageNo)), contentDescription = null)
                }
                Spacer(modifier = Modifier.size(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        latest.busModel.ifBlank { getBusModelFromGarage(garageNo) }.ifBlank { "Unknown model" },
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(latest.busSize.ifBlank { "Size not set" }, color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(entries.size.toString(), color = Color.White, style = monoStyle(28, FontWeight.Bold))
                    Eyebrow(if (entries.size == 1) "ride" else "rides", color = Tokens.TextMuted)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Hairline()
            KeyValueRow("First ride", sorted.last().dateOfSighting)
            KeyValueRow("Last ride", latest.dateOfSighting, showDivider = lineCounts.isNotEmpty())
            if (lineCounts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Eyebrow("Lines on this bus", color = Tokens.TextMuted)
                Spacer(modifier = Modifier.height(8.dp))
                PillRow {
                    lineCounts.forEach { (line, count) -> Tag("$line · $count") }
                }
            }
        }

        SectionLabel("Ride history")
        Panel(
            modifier = Modifier.weight(1f, fill = false),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)
        ) {
            LazyColumn {
                items(sorted, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEdit(entry) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(entry.dateOfSighting, color = Tokens.Text, style = monoStyle(13))
                        Spacer(modifier = Modifier.size(12.dp))
                        if (entry.lineNumber.isNotBlank()) {
                            Tag(entry.lineNumber)
                            Spacer(modifier = Modifier.size(8.dp))
                        }
                        Text(
                            entry.lineTitle,
                            color = Tokens.TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Filled.Edit, contentDescription = "Edit ride", tint = Tokens.TextMuted, modifier = Modifier.size(18.dp))
                    }
                    if (entry != sorted.last()) Hairline()
                }
            }
        }
    }
}
