package com.losmi.findmybus.cloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface SecureTokenStore {
    fun read(key: String): String?
    fun write(key: String, value: String)
    fun remove(key: String)
}

class CloudSyncRepository(
    private val api: PocketBaseApi,
    private val local: OfflineJournalStore,
    private val secureStore: SecureTokenStore,
    val deviceId: String,
    private val platform: String,
    private val deviceName: String = "",
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false }
) {
    private val mutex = Mutex()
    private val mutableAuth = MutableStateFlow<AuthState>(AuthState.Guest)
    private val mutableStatus = MutableStateFlow<SyncStatus>(SyncStatus.Disabled)
    val authState: StateFlow<AuthState> = mutableAuth
    val syncStatus: StateFlow<SyncStatus> = mutableStatus

    val activeNamespace: String
        get() = (mutableAuth.value as? AuthState.SignedIn)?.user?.id?.let(OfflineJournalStore::accountNamespace)
            ?: OfflineJournalStore.GUEST_NAMESPACE

    suspend fun restoreSession(): Boolean {
        val token = secureStore.read(TOKEN) ?: return false
        return runCatching {
            val auth = api.refresh(token)
            saveAuth(auth)
            true
        }.getOrElse {
            mutableStatus.value = SyncStatus.Error(it.message ?: "Could not refresh session")
            false
        }
    }

    suspend fun register(email: String, password: String, displayName: String = "") = api.register(email, password, displayName)

    suspend fun signIn(email: String, password: String): MergePreview {
        val auth = api.signIn(email, password)
        saveAuth(auth)
        sync()
        return local.previewMerge(OfflineJournalStore.GUEST_NAMESPACE, activeNamespace)
    }

    fun mergeGuestData() = local.mergeNamespace(OfflineJournalStore.GUEST_NAMESPACE, activeNamespace)

    suspend fun requestVerification(email: String) = api.requestVerification(email)
    suspend fun requestPasswordReset(email: String) = api.requestPasswordReset(email)

    suspend fun sync() = mutex.withLock {
        val auth = mutableAuth.value as? AuthState.SignedIn ?: return@withLock
        val token = secureStore.read(TOKEN) ?: return@withLock
        if (!auth.user.verified) {
            mutableStatus.value = SyncStatus.Error("Verify your email before syncing")
            return@withLock
        }
        val namespace = activeNamespace
        mutableStatus.value = SyncStatus.Syncing
        try {
            var hasMore: Boolean
            do {
                val mutations = local.pendingMutations(namespace)
                val response = api.sync(
                    token,
                    SyncRequest(deviceId, platform, deviceName, local.cursor(namespace), mutations)
                )
                if (response.fullResync) local.resetSyncedData(namespace)
                local.applyChanges(namespace, response.changes)
                local.markMutationsProcessed(mutations.map { it.mutationId })
                local.updateSyncMetadata(namespace, response.cursor)
                hasMore = response.hasMore
            } while (hasMore)
            mutableStatus.value = SyncStatus.Synced(Clock.System.now().toString())
        } catch (e: Exception) {
            local.updateSyncMetadata(namespace, local.cursor(namespace), e.message)
            mutableStatus.value = SyncStatus.Error(e.message ?: "Sync failed")
            throw e
        }
    }

    suspend fun history(journalId: String, page: Int = 1): List<JournalVersion> =
        api.history(requireToken(), journalId, page).items

    suspend fun restoreVersion(versionId: String) {
        api.restore(requireToken(), versionId, deviceId)
        sync()
    }

    suspend fun resolveConflict(conflictId: String, choice: String) {
        api.resolveConflict(requireToken(), conflictId, choice, deviceId)
        local.markConflictResolved(conflictId, choice)
        sync()
    }

    /** Keeps foreground realtime alive and reconnects; events only trigger the normal cursor sync. */
    suspend fun watchRealtime() {
        while (mutableAuth.value is AuthState.SignedIn) {
            val token = secureStore.read(TOKEN) ?: return
            try {
                api.watchSyncEvents(token) { runCatching { sync() } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                delay(2_000)
            }
        }
    }

    fun signOut() {
        val namespace = activeNamespace
        if (namespace != OfflineJournalStore.GUEST_NAMESPACE) local.deleteNamespace(namespace)
        secureStore.remove(TOKEN)
        secureStore.remove(USER)
        mutableAuth.value = AuthState.Guest
        mutableStatus.value = SyncStatus.Disabled
    }

    private fun saveAuth(auth: AuthResponse) {
        secureStore.write(TOKEN, auth.token)
        secureStore.write(USER, json.encodeToString(auth.record))
        mutableAuth.value = AuthState.SignedIn(auth.record)
        mutableStatus.value = if (auth.record.verified) SyncStatus.Idle else SyncStatus.Error("Verify your email before syncing")
    }

    private fun requireToken() = secureStore.read(TOKEN) ?: throw PocketBaseException(401, "Sign in required")

    companion object { private const val TOKEN = "pocketbase_auth_token"; private const val USER = "pocketbase_auth_user" }
}
