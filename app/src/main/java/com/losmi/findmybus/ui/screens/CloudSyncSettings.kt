package com.losmi.findmybus.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.cloud.AppCloudServices
import com.losmi.findmybus.cloud.AuthState
import com.losmi.findmybus.cloud.JournalVersion
import com.losmi.findmybus.cloud.MergePreview
import com.losmi.findmybus.cloud.SyncStatus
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
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var showRegister by remember { mutableStateOf(false) }
    var mergePreview by remember { mutableStateOf<MergePreview?>(null) }
    var history by remember { mutableStateOf<List<JournalVersion>>(emptyList()) }
    var showHistory by remember { mutableStateOf(false) }
    var conflictRefresh by remember { mutableStateOf(0) }
    val conflicts = remember(auth, conflictRefresh) {
        AppCloudServices.local.conflicts(cloud.activeNamespace)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2C2C2C)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text("Cloud sync", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(statusLabel(status), color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            }

            if (!AppCloudServices.isConfigured) {
                Text(
                    "Cloud sync is not configured. Check POCKETBASE_URL in the root .env file.",
                    color = Color(0xFFFFB74D)
                )
            } else when (val state = auth) {
                AuthState.Guest -> {
                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (showRegister) {
                        OutlinedTextField(displayName, { displayName = it }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(
                        password, { password = it }, label = { Text("Password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !busy && email.isNotBlank() && password.length >= 8, onClick = {
                            busy = true
                            scope.launch {
                                runCatching {
                                    if (showRegister) {
                                        cloud.register(email.trim(), password, displayName.trim())
                                        message = "Account created. Check your email, verify it, then sign in."
                                        showRegister = false
                                    } else {
                                        mergePreview = cloud.signIn(email.trim(), password)
                                        AppCloudServices.startRealtime()
                                        onDataChanged()
                                    }
                                }.onFailure { message = it.message }.also { busy = false }
                            }
                        }) { Text(if (showRegister) "Create account" else "Sign in") }
                        TextButton(onClick = { showRegister = !showRegister }) { Text(if (showRegister) "Use sign in" else "Create account") }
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
                    Text(state.user.email, color = Color.White)
                    if (!state.user.verified) {
                        Text("Verify your email before syncing.", color = Color(0xFFFFB74D))
                        TextButton(onClick = { scope.launch {
                            runCatching { cloud.requestVerification(state.user.email) }
                                .onSuccess { message = "Verification email requested." }
                                .onFailure { message = it.message }
                        } }) { Text("Resend verification") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !busy && state.user.verified, onClick = {
                            busy = true
                            scope.launch {
                                runCatching { cloud.sync() }
                                    .onSuccess { conflictRefresh++; onDataChanged() }
                                    .onFailure { message = it.message }
                                busy = false
                            }
                        }) { Text("Sync now") }
                        TextButton(onClick = {
                            AppCloudServices.stopRealtime()
                            cloud.signOut()
                            onDataChanged()
                        }) { Text("Sign out") }
                    }
                    if (selectedJournalId != null) {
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
                    if (conflicts.isNotEmpty()) {
                        Text("Conflicts", color = Color.White, style = MaterialTheme.typography.titleSmall)
                        conflicts.forEach { conflict ->
                            Column {
                                Text("${conflict.entityType}: ${conflict.entityId}", color = Color.White)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = { scope.launch {
                                        runCatching { cloud.resolveConflict(conflict.id, "local") }
                                            .onSuccess { conflictRefresh++; onDataChanged() }
                                            .onFailure { message = it.message }
                                    } }) { Text("Keep mine") }
                                    TextButton(onClick = { scope.launch {
                                        runCatching { cloud.resolveConflict(conflict.id, "cloud") }
                                            .onSuccess { conflictRefresh++; onDataChanged() }
                                            .onFailure { message = it.message }
                                    } }) { Text("Keep cloud") }
                                }
                            }
                        }
                    }
                }
            }
            if (busy) CircularProgressIndicator()
            message?.let { Text(it, color = Color(0xFFFFB74D), style = MaterialTheme.typography.bodySmall) }
        }
    }

    mergePreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { mergePreview = null },
            title = { Text("Merge local journals?") },
            text = { Text("This device has ${preview.localJournals} local journal(s); the account has ${preview.cloudJournals}. Merge preserves both sets and deduplicates stable IDs.") },
            confirmButton = { TextButton(onClick = {
                cloud.mergeGuestData(); mergePreview = null
                scope.launch { runCatching { cloud.sync() }; onDataChanged() }
            }) { Text("Merge") } },
            dismissButton = { TextButton(onClick = { mergePreview = null }) { Text("Cloud only") } }
        )
    }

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

private fun statusLabel(status: SyncStatus) = when (status) {
    SyncStatus.Disabled -> "Local only"
    SyncStatus.Idle -> "Ready to sync"
    SyncStatus.Syncing -> "Syncing…"
    is SyncStatus.Error -> status.message
    is SyncStatus.Synced -> "Last synced ${status.at}"
}
