package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.LineOption
import com.losmi.findmybus.util.sanitizeGarageNumber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AddEntryDialog(
    onDismiss: () -> Unit,
    onConfirm: (JournalEntry) -> Unit,
    prefillGarageNumber: String = "",
    prefillLineNumber: String = "",
    prefillLineTitle: String = ""
) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }

    var garageNumber by remember { mutableStateOf(prefillGarageNumber) }
    var lineNumber by remember { mutableStateOf(prefillLineNumber) }
    var lineTitle by remember { mutableStateOf(prefillLineTitle) }
    var busModel by remember { mutableStateOf("") }
    var busSize by remember { mutableStateOf("") }
    val currentDate = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }
    var dateOfSighting by remember { mutableStateOf(currentDate) }

    val busSizeExpanded = remember { mutableStateOf(false) }
    val busSizeOptions = listOf("Single", "Double")
    var hasAutoFilled by remember { mutableStateOf(false) }

    val lineOptions = remember { repo.loadLineOptions() }
    val busModelOptions = remember { repo.loadBusModels() }

    var showSaveLinePrompt by remember { mutableStateOf(false) }
    var showSaveBusModelPrompt by remember { mutableStateOf(false) }
    var pendingLineOption by remember { mutableStateOf<LineOption?>(null) }
    var pendingBusModel by remember { mutableStateOf<String?>(null) }
    var pendingEntry by remember { mutableStateOf<JournalEntry?>(null) }

    fun findExistingEntry(garageNo: String): JournalEntry? {
        if (garageNo.isBlank()) return null
        return repo.loadJournals().flatMap { it.entries }.firstOrNull { it.garageNumber.equals(garageNo, ignoreCase = true) }
    }

    fun performAutofill() {
        if (!hasAutoFilled && garageNumber.isNotBlank()) {
            val existing = findExistingEntry(garageNumber)
            if (existing != null) {
                if (busModel.isBlank()) busModel = existing.busModel
                if (busSize.isBlank()) busSize = existing.busSize
                hasAutoFilled = true
            }
        }
    }

    LaunchedEffect(Unit) {
        if (prefillGarageNumber.isNotBlank()) performAutofill()
    }

    fun handleConfirm() {
        if (garageNumber.isBlank()) return
        performAutofill()
        val newEntry = JournalEntry(
            garageNumber = garageNumber, lineNumber = lineNumber, lineTitle = lineTitle,
            busModel = busModel, busSize = busSize, dateOfSighting = dateOfSighting
        )
        val lineExists = lineOptions.any { it.number == lineNumber && it.title == lineTitle }
        val isCustomLine = lineNumber.isNotBlank() && lineTitle.isNotBlank() && !lineExists
        val modelExists = busModelOptions.contains(busModel)
        val isCustomModel = busModel.isNotBlank() && !modelExists

        when {
            isCustomLine -> { pendingLineOption = LineOption(lineNumber, lineTitle); pendingEntry = newEntry; showSaveLinePrompt = true }
            isCustomModel -> { pendingBusModel = busModel; pendingEntry = newEntry; showSaveBusModelPrompt = true }
            else -> onConfirm(newEntry)
        }
    }

    fun proceedAfterLinePrompt() {
        val entry = pendingEntry ?: return
        val modelExists = busModelOptions.contains(entry.busModel)
        val isCustomModel = entry.busModel.isNotBlank() && !modelExists
        if (isCustomModel) {
            pendingBusModel = entry.busModel
            showSaveBusModelPrompt = true
        } else {
            onConfirm(entry)
            pendingEntry = null
        }
        pendingLineOption = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Journal Entry") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = garageNumber,
                    onValueChange = { garageNumber = sanitizeGarageNumber(it); hasAutoFilled = false },
                    label = { Text("Garage Number *") },
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) performAutofill() },
                    singleLine = true
                )
                DropdownFieldWithCustom(value = lineNumber, onValueChange = { lineNumber = it }, label = "Line Number (optional)", options = lineOptions.map { "${it.number} - ${it.title}" },
                    onOptionSelected = { idx -> lineNumber = lineOptions[idx].number; lineTitle = lineOptions[idx].title })
                DropdownFieldWithCustom(value = lineTitle, onValueChange = { lineTitle = it }, label = "Line Title", options = lineOptions.map { "${it.number} - ${it.title}" },
                    onOptionSelected = { idx -> lineNumber = lineOptions[idx].number; lineTitle = lineOptions[idx].title })
                DropdownFieldWithCustom(value = busModel, onValueChange = { busModel = it }, label = "Bus Model", options = busModelOptions,
                    onOptionSelected = { idx -> busModel = busModelOptions[idx] })
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = busSize, onValueChange = { }, label = { Text("Bus Size") },
                        modifier = Modifier.fillMaxWidth().clickable { busSizeExpanded.value = true }, readOnly = true,
                        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, modifier = Modifier.clickable { busSizeExpanded.value = true }) })
                    DropdownMenu(expanded = busSizeExpanded.value, onDismissRequest = { busSizeExpanded.value = false }) {
                        busSizeOptions.forEach { opt ->
                            DropdownMenuItem(text = { Text(opt) }, onClick = { busSize = opt; busSizeExpanded.value = false })
                        }
                    }
                }
                OutlinedTextField(value = dateOfSighting, onValueChange = { dateOfSighting = it }, label = { Text("Date of Sighting") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("yyyy-MM-dd") })
            }
        },
        confirmButton = { TextButton(onClick = { handleConfirm() }, enabled = garageNumber.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showSaveLinePrompt && pendingLineOption != null && pendingEntry != null) {
        AlertDialog(
            onDismissRequest = { showSaveLinePrompt = false; proceedAfterLinePrompt() },
            title = { Text("Save Line Option?") },
            text = { Text("Do you want to save '${pendingLineOption!!.number} - ${pendingLineOption!!.title}' to the line options list for future use?") },
            confirmButton = {
                TextButton(onClick = {
                    val updated = lineOptions.toMutableList().apply { add(pendingLineOption!!) }
                    repo.saveLineOptions(updated)
                    showSaveLinePrompt = false; proceedAfterLinePrompt()
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSaveLinePrompt = false; proceedAfterLinePrompt() }) { Text("Don't Save") } }
        )
    }

    if (showSaveBusModelPrompt && pendingBusModel != null && pendingEntry != null) {
        AlertDialog(
            onDismissRequest = { showSaveBusModelPrompt = false; onConfirm(pendingEntry!!); pendingEntry = null; pendingBusModel = null },
            title = { Text("Save Bus Model?") },
            text = { Text("Do you want to save '$pendingBusModel' to the bus models list for future use?") },
            confirmButton = {
                TextButton(onClick = {
                    val updated = busModelOptions.toMutableList().apply { add(pendingBusModel!!) }
                    repo.saveBusModels(updated)
                    showSaveBusModelPrompt = false; onConfirm(pendingEntry!!); pendingEntry = null; pendingBusModel = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveBusModelPrompt = false; onConfirm(pendingEntry!!); pendingEntry = null; pendingBusModel = null }) { Text("Don't Save") }
            }
        )
    }
}

@Composable
fun EditEntryDialog(
    entry: JournalEntry,
    onDismiss: () -> Unit,
    onConfirm: (JournalEntry) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }

    var garageNumber by remember { mutableStateOf(entry.garageNumber) }
    var lineNumber by remember { mutableStateOf(entry.lineNumber) }
    var lineTitle by remember { mutableStateOf(entry.lineTitle) }
    var busModel by remember { mutableStateOf(entry.busModel) }
    var busSize by remember { mutableStateOf(entry.busSize) }
    var dateOfSighting by remember { mutableStateOf(entry.dateOfSighting) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val busSizeExpanded = remember { mutableStateOf(false) }
    val busSizeOptions = listOf("Single", "Double")
    val lineOptions = remember { repo.loadLineOptions() }
    val busModelOptions = remember { repo.loadBusModels() }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Entry") },
            text = { Text("Are you sure you want to delete this entry?") },
            confirmButton = { TextButton(onClick = { showDeleteConfirm = false; onDelete() }) { Text("Delete", color = Color(0xFFE74C3C)) } },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Journal Entry") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = garageNumber, onValueChange = { garageNumber = sanitizeGarageNumber(it) }, label = { Text("Garage Number *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                DropdownFieldWithCustom(value = lineNumber, onValueChange = { lineNumber = it }, label = "Line Number (optional)", options = lineOptions.map { "${it.number} - ${it.title}" },
                    onOptionSelected = { idx -> lineNumber = lineOptions[idx].number; lineTitle = lineOptions[idx].title })
                DropdownFieldWithCustom(value = lineTitle, onValueChange = { lineTitle = it }, label = "Line Title", options = lineOptions.map { "${it.number} - ${it.title}" },
                    onOptionSelected = { idx -> lineNumber = lineOptions[idx].number; lineTitle = lineOptions[idx].title })
                DropdownFieldWithCustom(value = busModel, onValueChange = { busModel = it }, label = "Bus Model", options = busModelOptions,
                    onOptionSelected = { idx -> busModel = busModelOptions[idx] })
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = busSize, onValueChange = { }, label = { Text("Bus Size") },
                        modifier = Modifier.fillMaxWidth().clickable { busSizeExpanded.value = true }, readOnly = true,
                        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, modifier = Modifier.clickable { busSizeExpanded.value = true }) })
                    DropdownMenu(expanded = busSizeExpanded.value, onDismissRequest = { busSizeExpanded.value = false }) {
                        busSizeOptions.forEach { opt ->
                            DropdownMenuItem(text = { Text(opt) }, onClick = { busSize = opt; busSizeExpanded.value = false })
                        }
                    }
                }
                OutlinedTextField(value = dateOfSighting, onValueChange = { dateOfSighting = it }, label = { Text("Date of Sighting") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("yyyy-MM-dd") })
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = { showDeleteConfirm = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE74C3C)), modifier = Modifier.fillMaxWidth()) {
                    Text("Delete Entry", color = Color.White)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (garageNumber.isNotBlank()) onConfirm(entry.copy(garageNumber = garageNumber, lineNumber = lineNumber, lineTitle = lineTitle, busModel = busModel, busSize = busSize, dateOfSighting = dateOfSighting))
            }, enabled = garageNumber.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}


@Composable
private fun DropdownFieldWithCustom(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    options: List<String>,
    onOptionSelected: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var customMode by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        if (customMode) {
            OutlinedTextField(
                value = value, onValueChange = onValueChange, label = { Text(label) },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, modifier = Modifier.clickable { customMode = false; expanded = true }) }
            )
        } else {
            OutlinedTextField(
                value = value, onValueChange = { }, label = { Text(label) },
                modifier = Modifier.fillMaxWidth().clickable { expanded = true }, readOnly = true,
                trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, modifier = Modifier.clickable { expanded = true }) }
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Custom...") }, onClick = { customMode = true; expanded = false })
            options.forEachIndexed { index, option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onOptionSelected(index); expanded = false; customMode = false })
            }
        }
    }
}

