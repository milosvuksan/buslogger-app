package com.losmi.findmybus.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.losmi.findmybus.BuildConfig
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.LineOption
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.components.Pill
import com.losmi.findmybus.ui.components.PillRow
import com.losmi.findmybus.ui.components.ScreenHeader
import com.losmi.findmybus.ui.components.SectionLabel
import com.losmi.findmybus.ui.components.Tag
import com.losmi.findmybus.ui.components.telemetryFieldColors
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }

    val journals = remember { mutableStateOf(repo.loadJournals()) }
    val sharedPreferences = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var defaultJournalId by remember { mutableStateOf(sharedPreferences.getString("default_journal_id", null)) }

    if (defaultJournalId == null && journals.value.isNotEmpty()) {
        defaultJournalId = journals.value.first().id
        repo.setDefaultJournalId(journals.value.first().id)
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        ScreenHeader(title = "Settings")
        Spacer(modifier = Modifier.height(10.dp))

        SectionLabel("Cloud sync")
        CloudSyncSettings(
            selectedJournalId = defaultJournalId,
            onDataChanged = {
                journals.value = repo.loadJournals()
                defaultJournalId = repo.getDefaultJournalId()
            }
        )

        if (journals.value.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            SectionLabel("Default collection")
            Text(
                "New rides go here unless you pick another collection.",
                color = Tokens.TextMuted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 10.dp)
            )
            PillRow {
                journals.value.forEach { journal ->
                    Pill(
                        journal.name,
                        selected = journal.id == defaultJournalId,
                        onClick = {
                            defaultJournalId = journal.id
                            repo.setDefaultJournalId(journal.id)
                        },
                        count = journal.entries.size
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        SectionLabel("Custom lines", action = "Add", onAction = { showAddLineDialog = true })
        Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            if (customLines.isEmpty()) {
                EmptyRow("No custom lines — add one if a route is missing from the list.")
            } else {
                customLines.forEachIndexed { index, line ->
                    PresetRow(
                        leading = { Tag(line.number) },
                        label = line.title,
                        showDivider = index < customLines.lastIndex,
                        onDelete = {
                            val updated = lineOptions.value.filter { it.number != line.number || it.title != line.title }
                            repo.saveLineOptions(updated)
                            lineOptions.value = updated
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        SectionLabel("Custom models", action = "Add", onAction = { showAddModelDialog = true })
        Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            if (customModels.isEmpty()) {
                EmptyRow("No custom models — add one if a bus type is missing.")
            } else {
                customModels.forEachIndexed { index, model ->
                    PresetRow(
                        leading = null,
                        label = model,
                        showDivider = index < customModels.lastIndex,
                        onDelete = {
                            val updated = busModels.value.filter { it != model }
                            repo.saveBusModels(updated)
                            busModels.value = updated
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(36.dp))
        Hairline()
        Spacer(modifier = Modifier.height(32.dp))
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            ProjectMark(onClick = { uriHandler.openUri("https://losmi.rs") })
            Spacer(modifier = Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("v${BuildConfig.VERSION_NAME}", color = Tokens.TextMuted, style = monoStyle(12, FontWeight.Normal))
                Text("  ·  ", color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = "GitHub",
                    color = Tokens.PrimaryLight,
                    style = MaterialTheme.typography.bodySmall.copy(textDecoration = TextDecoration.Underline),
                    modifier = Modifier.clickable { uriHandler.openUri("https://github.com/milosvuksan/FindMyBusApp") }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("© 2026 Miloš Vuksan", color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
        }
    }

    if (showAddLineDialog) {
        AlertDialog(
            onDismissRequest = { showAddLineDialog = false; newLineNumber = ""; newLineTitle = "" },
            title = { Text("Add line") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newLineNumber,
                        onValueChange = { newLineNumber = it },
                        label = { Text("Line number") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = telemetryFieldColors()
                    )
                    OutlinedTextField(
                        value = newLineTitle,
                        onValueChange = { newLineTitle = it },
                        label = { Text("Line name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = telemetryFieldColors()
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
            title = { Text("Add model") },
            text = {
                OutlinedTextField(
                    value = newBusModel,
                    onValueChange = { newBusModel = it },
                    label = { Text("Model name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = telemetryFieldColors()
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

@Composable
private fun PresetRow(leading: (@Composable () -> Unit)?, label: String, showDivider: Boolean, onDelete: () -> Unit) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) {
                leading()
                Spacer(modifier = Modifier.width(10.dp))
            }
            Text(label, color = Tokens.Text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete $label", tint = Tokens.TextMuted, modifier = Modifier.size(18.dp))
            }
        }
        if (showDivider) Hairline()
    }
}

@Composable
private fun EmptyRow(text: String) {
    Text(text, color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp))
}

/** The "a Lošmi Project" mark from the losmi.rs presentations footer. */
@Composable
private fun ProjectMark(onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .clickable(onClick = onClick)
    ) {
        Text("a", color = Tokens.TextMuted, style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Lošmi") }
                withStyle(SpanStyle(fontWeight = FontWeight.Normal)) { append(" Project") }
            },
            color = Color.White,
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.5.dp)
                .background(Brush.horizontalGradient(listOf(Tokens.Primary, Color.Transparent)))
        )
    }
}
