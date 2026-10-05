package com.losmi.findmybus.cloud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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
    val conflict: JsonElement? = null,
    /** Set when the server accepted the mutation without a write (already deleted, unchanged, missing). */
    val skipped: String? = null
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

/** A conflict described for people: what the record is and how the two versions differ. */
@Serializable
data class ConflictView(
    val id: String,
    val entityType: String,
    val title: String,
    val detail: String,
    val localSummary: String,
    val cloudSummary: String,
    val localDeleted: Boolean,
    val cloudDeleted: Boolean,
    /** Settings cannot be deleted; rides and collections can. */
    val canDelete: Boolean
) {
    companion object {
        fun from(conflict: SyncConflict): ConflictView {
            val local = conflict.localPayload
            val cloud = conflict.cloudPayload
            val localDeleted = local.text("deletedAt").isNotBlank()
            val cloudMissing = cloud.isEmpty()
            val cloudDeleted = cloud.text("deletedAt").isNotBlank()
            val source = if (cloudMissing) local else cloud
            val title = when (conflict.entityType) {
                "entry" -> "Ride · bus ${source.text("garageNumber").ifBlank { local.text("garageNumber").ifBlank { "?" } }}"
                "journal" -> "Collection · ${source.text("name").ifBlank { local.text("name").ifBlank { "Untitled" } }}"
                else -> "Settings"
            }
            val noun = when (conflict.entityType) { "entry" -> "ride"; "journal" -> "collection"; else -> "settings" }
            val detail = when {
                localDeleted && cloudDeleted -> "This $noun was deleted on this device and in the cloud."
                localDeleted -> "You deleted this $noun here, but it was changed on another device."
                cloudDeleted -> "You changed this $noun here, but it was deleted on another device."
                cloudMissing -> "This $noun no longer exists in the cloud."
                else -> "This $noun was changed here and on another device."
            }
            return ConflictView(
                id = conflict.id,
                entityType = conflict.entityType,
                title = title,
                detail = detail,
                localSummary = summarize(conflict.entityType, local, localDeleted),
                cloudSummary = if (cloudMissing) "missing" else summarize(conflict.entityType, cloud, cloudDeleted),
                localDeleted = localDeleted,
                cloudDeleted = cloudDeleted || cloudMissing,
                canDelete = conflict.entityType != "settings"
            )
        }

        private fun summarize(type: String, payload: JsonObject, deleted: Boolean): String = when {
            deleted -> "deleted"
            type == "entry" -> listOf(
                payload.text("lineNumber").takeIf { it.isNotBlank() }?.let { "line $it" },
                payload.text("busModel").takeIf { it.isNotBlank() },
                payload.text("busSize").takeIf { it.isNotBlank() },
                payload.text("dateOfSighting").takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" · ").ifBlank { "no details" }
            type == "journal" -> payload.text("name").ifBlank { "Untitled" }
            else -> "default collection, lines and models"
        }

        private fun JsonObject.text(key: String): String =
            (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
    }
}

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
