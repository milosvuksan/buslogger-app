package com.losmi.findmybus.ui.screens

import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import androidx.core.content.edit
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.LineOption

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))

    val journals = remember { mutableStateOf(repo.loadJournals()) }
    val sharedPreferences = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var defaultJournalId by remember { mutableStateOf(sharedPreferences.getString("default_journal_id", null)) }
    var dropdownExpanded by remember { mutableStateOf(false) }

    val selectedJournalName = when {
        defaultJournalId != null -> journals.value.find { it.id == defaultJournalId }?.name ?: "Select Journal"
        journals.value.isNotEmpty() -> journals.value.first().name.also {
            defaultJournalId = journals.value.first().id
            sharedPreferences.edit { putString("default_journal_id", journals.value.first().id) }
        }
        else -> "Select Journal"
    }

    val lineOptions = remember { mutableStateOf(repo.loadLineOptions()) }
    val busModels = remember { mutableStateOf(repo.loadBusModels()) }
    val defaultLineOptions = remember { mutableStateOf(repo.loadDefaultLineOptions()) }
    val defaultBusModels = remember { mutableStateOf(repo.loadDefaultBusModels()) }

    val customLines = lineOptions.value.filter { line ->
        defaultLineOptions.value.none { it.number == line.number && it.title == line.title }
    }
    val customModels = busModels.value.filter { model -> !defaultBusModels.value.contains(model) }

    var newLineNumber by remember { mutableStateOf("") }
    var newLineTitle by remember { mutableStateOf("") }
    var newBusModel by remember { mutableStateOf("") }
    var showAddLineDialog by remember { mutableStateOf(false) }
    var showAddModelDialog by remember { mutableStateOf(false) }

    val uriHandler = LocalUriHandler.current
    val footerHeight = 48.dp

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 48.dp, start = 24.dp, end = 24.dp)
                .padding(bottom = footerHeight)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "Settings", color = Color.White,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold, fontFamily = segoe),
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(32.dp))

            Text("Default Journal", color = Color.White, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontFamily = segoe))
            Spacer(modifier = Modifier.height(8.dp))

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = selectedJournalName, onValueChange = { },
                    modifier = Modifier.fillMaxWidth().clickable { dropdownExpanded = true },
                    readOnly = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                    trailingIcon = {
                        Icon(Icons.Filled.ArrowDropDown, null, tint = Color.White, modifier = Modifier.clickable { dropdownExpanded = true })
                    }
                )
                DropdownMenu(expanded = dropdownExpanded, onDismissRequest = { dropdownExpanded = false }) {
                    journals.value.forEach { journal ->
                        DropdownMenuItem(
                            text = { Text(journal.name) },
                            onClick = {
                                defaultJournalId = journal.id
                                sharedPreferences.edit { putString("default_journal_id", journal.id) }
                                dropdownExpanded = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Custom Lines", color = Color.White, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontFamily = segoe))
                IconButton(onClick = { showAddLineDialog = true }) {
                    Icon(Icons.Filled.Add, "Add Custom Line", tint = Color(0xFF4169E1))
                }
            }

            if (customLines.isEmpty()) {
                Text("No custom lines added", color = Color.Gray, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = segoe))
            } else {
                Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF2C2C2C), RoundedCornerShape(8.dp)).padding(8.dp)) {
                    customLines.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${line.number} - ${line.title}", color = Color.White, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = segoe), modifier = Modifier.weight(1f))
                            Icon(
                                Icons.Filled.Delete, "Delete", tint = Color.Red,
                                modifier = Modifier.size(24.dp).clickable {
                                    val updated = lineOptions.value.filter { it.number != line.number || it.title != line.title }
                                    repo.saveLineOptions(updated)
                                    lineOptions.value = updated
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Custom Bus Models", color = Color.White, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontFamily = segoe))
                IconButton(onClick = { showAddModelDialog = true }) {
                    Icon(Icons.Filled.Add, "Add Custom Bus Model", tint = Color(0xFF4169E1))
                }
            }

            if (customModels.isEmpty()) {
                Text("No custom bus models added", color = Color.Gray, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = segoe))
            } else {
                Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF2C2C2C), RoundedCornerShape(8.dp)).padding(8.dp)) {
                    customModels.forEach { model ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(model, color = Color.White, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = segoe), modifier = Modifier.weight(1f))
                            Icon(
                                Icons.Filled.Delete, "Delete", tint = Color.Red,
                                modifier = Modifier.size(24.dp).clickable {
                                    val updated = busModels.value.filter { it != model }
                                    repo.saveBusModels(updated)
                                    busModels.value = updated
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("TraNSport Integration", color = Color.Gray, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontFamily = segoe))
                    Text("Coming Soon...", color = Color.Gray, style = MaterialTheme.typography.bodySmall.copy(fontFamily = segoe))
                }
                Switch(
                    checked = false, onCheckedChange = null, enabled = false,
                    colors = SwitchDefaults.colors(
                        disabledCheckedThumbColor = Color.Gray, disabledUncheckedThumbColor = Color.Gray,
                        disabledCheckedTrackColor = Color.DarkGray, disabledUncheckedTrackColor = Color.DarkGray
                    )
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Text(
                text = buildAnnotatedString { withStyle(style = SpanStyle(fontWeight = FontWeight.ExtraBold)) { append("Lošmi")}
                    append(" Projects")
                },
                color = Color.White,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(Color(0xFF4169E1))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0F0F1A))
                    .padding(vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "v2.0.1",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = segoe)
                    )
                    Text(
                        text = "  ·  ",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = segoe)
                    )
                    Text(
                        text = "GitHub",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = segoe,
                            textDecoration = TextDecoration.Underline
                        ),
                        modifier = Modifier.clickable {
                            uriHandler.openUri("https://github.com/milosvuksan/FindMyBusApp")
                        }
                    )
                }
            }
        }
    }

    if (showAddLineDialog) {
        AlertDialog(
            onDismissRequest = { showAddLineDialog = false; newLineNumber = ""; newLineTitle = "" },
            title = { Text("Add Custom Line") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newLineNumber,
                        onValueChange = { newLineNumber = it },
                        label = { Text("Line Number") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newLineTitle,
                        onValueChange = { newLineTitle = it },
                        label = { Text("Line Title") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val num = newLineNumber.trim()
                    val title = newLineTitle.trim()
                    if (num.isBlank() || title.isBlank()) {
                        Toast.makeText(context, "Both number and title are required", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (lineOptions.value.any { it.number.equals(num, ignoreCase = true) && it.title.equals(title, ignoreCase = true) }) {
                        Toast.makeText(context, "This line already exists", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    val updated = lineOptions.value + LineOption(num, title)
                    repo.saveLineOptions(updated)
                    lineOptions.value = updated
                    newLineNumber = ""
                    newLineTitle = ""
                    showAddLineDialog = false
                    Toast.makeText(context, "Line added", Toast.LENGTH_SHORT).show()
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddLineDialog = false; newLineNumber = ""; newLineTitle = "" }) { Text("Cancel") }
            }
        )
    }

    if (showAddModelDialog) {
        AlertDialog(
            onDismissRequest = { showAddModelDialog = false; newBusModel = "" },
            title = { Text("Add Custom Bus Model") },
            text = {
                OutlinedTextField(
                    value = newBusModel,
                    onValueChange = { newBusModel = it },
                    label = { Text("Model Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val model = newBusModel.trim()
                    if (model.isBlank()) {
                        Toast.makeText(context, "Model name is required", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (busModels.value.any { it.equals(model, ignoreCase = true) }) {
                        Toast.makeText(context, "This bus model already exists", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    val updated = busModels.value + model
                    repo.saveBusModels(updated)
                    busModels.value = updated
                    newBusModel = ""
                    showAddModelDialog = false
                    Toast.makeText(context, "Bus model added", Toast.LENGTH_SHORT).show()
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddModelDialog = false; newBusModel = "" }) { Text("Cancel") }
            }
        )
    }
}
