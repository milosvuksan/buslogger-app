package com.losmi.findmybus.cloud

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Clock

interface SecureTokenStore {
    fun read(key: String): String?
    fun write(key: String, value: String)
    fun remove(key: String)
}

class CloudSyncRepository(
    private val api: CloudApi,
    private val local: OfflineJournalStore,
    private val secureStore: SecureTokenStore,
    val deviceId: String,
    private val platform: String,
    private val deviceName: String = "",
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false }
) {
    // Identity (including across sign-out and sign-in to the same account) scopes in-flight replies.
    private class Session(val auth: AuthResponse, val needsRefresh: Boolean) {
        val namespace = OfflineJournalStore.accountNamespace(auth.record.id)
    }

    private val mutex = Mutex()
    private val session = MutableStateFlow<Session?>(null)
    private val mutableAuth = MutableStateFlow<AuthState>(AuthState.Guest)
    private val mutableStatus = MutableStateFlow<SyncStatus>(SyncStatus.Disabled)
    val authState: StateFlow<AuthState> = mutableAuth
    val syncStatus: StateFlow<SyncStatus> = mutableStatus

    val activeNamespace: String
        get() = session.value?.namespace ?: OfflineJournalStore.GUEST_NAMESPACE

    /** Called once before the UI reads the database. No network request is needed for local edits. */
    fun restoreCachedSession(): Boolean {
        if (session.value != null) return true
        val saved = runCatching {
            val stored = secureStore.read(SESSION)
            if (stored != null) json.decodeFromString<AuthResponse>(stored)
            else {
                // Older installs stored two encrypted values. Verify the account on the
                // first refresh before any sync, in case an upgrade interrupted a write.
                val token = secureStore.read(TOKEN) ?: return false
                val record = secureStore.read(USER) ?: return false
                AuthResponse(token, json.decodeFromString<CloudUser>(record))
            }
        }.getOrNull() ?: return false
        if (saved.token.isBlank() || saved.record.id.isBlank()) return false
        val restored = Session(saved, needsRefresh = true)
        session.value = restored
        publish(restored)
        return true
    }

    suspend fun restoreSession(): Boolean = mutex.withLock {
        val cached = session.value ?: return@withLock false
        try {
            refresh(cached) != null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFailure(cached, e)
            false
        }
    }

    suspend fun register(email: String, password: String, displayName: String = "", logDetail: String = "recommended") =
        api.register(email, password, displayName, logDetail)

    /** Signs in and syncs; logs made while signed out are merged into the account by [sync]. */
    suspend fun signIn(email: String, password: String) {
        mutex.withLock {
            val previous = session.value
            val auth = api.signIn(email, password)
            if (session.value !== previous) return
            saveAuth(auth, previous) ?: return
        }
        sync()
    }

    suspend fun requestVerification(email: String) = api.requestVerification(email)
    suspend fun requestPasswordReset(email: String) = api.requestPasswordReset(email)

    suspend fun sync() = mutex.withLock {
        var current = session.value ?: return@withLock
        mutableStatus.value = SyncStatus.Syncing
        try {
            if (current.needsRefresh || !current.auth.record.verified) {
                current = refresh(current) ?: return@withLock
            }
            if (!current.auth.record.verified) {
                mutableStatus.value = SyncStatus.Error("Verify your email before syncing")
                return@withLock
            }
            exchange(current)
            if (session.value !== current) return@withLock
            // Merge guest logs only after pulling the verified owner's current journals.
            if (local.hasData(OfflineJournalStore.GUEST_NAMESPACE)) {
                local.mergeNamespace(OfflineJournalStore.GUEST_NAMESPACE, current.namespace)
                exchange(current)
            }
            if (session.value === current) mutableStatus.value = SyncStatus.Synced(Clock.System.now().toString())
        } catch (e: CancellationException) {
            if (session.value === current) mutableStatus.value = SyncStatus.Idle
            throw e
        } catch (e: Exception) {
            if (session.value !== current) return@withLock
            handleFailure(current, e)
            throw e
        }
    }

    private suspend fun refresh(current: Session): Session? {
        val auth = api.refresh(current.auth.token)
        if (session.value !== current) return null
        if (auth.record.id != current.auth.record.id) throw PocketBaseException(401, "Account mismatch")
        return saveAuth(auth, current)
    }

    private fun handleFailure(current: Session, error: Exception) {
        if (session.value !== current) return
        if (error is PocketBaseException && (error.status == 401 || error.status == 403)) {
            // Keep this owner's queue for reauthentication. Never move it to guest storage.
            clearSession()
            mutableStatus.value = SyncStatus.Error("Session expired. Sign in again to sync your saved changes.")
        } else {
            val message = if (current.needsRefresh) "Offline. Changes stay on this device until you reconnect."
                else error.message ?: "Sync failed"
            local.updateSyncMetadata(current.namespace, local.cursor(current.namespace), message)
            mutableStatus.value = SyncStatus.Error(message)
        }
    }

    private suspend fun exchange(current: Session) {
        val namespace = current.namespace
        val token = current.auth.token
        var capabilities: SyncResponse? = null
        var hasMore: Boolean
        do {
            if (session.value !== current) return
            // Send the oldest queued change per entity. Later edits rebase on its acknowledged revision.
            val seen = HashSet<Pair<String, String>>()
            val mutations = local.pendingMutations(namespace).filter { seen.add(it.entityType to it.entityId) }
            val cursor = local.cursor(namespace)
            // Never let an older server acknowledge a field it cannot store. A read-only
            // page doubles as the capability probe, avoiding a second download on routine pulls.
            val needsKind = local.hasClassifiedEntries(namespace) || mutations.any { "entryKind" in it.payload }
            val needsStations = local.hasStationSelections(namespace, mutations)
            val needsOpenLogs = mutations.any { "isOpen" in it.payload }
            val needsNextDay = mutations.any { "exitNextDay" in it.payload }
            if (capabilities == null && mutations.isNotEmpty()) {
                capabilities = api.sync(token, SyncRequest(deviceId, platform, deviceName, cursor))
                if (session.value !== current) return
            }
            fun checkSupport(response: SyncResponse) {
                check(response.supportsNetworks) {
                    "The server needs the network update. Your changes remain saved on this device."
                }
                check(!needsOpenLogs || response.supportsOpenLogs) {
                    "The server needs the open log update. Your changes remain saved on this device."
                }
                check(!needsNextDay || response.supportsExitNextDay) {
                    "The server needs the overnight ride update. Your changes remain saved on this device."
                }
                check(!needsKind || response.supportsEntryKind) {
                    "The server needs the entry type update. Your changes remain saved on this device."
                }
                check(!needsStations || response.supportsStationSelections) {
                    "The server needs the station journal update. Your stations remain saved on this device."
                }
            }
            capabilities?.let(::checkSupport)
            val response = api.sync(token, SyncRequest(deviceId, platform, deviceName, cursor, mutations))
            if (session.value !== current) return
            checkSupport(response)
            local.commitSyncPage(namespace, mutations, response)
            capabilities = response
            hasMore = response.hasMore || local.pendingMutations(namespace, 1).isNotEmpty()
        } while (hasMore)
    }

    suspend fun publicSettings(): PublicSettings = authorized { token ->
        check(session.value?.auth?.record?.verified == true) { "Verify your email to manage sharing." }
        PublicSettings.decode(api.publicSettings(token))
    }

    suspend fun savePublicSettings(settings: PublicSettings): PublicSettings {
        val owner = session.value ?: throw PocketBaseException(401, "Sign in required")
        return authorized { token ->
            val current = session.value
            check(current?.namespace == owner.namespace && current.auth.record.verified) {
                "Sign in with your verified account to manage sharing."
            }
            // Recheck support immediately before PATCH, even when an editor was open
            // before a rollback. Preserve text edited on the web since the initial read.
            val latest = PublicSettings.decode(api.publicSettings(token))
            check(session.value === current) { "Session changed" }
            val outgoing = latest.copy(
                username = settings.username, isPublic = settings.isPublic, publicNetworks = settings.publicNetworks
            ).validated()
            return@authorized PublicSettings.decode(api.savePublicSettings(token, outgoing))
        }
    }

    suspend fun history(journalId: String, page: Int = 1): List<JournalVersion> =
        authorized { api.history(it, journalId, page).items }

    suspend fun restoreVersion(versionId: String) {
        authorized(writing = true) { api.restore(it, versionId, deviceId) }
        sync()
    }

    /** [choice] is local (keep this device), cloud (keep the server) or delete. */
    suspend fun resolveConflict(conflictId: String, choice: String) {
        authorized(writing = true) { token ->
            try {
                api.resolveConflict(token, conflictId, choice, deviceId)
            } catch (e: PocketBaseException) {
                if (e.status != 404) throw e
            }
        }
        local.markConflictResolved(conflictId, if (choice == "cloud") "cloud" else "local")
        sync()
    }

    private suspend fun <T> authorized(writing: Boolean = false, request: suspend (String) -> T): T = mutex.withLock {
        var current = session.value ?: throw PocketBaseException(401, "Sign in required")
        try {
            if (current.needsRefresh) current = refresh(current) ?: throw PocketBaseException(401, "Session changed")
            // A downgraded server could silently drop the network fields when restoring
            // or resolving, even though the write request advertises client support.
            if (writing) {
                val probe = api.sync(current.auth.token, SyncRequest(deviceId, platform, deviceName, local.cursor(current.namespace)))
                check(session.value === current) { "Session changed" }
                check(probe.supportsNetworks) { "The server needs the network update." }
            }
            val result = request(current.auth.token)
            check(session.value === current) { "Session changed" }
            result
        } catch (e: PocketBaseException) {
            if (e.status == 401 || e.status == 403) handleFailure(current, e)
            throw e
        }
    }

    fun conflictViews(): List<ConflictView> = local.conflicts(activeNamespace).map(ConflictView::from)

    /** Subscription and reconnection both trigger a cursor sync to recover any missed events. */
    suspend fun watchRealtime(onChanged: () -> Unit = {}) {
        var retry = 2_000L
        while (true) {
            val current = session.value ?: return
            try {
                if (current.needsRefresh || !current.auth.record.verified) {
                    sync()
                    onChanged()
                } else {
                    api.watchSyncEvents(current.auth.token) {
                        if (session.value === current) {
                            sync()
                            retry = 2_000L
                            onChanged()
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (e is PocketBaseException && e.status == 401) mutex.withLock { handleFailure(current, e) }
                onChanged()
            }
            if (session.value == null) return
            delay(retry)
            retry = (retry * 2).coerceAtMost(60_000L)
        }
    }

    fun hasPendingChanges() = local.pendingMutations(activeNamespace, 1).isNotEmpty()

    fun signOut() {
        val current = session.value
        clearSession()
        if (current != null) local.deleteNamespace(current.namespace)
        mutableStatus.value = SyncStatus.Disabled
    }

    private fun clearSession() {
        session.value = null
        mutableAuth.value = AuthState.Guest
        secureStore.remove(SESSION)
        secureStore.remove(TOKEN)
        secureStore.remove(USER)
    }

    private fun publish(current: Session) {
        if (session.value !== current) return
        mutableAuth.value = AuthState.SignedIn(current.auth.record)
        mutableStatus.value = if (current.auth.record.verified) SyncStatus.Idle else SyncStatus.Error("Verify your email before syncing")
    }

    private fun saveAuth(auth: AuthResponse, previous: Session?): Session? {
        require(auth.record.id.isNotBlank() && auth.token.isNotBlank()) { "Incomplete session" }
        // One encrypted record keeps the token and account identity inseparable on cold start.
        val encoded = json.encodeToString(auth)
        secureStore.write(SESSION, encoded)
        if (session.value !== previous) {
            secureStore.remove(SESSION)
            return null
        }
        check(secureStore.read(SESSION) == encoded) { "Could not save your session securely." }
        secureStore.remove(TOKEN)
        secureStore.remove(USER)
        val next = Session(auth, needsRefresh = false)
        if (!session.compareAndSet(previous, next)) {
            secureStore.remove(SESSION)
            return null
        }
        publish(next)
        return next
    }

    companion object {
        private const val SESSION = "pocketbase_auth_session"
        private const val TOKEN = "pocketbase_auth_token"
        private const val USER = "pocketbase_auth_user"
    }
}
