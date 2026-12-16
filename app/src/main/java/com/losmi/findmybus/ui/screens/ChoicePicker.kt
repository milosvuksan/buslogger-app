package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.view.WindowManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.losmi.findmybus.data.cityName
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.transit.stationSearchText
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.telemetryFieldColors
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.util.BusSuggestion

internal data class Choice(val title: String, val detail: String = "") {
    val search by lazy { stationSearchText("$title $detail") }
}

/** Preserve original indices even for identical labels and Latin/Cyrillic search matches. */
internal fun List<Choice>.matchingIndices(query: String): List<Int> {
    if (query.isBlank()) return indices.toList()
    val terms = stationSearchText(query).split(' ').filter(String::isNotBlank)
    if (terms.isEmpty()) return indices.filter { query.trim() in this[it].title }
    return indices.filter { index -> terms.all { it in this[index].search } }
}

internal fun BusSuggestion.recentChoice() = Choice(
    listOf(garageNumber, operatorId).filter(String::isNotBlank).joinToString(" · "),
    listOf(model, lineNumber.takeIf(String::isNotBlank)?.let { "Line $it" }.orEmpty())
        .filter(String::isNotBlank).joinToString(" · ")
)

@Composable
internal fun CollectionChoice(
    journals: List<Journal>,
    selectedId: String?,
    city: String? = null,
    includeAll: Boolean = false,
    onSelect: (String) -> Unit
) {
    val choices = remember(journals, includeAll, city) {
        buildList {
            if (includeAll) add(Choice("All collections", entryCount(journals.sumOf { it.entries.size })))
            journals.forEach { journal ->
                val count = if (city == null) journal.entries.size else journal.entries.count { it.networkId == city }
                val scope = if (journal.networkId.isBlank()) "Mixed" else cityName(journal.networkId)
                add(Choice(journal.name, "$scope · ${entryCount(count)}"))
            }
        }
    }
    val offset = if (includeAll) 1 else 0
    val index = journals.indexOfFirst { it.id == selectedId } + offset
    val selected = choices.getOrNull(index)
    ChoiceButton("Choose collection", selected?.title ?: "Choose collection", choices, index) {
        onSelect(journals.getOrNull(it - offset)?.id.orEmpty())
    }
}

private fun entryCount(count: Int) = if (count == 1) "1 entry" else "$count entries"

@Composable
internal fun ChoiceButton(
    label: String,
    value: String,
    choices: List<Choice>,
    selected: Int = -1,
    onChoose: (Int) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    OutlinedButton(
        onClick = { focus.clearFocus(); open = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { onClick(label, null) },
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(value, Modifier.weight(1f), color = Tokens.PrimaryLight)
        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
    }
    if (open) ChoiceDialog(label, choices, selected, { open = false }) {
        open = false
        onChoose(it)
    }
}

@Composable
internal fun ChoiceDialog(
    title: String,
    choices: List<Choice>,
    selected: Int,
    onDismiss: () -> Unit,
    noMatch: String = "No matches",
    onChoose: (Int) -> Unit
) {
    KeyboardSafeDialog(onDismiss) {
        Surface(Modifier.fillMaxSize().semantics { paneTitle = title }, color = Tokens.Bg) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 10.dp)) {
                val focus = LocalFocusManager.current
                var query by remember { mutableStateOf("") }
                val matches = remember(choices, query) { choices.matchingIndices(query) }
                val start = if (query.isBlank()) selected.coerceAtLeast(0) else 0
                val state = rememberLazyListState(start)
                LaunchedEffect(query, selected) { state.scrollToItem(start) }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Cancel") }
                    OutlinedTextField(
                        query, { query = it }, label = { Text(title) }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        colors = telemetryFieldColors(), modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        trailingIcon = if (query.isNotEmpty()) ({
                            IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear search") }
                        }) else null
                    )
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = state) {
                    if (matches.isEmpty()) item {
                        Text(noMatch, Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    items(matches, key = { it }) { index ->
                        val option = choices[index]
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .selectable(index == selected, role = Role.RadioButton, onClick = { onChoose(index) })
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(index == selected, onClick = null)
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Text(option.title, color = if (index == selected) Tokens.PrimaryLight else Tokens.Text)
                                if (option.detail.isNotBlank()) {
                                    Text(option.detail, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Hairline()
                    }
                }
            }
        }
    }
}

/** The platform's default dialog pan would move the fixed actions under the status bar.
 * Compose consumes the keyboard inset inside each dialog instead. */
@Composable
internal fun KeyboardSafeDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            if (window != null) {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    // Floating dialogs otherwise lose both system bars from the reported IME inset.
                    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
                    window.attributes = window.attributes.apply { fitInsetsTypes = 0 }
                } else {
                    @Suppress("DEPRECATION")
                    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                }
            }
        }
        content()
    }
}
