package com.losmi.findmybus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.Pill
import com.losmi.findmybus.ui.components.TelemetryIcons
import com.losmi.findmybus.ui.components.telemetryFieldColors
import com.losmi.findmybus.ui.screens.AddEntryDialog
import com.losmi.findmybus.ui.screens.HomeScreen
import com.losmi.findmybus.ui.screens.JournalScreen
import com.losmi.findmybus.ui.screens.SettingsScreen
import com.losmi.findmybus.ui.screens.StatisticsScreen
import com.losmi.findmybus.ui.theme.BusLoggerTheme
import com.losmi.findmybus.ui.theme.EyebrowStyle
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.cloud.AppCloudServices

class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        AppCloudServices.scheduleSync()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            BusLoggerTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Tokens.Bg) {
                    MainScreen()
                }
            }
        }
    }
}

private enum class AppDestination(val label: String, val icon: ImageVector) {
    HOME("Overview", TelemetryIcons.Dashboard),
    LOGBOOK("Rides", TelemetryIcons.Bus),
    INSIGHTS("Stats", TelemetryIcons.Stats),
    SETTINGS("Settings", Icons.Filled.Settings)
}

@Composable
fun MainScreen(modifier: Modifier = Modifier) {
    val selected = remember { mutableStateOf(AppDestination.HOME) }
    val repo = rememberMainRepository()
    var journals by remember { mutableStateOf(repo.loadJournals()) }
    var defaultJournalId by remember { mutableStateOf(repo.getDefaultJournalId()) }
    val snackbarHostState = remember { SnackbarHostState() }

    var showCreateJournalDialog by remember { mutableStateOf(false) }
    var pendingEntryJournalId by remember { mutableStateOf<String?>(null) }
    var showJournalPicker by remember { mutableStateOf(false) }

    fun refreshData() {
        journals = repo.loadJournals()
        defaultJournalId = repo.getDefaultJournalId()
    }

    fun openAddEntryFlow(preferredJournalId: String? = defaultJournalId) {
        val targetJournalId = preferredJournalId ?: defaultJournalId ?: journals.firstOrNull()?.id
        if (journals.isEmpty()) {
            showCreateJournalDialog = true
        } else if (targetJournalId != null) {
            pendingEntryJournalId = targetJournalId
        } else {
            showJournalPicker = true
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Tokens.Bg,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            TelemetryNavBar(selected = selected.value, onSelect = { selected.value = it })
        }
    ) { innerPadding ->
        when (selected.value) {
            AppDestination.HOME -> HomeScreen(
                modifier = Modifier.padding(innerPadding),
                journals = journals,
                defaultJournalId = defaultJournalId,
                onAddEntry = { openAddEntryFlow() },
                onOpenLogbook = { selected.value = AppDestination.LOGBOOK },
                onOpenInsights = { selected.value = AppDestination.INSIGHTS },
                onCreateJournal = { showCreateJournalDialog = true }
            )
            AppDestination.LOGBOOK -> JournalScreen(
                modifier = Modifier.padding(innerPadding),
                onRequestAddEntry = { journalId -> openAddEntryFlow(journalId) },
                onDataChanged = { refreshData() },
                externalData = journals
            )
            AppDestination.INSIGHTS -> StatisticsScreen(modifier = Modifier.padding(innerPadding))
            AppDestination.SETTINGS -> SettingsScreen(modifier = Modifier.padding(innerPadding))
        }
    }

    if (showJournalPicker) {
        JournalPickerDialog(
            journals = journals,
            onDismiss = { showJournalPicker = false },
            onSelect = { journalId ->
                showJournalPicker = false
                pendingEntryJournalId = journalId
            }
        )
    }

    if (pendingEntryJournalId != null) {
        AddEntryDialog(
            onDismiss = { pendingEntryJournalId = null },
            onConfirm = { entry ->
                val updated = appendEntry(repo, journals, pendingEntryJournalId, entry)
                journals = updated
                pendingEntryJournalId = null
                if (defaultJournalId == null && updated.isNotEmpty()) {
                    repo.setDefaultJournalId(updated.first().id)
                    defaultJournalId = updated.first().id
                }
            }
        )
    }

    if (showCreateJournalDialog) {
        CreateJournalDialog(
            onDismiss = { showCreateJournalDialog = false },
            onCreate = { journal ->
                val updated = journals + journal
                repo.saveJournals(updated)
                journals = updated
                if (defaultJournalId == null) {
                    repo.setDefaultJournalId(journal.id)
                    defaultJournalId = journal.id
                }
                showCreateJournalDialog = false
            }
        )
    }
}

@Composable
private fun rememberMainRepository(): PreferencesRepository {
    val context = LocalContext.current
    return remember { PreferencesRepository(context) }
}

private fun appendEntry(
    repo: PreferencesRepository,
    journals: List<Journal>,
    journalId: String?,
    entry: JournalEntry
): List<Journal> {
    val index = journals.indexOfFirst { it.id == journalId }
    if (index < 0) return journals
    val updated = journals.toMutableList()
    updated[index] = updated[index].copy(entries = updated[index].entries + entry)
    repo.saveJournals(updated)
    return updated
}

@Composable
private fun TelemetryNavBar(selected: AppDestination, onSelect: (AppDestination) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Tokens.BgDeep)
            .navigationBarsPadding()
    ) {
        Hairline()
        Row(Modifier.fillMaxWidth().height(62.dp)) {
            AppDestination.entries.forEach { destination ->
                val active = destination == selected
                val tint = if (active) Tokens.PrimaryLight else Tokens.TextMuted
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable { onSelect(destination) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .width(28.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp))
                            .background(if (active) Tokens.PrimaryGradient else SolidColor(Color.Transparent))
                    )
                    Spacer(Modifier.height(10.dp))
                    Icon(destination.icon, contentDescription = destination.label, tint = tint, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(destination.label.uppercase(), color = tint, style = EyebrowStyle.copy(fontSize = 9.5.sp))
                }
            }
        }
    }
}

@Composable
private fun JournalPickerDialog(
    journals: List<Journal>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose collection") },
        text = {
            if (journals.isEmpty()) {
                Text("Create a collection first to log a ride.", color = Tokens.TextMuted)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    journals.forEach { journal ->
                        Pill(journal.name, selected = false, onClick = { onSelect(journal.id) }, count = journal.entries.size)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = Tokens.TextMuted) }
        }
    )
}

@Composable
private fun CreateJournalDialog(
    onDismiss: () -> Unit,
    onCreate: (Journal) -> Unit
) {
    var name by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New collection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Rides are grouped into collections. Most people only need one.", color = Tokens.TextMuted)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Collection name") },
                    placeholder = { Text("My rides") },
                    singleLine = true,
                    colors = telemetryFieldColors()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotBlank()) onCreate(Journal(name = trimmed))
                },
                enabled = name.trim().isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Tokens.TextMuted) }
        }
    )
}
