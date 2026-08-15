package com.losmi.findmybus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.PreferencesRepository
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.ui.screens.AddEntryDialog
import com.losmi.findmybus.ui.screens.HomeScreen
import com.losmi.findmybus.ui.screens.JournalScreen
import com.losmi.findmybus.ui.screens.SettingsScreen
import com.losmi.findmybus.ui.screens.StatisticsScreen
import com.losmi.findmybus.ui.theme.FindMyBusTheme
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
            FindMyBusTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF08111F)) {
                    MainScreen()
                }
            }
        }
    }
}

private enum class AppDestination {
    HOME,
    LOGBOOK,
    INSIGHTS,
    SETTINGS
}

private val DialogPanel = Color(0xFF11243A)
private val DialogPanelSoft = Color(0xFF17304B)
private val DialogAccent = Color(0xFFFF8A3D)
private val DialogTextDim = Color(0xFFA7B6C9)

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
        containerColor = Color(0xFF08111F),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF08111F)) {
                NavigationBarItem(
                    selected = selected.value == AppDestination.HOME,
                    onClick = { selected.value = AppDestination.HOME },
                    icon = { Icon(Icons.Filled.Home, contentDescription = "Home", tint = Color.White) },
                    label = { Text("Home", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == AppDestination.LOGBOOK,
                    onClick = { selected.value = AppDestination.LOGBOOK },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Logbook", tint = Color.White) },
                    label = { Text("Logbook", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == AppDestination.INSIGHTS,
                    onClick = { selected.value = AppDestination.INSIGHTS },
                    icon = { Icon(Icons.Filled.Info, contentDescription = "Insights", tint = Color.White) },
                    label = { Text("Insights", color = Color.White) }
                )
                NavigationBarItem(
                    selected = selected.value == AppDestination.SETTINGS,
                    onClick = { selected.value = AppDestination.SETTINGS },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Color.White) },
                    label = { Text("Settings", color = Color.White) }
                )
            }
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
                onDataChanged = { refreshData() }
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
private fun JournalPickerDialog(
    journals: List<Journal>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogPanel,
        title = {
            Column {
                Text("Choose journal", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                Text("Pick the collection where this sighting should live.", color = DialogTextDim, style = MaterialTheme.typography.bodyMedium)
            }
        },
        text = {
            if (journals.isEmpty()) {
                Text("Create a journal first to log a sighting.", color = DialogTextDim)
            } else {
                Column {
                    journals.forEach { journal ->
                        Button(
                            onClick = { onSelect(journal.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = DialogPanelSoft),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(journal.name, color = Color.White) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = DialogTextDim)
            }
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
        containerColor = DialogPanel,
        title = {
            Column {
                Text("Create journal", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                Text("Set up a new collection for manual sightings.", color = DialogTextDim, style = MaterialTheme.typography.bodyMedium)
            }
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Journal name") },
                singleLine = true,
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = DialogAccent,
                    unfocusedBorderColor = DialogPanelSoft,
                    focusedContainerColor = DialogPanelSoft,
                    unfocusedContainerColor = DialogPanelSoft,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedLabelColor = DialogAccent,
                    unfocusedLabelColor = DialogTextDim,
                    cursorColor = DialogAccent
                )
            )
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel", color = DialogTextDim)
                }
                Button(
                    onClick = {
                        val trimmed = name.trim()
                        if (trimmed.isNotBlank()) onCreate(Journal(name = trimmed))
                    },
                    modifier = Modifier.weight(1f),
                    enabled = name.trim().isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = DialogAccent),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Create", color = Color(0xFF24160C))
                }
            }
        }
    )
}
