package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import com.losmi.findmybus.cloud.OfflineJournalStore
import com.losmi.findmybus.data.PreferencesRepository
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.cloud.AppCloudServices
import com.losmi.findmybus.cloud.AuthState
import com.losmi.findmybus.cloud.ConflictView
import com.losmi.findmybus.cloud.JournalVersion
import com.losmi.findmybus.cloud.SyncStatus
import com.losmi.findmybus.cloud.PublicSettings
import com.losmi.findmybus.data.cities
import com.losmi.findmybus.data.cityName
import kotlinx.coroutines.CancellationException
import com.losmi.findmybus.ui.components.Eyebrow
import com.losmi.findmybus.ui.components.Hairline
import com.losmi.findmybus.ui.components.Panel
import com.losmi.findmybus.ui.components.PrimaryButton
import com.losmi.findmybus.ui.components.TelemetryIcons
import com.losmi.findmybus.ui.components.telemetryFieldColors
import com.losmi.findmybus.ui.theme.Tokens
import com.losmi.findmybus.ui.theme.monoStyle
import kotlinx.coroutines.launch

@Composable
fun CloudSyncSettings(
    selectedJournalId: String?,
    onDataChanged: () -> Unit
) {
    val cloud = AppCloudServices.cloud
    val auth by cloud.authState.collectAsState()
    val status by cloud.syncStatus.collectAsState()
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember(auth) { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var showRegister by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val guestDetail = LocalNetworks.current.logDetail
    var registerDetail by remember(showRegister, guestDetail) { mutableStateOf(guestDetail) }
    var confirmSignOut by remember(auth) { mutableStateOf(false) }
    var history by remember(auth) { mutableStateOf<List<JournalVersion>>(emptyList()) }
    var showHistory by remember(auth) { mutableStateOf(false) }
    var conflictRefresh by remember { mutableIntStateOf(0) }
    val conflicts = remember(auth, status, conflictRefresh) { cloud.conflictViews() }

    fun signOut() {
        confirmSignOut = false
        AppCloudServices.stopRealtime()
        cloud.signOut()
        email = ""
        password = ""
        displayName = ""
        message = null
        history = emptyList()
        onDataChanged()
    }

    fun resolve(conflict: ConflictView, choice: String) {
        busy = true
        scope.launch {
            runCatching { cloud.resolveConflict(conflict.id, choice) }
                .onSuccess { message = null; onDataChanged() }
                .onFailure { message = it.message }
            conflictRefresh++
            busy = false
        }
    }

    Panel {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor(status))
                )
                Spacer(Modifier.width(10.dp))
                Text(statusLabel(status), color = Tokens.TextSoft, style = monoStyle(12, FontWeight.Normal), modifier = Modifier.weight(1f))
            }

            if (!AppCloudServices.isConfigured) {
                Text(
                    "Cloud sync is not configured. Check POCKETBASE_URL in the root .env file.",
                    color = Tokens.Warning
                )
            } else when (val state = auth) {
                AuthState.Guest -> {
                    Text(
                        "Optional. Sign in to back up rides and keep them in sync across devices.",
                        color = Tokens.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, colors = telemetryFieldColors(), modifier = Modifier.fillMaxWidth())
                    if (showRegister) {
                        OutlinedTextField(displayName, { displayName = it }, label = { Text("Display name") }, singleLine = true, colors = telemetryFieldColors(), modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(
                        password, { password = it }, label = { Text("Password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), colors = telemetryFieldColors(), modifier = Modifier.fillMaxWidth()
                    )
                    if (showRegister) LogDetailSelector(registerDetail, enabled = !busy) { registerDetail = it }
                    Column(Modifier.fillMaxWidth()) {
                        PrimaryButton(if (showRegister) "Create account" else "Sign in", modifier = Modifier.fillMaxWidth(), enabled = !busy && email.isNotBlank() && password.length >= 8, onClick = {
                            busy = true
                            scope.launch {
                                runCatching {
                                    if (showRegister) {
                                        val choice = registerDetail
                                        cloud.register(email.trim(), password, displayName.trim(), choice)
                                        showRegister = false
                                        message = "Account created. Check your email, verify it, then sign in."
                                        if (cloud.activeNamespace == OfflineJournalStore.GUEST_NAMESPACE && choice != guestDetail) {
                                            runCatching {
                                                val repo = PreferencesRepository(context)
                                                repo.saveNetworks(repo.networkPreferences().copy(logDetail = choice))
                                                onDataChanged()
                                            }.onFailure { message += " Couldn’t update the guest setting on this device." }
                                        }
                                    } else {
                                        cloud.signIn(email.trim(), password)
                                        AppCloudServices.startRealtime()
                                        onDataChanged()
                                    }
                                }.onFailure { message = it.message }.also { busy = false }
                            }
                        })
                        TextButton(enabled = !busy, onClick = { showRegister = !showRegister }) { Text(if (showRegister) "Use sign in" else "Create account") }
                    }
                    TextButton(onClick = {
                        if (email.isBlank()) message = "Enter your email first" else scope.launch {
                            runCatching { cloud.requestPasswordReset(email.trim()) }
                                .onSuccess { message = "Password reset email requested." }
                                .onFailure { message = it.message }
                        }
                    }) { Text("Forgot password?") }
                }
                is AuthState.SignedIn -> {
                    Text(state.user.email, color = Tokens.Text, style = monoStyle(14))
                    if (!state.user.verified) {
                        Text("Verify your email before syncing.", color = Tokens.Warning)
                        TextButton(onClick = { scope.launch {
                            runCatching { cloud.requestVerification(state.user.email) }
                                .onSuccess { message = "Verification email requested." }
                                .onFailure { message = it.message }
                        } }) { Text("Resend verification") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        PrimaryButton(if (state.user.verified) "Sync now" else "Check verification", icon = TelemetryIcons.Sync, enabled = !busy, onClick = {
                            busy = true
                            message = null
                            scope.launch {
                                runCatching { cloud.sync() }
                                    .onSuccess { conflictRefresh++; onDataChanged() }
                                    .onFailure { message = it.message }
                                busy = false
                            }
                        })
                        TextButton(enabled = !busy, onClick = {
                            if (cloud.hasPendingChanges()) confirmSignOut = true else signOut()
                        }) { Text("Sign out") }
                    }
                    if (state.user.verified && selectedJournalId != null) {
                        TextButton(onClick = {
                            busy = true
                            scope.launch {
                                runCatching { cloud.history(selectedJournalId) }
                                    .onSuccess { history = it; showHistory = true }
                                    .onFailure { message = it.message }
                                busy = false
                            }
                        }) { Text("Version history") }
                    }
                    if (state.user.verified) key(state.user.id) {
                        PublicSharing()
                    }
                    if (conflicts.isNotEmpty()) {
                        Eyebrow("Conflicts · ${conflicts.size}", color = Tokens.Warning)
                        Text(
                            "These changes clashed with another device. Pick which version to keep.",
                            color = Tokens.TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        conflicts.forEach { conflict ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Hairline()
                                Spacer(Modifier.height(6.dp))
                                Text(conflict.title, color = Tokens.Text, style = monoStyle(14))
                                Text(conflict.detail, color = Tokens.TextSoft, style = MaterialTheme.typography.bodySmall)
                                Text("This device: ${conflict.localSummary}", color = Tokens.TextMuted, style = monoStyle(11, FontWeight.Normal))
                                Text("Cloud: ${conflict.cloudSummary}", color = Tokens.TextMuted, style = monoStyle(11, FontWeight.Normal))
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TextButton(enabled = !busy, onClick = { resolve(conflict, "local") }) {
                                        Text(if (conflict.localDeleted) "Delete it" else "Keep mine")
                                    }
                                    TextButton(enabled = !busy, onClick = { resolve(conflict, "cloud") }) {
                                        Text(if (conflict.cloudDeleted) "Keep deleted" else if (conflict.localDeleted) "Keep it" else "Keep cloud")
                                    }
                                    if (conflict.canDelete && !conflict.localDeleted && !conflict.cloudDeleted) {
                                        TextButton(enabled = !busy, onClick = { resolve(conflict, "delete") }) {
                                            Text("Delete", color = Tokens.Danger)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Tokens.Primary, trackColor = Tokens.BorderMuted)
            message?.let { Text(it, color = Tokens.Warning, style = MaterialTheme.typography.bodySmall) }
        }
    }

    if (confirmSignOut) AlertDialog(
        onDismissRequest = { confirmSignOut = false },
        title = { Text("Discard unsynced changes?") },
        text = { Text("Signing out removes this account’s data from this device. To keep your changes, cancel and sync first.") },
        confirmButton = {
            TextButton(onClick = ::signOut) { Text("Discard and sign out", color = Tokens.Danger) }
        },
        dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } }
    )

    if (showHistory) AlertDialog(
        onDismissRequest = { showHistory = false },
        title = { Text("Version history") },
        text = {
            Column {
                if (history.isEmpty()) Text("No cloud versions yet.")
                history.forEach { version ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("v${version.version} · ${version.reason}\n${version.created}", modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            showHistory = false
                            scope.launch {
                                runCatching { cloud.restoreVersion(version.id) }
                                    .onSuccess { onDataChanged() }
                                    .onFailure { message = it.message }
                            }
                        }) { Text("Restore") }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { showHistory = false }) { Text("Close") } }
    )
}

@Composable
private fun PublicSharing() {
    val cloud = AppCloudServices.cloud
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<PublicSettings?>(null) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }

    LaunchedEffect(loading) {
        if (!loading) return@LaunchedEffect
        error = null
        try {
            profile = cloud.publicSettings()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load sharing settings."
        } finally {
            loading = false
        }
    }

    fun update(value: PublicSettings) {
        profile = value
        saved = false
        error = null
    }

    Hairline()
    Eyebrow("Public statistics")
    Text(
        "Share totals, recent logs and leaderboard rankings on the web. Hiding a city in this app does not change its public visibility.",
        color = Tokens.TextMuted, style = MaterialTheme.typography.bodySmall
    )
    if (loading || saving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Tokens.Primary)
    val current = profile
    if (current != null) {
        OutlinedTextField(
            current.username, { update(current.copy(username = it.lowercase())) },
            label = { Text("Public username") }, singleLine = true, enabled = !saving,
            colors = telemetryFieldColors(), modifier = Modifier.fillMaxWidth()
        )
        SharingRow("Public profile", current.isPublic, !saving) { update(current.copy(isPublic = it)) }
        if (current.isPublic) {
            for (city in cities) {
                val shared = current.publicNetworks
                SharingRow("Share " + cityName(city), city in shared, !saving) { checked ->
                    update(current.copy(publicNetworks = if (checked) shared + city else shared - city))
                }
            }
        }
        PrimaryButton("Save sharing settings", enabled = !saving, onClick = {
            saving = true
            saved = false
            error = null
            scope.launch {
                try {
                    profile = cloud.savePublicSettings(current)
                    saved = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.message ?: "Could not save sharing settings."
                } finally {
                    saving = false
                }
            }
        })
        if (saved) Text(if (current.isPublic) "Public statistics updated." else "Your profile is private.",
            color = Tokens.Success, style = MaterialTheme.typography.bodySmall)
    }
    error?.let {
        Text(it, color = Tokens.Warning, style = MaterialTheme.typography.bodySmall)
        if (current == null) TextButton(onClick = { loading = true }) { Text("Retry") }
    }
}

@Composable
private fun SharingRow(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Tokens.Text, modifier = Modifier.weight(1f))
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun statusColor(status: SyncStatus) = when (status) {
    SyncStatus.Disabled -> Tokens.TextMuted
    SyncStatus.Idle -> Tokens.PrimaryLight
    SyncStatus.Syncing -> Tokens.Accent
    is SyncStatus.Error -> Tokens.Danger
    is SyncStatus.Synced -> Tokens.Success
}

private fun statusLabel(status: SyncStatus) = when (status) {
    SyncStatus.Disabled -> "Local only"
    SyncStatus.Idle -> "Ready to sync"
    SyncStatus.Syncing -> "Syncing…"
    is SyncStatus.Error -> status.message
    is SyncStatus.Synced -> "Last synced ${status.at}"
}
