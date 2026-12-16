package com.losmi.findmybus.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.losmi.findmybus.ui.theme.Tokens
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.losmi.findmybus.R
import com.losmi.findmybus.model.BusFilterState
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.LoggedFilter

private val DarkSurface: Color @Composable get() = Tokens.Surface
private val AccentBlue: Color @Composable get() = Tokens.Primary
private val AccentOrange: Color @Composable get() = Tokens.PrimaryLight
private val CardBg: Color @Composable get() = Tokens.SurfaceAlt
private val ChipSelectedBg: Color @Composable get() = Tokens.Primary
private val ChipUnselectedBg: Color @Composable get() = Tokens.Bg

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun BusFilterBottomSheet(
    filterState: BusFilterState,
    onFilterChange: (BusFilterState) -> Unit,
    onDismiss: () -> Unit,
    availableLines: List<Pair<String, String>> = emptyList(),
    journals: List<Journal> = emptyList(),
    showProximity: Boolean = true,
    showLoggedFilter: Boolean = true,
    showJournalExclusion: Boolean = true,
    showLineFilter: Boolean = true,
    showModelFilter: Boolean = false,
    showSizeFilter: Boolean = false,
    availableModels: List<String> = emptyList(),
    availableSizes: List<String> = emptyList()
) {
    val locationPermissions = rememberMultiplePermissionsState(
        permissions = listOf(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        )
    )

    Dialog(
        onDismissRequest = { },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = 120.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(),
            color = DarkSurface,
            shape = RoundedCornerShape(12.dp)
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 32.dp)
                .verticalScroll(rememberScrollState())
                .animateContentSize()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Filters",
                    color = Tokens.Text,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (filterState.activeFilterCount > 0) {
                        TextButton(
                            onClick = {
                                onFilterChange(BusFilterState())
                            }
                        ) {
                            Text("Clear All", color = AccentOrange, fontSize = 14.sp)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "Close", tint = Tokens.Text)
                    }
                }
            }

            if (filterState.activeFilterCount > 0) {
                Text(
                    "${filterState.activeFilterCount} active filter${if (filterState.activeFilterCount > 1) "s" else ""}",
                    color = Tokens.PrimaryLight,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            FilterSectionHeader("Search")
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = filterState.searchQuery,
                onValueChange = { onFilterChange(filterState.copy(searchQuery = it)) },
                placeholder = { Text("Search by garage, line, or name...", color = Tokens.TextMuted) },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Tokens.Text),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentBlue,
                    unfocusedBorderColor = Tokens.Border,
                    cursorColor = AccentBlue,
                    focusedContainerColor = CardBg,
                    unfocusedContainerColor = CardBg
                ),
                singleLine = true,
                trailingIcon = {
                    if (filterState.searchQuery.isNotBlank()) {
                        IconButton(onClick = { onFilterChange(filterState.copy(searchQuery = "")) }) {
                            Icon(Icons.Filled.Close, "Clear", tint = Tokens.TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            )

            if (showLineFilter && availableLines.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                FilterSectionHeader("Filter by Line")
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableLines.forEach { (lineNum, lineTitle) ->
                        val isSelected = lineNum in filterState.selectedLines
                        FilterChipCustom(
                            label = lineNum,
                            subtitle = lineTitle,
                            selected = isSelected,
                            onClick = {
                                val newLines = if (isSelected) {
                                    filterState.selectedLines - lineNum
                                } else {
                                    filterState.selectedLines + lineNum
                                }
                                onFilterChange(filterState.copy(selectedLines = newLines))
                            }
                        )
                    }
                }

                if (filterState.selectedLines.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${filterState.selectedLines.size} line${if (filterState.selectedLines.size > 1) "s" else ""} selected",
                        color = Tokens.PrimaryLight,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (showLoggedFilter) {
                Spacer(modifier = Modifier.height(20.dp))
                FilterSectionHeader("Logged Status")
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LoggedFilter.entries.forEach { filter ->
                        val isSelected = filterState.loggedFilter == filter
                        val label = when (filter) {
                            LoggedFilter.ALL -> "All"
                            LoggedFilter.LOGGED -> "Logged"
                            LoggedFilter.UNLOGGED -> "Not Logged"
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clickable {
                                    onFilterChange(filterState.copy(loggedFilter = filter))
                                },
                            color = if (isSelected) AccentBlue else ChipUnselectedBg,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    label,
                                    color = if (isSelected) Color.White else Tokens.TextSoft,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                )
                            }
                        }
                    }
                }
            }

            if (showProximity) {
                Spacer(modifier = Modifier.height(20.dp))
                FilterSectionHeader("Proximity")
                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = CardBg,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Place,
                                    "Location",
                                    tint = if (filterState.proximityEnabled) AccentBlue else Tokens.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "Filter by distance",
                                    color = Tokens.Text,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Switch(
                                checked = filterState.proximityEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && !locationPermissions.allPermissionsGranted) {
                                        locationPermissions.launchMultiplePermissionRequest()
                                    }
                                    onFilterChange(filterState.copy(proximityEnabled = enabled))
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = AccentBlue,
                                    uncheckedThumbColor = Tokens.TextMuted,
                                    uncheckedTrackColor = Tokens.Bg
                                )
                            )
                        }

                        if (filterState.proximityEnabled) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.proximity_radius_km, filterState.proximityRadiusKm),
                                color = Tokens.PrimaryLight,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                            )
                            Slider(
                                value = filterState.proximityRadiusKm,
                                onValueChange = { onFilterChange(filterState.copy(proximityRadiusKm = it)) },
                                valueRange = 0.5f..10f,
                                steps = 18,
                                colors = SliderDefaults.colors(
                                    thumbColor = AccentBlue,
                                    activeTrackColor = AccentBlue,
                                    inactiveTrackColor = Tokens.Border
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("0.5 km", color = Tokens.TextMuted, fontSize = 11.sp)
                                Text("10 km", color = Tokens.TextMuted, fontSize = 11.sp)
                            }

                            if (!locationPermissions.allPermissionsGranted) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "⚠ Location permission required",
                                    color = AccentOrange,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            if (showJournalExclusion && journals.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                FilterSectionHeader("Exclude from Journals")
                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = CardBg,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    val newExcludeAll = !filterState.excludeAllJournals
                                    onFilterChange(
                                        filterState.copy(
                                            excludeAllJournals = newExcludeAll,
                                            excludeJournalIds = if (newExcludeAll) emptySet() else filterState.excludeJournalIds
                                        )
                                    )
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = filterState.excludeAllJournals,
                                onCheckedChange = { checked ->
                                    onFilterChange(
                                        filterState.copy(
                                            excludeAllJournals = checked,
                                            excludeJournalIds = if (checked) emptySet() else filterState.excludeJournalIds
                                        )
                                    )
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = AccentBlue,
                                    uncheckedColor = Tokens.TextMuted
                                )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Exclude all journals", color = Tokens.Text, fontWeight = FontWeight.Medium)
                        }

                        if (!filterState.excludeAllJournals) {
                            HorizontalDivider(color = Tokens.Border, modifier = Modifier.padding(vertical = 4.dp))

                            journals.forEach { journal ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            val newIds = if (journal.id in filterState.excludeJournalIds)
                                                filterState.excludeJournalIds - journal.id
                                            else filterState.excludeJournalIds + journal.id
                                            onFilterChange(filterState.copy(excludeJournalIds = newIds))
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = journal.id in filterState.excludeJournalIds,
                                        onCheckedChange = { checked ->
                                            val newIds = if (checked)
                                                filterState.excludeJournalIds + journal.id
                                            else filterState.excludeJournalIds - journal.id
                                            onFilterChange(filterState.copy(excludeJournalIds = newIds))
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = AccentBlue,
                                            uncheckedColor = Tokens.TextMuted
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(journal.name, color = Tokens.Text, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "${journal.entries.size} entr${if (journal.entries.size == 1) "y" else "ies"}",
                                            color = Tokens.TextMuted,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showModelFilter && availableModels.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                FilterSectionHeader("Filter by Model")
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableModels.forEach { model ->
                        val isSelected = model in filterState.selectedModels
                        FilterChipCustom(
                            label = model,
                            selected = isSelected,
                            onClick = {
                                val newModels = if (isSelected) filterState.selectedModels - model
                                               else filterState.selectedModels + model
                                onFilterChange(filterState.copy(selectedModels = newModels))
                            }
                        )
                    }
                }

                if (filterState.selectedModels.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${filterState.selectedModels.size} model${if (filterState.selectedModels.size > 1) "s" else ""} selected",
                        color = Tokens.PrimaryLight,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (showSizeFilter && availableSizes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                FilterSectionHeader("Filter by Size")
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableSizes.forEach { size ->
                        val isSelected = size in filterState.selectedSizes
                        FilterChipCustom(
                            label = size,
                            selected = isSelected,
                            onClick = {
                                val newSizes = if (isSelected) filterState.selectedSizes - size
                                              else filterState.selectedSizes + size
                                onFilterChange(filterState.copy(selectedSizes = newSizes))
                            }
                        )
                    }
                }

                if (filterState.selectedSizes.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${filterState.selectedSizes.size} size${if (filterState.selectedSizes.size > 1) "s" else ""} selected",
                        color = Tokens.PrimaryLight,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    "Apply Filters",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
        }
        }
    }
}

@Composable
private fun FilterSectionHeader(title: String) {
    Text(
        title,
        color = Tokens.TextSoft,
        style = MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp
        )
    )
}

@Composable
private fun FilterChipCustom(
    label: String,
    subtitle: String = "",
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clickable(onClick = onClick),
        color = if (selected) ChipSelectedBg else ChipUnselectedBg,
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                label,
                color = if (selected) Color.White else Tokens.TextSoft,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    color = if (selected) Color(0xCCFFFFFF) else Tokens.TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 100.dp)
                )
            }
        }
    }
}

@Composable
fun FilterBar(
    filterState: BusFilterState,
    onOpenFilter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeCount = filterState.activeFilterCount
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenFilter),
        color = if (activeCount > 0) Tokens.SurfaceAlt else Color.Transparent,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = androidx.compose.ui.res.painterResource(id = android.R.drawable.ic_menu_sort_by_size),
                    contentDescription = "Filter",
                    tint = if (activeCount > 0) Tokens.Primary else Tokens.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (activeCount > 0) "$activeCount filter${if (activeCount > 1) "s" else ""} active" else "Tap to filter",
                    color = if (activeCount > 0) Color.White else Tokens.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Text(
                if (activeCount > 0) "Edit" else "Filter",
                color = Tokens.Primary,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}

