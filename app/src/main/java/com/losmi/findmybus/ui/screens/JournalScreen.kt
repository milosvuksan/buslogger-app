package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.util.sightingSortKey
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.*
import com.losmi.findmybus.model.BusFilterState
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.stationSummary
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.transit.stationSearchText
import com.losmi.findmybus.ui.components.BusFilterBottomSheet
import com.losmi.findmybus.ui.components.EmptyState
import com.losmi.findmybus.ui.components.Eyebrow
import com.losmi.findmybus.ui.components.GhostButton
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.IconSquare
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.components.Pill
import com.losmi.findmybus.ui.components.PillRow
import com.losmi.findmybus.ui.components.ScreenHeader
import com.losmi.findmybus.ui.components.SectionLabel
import com.losmi.findmybus.ui.components.Tag
import com.losmi.findmybus.ui.components.TelemetryIcons
import com.losmi.findmybus.ui.components.telemetryFieldColors
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.util.JournalMerge
import com.losmi.findmybus.util.LogbookDateRange
import com.losmi.findmybus.util.TravelInsights
import com.losmi.findmybus.util.LogbookSort
import com.losmi.findmybus.util.LogbookView

/** Search station snapshots even if the route has changed since the entry was logged. */
internal class LogbookSearch(private val entries: List<JournalEntry>) {
    private val labels by lazy {
        entries.map { entry ->
            stationSearchText(listOfNotNull(
                entry.garageNumber, entry.lineNumber, entry.lineTitle, entry.displayModel, entry.networkLabel, entry.vehicleKey, entry.serviceNumber,
                entry.logHeading, entry.logKind, entry.dateOfSighting, entry.busSize,
                entry.boardingStation?.label, entry.exitStation?.label
            ).joinToString(" "))
        }
    }

    fun filter(query: String): List<JournalEntry> {
        if (query.isBlank()) return entries
        val terms = stationSearchText(query).split(' ').filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyList()
        return entries.filterIndexed { index, _ -> terms.all { it in labels[index] } }
    }
}

/** Keep both sort orders while switching views or visiting another tab. */
internal data class LogbookDisplay(
    val byVehicle: Boolean = false,
    val entriesSort: LogbookSort = LogbookSort.NEWEST,
    val vehicleSort: LogbookSort = LogbookSort.GARAGE_ASC
) {
    val sort get() = if (byVehicle) vehicleSort else entriesSort
    val sorts get() = if (byVehicle) LogbookSort.entries else listOf(LogbookSort.NEWEST, LogbookSort.OLDEST)
    fun withSort(value: LogbookSort) = if (byVehicle) copy(vehicleSort = value) else copy(entriesSort = value)
    fun chronological(entries: List<JournalEntry>) = if (entriesSort == LogbookSort.OLDEST)
        entries.sortedBy { it.sightingSortKey } else entries.sortedByDescending { it.sightingSortKey }
}

@Composable
internal fun JournalScreen(
    modifier: Modifier = Modifier,
    display: LogbookDisplay,
    onDisplay: (LogbookDisplay) -> Unit,
    journals: List<Journal>,
    defaultJournalId: String?,
    onRequestAddEntry: (String?) -> Unit,
    onCollection: (String?) -> Unit,
    onSave: (List<Journal>) -> Boolean,
    onDataChanged: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    val filter = LocalFilter.current
    val visible = remember(filter, journals) { filter.display(journals) }
    var selectedId by remember(filter) { mutableStateOf(defaultJournalId) }
    val shown = visible.firstOrNull { it.id == selectedId }
        ?: visible.firstOrNull { it.id == defaultJournalId } ?: visible.firstOrNull()
    val selectedJournal = journals.firstOrNull { it.id == shown?.id }
    androidx.compose.runtime.LaunchedEffect(selectedJournal?.id) { onCollection(selectedJournal?.id) }
    var reassign by remember(selectedJournal) { mutableStateOf(false) }
    var export by remember(selectedJournal) { mutableStateOf(false) }
    var exportSource by remember { mutableStateOf<Journal?>(null) }
    val chooseExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val source = exportSource
        exportSource = null
        if (uri != null && source != null) repo.exportJournalAsJson(source, uri)
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember(selectedJournal) { mutableStateOf(false) }
    var selectedGarage by remember(selectedJournal?.id) { mutableStateOf<String?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showMergeDialog by remember(selectedJournal) { mutableStateOf(false) }
    val sortOrder = display.sort
    var showOptions by remember { mutableStateOf(false) }
    var dateRange by remember { mutableStateOf(LogbookDateRange.ALL) }
    var newJournalName by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf<EntryEditTarget?>(null) }
    var journalFilterState by remember(filter) { mutableStateOf(BusFilterState()) }

    val availableModels = remember(visible) {
        visible.flatMap { journal -> journal.entries.map { it.displayModel } }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val availableSizes = remember(visible) {
        visible.flatMap { journal -> journal.entries.map { it.busSize } }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val entries = shown?.entries.orEmpty()
    var kindFilter by remember(selectedJournal?.id) { mutableStateOf("") }
    val search = remember(entries) { LogbookSearch(entries) }
    val matchingEntries = remember(search, journalFilterState.searchQuery) { search.filter(journalFilterState.searchQuery) }
    val filteredEntries = matchingEntries.filter { entry ->
        val matchesLine = journalFilterState.selectedLines.isEmpty() || entry.lineKey in journalFilterState.selectedLines
        val matchesModel = journalFilterState.selectedModels.isEmpty() || entry.displayModel in journalFilterState.selectedModels
        val matchesSize = journalFilterState.selectedSizes.isEmpty() || entry.busSize in journalFilterState.selectedSizes
        val matchesDate = LogbookView.inDateRange(entry, dateRange)
        matchesLine && matchesModel && matchesSize && matchesDate && (kindFilter.isEmpty() || entry.entryKind == kindFilter)
    }
    val candidates = filteredEntries.filter { it.networkId == NS }
    val unknownIds = filteredEntries.filter { it.entryKind == "unknown" }.map { it.id }.toSet()
    var classifyAs by remember(selectedJournal, unknownIds) { mutableStateOf<String?>(null) }
    val groupedEntries = if (display.byVehicle) LogbookView.group(filteredEntries, sortOrder) else emptyList()
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.Bg)
            .padding(start = 16.dp, end = 16.dp, top = 20.dp)
    ) {
        ScreenHeader(title = "Logbook") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (visible.isNotEmpty()) {
                    Box {
                        IconSquare(Icons.Filled.MoreVert, contentDescription = "Collection actions", onClick = { menuExpanded = true })
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(text = { Text("New collection") }, onClick = { menuExpanded = false; showCreateDialog = true })
                            if (BG in filter.cities && candidates.isNotEmpty() && selectedJournal?.accepts(BG) == true)
                                DropdownMenuItem(text = { Text("Move entries to Belgrade…") }, onClick = { menuExpanded = false; reassign = true })
                            DropdownMenuItem(text = { Text("Export JSON") }, onClick = { menuExpanded = false; export = true })
                            DropdownMenuItem(
                                text = { Text("Merge into…") },
                                enabled = visible.size > 1,
                                onClick = { menuExpanded = false; showMergeDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete collection", color = Tokens.Danger) },
                                onClick = { menuExpanded = false; showDeleteDialog = true }
                            )
                        }
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)
        ) {
            item {
                Column {
                    NetworkBar()
                    Spacer(modifier = Modifier.height(10.dp))

                    if (visible.isEmpty()) {
                        EmptyState(
                            icon = TelemetryIcons.Bus,
                            title = "No collections yet",
                            subtitle = "Use one collection or split entries by city, depot or season.",
                            action = "Create collection",
                            onAction = { showCreateDialog = true }
                        )
                        return@Column
                    }

                    if (visible.size > 1) {
                        CollectionChoice(visible, selectedJournal?.id) { selectedId = it }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (entries.isNotEmpty()) {
                        PillRow {
                            Pill("Entries", !display.byVehicle, { onDisplay(display.copy(byVehicle = false)) })
                            Pill("By vehicle", display.byVehicle, { onDisplay(display.copy(byVehicle = true)) })
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = journalFilterState.searchQuery,
                                onValueChange = { journalFilterState = journalFilterState.copy(searchQuery = it) },
                                placeholder = { Text("Search entries", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(TelemetryIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                trailingIcon = if (journalFilterState.searchQuery.isNotEmpty()) ({
                                    IconButton(onClick = { journalFilterState = journalFilterState.copy(searchQuery = "") }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                                    }
                                }) else null,
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = telemetryFieldColors(),
                                textStyle = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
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

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { showOptions = !showOptions }) {
                                Text(if (showOptions) "Hide options" else "View options")
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                            }
                            Text(listOf(sortOrder.label, dateRange.label, kindFilter).filter(String::isNotBlank).joinToString(" · "),
                                modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Tokens.TextSoft)
                        }
                    }
                    if (showOptions && entries.isNotEmpty()) {
                        PillRow {
                            Pill("All", kindFilter.isBlank(), { kindFilter = "" })
                            Pill("Rides", kindFilter == "ride", { kindFilter = "ride" })
                            Pill("Sightings", kindFilter == "sighting", { kindFilter = "sighting" })
                            val unknown = entries.count { it.entryKind == "unknown" }
                            if (unknown > 0 || kindFilter == "unknown") {
                                Pill("Unclassified", kindFilter == "unknown", { kindFilter = "unknown" }, count = unknown)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        AdaptiveChoices { item ->
                            LogbookOptionChip(
                                label = "Sort",
                                options = display.sorts,
                                selected = sortOrder,
                                optionLabel = { it.label },
                                onSelected = { onDisplay(display.withSort(it)) },
                                modifier = item
                            )
                            LogbookOptionChip(
                                label = "Range",
                                options = LogbookDateRange.entries,
                                selected = dateRange,
                                optionLabel = { it.label },
                                onSelected = { dateRange = it },
                                modifier = item
                            )
                        }

                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val keys = filteredEntries.map { it.vehicleKey }
                        val vehicles = keys.filter(String::isNotBlank).distinct().size
                        val entryLabel = if (filteredEntries.size == 1) "1 entry" else "${filteredEntries.size} entries"
                        val unnumbered = keys.count(String::isBlank)
                        val counts = listOfNotNull(entryLabel,
                            if (vehicles == 1) "1 vehicle" else if (vehicles > 1) "$vehicles vehicles" else null,
                            if (unnumbered > 0) "$unnumbered without a number" else null)
                        Text(counts.joinToString(" · "), color = Tokens.TextSoft,
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        if (unknownIds.isNotEmpty()) {
                            var choosingKind by remember(unknownIds) { mutableStateOf(false) }
                            Box {
                                TextButton(onClick = { choosingKind = true }) { Text("Classify entries") }
                                DropdownMenu(expanded = choosingKind, onDismissRequest = { choosingKind = false }) {
                                    listOf("ride", "sighting").forEach { kind ->
                                        DropdownMenuItem(
                                            text = { Text("Mark as ${kind}s (${unknownIds.size})") },
                                            onClick = { choosingKind = false; classifyAs = kind }
                                        )
                                    }
                                }
                            }
                        }
                        if (journalFilterState.activeFilterCount > 0 || dateRange != LogbookDateRange.ALL || kindFilter.isNotEmpty()) {
                            Eyebrow(
                                "Clear ×",
                                color = Tokens.PrimaryLight,
                                modifier = Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { journalFilterState = BusFilterState(); dateRange = LogbookDateRange.ALL; kindFilter = "" }
                            )
                        }
                    }

                    if (entries.isEmpty()) {
                        EmptyState(
                            icon = TelemetryIcons.Bus,
                            title = "No entries in ${selectedJournal?.name ?: "this collection"}",
                            subtitle = "Switch between individual entries and vehicle history.",
                            action = "Log first entry",
                            onAction = { onRequestAddEntry(selectedJournal?.id) }
                        )
                    } else if (filteredEntries.isEmpty()) {
                        EmptyState(
                            icon = TelemetryIcons.Filter,
                            title = "Nothing matches",
                            subtitle = "Try a broader search or clear the line, model, size or date filters.",
                            action = "Clear filters",
                            onAction = { journalFilterState = BusFilterState(); dateRange = LogbookDateRange.ALL; kindFilter = "" }
                        )
                    }
                }
            }
            if (display.byVehicle) {
                items(groupedEntries, key = { "group:" + it.vehicleKey }) { group ->
                    val latest = group.entries.first()
                    Panel(onClick = {
                        if (latest.vehicleKey.isBlank() && selectedJournal != null) {
                            edit = EntryEditTarget(selectedJournal.id, latest)
                        } else selectedGarage = group.vehicleKey
                    }) {
                        JournalCardContent(latest, group.entries.size)
                    }
                }
            } else {
                items(display.chronological(filteredEntries), key = { "entry:" + it.id }) { entry ->
                    Panel(onClick = { if (selectedJournal != null) edit = EntryEditTarget(selectedJournal.id, entry) }) {
                        JournalCardContent(entry, directEdit = true)
                    }
                }
            }
        }
    }

    val selectedGarageEntries = groupedEntries.firstOrNull { it.vehicleKey == selectedGarage }?.entries.orEmpty()
    if (selectedGarageEntries.isNotEmpty()) {
        EntryDetailsSheet(
            modifier = modifier,
            entries = selectedGarageEntries,
            onBack = {
                selectedGarage = null
            },
            onEdit = { entry ->
                if (selectedJournal != null) edit = EntryEditTarget(selectedJournal.id, entry)
            }
        )
    }

    if (reassign && selectedJournal != null) {
        ReassignDialog(candidates, { reassign = false }) { ids, mode ->
            val moved = selectedJournal.reassignToBelgrade(ids, mode)
            if (onSave(journals.map { if (it.id == moved.id) moved else it })) reassign = false
        }
    }
    if (export && selectedJournal != null) {
        AlertDialog(onDismissRequest = { export = false }, title = { Text("Export collection?") },
            text = { Text("This includes all ${selectedJournal.entries.size} entries, even those hidden by city or filters.") },
            confirmButton = { TextButton(onClick = {
                export = false
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    repo.exportJournalAsJson(selectedJournal)
                } else {
                    exportSource = selectedJournal
                    chooseExport.launch("journal_${System.currentTimeMillis()}.json")
                }
            }) { Text("Export") } },
            dismissButton = { TextButton(onClick = { export = false }) { Text("Cancel") } })
    }

    if (showCreateDialog) {
        var newScope by remember(filter) { mutableStateOf("") }
        val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let {
                try {
                    val jsonContent = context.contentResolver.openInputStream(it)?.bufferedReader()?.use { reader -> reader.readText() }
                    if (jsonContent != null) {
                        val imported = repo.importJournalFromJson(jsonContent)
                        if (imported != null) {
                            val updated = journals + imported
                            if (!onSave(updated)) return@rememberLauncherForActivityResult
                            selectedId = imported.id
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
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newJournalName,
                        onValueChange = { newJournalName = it },
                        label = { Text("Collection name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = telemetryFieldColors()
                    )
                    CollectionScope(newScope, filter.requiredCity) { newScope = it }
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
                            val newJournal = Journal(name = trimmed, networkId = newScope)
                            val updated = journals + newJournal
                            if (!onSave(updated)) return@TextButton
                            selectedId = newJournal.id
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

    val classification = classifyAs
    if (classification != null && selectedJournal != null) {
        AlertDialog(
            onDismissRequest = { classifyAs = null },
            title = { Text("Mark as " + classification + "s?") },
            text = { Text("This changes " + countLabel(unknownIds.size, "unclassified entry", "unclassified entries") + " matching your current filters in “" + selectedJournal.name + "”. Other entries stay unchanged.") },
            confirmButton = {
                TextButton(onClick = {
                    val classified = TravelInsights.classifyUnknown(selectedJournal, unknownIds, classification)
                    if (onSave(journals.map { if (it.id == selectedJournal.id) classified else it })) {
                        classifyAs = null
                        kindFilter = classification
                    }
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { classifyAs = null }) { Text("Cancel") } }
        )
    }
    if (showDeleteDialog && selectedJournal != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete collection") },
            text = { Text("This removes all ${selectedJournal.entries.size} entries, including any hidden by city or filters.") },
            confirmButton = {
                TextButton(onClick = {
                    val updated = journals.filterNot { it.id == selectedJournal.id }
                    if (!onSave(updated)) return@TextButton
                    selectedId = updated.firstOrNull()?.id
                    if (defaultJournalId == selectedJournal.id) {
                        selectedId?.let(repo::setDefaultJournalId)
                        onDataChanged()
                    }
                    showDeleteDialog = false
                }) {
                    Text("Delete", color = Tokens.Danger)
                }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } }
        )
    }

    val mergeSource = selectedJournal
    if (showMergeDialog && mergeSource != null) {
        MergeJournalDialog(
            source = mergeSource,
            targets = journals.filter { it.id != mergeSource.id && visible.any { shown -> shown.id == it.id } },
            onDismiss = { showMergeDialog = false },
            onMerge = { target ->
                val updated = JournalMerge.mergeJournals(journals, sourceId = mergeSource.id, targetId = target.id)
                if (!onSave(updated)) return@MergeJournalDialog
                if (defaultJournalId == mergeSource.id) {
                    repo.setDefaultJournalId(target.id)
                    onDataChanged()
                }
                selectedId = target.id
                showMergeDialog = false
                Toast.makeText(context, "Merged into ${target.name}", Toast.LENGTH_SHORT).show()
            }
        )
    }

    edit?.let { target ->
        EditEntryDialog(target, journals, onSave, onDismiss = { edit = null }) { replacement ->
            if (selectedGarage != null) {
                selectedGarage = when {
                    replacement != null -> replacement.vehicleKey.takeIf(String::isNotBlank)
                    else -> target.original.vehicleKey.takeIf { garage ->
                        entries.any { it.id != target.original.id && it.vehicleKey == garage }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        BusFilterBottomSheet(
            filterState = journalFilterState,
            onFilterChange = { journalFilterState = it },
            onDismiss = { showFilterSheet = false },
            availableLines = visible.flatMap { it.entries }.mapNotNull { entry ->
                entry.lineKey.takeIf { it.isNotBlank() }?.let { line -> line to entry.lineTitle }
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
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Move all ${source.entries.size} entries from \"${source.name}\" into another collection, then remove \"${source.name}\". Includes hidden entries. Different city restrictions make the merged collection mixed. Duplicate entries are skipped.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                CollectionChoice(targets, target?.id) { id -> target = targets.firstOrNull { it.id == id } }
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
                .clickable(role = Role.Button) { expanded = true }
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Eyebrow(label, color = Tokens.TextMuted)
                Text(optionLabel(selected), color = Tokens.Text, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = Tokens.TextMuted)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    modifier = Modifier.semantics { this.selected = option == selected },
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
internal fun JournalCardContent(entry: JournalEntry, total: Int = 1, directEdit: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (directEdit || entry.vehicleKey.isBlank()) entry.logHeading else "#" + entry.numberLabel, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            color = Tokens.Text, fontWeight = FontWeight.Bold)
        when {
            directEdit || entry.vehicleKey.isBlank() -> Icon(Icons.Filled.Edit, contentDescription = "Edit entry",
                tint = Tokens.TextMuted, modifier = Modifier.size(18.dp))
            total > 1 -> Text("$total entries", color = Tokens.Eyebrow, style = MaterialTheme.typography.labelMedium)
            else -> Icon(Icons.Filled.ArrowDropDown, contentDescription = "View history", tint = Tokens.TextMuted)
        }
    }
    Text((if (total > 1) "Latest · " else "") + entry.logWhen, color = Tokens.Eyebrow,
        style = MaterialTheme.typography.bodySmall)
    val context = listOf(entry.logContext, entry.logModel).filter(String::isNotBlank).joinToString(" · ")
    Text(context, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
    val route = if (!directEdit && entry.vehicleKey.isNotBlank()) entry.logRoute else routeSubtitle(entry.lineNumber, entry.lineTitle)
    if (route.isNotBlank()) Text(route, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
    if (total == 1) {
        entry.stationSummary?.let {
            Text(if (entry.entryKind == "sighting") it.replaceFirst("Boarded at ", "Seen at ") else it,
                color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun EntryDetailsSheet(
    modifier: Modifier,
    entries: List<JournalEntry>,
    onBack: () -> Unit,
    onEdit: (JournalEntry) -> Unit
) {
    BackHandler(onBack = onBack)
    val sorted = entries.sortedByDescending { it.sightingSortKey }
    val latest = sorted.first()
    val lineCounts = entries.mapNotNull { it.lineNumber.takeIf(String::isNotBlank) }
        .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(Tokens.Bg),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 16.dp)
    ) {
        item {
            Column {
                ScreenHeader(title = latest.numberLabel) {
                    IconSquare(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", onClick = onBack)
                }
                Spacer(modifier = Modifier.height(14.dp))

                Text(latest.networkLabel, color = Tokens.Eyebrow)
                if (latest.logModel.isNotBlank()) Text(latest.logModel, color = Tokens.TextSoft)
                if (sorted.size > 1) {
                    val dates = listOf(sorted.last().dateOfSighting, latest.dateOfSighting).distinct().joinToString(" → ")
                    Text("${sorted.size} entries · $dates",
                        color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
                    if (lineCounts.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        PillRow { lineCounts.forEach { (line, count) -> Tag("$line · $count") } }
                    }
                }
                SectionLabel("Entry history")
            }
        }
        items(sorted, key = { it.id }) { entry ->
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Edit entry") { onEdit(entry) }
                .heightIn(min = 48.dp).padding(vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.logWhen, Modifier.weight(1f), color = Tokens.Eyebrow, style = MaterialTheme.typography.bodyMedium)
                    Icon(Icons.Filled.Edit, contentDescription = null, tint = Tokens.TextMuted, modifier = Modifier.size(18.dp))
                }
                if (entry.logRoute.isNotBlank()) Text(entry.logRoute, color = Tokens.Text, style = MaterialTheme.typography.bodyMedium)
                if (entry.logModel.isNotBlank() && entry.logModel != latest.logModel) {
                    Text(entry.logModel, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                }
                if (entry.serviceNumber.isNotBlank()) Text("Service " + entry.serviceNumber, color = Tokens.TextMuted)
                entry.stationSummary?.let {
                    Text(if (entry.entryKind == "sighting") it.replaceFirst("Boarded at ", "Seen at ") else it,
                        color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (entry != sorted.last()) Hairline()
        }
    }
}
