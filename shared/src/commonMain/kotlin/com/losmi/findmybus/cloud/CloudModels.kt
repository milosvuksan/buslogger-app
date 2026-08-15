package com.losmi.findmybus.cloud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class CloudUser(
    val id: String,
    val email: String = "",
    val verified: Boolean = false,
    @SerialName("display_name") val displayName: String = ""
)

@Serializable
data class AuthResponse(val token: String, val record: CloudUser)

@Serializable
data class PocketBaseErrorBody(
    val status: Int = 0,
    val message: String = "Request failed",
    val data: JsonObject = JsonObject(emptyMap())
)

@Serializable
data class SyncMutation(
    val mutationId: String,
    val entityType: String,
    val entityId: String,
    val operation: String = "upsert",
    val baseRevision: Long = 0,
    val payload: JsonObject = JsonObject(emptyMap())
)

@Serializable
data class SyncRequest(
    val deviceId: String,
    val platform: String,
    val deviceName: String = "",
    val cursor: Long = 0,
    val mutations: List<SyncMutation> = emptyList()
)

@Serializable
data class SyncChange(
    val cursor: Long,
    val entityType: String,
    val entityId: String,
    val action: String,
    val revision: Long,
    val payload: JsonObject = JsonObject(emptyMap())
)

@Serializable
data class MutationResult(
    val duplicate: Boolean = false,
    val revision: Long? = null,
    val conflict: JsonElement? = null
)

@Serializable
data class SyncResponse(
    val cursor: Long,
    val hasMore: Boolean = false,
    val fullResync: Boolean = false,
    val changes: List<SyncChange> = emptyList(),
    val results: List<MutationResult> = emptyList()
)

@Serializable
data class JournalVersion(
    val id: String,
    val journalId: String,
    val version: Long,
    val snapshot: JsonObject,
    val reason: String,
    val sourceDeviceId: String = "",
    val restoredFrom: String = "",
    val created: String = ""
)

@Serializable
data class HistoryResponse(val page: Int, val items: List<JournalVersion> = emptyList())

@Serializable
data class SyncConflict(
    val id: String,
    val entityType: String,
    val entityId: String,
    val baseRevision: Long,
    val localPayload: JsonObject,
    val cloudPayload: JsonObject,
    val sourceDeviceId: String = "",
    val status: String = "pending"
)

sealed interface AuthState {
    data object Guest : AuthState
    data class SignedIn(val user: CloudUser) : AuthState
}

sealed interface SyncStatus {
    data object Disabled : SyncStatus
    data object Idle : SyncStatus
    data object Syncing : SyncStatus
    data class Error(val message: String) : SyncStatus
    data class Synced(val at: String) : SyncStatus
}
