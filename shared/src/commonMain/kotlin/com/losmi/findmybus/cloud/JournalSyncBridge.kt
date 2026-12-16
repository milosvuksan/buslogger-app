package com.losmi.findmybus.cloud

import com.losmi.findmybus.model.LineOption
import com.losmi.findmybus.util.JournalCodec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

interface SyncObserver {
    fun syncDidChange()
}

class JournalSyncBridge(
    private val local: OfflineJournalStore,
    private val cloud: CloudSyncRepository,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false }
) {
    fun journalSnapshot(): JournalSnapshot = local.snapshot(cloud.activeNamespace)

    @Throws(Exception::class)
    fun saveJournalsJson(original: JournalSnapshot, value: String) {
        local.saveSnapshot(cloud.activeNamespace, original, JournalCodec.decodeJournals(value))
    }

    fun loadSettingsJson(): String {
        val value = local.loadSettings(cloud.activeNamespace) ?: return "{}"
        return json.encodeToString(BridgeSettings(value.defaultJournalId, value.lineOptions, value.busModels, value.networkPreferences))
    }

    @Throws(Exception::class)
    fun saveSettingsJson(original: JournalSnapshot, value: String) {
        val namespace = cloud.activeNamespace
        check(namespace == original.namespace) { "Your account changed. Review your settings and try again." }
        val decoded = json.decodeFromString<BridgeSettings>(value)
        local.saveSettings(
            namespace,
            LocalSettings(decoded.defaultJournalId, decoded.lineOptions, decoded.busModels,
                networkPreferences = decoded.networkPreferences ?: local.loadSettings(namespace)?.networkPreferences.orEmpty()),
            namespace != OfflineJournalStore.GUEST_NAMESPACE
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
    @Throws(Exception::class) suspend fun register(email: String, password: String, displayName: String, logDetail: String) {
        cloud.register(email, password, displayName, logDetail)
    }
    @Throws(Exception::class) suspend fun signIn(email: String, password: String) = cloud.signIn(email, password)
    @Throws(Exception::class) suspend fun sync() = cloud.sync()
    @Throws(Exception::class) suspend fun watchRealtime(observer: SyncObserver) = cloud.watchRealtime(observer::syncDidChange)
    @Throws(Exception::class) suspend fun requestVerification(email: String) = cloud.requestVerification(email)
    @Throws(Exception::class) suspend fun requestPasswordReset(email: String) = cloud.requestPasswordReset(email)
    fun hasPendingChanges() = cloud.hasPendingChanges()
    fun signOut() = cloud.signOut()

    @Throws(Exception::class)
    suspend fun publicSettingsJson(): String = json.encodeToString(cloud.publicSettings())

    @Throws(Exception::class)
    suspend fun savePublicSettingsJson(settings: String): String {
        val input = PublicSettings.decode(json.parseToJsonElement(settings).jsonObject)
        return json.encodeToString(cloud.savePublicSettings(input))
    }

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
    val busModels: List<String>,
    val networkPreferences: String? = null
)
