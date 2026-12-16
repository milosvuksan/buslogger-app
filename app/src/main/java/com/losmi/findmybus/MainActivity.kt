package com.losmi.findmybus

import android.os.Bundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.edit
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import com.losmi.findmybus.platform.generateRandomId
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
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
import androidx.compose.material.icons.filled.LocationOn
import com.losmi.findmybus.ui.screens.RoutesScreen
import com.losmi.findmybus.ui.screens.MapPrefill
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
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
import com.losmi.findmybus.data.*
import com.losmi.findmybus.ui.screens.*
import androidx.compose.runtime.CompositionLocalProvider
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.TelemetryIcons
import com.losmi.findmybus.ui.components.telemetryFieldColors
import com.losmi.findmybus.ui.theme.BusLoggerTheme
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.cloud.AppCloudServices
import com.losmi.findmybus.cloud.SyncStatus

class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        AppCloudServices.scheduleSync()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appearance = getSharedPreferences("appearance", MODE_PRIVATE)
        fun styleBars(dark: Boolean) {
            val transparent = android.graphics.Color.TRANSPARENT
            val bars = if (dark) SystemBarStyle.dark(transparent)
                else SystemBarStyle.light(transparent, android.graphics.Color.DKGRAY)
            enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        }
        val initialDark = appearance.getBoolean("dark", true)
        styleBars(initialDark)
        setContent {
            var dark by remember { mutableStateOf(initialDark) }
            BusLoggerTheme(dark) {
                Surface(modifier = Modifier.fillMaxSize(), color = Tokens.Bg) {
                    MainScreen(onThemeChange = {
                        dark = !dark
                        appearance.edit { putBoolean("dark", dark) }
                        styleBars(dark)
                    })
                }
            }
        }
    }
}

private enum class AppDestination(val label: String, val icon: ImageVector) {
    HOME("Overview", TelemetryIcons.Dashboard),
    LOGBOOK("Logbook", TelemetryIcons.Book),
    ROUTES("Routes", Icons.Filled.LocationOn),
    INSIGHTS("Stats", TelemetryIcons.Stats),
    SETTINGS("Settings", Icons.Filled.Settings)
}

@Composable
fun MainScreen(modifier: Modifier = Modifier, onThemeChange: () -> Unit = {}) {
    val selected = remember { mutableStateOf(AppDestination.HOME) }
    var lastSevenDays by remember { mutableStateOf(false) }
    var logbookCollection by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    val auth by AppCloudServices.cloud.authState.collectAsState()
    val status by AppCloudServices.cloud.syncStatus.collectAsState()
    var snapshot by remember(auth) { mutableStateOf(repo.snapshot()) }
    var logbookDisplay by remember(snapshot.namespace) { mutableStateOf(LogbookDisplay()) }
    val original = snapshot
    val journals = original.journals
    var preferredId by remember(auth) { mutableStateOf(repo.getDefaultJournalId()) }
    var networks by remember(auth) { mutableStateOf(repo.networkPreferences()) }
    var setup by remember(auth) { mutableStateOf(repo.needsSetup()) }
    var filter by remember(snapshot.namespace, networks.enabled) { mutableStateOf(NetworkFilter(networks.enabled)) }
    val city = filter.requiredCity ?: networks.defaultNetwork
    val defaultJournalId = networks.preferredJournal(journals, city, preferredId)
    val snackbarHostState = remember(snapshot.namespace) { SnackbarHostState() }

    var removed by remember(snapshot.namespace) { mutableStateOf<EntryEditTarget?>(null) }
    LaunchedEffect(removed, snapshot.namespace) {
        val item = removed ?: return@LaunchedEffect
        val message = when (item.original.entryKind) {
            "sighting" -> "Sighting deleted"
            "ride" -> "Ride deleted"
            else -> "Entry deleted"
        }
        if (snackbarHostState.showSnackbar(message, "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
            val current = repo.snapshot()
            if (current.namespace == original.namespace) {
                // A synced deletion may already be a tombstone. Restore under a fresh identity.
                val latest = current.journals
                val replacement = item.original.copy(id = generateRandomId())
                val restored = NewLog(item.journalId, replacement).saveInto(latest)
                if (restored != null && latest.none { journal -> journal.entries.any { it.id == item.original.id } }) {
                    repo.saveJournals(current, restored)
                    snapshot = repo.snapshot()
                } else {
                    Toast.makeText(context, "Collection changed. Check Logbook before restoring.", Toast.LENGTH_LONG).show()
                }
            }
        }
        removed = null
    }

    var showCreateJournalDialog by remember(snapshot.namespace) { mutableStateOf(false) }
    var mapPrefill by remember(snapshot.namespace) { mutableStateOf<MapPrefill?>(null) }
    var pendingEntryJournalId by remember(snapshot.namespace) { mutableStateOf<String?>(null) }

    fun refreshData() {
        snapshot = repo.snapshot()
        preferredId = repo.getDefaultJournalId()
        networks = repo.networkPreferences()
    }

    LaunchedEffect(auth, status) {
        if (status is SyncStatus.Synced || status is SyncStatus.Error) refreshData()
    }

    fun save(updated: List<Journal>): Boolean {
        val saved = repo.saveJournals(original, updated)
        refreshData()
        return saved
    }

    fun openAddEntryFlow(journalId: String? = null) {
        val target = journalId ?: networks.preferredJournal(journals, mapPrefill?.networkId ?: city, preferredId)
        if (target == null) showCreateJournalDialog = true
        else pendingEntryJournalId = target
    }

    if (setup) {
        CitySetup { repo.finishSetup(it); networks = it; setup = false }
        return
    }

    CompositionLocalProvider(LocalEntryDeleted provides { removed = it }, LocalNetworks provides networks, LocalFleet provides rememberFleet(networks.enabled), LocalFilter provides filter,
        LocalPresetsChanged provides ::refreshData, LocalFilterChange provides { next -> filter = next }) {

        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = Tokens.Bg,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                BrandBar(onThemeChange, { selected.value = AppDestination.HOME },
                    { selected.value = AppDestination.SETTINGS }, selected.value == AppDestination.SETTINGS)
            },
            bottomBar = {
                Column {
                    if (selected.value != AppDestination.HOME) key(snapshot.namespace) { OpenLogBar(journals, ::save) }
                    TelemetryNavBar(selected.value, onSelect = {
                        lastSevenDays = false
                        selected.value = it
                    }, onLog = {
                        openAddEntryFlow(logbookCollection.takeIf { selected.value == AppDestination.LOGBOOK })
                    })
                }
            }
        ) { innerPadding ->
            when (selected.value) {
                AppDestination.HOME -> key(snapshot.namespace) {
                    HomeScreen(
                        modifier = Modifier.padding(innerPadding),
                        journals = journals,
                        defaultJournalId = defaultJournalId,
                        onSave = ::save,
                        onAddEntry = { openAddEntryFlow() },
                        onOpenLogbook = { selected.value = AppDestination.LOGBOOK },
                        onOpenInsights = { week -> lastSevenDays = week; selected.value = AppDestination.INSIGHTS },
                        onRepeat = { commute ->
                            mapPrefill = commute.prefill
                            openAddEntryFlow(commute.journalId)
                        },
                        onCreateJournal = { showCreateJournalDialog = true }
                    )
                }
                AppDestination.LOGBOOK -> key(snapshot.namespace) {
                    JournalScreen(
                        display = logbookDisplay,
                        onDisplay = { logbookDisplay = it },
                        onCollection = { logbookCollection = it },
                        modifier = Modifier.padding(innerPadding),
                        journals = journals,
                        defaultJournalId = defaultJournalId,
                        onRequestAddEntry = { openAddEntryFlow(it) },
                        onSave = ::save,
                        onDataChanged = ::refreshData
                    )
                }
                AppDestination.ROUTES -> key(snapshot.namespace) {
                    RoutesScreen(Modifier.padding(innerPadding)) { info ->
                        mapPrefill = info
                        openAddEntryFlow()
                    }
                }
                AppDestination.INSIGHTS -> key(snapshot.namespace) {
                    StatisticsScreen(modifier = Modifier.padding(innerPadding), journals = filter.display(journals), lastSevenDays = lastSevenDays)
                }
                AppDestination.SETTINGS -> key(snapshot.namespace) { SettingsScreen(
                    modifier = Modifier.padding(innerPadding),
                    snackbar = snackbarHostState,
                    journals = journals,
                    defaultJournalId = defaultJournalId,
                    onDataChanged = ::refreshData
                ) }
            }
        }

        pendingEntryJournalId?.let { targetId ->
            val target = journals.firstOrNull { it.id == targetId }
            val initialCity = mapPrefill?.networkId ?: target?.networkId?.takeIf { it.isNotBlank() } ?: city
            var transfer by remember(targetId) { mutableStateOf<Pair<NewLog, List<EntryEditTarget>>?>(null) }
            fun commit(draft: NewLog, previous: EntryEditTarget? = null) {
                val updated = draft.saveInto(journals, previous)
                transfer = null
                if (updated == null) {
                    Toast.makeText(context, "The ride or collection changed. Review and try again.", Toast.LENGTH_LONG).show()
                } else if (save(updated)) {
                    pendingEntryJournalId = null
                    mapPrefill = null
                }
            }
            AddEntryDialog(
                initialCity = initialCity,
                initialMode = if (initialCity == NS) "bus" else mapPrefill?.mode?.ifBlank { null } ?: filter.mode.ifBlank { networks.preferredMode },
                prefillRouteId = mapPrefill?.routeId.orEmpty(),
                journals = journals, initialJournalId = targetId,
                prefillGarageNumber = mapPrefill?.garage.orEmpty(),
                prefillLineNumber = mapPrefill?.line.orEmpty(),
                prefillLineTitle = mapPrefill?.title.orEmpty(),
                prefillStation = mapPrefill?.station,
                onDismiss = { pendingEntryJournalId = null; mapPrefill = null },
                onConfirm = { entry, selectedId ->
                    val draft = NewLog(selectedId, entry)
                    val active = if (entry.isOpen) openLogTargets(journals) else emptyList()
                    if (active.isEmpty()) commit(draft) else transfer = draft to active
                }
            )
            transfer?.let { (draft, active) ->
                TransferDialog(draft, active, onBack = { transfer = null }) { commit(draft, it) }
            }
        }

        if (showCreateJournalDialog) {
            CreateJournalDialog(
                requiredCity = mapPrefill?.networkId ?: filter.requiredCity,
                onDismiss = { showCreateJournalDialog = false; mapPrefill = null },
                onCreate = { journal ->
                    if (save(journals + journal)) {
                        if (defaultJournalId == null) {
                            repo.setDefaultJournalId(journal.id)
                            preferredId = journal.id
                        }
                        showCreateJournalDialog = false
                        pendingEntryJournalId = journal.id
                    }
                }
            )
        }
    }
}

@Composable
private fun BrandBar(onThemeChange: () -> Unit, home: () -> Unit, settings: () -> Unit, inSettings: Boolean) {
    Column {
        Row(Modifier.fillMaxWidth().background(Tokens.Surface).statusBarsPadding().heightIn(min = 56.dp)
            .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val wordmark = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "Overview", onClick = home),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Bus", style = wordmark, color = Tokens.Text, maxLines = 1)
                Text("Logger", style = wordmark, color = Tokens.PrimaryLight, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onThemeChange) {
                Icon(if (Tokens.dark) TelemetryIcons.Sun else TelemetryIcons.Moon,
                    if (Tokens.dark) "Use light mode" else "Use dark mode", tint = Tokens.TextSoft)
            }
            IconButton(onClick = settings) {
                Icon(Icons.Filled.Settings, "Settings", tint = if (inSettings) Tokens.PrimaryLight else Tokens.TextSoft)
            }
        }
        Hairline()
    }
}

@Composable
private fun TelemetryNavBar(selected: AppDestination, onSelect: (AppDestination) -> Unit, onLog: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Tokens.BgDeep)
            .navigationBarsPadding()
    ) {
        Hairline()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val showLabels = maxWidth.value >= AppDestination.entries.size * 61 * LocalDensity.current.fontScale
            Row(Modifier.fillMaxWidth().height(if (showLabels) 66.dp else 56.dp)) {
                AppDestination.entries.filter { it != AppDestination.SETTINGS }.forEach { destination ->
                    if (destination == AppDestination.ROUTES) {
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                            IconButton(onClick = onLog, modifier = Modifier.size(48.dp)
                                .background(Tokens.Primary, RoundedCornerShape(15.dp))) {
                                Icon(Icons.Filled.Add, "Log an entry", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                    val active = destination == selected
                    val tint = if (active) Tokens.PrimaryLight else Tokens.TextMuted
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .selectable(selected = active, role = Role.Tab, onClick = { onSelect(destination) }),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier
                                .width(28.dp)
                                .height(2.dp)
                                .clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp))
                                .background(if (active) Tokens.PrimaryGradient else SolidColor(Color.Transparent))
                        )
                        Spacer(Modifier.height(if (showLabels) 10.dp else 11.dp))
                        Icon(destination.icon, contentDescription = if (showLabels) null else destination.label, tint = tint, modifier = Modifier.size(22.dp))
                        if (showLabels) {
                            Spacer(Modifier.height(4.dp))
                            Text(destination.label, color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateJournalDialog(
    requiredCity: String?,
    onDismiss: () -> Unit,
    onCreate: (Journal) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New collection") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CollectionScope(scope, requiredCity) { scope = it }
                if (requiredCity != null && scope.isNotBlank() && scope != requiredCity)
                    Text("Choose a collection that supports " + cityName(requiredCity))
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
                    if (trimmed.isNotBlank()) onCreate(Journal(name = trimmed, networkId = scope))
                },
                enabled = name.trim().isNotBlank() && (requiredCity == null || scope.isBlank() || scope == requiredCity)
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Tokens.TextMuted) }
        }
    )
}
