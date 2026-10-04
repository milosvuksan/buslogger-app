package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.ui.components.Eyebrow
import com.losmi.findmybus.ui.components.telemetryFieldColors
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.util.sanitizeGarageNumber
import com.losmi.findmybus.platform.currentDateIsoString

private val DialogPanel = Tokens.Surface
private val DialogAccent = Tokens.Primary
private val DialogTextDim = Tokens.TextMuted
private val DialogDanger = Tokens.Danger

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
    val currentDate = remember { currentDateIsoString() }
    var dateOfSighting by remember { mutableStateOf(currentDate) }

    val busSizeExpanded = remember { mutableStateOf(false) }
    val busSizeOptions = listOf("Single", "Double")
    var hasAutoFilled by remember { mutableStateOf(false) }

    val lineOptions = remember { repo.loadLineOptions() }
    val busModelOptions = remember { repo.loadBusModels() }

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
            garageNumber = garageNumber,
            lineNumber = lineNumber,
            lineTitle = lineTitle,
            busModel = busModel,
            busSize = busSize,
            dateOfSighting = dateOfSighting
        )
        onConfirm(newEntry)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogPanel,
        shape = RoundedCornerShape(16.dp),
        title = {
            DialogTitle(
                title = "Log ride",
                subtitle = "Garage number is all you need — model and size autofill from earlier rides."
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogTextField(
                    value = garageNumber,
                    onValueChange = { garageNumber = sanitizeGarageNumber(it); hasAutoFilled = false },
                    label = "Garage number *",
                    modifier = Modifier.onFocusChanged { if (!it.isFocused) performAutofill() }
                )
                DropdownFieldWithCustom(
                    value = lineNumber,
                    onValueChange = { lineNumber = it },
                    label = "Line",
                    options = lineOptions.map { "${it.number} - ${it.title}" },
                    onOptionSelected = { idx -> lineNumber = lineOptions[idx].number; lineTitle = lineOptions[idx].title }
                )
                DropdownFieldWithCustom(
                    value = lineTitle,
                    onValueChange = { lineTitle = it },
                    label = "Line name",
                    options = lineOptions.map { "${it.number} - ${it.title}" },
                    onOptionSelected = { idx -> lineNumber = lineOptions[idx].number; lineTitle = lineOptions[idx].title }
                )
                DropdownFieldWithCustom(
                    value = busModel,
                    onValueChange = { busModel = it },
                    label = "Model",
                    options = busModelOptions,
                    onOptionSelected = { idx -> busModel = busModelOptions[idx] }
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    DialogReadOnlyField(
                        value = busSize,
                        label = "Size",
                        onClick = { busSizeExpanded.value = true }
                    )
                    DropdownMenu(expanded = busSizeExpanded.value, onDismissRequest = { busSizeExpanded.value = false }) {
                        busSizeOptions.forEach { opt ->
                            DropdownMenuItem(text = { Text(opt) }, onClick = { busSize = opt; busSizeExpanded.value = false })
                        }
                    }
                }
                DialogTextField(
                    value = dateOfSighting,
                    onValueChange = { dateOfSighting = it },
                    label = "Date",
                    placeholder = "yyyy-MM-dd"
                )
            }
        },
        confirmButton = {
            DialogActionRow(
                confirmLabel = "Log ride",
                dismissLabel = "Cancel",
                confirmEnabled = garageNumber.isNotBlank(),
                onConfirm = { handleConfirm() },
                onDismiss = onDismiss
            )
        },
        dismissButton = {}
    )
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
            containerColor = DialogPanel,
            shape = RoundedCornerShape(16.dp),
            title = { DialogTitle("Delete ride", "Remove this ride from your log.") },
            text = { Text("This action cannot be undone.", color = DialogTextDim) },
            confirmButton = {
                DialogActionRow(
                    confirmLabel = "Delete",
                    dismissLabel = "Cancel",
                    confirmEnabled = true,
                    confirmColor = DialogDanger,
                    onConfirm = { showDeleteConfirm = false; onDelete() },
                    onDismiss = { showDeleteConfirm = false }
                )
            },
            dismissButton = {}
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogPanel,
        shape = RoundedCornerShape(16.dp),
        title = {
            DialogTitle(
                title = "Edit ride",
                subtitle = "Fix the bus details or the date of this ride."
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogTextField(value = garageNumber, onValueChange = { garageNumber = sanitizeGarageNumber(it) }, label = "Garage number *")
                DropdownFieldWithCustom(
                    value = lineNumber,
                    onValueChange = { lineNumber = it },
                    label = "Line",
                    options = lineOptions.map { "${it.number} - ${it.title}" },
                    onOptionSelected = { idx -> lineNumber = lineOptions[idx].number; lineTitle = lineOptions[idx].title }
                )
                DropdownFieldWithCustom(
                    value = lineTitle,
                    onValueChange = { lineTitle = it },
                    label = "Line name",
                    options = lineOptions.map { "${it.number} - ${it.title}" },
                    onOptionSelected = { idx -> lineNumber = lineOptions[idx].number; lineTitle = lineOptions[idx].title }
                )
                DropdownFieldWithCustom(
                    value = busModel,
                    onValueChange = { busModel = it },
                    label = "Model",
                    options = busModelOptions,
                    onOptionSelected = { idx -> busModel = busModelOptions[idx] }
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    DialogReadOnlyField(value = busSize, label = "Size", onClick = { busSizeExpanded.value = true })
                    DropdownMenu(expanded = busSizeExpanded.value, onDismissRequest = { busSizeExpanded.value = false }) {
                        busSizeOptions.forEach { opt ->
                            DropdownMenuItem(text = { Text(opt) }, onClick = { busSize = opt; busSizeExpanded.value = false })
                        }
                    }
                }
                DialogTextField(
                    value = dateOfSighting,
                    onValueChange = { dateOfSighting = it },
                    label = "Date",
                    placeholder = "yyyy-MM-dd"
                )
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Delete ride", color = DialogDanger)
                }
            }
        },
        confirmButton = {
            DialogActionRow(
                confirmLabel = "Save",
                dismissLabel = "Cancel",
                confirmEnabled = garageNumber.isNotBlank(),
                onConfirm = {
                    if (garageNumber.isNotBlank()) {
                        onConfirm(
                            entry.copy(
                                garageNumber = garageNumber,
                                lineNumber = lineNumber,
                                lineTitle = lineTitle,
                                busModel = busModel,
                                busSize = busSize,
                                dateOfSighting = dateOfSighting
                            )
                        )
                    }
                },
                onDismiss = onDismiss
            )
        },
        dismissButton = {}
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
            DialogTextField(
                value = value,
                onValueChange = onValueChange,
                label = label,
                trailingClick = { customMode = false; expanded = true }
            )
        } else {
            DialogReadOnlyField(
                value = value,
                label = label,
                onClick = { expanded = true }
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

@Composable
private fun DialogTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Eyebrow("Ride")
        Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall)
        Text(subtitle, color = DialogTextDim, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DialogActionRow(
    confirmLabel: String,
    dismissLabel: String,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmColor: Color = DialogAccent
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
            Text(dismissLabel, color = DialogTextDim)
        }
        Button(
            onClick = onConfirm,
            enabled = confirmEnabled,
            colors = ButtonDefaults.buttonColors(containerColor = confirmColor, disabledContainerColor = confirmColor.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(confirmLabel, color = Color.White)
        }
    }
}

@Composable
private fun DialogTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    trailingClick: (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = placeholder?.let { { Text(it) } },
        trailingIcon = trailingClick?.let {
            {
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.clickable { it() }, tint = DialogTextDim)
            }
        },
        colors = dialogTextFieldColors()
    )
}

@Composable
private fun DialogReadOnlyField(
    value: String,
    label: String,
    onClick: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = {},
        label = { Text(label) },
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        readOnly = true,
        singleLine = true,
        trailingIcon = {
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.clickable { onClick() }, tint = DialogTextDim)
        },
        colors = dialogTextFieldColors()
    )
}

@Composable
private fun dialogTextFieldColors() = telemetryFieldColors()
