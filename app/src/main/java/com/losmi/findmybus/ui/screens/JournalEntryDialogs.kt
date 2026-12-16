package com.losmi.findmybus.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.Panel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.*
import com.losmi.findmybus.model.Fleet
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import com.losmi.findmybus.ui.components.Pill
import com.losmi.findmybus.ui.components.PillRow
import com.losmi.findmybus.ui.components.telemetryFieldColors
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.util.TravelInsights
import com.losmi.findmybus.util.currentRideDateTime
import com.losmi.findmybus.util.normalizeRideDate
import com.losmi.findmybus.util.normalizeRideTime
import com.losmi.findmybus.util.sanitizeGarageNumber
import java.util.Locale

@Composable
fun AddEntryDialog(
    onDismiss: () -> Unit,
    onConfirm: (JournalEntry, String) -> Unit,
    journals: List<Journal>,
    initialJournalId: String,
    initialCity: String = NS,
    initialMode: String = "bus",
    prefillRouteId: String = "",
    prefillGarageNumber: String = "",
    prefillLineNumber: String = "",
    prefillLineTitle: String = "",
    prefillStation: RideStationSelection? = null
) {
    val initial = remember {
        val (date, time) = currentRideDateTime()
        JournalEntry(
            networkId = initialCity, mode = initialMode, routeId = prefillRouteId,
            garageNumber = prefillGarageNumber, lineNumber = prefillLineNumber, lineTitle = prefillLineTitle,
            dateOfSighting = date, timeOfSighting = time, boardingStation = prefillStation, entryKind = "ride"
        )
    }
    EntryDialog(initial, onDismiss, onConfirm, null, journals, initialJournalId)
}

internal val LocalEntryDeleted = compositionLocalOf<(EntryEditTarget) -> Unit> { {} }

/** Pin both the collection and the original record while sync can change the list. */
internal data class EntryEditTarget(val journalId: String, val original: JournalEntry) {
    fun updatedJournals(journals: List<Journal>, replacement: JournalEntry?): List<Journal>? {
        val journal = journals.firstOrNull { it.id == journalId } ?: return null
        if (original !in journal.entries) return null
        val updated = journal.copy(entries = journal.entries.mapNotNull { if (it == original) replacement else it })
        return journals.map { if (it.id == journalId) updated else it }
    }
}

@Composable
internal fun EditEntryDialog(
    target: EntryEditTarget,
    journals: List<Journal>,
    onSave: (List<Journal>) -> Boolean,
    onDismiss: () -> Unit,
    closing: Boolean = false,
    onSaved: (JournalEntry?) -> Unit = {}
) {
    val context = LocalContext.current
    val deleted = LocalEntryDeleted.current
    fun commitEdit(replacement: JournalEntry?) {
        val updated = target.updatedJournals(journals, replacement)
        if (updated == null) {
            Toast.makeText(context, "This entry changed. Reopen it to review the latest version.", Toast.LENGTH_LONG).show()
            return
        }
        if (!onSave(updated)) return
        onSaved(replacement)
        onDismiss()
        if (replacement == null) deleted(target)
        else Toast.makeText(context, "Entry updated", Toast.LENGTH_SHORT).show()
    }
    if (closing) CloseLogDialog(target.original, onDismiss, ::commitEdit)
    else EntryDialog(target.original, onDismiss, { value, _ -> commitEdit(value) }, { commitEdit(null) }, journals, target.journalId)
}

@Composable
private fun EntryDialog(
    initial: JournalEntry,
    onDismiss: () -> Unit,
    onConfirm: (JournalEntry, String) -> Unit,
    onDelete: (() -> Unit)?,
    journals: List<Journal>,
    initialJournalId: String
) {
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    val editing = onDelete != null
    val networks = LocalNetworks.current
    var city by remember { mutableStateOf(initial.networkId) }
    var mode by remember { mutableStateOf(initial.mode) }
    val train = mode == "bg_voz"
    val eligible = journals.filter { it.accepts(city) && (!editing || it.id == initialJournalId) }
    var journalId by remember { mutableStateOf(initialJournalId) }
    val validTarget = eligible.any { it.id == journalId } && city in networks.enabled
    val suggestions = remember(journals, city, mode) {
        TravelInsights.suggestions(journals).filter { it.networkId == city && it.mode == mode }
    }
    val lines = remember(city, mode, networks) { repo.loadRoutes(city, mode, networks) }
    val fleet = LocalFleet.current.catalogs[city]
    val refreshPresets = LocalPresetsChanged.current
    var presetRevision by remember { mutableIntStateOf(0) }
    val personal = remember(city, networks, presetRevision) {
        if (city == NS) repo.loadBusModels() - repo.loadDefaultBusModels().toSet() else networks.models
    }
    val models = remember(city, mode, personal, fleet) {
        fleet?.modelNames(mode, personal) ?: if (city == NS) repo.loadBusModels() else (Fleet.models[mode].orEmpty() + personal).distinct()
    }
    var operator by remember { mutableStateOf(initial.operatorId.takeIf { editing }) }
    var service by remember { mutableStateOf(initial.serviceNumber) }
    var routeId by remember { mutableStateOf(initial.routeId) }
    var change by remember { mutableStateOf<Pair<String, String>?>(null) }

    var garage by remember { mutableStateOf(initial.garageNumber) }
    var kind by remember { mutableStateOf(initial.entryKind) }
    var line by remember { mutableStateOf(initial.lineNumber) }
    var title by remember { mutableStateOf(initial.lineTitle) }
    var overrides by remember {
        mutableStateOf(if (editing) EntryOverrides.saved(initial.busModel, initial.busSize) else EntryOverrides())
    }
    val showSize = !train && mode != "tram"
    val detail = remember { LogDetail.of(networks.logDetail) }
    var showNumber by remember { mutableStateOf(detail.showNumber(initial)) }
    val stopUpFront = !editing && detail.showStopUpFront(initial)
    val numberFocus = remember { FocusRequester() }
    var requestNumberFocus by remember { mutableStateOf(false) }
    var showTiming by remember { mutableStateOf(if (editing) detail.showJourney(initial) else detail == LogDetail.DETAILED) }
    var showExtras by remember { mutableStateOf(editing && (initial.serviceNumber.isNotBlank() || initial.operatorId.isNotBlank())) }
    val record = if (fleet != null) fleet.match(mode, garage, operator.orEmpty()) else if (city == BG) Fleet.lookup(mode, garage, operator.orEmpty()) else null
    val operatorName = operator ?: record?.operatorId ?: if (train) "Srbijavoz" else ""
    val sameNumber = city == initial.networkId && mode == initial.mode &&
        initial.garageNumber == garage && operatorName == initial.operatorId
    val vehicle = if (sameNumber && initial.vehicleId.isNotBlank()) initial.vehicleId else record?.vehicleId.orEmpty()
    val key = initial.copy(networkId = city, mode = mode, garageNumber = garage, operatorId = operatorName, vehicleId = vehicle).vehicleKey
    val suggestion = suggestions.firstOrNull { it.vehicleKey == key }
    val (modelField, sizeField) = overrides.resolve(suggestion, record, fleet, mode, operatorName, personal)
    val model = modelField.value
    val size = sizeField.value
    val identified = canLog(mode, garage, line, initial.takeIf { editing })
    var date by remember { mutableStateOf(initial.dateOfSighting) }
    var time by remember { mutableStateOf(initial.timeOfSighting) }
    var exitTime by remember { mutableStateOf(initial.exitTime) }
    var boarding by remember { mutableStateOf(initial.boardingStation) }
    var exit by remember { mutableStateOf(initial.exitStation) }
    val boardingEndpoint = if (kind == "sighting") StationEndpoint.SIGHTING else StationEndpoint.BOARDING
    var suggestedLine by remember { mutableStateOf<NetworkLine?>(null) }
    fun useLine(next: NetworkLine) {
        line = next.number
        title = next.title
        routeId = next.routeId
        suggestedLine = null
    }
    val entryLabel = when (initial.entryKind) {
        "sighting" -> "sighting"
        "ride" -> "ride"
        else -> "entry"
    }
    var convert by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val normalizedDay = remember(date) { normalizeRideDate(date) }
    val day = normalizedDay ?: initial.dateOfSighting.takeIf { editing && it == date }
    val clock = normalizeRideTime(time)
    val end = normalizeRideTime(exitTime)
    val allowOpen = canKeepOpen(kind, day, clock, end, exit, initial.dateOfSighting, initial.takeIf { editing })
    var keepOpen by remember { mutableStateOf(!editing || initial.isOpen) }
    val earlierExit = !clock.isNullOrEmpty() && !end.isNullOrEmpty() && end < clock
    var exitNextDay by remember(day, clock, end) {
        mutableStateOf(initial.hasConfirmedOvernight(day, clock, end))
    }

    fun switch(nextCity: String, nextMode: String) {
        if (!editing && nextCity != city) {
            journalId = networks.preferredJournal(journals, nextCity, journalId).orEmpty()
        }
        garage = ""
        city = nextCity
        mode = nextMode
        operator = null
        service = ""
        routeId = ""
        overrides = EntryOverrides()
        line = ""
        title = ""
        boarding = null
        exit = null
        change = null
    }
    fun requestChange(nextCity: String, nextMode: String) {
        if (nextCity == city && nextMode == mode) return
        if (garage.isNotBlank() || service.isNotBlank() || operatorName.isNotBlank() || model.isNotBlank() ||
            size.isNotBlank() || line.isNotBlank() || title.isNotBlank() || boarding != null || exit != null)
            change = nextCity to nextMode
        else switch(nextCity, nextMode)
    }

    val collection = eligible.firstOrNull { it.id == journalId }?.name
    val cities = networks.enabled.filter { id -> !editing || journals.any { it.id == journalId && it.accepts(id) } }
    val compact = LocalDensity.current.fontScale >= 1.5f
    val timingValid = day != null && clock != null && end != null

    KeyboardSafeDialog(onDismiss) {
        Surface(Modifier.fillMaxSize(), color = Tokens.Bg) {
            EntryLayout(actions = { short ->
                Row(
                    if (short) Modifier.padding(end = 8.dp) else Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!short) {
                        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Cancel") }
                        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                            Text(if (editing) "Edit entry" else if (compact) "New entry" else "Log an entry",
                                modifier = Modifier.semantics { heading() },
                                style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (compact) cityName(city) else listOfNotNull(cityName(city), collection).joinToString(" · "), color = Tokens.TextSoft,
                                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (editing) IconButton(onClick = { deleting = true }) {
                        Icon(Icons.Filled.Delete, "Delete $entryLabel", tint = Tokens.Danger)
                    }
                    Button(
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = validTarget && identified && day != null && clock != null && end != null,
                        onClick = {
                            if (day != null && clock != null && end != null && validTarget && identified) {
                                onConfirm(initial.copy(
                                    networkId = city, mode = mode, operatorId = operatorName.trim(), vehicleId = vehicle,
                                    routeId = routeId, serviceNumber = if (train || editing && city == initial.networkId && mode == initial.mode) service.trim() else "",
                                    garageNumber = garage.trim(), entryKind = kind, lineNumber = line.trim(), lineTitle = title.trim(),
                                    busModel = model.trim(), busSize = size, dateOfSighting = day,
                                    timeOfSighting = clock, exitTime = end, exitNextDay = earlierExit && exitNextDay,
                                    boardingStation = boarding, exitStation = exit, isOpen = allowOpen && keepOpen
                                ), journalId)
                            }
                        }
                    ) { Text(if (editing || compact || short) "Save" else if (kind == "ride") "Log ride" else "Log sighting") }
                }
                if (!short) Hairline()
            }) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (cities.size > 1 || city == BG) {
                        AdaptiveChoices { item ->
                            if (cities.size > 1) Box(item) {
                                ChoiceMenu(cityName(city), cities, ::cityName) {
                                    if (it != city) requestChange(it, if (it == NS) "bus" else networks.preferredMode)
                                }
                            }
                            if (city == BG) Box(item) {
                                ChoiceMenu(Fleet.modeLabel(mode), Fleet.modes.keys.toList(), Fleet::modeLabel) { requestChange(city, it) }
                            }
                        }
                    }
                    if (!validTarget) Text("Choose an available collection for this city.", color = Tokens.Danger)
                    PillRow {
                        Pill("Ride", kind == "ride", { kind = "ride" })
                        Pill("Sighting", kind == "sighting", {
                            if (initial.isOpen && kind != "sighting") convert = true else kind = "sighting"
                        })
                        if (editing) Pill("Unknown", kind == "unknown", { kind = "unknown" })
                    }
                    if (!identified) {
                        Text(if (train) "Enter a corridor or a train marking." else "Enter a line or a garage number.",
                            color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                    }
                    if (showNumber) {
                        OutlinedTextField(
                            garage, { garage = if (city == NS) sanitizeGarageNumber(it).take(50) else it.take(50) },
                            label = { Text(if (train) "Train marking" else "Garage number") }, singleLine = true,
                            textStyle = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                            keyboardOptions = KeyboardOptions(keyboardType = if (city == NS) KeyboardType.Number else KeyboardType.Text),
                            modifier = Modifier.fillMaxWidth().focusRequester(numberFocus), colors = telemetryFieldColors()
                        )
                        LaunchedEffect(requestNumberFocus) {
                            if (requestNumberFocus) {
                                numberFocus.requestFocus()
                                requestNumberFocus = false
                            }
                        }
                    }
                    if (garage.isNotBlank() && model.isNotBlank() && !editing) {
                        VehicleSummary(modelField, sizeField, operatorName, showSize)
                    }
                    if (!editing && showNumber) {
                        val matches = remember(suggestions, garage, key) {
                            suggestions.filter { it.garageNumber.startsWith(garage, true) && it.vehicleKey != key }
                        }
                        if (matches.isNotEmpty()) {
                            val label = if (garage.isBlank()) "Recent vehicles" else "Matching vehicles"
                            val choices = remember(matches) { matches.map { it.recentChoice() } }
                            fun useVehicle(index: Int) {
                                garage = matches[index].garageNumber
                                operator = matches[index].operatorId.takeIf { it.isNotBlank() }
                            }
                            if (matches.size <= 3 && choices.all { it.title.length <= 16 }) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                                PillRow {
                                    choices.forEachIndexed { index, choice -> Pill(choice.title, false, { useVehicle(index) }) }
                                }
                            } else {
                                ChoiceButton(label, "$label · ${matches.size}", choices, onChoose = ::useVehicle)
                            }
                        }
                    }
                    if (suggestion != null && suggestion.lineNumber.isNotBlank() && line != suggestion.lineNumber) {
                        Pill("Use line " + suggestion.lineNumber, false, {
                            val next = NetworkLine(suggestion.lineNumber, suggestion.lineTitle, mode, suggestion.routeId)
                            if (line.isNotBlank() && (boarding != null || exit != null)) suggestedLine = next
                            else useLine(next)
                        })
                    }
                    PresetField(if (train) "Rail corridor" else "Line", line, { number ->
                        if (lines.any { it.number == line && it.title == title }) title = ""
                        line = number.take(50)
                        routeId = ""
                    }, lines.map { listOf(it.number, routeSubtitle(it.number, it.title)).filter(String::isNotBlank).joinToString(" · ") },
                        selected = lines.indexOfFirst { it.number == line && it.title == title }) {
                        line = lines[it].number
                        title = lines[it].title
                        routeId = lines[it].routeId
                    }
                    if (routeSubtitle(line, title).isNotBlank() && !showExtras) {
                        Text(title, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                    }
                    if (allowOpen) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(keepOpen, role = Role.Checkbox, onValueChange = { keepOpen = it }),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = keepOpen, onCheckedChange = null)
                            Text("Keep log open · Boarded $clock", Modifier.padding(start = 10.dp),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (stopUpFront) {
                        StationSelector(boardingEndpoint, line, boarding, exit, city, mode) { boarding = it }
                        if (boarding == null) ClosestStations(city, mode, line) { boarding = it }
                    }
                    PresetField("Make / model", model, { overrides = overrides.copy(model = FieldValue(it.take(200), "Manual")) }, models, personal) {
                        overrides = overrides.copy(model = FieldValue(models[it], "Fleet picker"))
                    }
                    val blankSavedModel = model.isBlank() && modelField.source == "Saved entry"
                    if (!blankSavedModel && (model.isNotBlank() || overrides.model != null)) {
                        FieldOrigin("Model", modelField.source, overrides.model != null) { overrides = overrides.resetModel() }
                    } else if (blankSavedModel && (record != null || suggestion != null || train)) {
                        TextButton(onClick = { overrides = overrides.resetModel() }) { Text("Use suggested model") }
                    }
                    if (model.isNotBlank() && models.none { it.equals(model.trim(), ignoreCase = true) }) {
                        TextButton(onClick = {
                            val name = model.trim()
                            runCatching {
                                val current = repo.networkPreferences()
                                require(city in current.enabled)
                                if (city == BG) {
                                    if (current.models.none { it.equals(name, ignoreCase = true) }) {
                                        repo.saveNetworks(current.copy(models = current.models + name))
                                    }
                                } else {
                                    val values = repo.loadBusModels()
                                    if (values.none { it.equals(name, ignoreCase = true) }) repo.saveBusModels(values + name)
                                }
                            }.onSuccess {
                                presetRevision++
                                refreshPresets()
                                Toast.makeText(context, "Model saved to personal presets", Toast.LENGTH_SHORT).show()
                            }.onFailure { Toast.makeText(context, "Could not save this preset", Toast.LENGTH_LONG).show() }
                        }) { Text("Add to my " + cityName(city) + " models") }
                    }
                    if (showSize) {
                        val blankSavedSize = size.isBlank() && sizeField.source == "Saved entry"
                        FieldOrigin("Size", if (blankSavedSize) "Unknown" else sizeField.source,
                            overrides.size != null && (!blankSavedSize || model.isNotBlank() || suggestion != null)) {
                            overrides = overrides.resetSize()
                        }
                        PillRow {
                            val sizes = fleet?.sizes ?: listOf("Single", "Double")
                            (listOf("") + sizes + size).distinct().forEach { option ->
                                Pill(option.ifEmpty { "Unknown" }, size == option, {
                                    overrides = overrides.copy(size = FieldValue(option, "Manual"))
                                })
                            }
                        }
                    }
                    if (!showNumber) {
                        TextButton(onClick = { showNumber = true; requestNumberFocus = true }) {
                            Text(if (train) "Add train marking" else "Add garage number")
                        }
                    }
                    val hours = listOf(time, exitTime).filter { it.isNotBlank() }.joinToString(" → ")
                    val stopNames = listOfNotNull(boarding?.nameSnapshot, exit?.nameSnapshot).joinToString(" → ")
                    val timing = listOf(date, hours, stopNames).filter { it.isNotBlank() }.joinToString(" · ")
                    DetailToggle(
                        if (kind == "sighting") "Date, time and stop" else "Date, times and stops",
                        if (timingValid) timing + if (exitNextDay) " (+1 day)" else "" else "Check the date and times",
                        showTiming, error = !timingValid
                    ) { showTiming = !showTiming }
                    if (showTiming) {
                        OutlinedTextField(
                            date, { date = it }, label = { Text("Date") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), colors = telemetryFieldColors(),
                            isError = day == null,
                            supportingText = when {
                                day == null -> ({ Text("Enter a valid date in yyyy-MM-dd format.") })
                                normalizedDay == null -> ({ Text("The imported date will be kept unless you replace it.") })
                                else -> null
                            },
                            trailingIcon = {
                                TextButton(onClick = {
                                    val selectedDay = normalizeRideDate(date.take(10)) ?: currentRideDateTime().first
                                    val (year, month, dayOfMonth) = selectedDay.split("-").map(String::toInt)
                                    DatePickerDialog(context, { _, y, m, d ->
                                        date = String.format(Locale.ROOT, "%04d-%02d-%02d", y, m + 1, d)
                                    }, year, month - 1, dayOfMonth).show()
                                }) { Text("Pick") }
                            }
                        )
                        RideTimeField(if (kind == "ride") "Boarding time" else "Time seen", time) { time = it }
                        if (kind != "sighting" || exitTime.isNotEmpty() || exit != null) {
                            RideTimeField("Exit time", exitTime) { exitTime = it }
                            if (kind == "ride" && !clock.isNullOrEmpty() && !end.isNullOrEmpty()) {
                                if (earlierExit) {
                                    Row(
                                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(exitNextDay, role = Role.Switch, onValueChange = { exitNextDay = it }),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Exit next day", modifier = Modifier.weight(1f))
                                        Switch(checked = exitNextDay, onCheckedChange = null)
                                    }
                                }
                                when {
                                    earlierExit && !exitNextDay -> Text(
                                        "Exit is earlier than boarding. Check the times or confirm a next-day exit to include this ride in time totals.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    end == clock -> Text(
                                        "Boarding and exit times match. This ride won’t count toward time totals.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    else -> TravelInsights.durationLabel(clock, end, earlierExit && exitNextDay).takeIf { it.isNotEmpty() }?.let {
                                        Text("Ride duration · $it", color = Tokens.PrimaryLight)
                                    }
                                }
                            }
                        }
                        if (!stopUpFront) {
                            StationSelector(boardingEndpoint, line, boarding, exit, city, mode) { boarding = it }
                            if (!editing && boarding == null) ClosestStations(city, mode, line) { boarding = it }
                        }
                        if (kind != "sighting" || exit != null) {
                            StationSelector(StationEndpoint.EXIT, line, exit, boarding, city, mode) { exit = it }
                        }
                        StationOrderHint(boarding, exit)
                        if (boarding != null || exit != null) {
                            Text("Changing lines keeps your stations. Check the route or choose All stations for a detour.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    val extraFields = when {
                        train -> "Operator, service number and line name"
                        city == BG -> "Operator and line name"
                        else -> "Line name"
                    }
                    val extras = listOf(operatorName, service.takeIf { it.isNotBlank() }?.let { "Service $it" }.orEmpty())
                        .filter(String::isNotBlank).joinToString(" · ")
                    DetailToggle(extraFields, extras, showExtras) { showExtras = !showExtras }
                    if (showExtras) {
                        OutlinedTextField(
                            title, { title = it.take(300) }, label = { Text("Line name") }, singleLine = true,
                            colors = telemetryFieldColors(), modifier = Modifier.fillMaxWidth()
                        )
                        if (city == BG) {
                            val operators = ((fleet?.models?.filter { it.mode == mode }?.map { it.operatorId }
                                ?: Fleet.vehicles.filter { it.mode == mode }.map { it.operatorId }) +
                                suggestions.map { it.operatorId }).filter { it.isNotBlank() }.distinct()
                            PresetField("Operator", operatorName, { operator = it.take(100) }, operators) { operator = operators[it] }
                            if (train) OutlinedTextField(service, { service = it.take(50) },
                                label = { Text("Service number (optional)") }, singleLine = true,
                                colors = telemetryFieldColors(), modifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (!editing && (eligible.size > 1 || !validTarget || compact)) {
                        Text("Collection", style = MaterialTheme.typography.labelMedium)
                        CollectionChoice(eligible, journalId, city) { journalId = it }
                    }
                }
            }
        }
    }

    change?.let { (nextCity, nextMode) ->
        AlertDialog(onDismissRequest = { change = null },
            title = { Text("Switch to ${cityName(nextCity)} · ${Fleet.modeLabel(nextMode)}?") },
            text = { Text("This clears the vehicle number, model, size, operator, service, line and stations. Your date and times stay.") },
            confirmButton = { TextButton(onClick = { switch(nextCity, nextMode) }) { Text("Switch") } },
            dismissButton = { TextButton(onClick = { change = null }) { Text("Cancel") } })
    }

    suggestedLine?.let { next ->
        AlertDialog(onDismissRequest = { suggestedLine = null },
            title = { Text("Replace line $line with ${next.number}?") },
            text = { Text("Your chosen stations will stay. Check that the direction still matches.") },
            confirmButton = { TextButton(onClick = { useLine(next) }) { Text("Replace line") } },
            dismissButton = { TextButton(onClick = { suggestedLine = null }) { Text("Keep line") } })
    }

    if (convert) {
        AlertDialog(
            onDismissRequest = { convert = false },
            title = { Text("Change this open ride to a sighting?") },
            text = { Text("Saving will end the open ride and remove it from ride statistics.") },
            confirmButton = { TextButton(onClick = { kind = "sighting"; convert = false }) { Text("Change to sighting") } },
            dismissButton = { TextButton(onClick = { convert = false }) { Text("Keep ride") } }
        )
    }
    if (deleting && onDelete != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete $entryLabel?") },
            text = { Text("Remove ${initial.logHeading} on ${initial.dateOfSighting} from $collection?") },
            confirmButton = { TextButton(onClick = onDelete) { Text("Delete $entryLabel", color = Tokens.Danger) } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } }
        )
    }
}

/** Keep the same text-field subtree and focus when the IME leaves only one row in landscape. */
@Composable
internal fun EntryLayout(actions: @Composable (Boolean) -> Unit, form: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        val short = maxHeight < 165.dp
        Layout(content = { Column { actions(short) }; form() }) { children, bounds ->
            val bar = children[0].measure(bounds.copy(minWidth = 0, minHeight = 0))
            val formWidth = if (short) bounds.maxWidth - bar.width else bounds.maxWidth
            val formHeight = if (short) bounds.maxHeight else bounds.maxHeight - bar.height
            val body = children[1].measure(androidx.compose.ui.unit.Constraints.fixed(formWidth, formHeight))
            layout(bounds.maxWidth, bounds.maxHeight) {
                bar.placeRelative(if (short) formWidth else 0, if (short) (bounds.maxHeight - bar.height) / 2 else 0)
                body.placeRelative(0, if (short) 0 else bar.height)
            }
        }
    }
}

@Composable
private fun DetailToggle(title: String, detail: String, open: Boolean, error: Boolean = false, toggle: () -> Unit) {
    Panel(onClick = toggle, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (detail.isNotBlank() && (!open || error)) {
                    Text(detail, color = if (error) Tokens.Danger else Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                }
            }
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = if (open) "Collapse" else "Expand")
        }
    }
}

@Composable
private fun VehicleSummary(model: FieldValue, size: FieldValue, operator: String, showSize: Boolean) {
    Panel(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Text(model.value.ifBlank { "Unknown model" }, style = MaterialTheme.typography.titleMedium)
        val details = listOf(operator, if (showSize) size.value else "", model.source.takeIf { model.value.isNotBlank() }.orEmpty())
            .filter { it.isNotBlank() }.joinToString(" · ")
        if (details.isNotEmpty()) {
            Text(details, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun FieldOrigin(label: String, source: String, canReset: Boolean, onReset: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (source == "Unknown") label else "$label · $source", Modifier.weight(1f), color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
        if (canReset) {
            TextButton(onClick = onReset) { Text("Reset ${label.lowercase()}", color = Tokens.Eyebrow) }
        }
    }
}

@Composable
private fun PresetField(
    label: String, value: String, onChange: (String) -> Unit, options: List<String>,
    personalModels: List<String> = emptyList(), selected: Int = options.indexOf(value), onChoose: (Int) -> Unit
) {
    val focus = LocalFocusManager.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value, onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            trailingIcon = {
                IconButton(onClick = { focus.clearFocus(); expanded = true }) {
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose $label")
                }
            },
            colors = telemetryFieldColors()
        )
        if (expanded) {
            val choices = remember(options, personalModels) {
                options.map { name ->
                    Choice(name, if (personalModels.any { it.equals(name, true) }) "Personal model" else "")
                }
            }
            ChoiceDialog("Choose $label", choices, selected, { expanded = false },
                if (label == "Make / model") "No matching model. Type a name in the entry or add it in Settings."
                else "No matches. Try a different search.") {
                onChoose(it)
                expanded = false
            }
        }
    }
}

@Composable
internal fun RideTimeField(label: String, value: String, onValueChange: (String) -> Unit) {
    val context = LocalContext.current
    val clock = normalizeRideTime(value)
    OutlinedTextField(
        value, onValueChange, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth(), colors = telemetryFieldColors(),
        placeholder = { Text("HH:mm:ss") }, isError = clock == null,
        supportingText = if (clock == null) ({ Text("Enter HH:mm or HH:mm:ss.") }) else null
    )
    PillRow {
        Pill("Pick time", false, {
            val (hour, minute) = clock.orEmpty().ifEmpty { currentRideDateTime().second }.split(":").map(String::toInt)
            TimePickerDialog(context, { _, h, m -> onValueChange(String.format(Locale.ROOT, "%02d:%02d", h, m)) }, hour, minute, true).show()
        })
        Pill("Now", false, { onValueChange(currentRideDateTime().second) })
        if (value.isNotEmpty()) Pill("Clear", false, { onValueChange("") })
    }
}
