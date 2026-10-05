package com.losmi.findmybus.cloud

import com.losmi.findmybus.model.LineOption
import com.losmi.findmybus.util.JournalCodec
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class JournalSyncBridge(
    private val local: OfflineJournalStore,
    private val cloud: CloudSyncRepository,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false }
) {
    fun loadJournalsJson(): String = JournalCodec.encodeJournals(local.loadJournals(cloud.activeNamespace))

    @Throws(Exception::class)
    fun saveJournalsJson(value: String, queueChanges: Boolean = true) {
        local.replaceJournals(
            cloud.activeNamespace,
            JournalCodec.decodeJournals(value),
            queueChanges && cloud.authState.value is AuthState.SignedIn
        )
    }

    fun loadSettingsJson(): String {
        val value = local.loadSettings(cloud.activeNamespace) ?: return "{}"
        return json.encodeToString(BridgeSettings(value.defaultJournalId, value.lineOptions, value.busModels))
    }

    @Throws(Exception::class)
    fun saveSettingsJson(value: String, queueChanges: Boolean = true) {
        val decoded = json.decodeFromString<BridgeSettings>(value)
        local.saveSettings(
            cloud.activeNamespace,
            LocalSettings(decoded.defaultJournalId, decoded.lineOptions, decoded.busModels),
            queueChanges && cloud.authState.value is AuthState.SignedIn
        )
    }

    fun isSignedIn() = cloud.authState.value is AuthState.SignedIn
    fun isVerified() = (cloud.authState.value as? AuthState.SignedIn)?.user?.verified == true
    fun email() = (cloud.authState.value as? AuthState.SignedIn)?.user?.email ?: ""
    fun statusText() = when (val status = cloud.syncStatus.value) {
        SyncStatus.Disabled -> "Local only"
        SyncStatus.Idle -> "Ready to sync"
        SyncStatus.Syncing -> "Syncing…"
        is SyncStatus.Error -> status.message
        is SyncStatus.Synced -> "Last synced ${status.at}"
    }

    @Throws(Exception::class) suspend fun restoreSession() = cloud.restoreSession()
    @Throws(Exception::class) suspend fun register(email: String, password: String, displayName: String) { cloud.register(email, password, displayName) }
    @Throws(Exception::class) suspend fun signIn(email: String, password: String) = cloud.signIn(email, password)
    @Throws(Exception::class) suspend fun sync() = cloud.sync()
    @Throws(Exception::class) suspend fun watchRealtime() = cloud.watchRealtime()
    @Throws(Exception::class) suspend fun requestVerification(email: String) = cloud.requestVerification(email)
    @Throws(Exception::class) suspend fun requestPasswordReset(email: String) = cloud.requestPasswordReset(email)
    fun signOut() = cloud.signOut()

    fun conflictsJson(): String = json.encodeToString(local.conflicts(cloud.activeNamespace))
    fun conflictViewsJson(): String = json.encodeToString(cloud.conflictViews())
    @Throws(Exception::class) suspend fun resolveConflict(id: String, choice: String) = cloud.resolveConflict(id, choice)
    @Throws(Exception::class) suspend fun historyJson(journalId: String): String = json.encodeToString(cloud.history(journalId))
    @Throws(Exception::class) suspend fun restoreVersion(id: String) = cloud.restoreVersion(id)
}

@kotlinx.serialization.Serializable
private data class BridgeSettings(
    val defaultJournalId: String?,
    val lineOptions: List<LineOption>,
    val busModels: List<String>
)
