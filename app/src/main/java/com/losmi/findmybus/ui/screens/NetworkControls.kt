package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.cloud.AppCloudServices
import com.losmi.findmybus.data.*
import com.losmi.findmybus.model.*
import com.losmi.findmybus.ui.components.*
import com.losmi.findmybus.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

internal val LocalNetworks = compositionLocalOf { NetworkPreferences() }
internal val LocalFilter = compositionLocalOf { NetworkFilter(listOf(NS)) }
internal val LocalFilterChange = compositionLocalOf<(NetworkFilter) -> Unit> { {} }

@Composable
internal fun AdaptiveChoices(content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 300.dp || LocalDensity.current.fontScale >= 1.4f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content(Modifier.fillMaxWidth()) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content(Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun NetworkBar() {
    val filter = LocalFilter.current
    val change = LocalFilterChange.current
    if (BG !in filter.cities) return
    Spacer(Modifier.height(10.dp))
    AdaptiveChoices { item ->
        if (filter.cities.size > 1) {
            Box(item) {
                ChoiceMenu(cityName(filter.city), listOf("") + filter.cities, ::cityName) {
                    change(filter.copy(city = it, mode = ""))
                }
            }
        }
        if (filter.city != NS) Box(item) {
            ChoiceMenu(filter.mode.takeIf(String::isNotEmpty)?.let(Fleet::modeLabel) ?: "All modes",
                listOf("") + Fleet.modes.keys, { if (it == "") "All modes" else Fleet.modeLabel(it) }) {
                change(filter.copy(mode = it))
            }
        }
    }
}

@Composable
internal fun ChoiceMenu(label: String, options: List<String>, display: (String) -> String, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
        Text("$label ▾", color = Tokens.PrimaryLight)
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        options.forEach { item ->
            DropdownMenuItem(text = { Text(display(item)) },
                modifier = Modifier.semantics { selected = label.removePrefix("Mode · ") == display(item) },
                onClick = { open = false; select(item) })
        }
    }
}

@Composable
private fun CityChoices(value: List<String>, onChange: (List<String>) -> Unit) {
    PillRow {
        for (city in cities) Pill(cityName(city), value == listOf(city), { onChange(listOf(city)) })
        Pill("Both", value.size == 2, { onChange(cities) })
    }
}

@Composable
internal fun CollectionScope(scope: String, requiredCity: String?, onChange: (String) -> Unit) {
    val networks = LocalNetworks.current
    Text("Allowed cities", style = MaterialTheme.typography.labelSmall)
    PillRow {
        Pill("Mixed", scope.isBlank(), { onChange("") })
        for (city in networks.enabled) {
            if (requiredCity == null || requiredCity == city) Pill(cityName(city), scope == city, { onChange(city) })
        }
    }
}

@Composable
internal fun ModeChoices(mode: String, onChange: (String) -> Unit) {
    Box {
        ChoiceMenu("Mode · " + Fleet.modeLabel(mode), Fleet.modes.keys.toList(), Fleet::modeLabel, onChange)
    }
}

@Composable
internal fun CitySetup(onSave: (NetworkPreferences) -> Unit) {
    var value by remember { mutableStateOf(NetworkPreferences()) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenHeader("Where do you travel?", edgeBleed = 20.dp)
            Text("Choose cities for your logbook and maps. You can change these choices in Settings.",
                color = Tokens.TextSoft, style = MaterialTheme.typography.bodyMedium)
            CityChoices(value.enabled) { value = value.withCities(it) }
            if (value.enabled.size > 1) {
                Text("Default city for new entries")
                PillRow {
                    cities.forEach { city -> Pill(cityName(city), value.defaultNetwork == city, { value = value.copy(defaultNetwork = city) }) }
                }
            }
            Hairline()
            LogDetailSelector(value.logDetail) { value = value.copy(logDetail = it) }
        }
        Spacer(Modifier.height(12.dp))
        Button({ onSave(value) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Continue") }
    }
}

@Composable
internal fun NetworkSettings(journals: List<Journal>, repo: PreferencesRepository, onSave: (NetworkPreferences) -> Unit) {
    val value = LocalNetworks.current
    SectionLabel("Cities")
    CityChoices(value.enabled) { onSave(value.withCities(it)) }
    Text("Hiding a city keeps your entries and sharing settings. Change public visibility under Public sharing.",
        color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 10.dp))
    if (value.enabled.size > 1) {
        SectionLabel("Default city")
        PillRow {
            value.enabled.forEach { city -> Pill(cityName(city), value.defaultNetwork == city, { onSave(value.copy(defaultNetwork = city)) }) }
        }
    }
    if (BG in value.enabled) {
        SectionLabel("Preferred mode in Belgrade")
        ModeChoices(value.preferredMode) { onSave(value.copy(preferredMode = it)) }
    }
    for (city in value.enabled) key(city) {
        val eligible = journals.filter { it.accepts(city) }
        if (eligible.isNotEmpty()) {
            SectionLabel("${cityName(city)} · default collection")
            val selected = value.preferredJournal(journals, city, repo.getDefaultJournalId())
            CollectionChoice(eligible, selected, city) {
                onSave(value.copy(defaults = value.defaults + (city to it)))
            }
        }
        CatalogStatus(city)
    }
}

@Composable
private fun CatalogStatus(city: String) {
    val assets = LocalContext.current.assets
    val fleet = LocalFleet.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf("Checking offline catalog…") }
    LaunchedEffect(city) {
        version = withContext(Dispatchers.IO) {
            val repo = AppCloudServices.catalog
            val path = if (city == BG) "belgrade/stations.json" else "stations.json"
            val bundled = runCatching { assets.open(path).bufferedReader().use { repo.bundledFor(city, it.readText())?.version } }.getOrNull()
            val cached = repo.cachedFor(city)?.version
            listOfNotNull("Offline map · " + (bundled ?: "unavailable"), cached?.let { "Station list · $it" }).joinToString("\n")
        }
    }
    Spacer(Modifier.height(10.dp))
    Panel {
        Text(cityName(city), color = Tokens.Text)
        Text(version, color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
        val catalog = fleet.catalogs[city]
        val updating = fleet.refreshing[city] == true
        if (catalog != null) Text("Models and sizes · " + catalog.version, style = MaterialTheme.typography.bodySmall)
        fleet.status[city]?.let { Text(it, color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall) }
        TextButton(enabled = !updating, onClick = { scope.launch { fleet.refresh(city) } }) {
            Text(if (updating) "Checking models…" else "Refresh models and sizes")
        }
        Text("Closest stations use your location once per request, on this device.",
            color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun ReassignDialog(entries: List<JournalEntry>, close: () -> Unit, apply: (Set<String>, String) -> Unit) {
    var ids by remember(entries) { mutableStateOf(emptySet<String>()) }
    var mode by remember { mutableStateOf("bus") }
    var preview by remember(entries) { mutableStateOf(false) }
    val chosen = entries.filter { it.id in ids }
    AlertDialog(onDismissRequest = close, title = { Text(if (preview) "Review ${ids.size} changes" else "Move to Belgrade") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (preview) {
                    Text("Novi Sad → Belgrade · " + Fleet.modeLabel(mode))
                    Text("This clears ${chosen.count { it.boardingStation != null || it.exitStation != null }} station pairs and removes route and vehicle links. Numbers, model, size, line text, dates and times stay saved.")
                } else {
                    ModeChoices(mode) { mode = it }
                    TextButton(onClick = { ids = if (ids.size == entries.size) emptySet() else entries.map { it.id }.toSet() }) {
                        Text(if (ids.size == entries.size) "Deselect all" else "Select all ${entries.size} matching entries")
                    }
                }
                LazyColumn(Modifier.heightIn(max = 290.dp)) {
                    items(if (preview) chosen else entries, key = { it.id }) { e ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            if (!preview) Checkbox(e.id in ids, { checked -> ids = if (checked) ids + e.id else ids - e.id })
                            Text(listOf(e.dateOfSighting, e.garageNumber, e.lineNumber, e.timeOfSighting).filter { it.isNotBlank() }.joinToString(" · "))
                        }
                    }
                }
            }
        }, confirmButton = {
            TextButton(onClick = { if (preview) apply(ids, mode) else preview = true }, enabled = ids.isNotEmpty()) {
                Text(if (preview) "Confirm move" else "Review ${ids.size}")
            }
        }, dismissButton = { TextButton(onClick = { if (preview) preview = false else close() }) { Text(if (preview) "Back" else "Cancel") } })
}
