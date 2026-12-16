package com.losmi.findmybus.cloud

import com.losmi.findmybus.model.Fleet
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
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

/** Public sharing is an explicit online choice, independent of the cities shown locally. */
@Serializable
data class PublicSettings(
    val username: String,
    val displayName: String,
    val bio: String,
    val isPublic: Boolean,
    val publicNetworks: List<String>
) {
    init {
        require(publicNetworks.all { it == "novi_sad" || it == "belgrade" }) {
            "Update the app to manage all shared cities."
        }
    }

    internal fun validated(): PublicSettings {
        val name = username.trim().lowercase()
        require(!isPublic || name.isNotEmpty()) { "Pick a username before making your profile public." }
        require(name.isEmpty() || name.matches(Regex("[a-z0-9_-]{3,30}"))) {
            "Use 3–30 letters, numbers, underscores or dashes for your username."
        }
        require(!isPublic || publicNetworks.isNotEmpty()) { "Choose a city to share or turn off public statistics." }
        return copy(username = name, publicNetworks = publicNetworks.distinct())
    }

    companion object {
        private val format = Json { ignoreUnknownKeys = true }

        internal fun decode(body: JsonObject): PublicSettings {
            check(body["publicNetworks"] is JsonArray) { "Update the server to use city sharing." }
            return format.decodeFromJsonElement(serializer(), body)
        }
    }
}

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
    val mutations: List<SyncMutation> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault val supportsNetworks: Boolean = true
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
    val supportsStationSelections: Boolean = false,
    val supportsEntryKind: Boolean = false,
    val supportsExitNextDay: Boolean = false,
    val hasMore: Boolean = false,
    val fullResync: Boolean = false,
    // A missing snapshot must never deserialize as an instruction to clear local rides.
    val changes: List<SyncChange>,
    val results: List<MutationResult> = emptyList(),
    val supportsNetworks: Boolean = false,
    val supportsOpenLogs: Boolean = false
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
            val entryLabel = when (source.text("entryKind")) {
                "sighting" -> "Sighting"
                "ride" -> "Ride"
                else -> "Entry"
            }
            val vehicle = if (source.text("networkId") == "belgrade")
                "Belgrade · " + Fleet.modeLabel(source.text("mode").ifBlank { "bus" }) else "bus"
            val title = when (conflict.entityType) {
                "entry" -> {
                    val number = source.text("garageNumber")
                    val line = source.text("lineNumber").ifBlank { local.text("lineNumber") }
                    when {
                        number.isNotBlank() -> "$entryLabel · $vehicle $number"
                        line.isNotBlank() -> "$entryLabel · Line $line"
                        else -> "$entryLabel · $vehicle"
                    }
                }
                "journal" -> "Collection · ${source.text("name").ifBlank { local.text("name").ifBlank { "Untitled" } }}"
                else -> "Settings"
            }
            val noun = when (conflict.entityType) { "entry" -> entryLabel.lowercase(); "journal" -> "collection"; else -> "settings" }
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
                when (payload.text("networkId")) {
                    "belgrade" -> "Belgrade · " + Fleet.modeLabel(payload.text("mode").ifBlank { "bus" })
                    "novi_sad" -> "Novi Sad"
                    else -> null
                },
                payload.text("operatorId").takeIf { it.isNotBlank() },
                payload.text("garageNumber").takeIf { it.isNotBlank() && payload.text("networkId").isNotBlank() },
                payload.text("serviceNumber").takeIf { it.isNotBlank() }?.let { "service $it" },
                when (payload.text("entryKind")) {
                    "ride" -> "Ride"
                    "sighting" -> "Sighting"
                    "unknown" -> "Unclassified"
                    else -> null
                },
                payload.text("lineNumber").takeIf { it.isNotBlank() }?.let { "line $it" },
                payload.text("busModel").takeIf { it.isNotBlank() },
                payload.text("busSize").takeIf { it.isNotBlank() },
                payload.text("dateOfSighting").takeIf { it.isNotBlank() },
                payload.text("timeOfSighting").takeIf { it.isNotBlank() }?.let { "boarded $it" },
                payload.text("exitTime").takeIf { it.isNotBlank() }?.let { "exited $it" },
                if (payload["isOpen"] == JsonPrimitive(true)) "Open log" else null,
                if (payload["exitNextDay"] == JsonPrimitive(true)) "next day" else null,
                stationSummary(payload, "boardingStation", "boarded at"),
                stationSummary(payload, "exitStation", "exited at")
            ).filterNotNull().joinToString(" · ").ifBlank { "no details" }
            type == "journal" -> payload.text("name").ifBlank { "Untitled" } + when (payload.text("networkId")) {
                "belgrade" -> " · Belgrade"
                "novi_sad" -> " · Novi Sad"
                else -> ""
            }
            else -> {
                val detail = runCatching {
                    (Json.parseToJsonElement(payload.text("networkPreferences")) as JsonObject).text("logDetail")
                }.getOrNull()
                val label = if (detail in listOf("minimum", "detailed")) detail else "recommended"
                "Log details · $label · networks, default collection, lines and models"
            }
        }

        private fun stationSummary(payload: JsonObject, key: String, label: String): String? {
            if (!payload.containsKey(key)) return null
            val station = payload[key] as? JsonObject ?: return "$label unknown"
            return "$label ${station.text("nameSnapshot")} [${station.text("stationId")}]" +
                ((station["sequence"] as? JsonPrimitive)?.content?.let { " · ${station.text("routeVariantId")} · stop ${it.toIntOrNull()?.plus(1) ?: it}" } ?: "")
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
