package com.losmi.findmybus.cloud

import com.losmi.findmybus.db.FindMyBusDatabase
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.RideStationSelection
import kotlinx.serialization.json.JsonNull
import com.losmi.findmybus.model.LineOption
import com.losmi.findmybus.platform.generateRandomId
import com.losmi.findmybus.util.JournalMerge
import com.losmi.findmybus.util.JournalCodec
import kotlin.time.Clock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class LocalSettings(
    val defaultJournalId: String?,
    val lineOptions: List<LineOption>,
    val busModels: List<String>,
    val revision: Long = 0,
    val networkPreferences: String = ""
)

class JournalSnapshot internal constructor(val namespace: String, val journals: List<Journal>) {
    fun toJson(): String = JournalCodec.encodeJournals(journals)
}

class OfflineJournalStore(
    private val database: FindMyBusDatabase,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false }
) {
    private val queries get() = database.findMyBusQueries

    fun snapshot(namespace: String): JournalSnapshot = database.transactionWithResult {
        JournalSnapshot(namespace, loadJournals(namespace))
    }

    /** A missing row in a whole-journal save means deletion. Never apply a stale UI copy. */
    fun saveSnapshot(activeNamespace: String, original: JournalSnapshot, updated: List<Journal>) {
        database.transaction {
            check(original.namespace == activeNamespace && loadJournals(activeNamespace) == original.journals) {
                "Your account or collections changed. Review the latest rides and try again."
            }
            replaceJournals(activeNamespace, updated, queueChanges = activeNamespace != GUEST_NAMESPACE)
        }
    }

    fun loadJournals(namespace: String): List<Journal> {
        val entries = queries.selectEntries(namespace).executeAsList().groupBy { it.journal_id }
        return queries.selectJournals(namespace).executeAsList().map { row ->
            Journal(
                id = row.id,
                name = row.name,
                networkId = row.network_id,
                entries = entries[row.id].orEmpty().map { entry ->
                    JournalEntry(
                        id = entry.id,
                        garageNumber = entry.garage_number,
                        lineNumber = entry.line_number,
                        lineTitle = entry.line_title,
                        busModel = entry.bus_model,
                        busSize = entry.bus_size,
                        dateOfSighting = entry.date_of_sighting,
                        timeOfSighting = entry.time_of_sighting,
                        exitTime = entry.exit_time,
                        boardingStation = decodeStation(entry.boarding_station_json),
                        exitStation = decodeStation(entry.exit_station_json),
                        entryKind = entry.entry_kind,
                        exitNextDay = entry.exit_next_day,
                        networkId = entry.network_id,
                        mode = entry.mode,
                        operatorId = entry.operator_id,
                        vehicleId = entry.vehicle_id,
                        routeId = entry.route_id,
                        serviceNumber = entry.service_number,
                        isOpen = entry.is_open
                    )
                }
            )
        }
    }

    fun replaceJournals(namespace: String, journals: List<Journal>, queueChanges: Boolean) {
        database.transaction {
            val oldJournals = queries.selectJournals(namespace).executeAsList().associateBy { it.id }
            val oldEntries = queries.selectEntries(namespace).executeAsList().associateBy { it.id }
            val incomingJournals = journals.associateBy { it.id }
            val incomingEntries = journals.flatMap { journal -> journal.entries.map { journal.id to it } }.associateBy { it.second.id }

            for (journal in journals) {
                require(journal.networkId.isEmpty() || journal.entries.all { it.networkId == journal.networkId }) {
                    "Choose a collection that allows this city."
                }
                val old = oldJournals[journal.id]
                val changed = old == null || old.name != journal.name || old.network_id != journal.networkId
                queries.upsertJournal(namespace, journal.id, journal.name, old?.revision ?: 0, null, journal.networkId)
                if (queueChanges && changed) enqueue(
                    namespace, "journal", journal.id, "upsert", old?.revision ?: 0,
                    buildJsonObject { put("id", journal.id); put("name", journal.name); put("networkId", journal.networkId) }
                )
                for (entry in journal.entries) {
                    val previous = oldEntries[entry.id]
                    val changedEntry = previous == null || previous.journal_id != journal.id ||
                        previous.entry_kind != entry.entryKind ||
                        previous.network_id != entry.networkId || previous.mode != entry.mode ||
                        previous.operator_id != entry.operatorId || previous.vehicle_id != entry.vehicleId ||
                        previous.route_id != entry.routeId || previous.service_number != entry.serviceNumber ||
                        previous.exit_next_day != entry.exitNextDay || previous.is_open != entry.isOpen ||
                        previous.garage_number != entry.garageNumber || previous.line_number != entry.lineNumber ||
                        previous.line_title != entry.lineTitle || previous.bus_model != entry.busModel ||
                        previous.bus_size != entry.busSize || previous.date_of_sighting != entry.dateOfSighting ||
                        previous.time_of_sighting != entry.timeOfSighting || previous.exit_time != entry.exitTime ||
                        decodeStation(previous.boarding_station_json) != entry.boardingStation ||
                        decodeStation(previous.exit_station_json) != entry.exitStation
                    queries.upsertEntry(
                        namespace, entry.id, journal.id, entry.garageNumber, entry.lineNumber,
                        entry.lineTitle, entry.busModel, entry.busSize, entry.dateOfSighting, entry.timeOfSighting, entry.exitTime,
                        encodeStation(entry.boardingStation), encodeStation(entry.exitStation), entry.entryKind,
                        entry.exitNextDay, previous?.revision ?: 0, null,
                        entry.networkId, entry.mode, entry.operatorId, entry.vehicleId, entry.routeId, entry.serviceNumber, entry.isOpen
                    )
                    if (queueChanges && changedEntry) enqueue(
                        namespace, "entry", entry.id, "upsert", previous?.revision ?: 0,
                        entryPayload(journal.id, entry, previous?.exit_next_day == true, previous?.is_open == true)
                    )
                }
            }

            for ((id, old) in oldEntries) if (!incomingEntries.containsKey(id)) {
                val deletedAt = Clock.System.now().toString()
                queries.softDeleteEntry(old.revision, deletedAt, namespace, id)
                if (queueChanges) enqueue(namespace, "entry", id, "delete", old.revision, entryRowPayload(old))
            }
            for ((id, old) in oldJournals) if (!incomingJournals.containsKey(id)) {
                val deletedAt = Clock.System.now().toString()
                queries.softDeleteJournal(old.revision, deletedAt, namespace, id)
                if (queueChanges) enqueue(
                    namespace, "journal", id, "delete", old.revision,
                    buildJsonObject { put("id", id); put("name", old.name); put("networkId", old.network_id) }
                )
            }
        }
    }

    fun loadSettings(namespace: String): LocalSettings? = queries.selectSettings(namespace).executeAsOneOrNull()?.let {
        LocalSettings(
            defaultJournalId = it.default_journal_id,
            lineOptions = runCatching { json.decodeFromString(ListSerializer(LineOption.serializer()), it.line_options_json) }.getOrDefault(emptyList()),
            busModels = runCatching { json.decodeFromString(ListSerializer(String.serializer()), it.bus_models_json) }.getOrDefault(emptyList()),
            revision = it.revision,
            networkPreferences = it.network_preferences
        )
    }

    fun saveSettings(namespace: String, value: LocalSettings, queueChanges: Boolean) = database.transaction {
        val old = queries.selectSettings(namespace).executeAsOneOrNull()
        val lines = json.encodeToString(ListSerializer(LineOption.serializer()), value.lineOptions)
        val models = json.encodeToString(ListSerializer(String.serializer()), value.busModels)
        queries.upsertSettings(namespace, value.defaultJournalId, lines, models, old?.revision ?: value.revision, value.networkPreferences)
        if (queueChanges && (old == null || old.default_journal_id != value.defaultJournalId || old.line_options_json != lines || old.bus_models_json != models || old.network_preferences != value.networkPreferences)) {
            enqueue(namespace, "settings", "settings", "upsert", old?.revision ?: 0, buildJsonObject {
                value.defaultJournalId?.let { put("defaultJournalId", it) }
                put("lineOptions", json.parseToJsonElement(lines))
                put("busModels", json.parseToJsonElement(models))
                put("networkPreferences", value.networkPreferences)
            })
        }
    }

    fun pendingMutations(namespace: String, limit: Long = 250): List<SyncMutation> =
        queries.selectPendingMutations(namespace, limit).executeAsList().map {
            SyncMutation(it.mutation_id, it.entity_type, it.entity_id, it.operation, it.base_revision, json.parseToJsonElement(it.payload_json).jsonObject)
        }

    fun markMutationsProcessed(ids: List<String>) = database.transaction {
        ids.forEach(queries::deletePendingMutation)
    }

    /** Moves still-queued edits of an entity onto the revision the server just acknowledged. */
    fun rebasePendingMutations(namespace: String, entityType: String, entityId: String, revision: Long) =
        queries.rebasePendingMutations(revision, namespace, entityType, entityId)

    fun cursor(namespace: String): Long = queries.selectSyncMetadata(namespace).executeAsOneOrNull()?.cursor ?: 0

    fun updateSyncMetadata(namespace: String, cursor: Long, error: String? = null) {
        queries.upsertSyncMetadata(namespace, cursor, if (error == null) Clock.System.now().toString() else null, error)
    }

    fun applyChanges(namespace: String, changes: List<SyncChange>) = database.transaction {
        for (change in changes) applyChange(namespace, change)
    }

    /** A page, its acknowledgements and its cursor must all commit or all roll back. */
    internal fun commitSyncPage(namespace: String, sent: List<SyncMutation>, response: SyncResponse) = database.transaction {
        check(response.results.size == sent.size && response.results.all { result ->
            result.duplicate || result.revision != null ||
                (result.conflict as? JsonPrimitive)?.let { it.isString && it.content.isNotBlank() } == true
        }) { "Incomplete sync response. Your changes are still queued." }

        sent.forEachIndexed { index, mutation ->
            queries.deletePendingMutation(mutation.mutationId)
            val result = response.results[index]
            if (result.revision != null && result.conflict == null) {
                rebasePendingMutations(namespace, mutation.entityType, mutation.entityId, result.revision)
            }
        }

        // A newer edit may have been queued while this request was in flight, or
        // a large import may exceed the page size. Keep those local rows visible.
        val pending = queries.selectPendingEntities(namespace) { type, id -> type to id }.executeAsList().toSet()
        val pendingSettings = pending.any { it.first == "settings" }
        // A server running older hooks cannot echo a previously synced confirmation.
        // Retain it on matching rows, even when a snapshot rebuilds the local tables.
        val overnightIds = if (!response.supportsExitNextDay && response.changes.any { it.entityType == "entry" }) {
            queries.selectOvernightEntryIds(namespace).executeAsList().toSet()
        } else emptySet()
        val openIds = if (!response.supportsOpenLogs && response.changes.any { it.entityType == "entry" }) {
            queries.selectOpenEntryIds(namespace).executeAsList().toSet()
        } else emptySet()
        if (response.fullResync) {
            queries.deleteSyncedEntries(namespace)
            queries.deleteSyncedJournals(namespace)
            if (!pendingSettings) queries.deleteNamespaceSettings(namespace)
            queries.deleteNamespaceConflicts(namespace)
        }
        for (change in response.changes) {
            if (change.entityType == "settings" && pendingSettings) continue
            if ((change.entityType to change.entityId) !in pending) applyChange(namespace, change, overnightIds, openIds)
        }
        updateSyncMetadata(namespace, response.cursor)
    }

    fun conflicts(namespace: String): List<SyncConflict> = queries.selectConflicts(namespace).executeAsList().map {
        SyncConflict(
            it.id, it.entity_type, it.entity_id, it.base_revision,
            json.parseToJsonElement(it.local_payload_json).jsonObject,
            json.parseToJsonElement(it.cloud_payload_json).jsonObject,
            it.source_device_id, it.status
        )
    }

    fun markConflictResolved(id: String, choice: String) = queries.resolveConflict("resolved_$choice", id)

    internal fun hasClassifiedEntries(namespace: String) =
        queries.hasClassifiedEntries(namespace).executeAsOne()

    fun hasStationSelections(namespace: String, mutations: List<SyncMutation> = pendingMutations(namespace)): Boolean =
        queries.hasStations(namespace).executeAsOne() || mutations.any {
            it.payload["boardingStation"] is JsonObject || it.payload["exitStation"] is JsonObject
        }

    fun hasData(namespace: String): Boolean =
        queries.selectJournals(namespace).executeAsList().isNotEmpty() || queries.selectSettings(namespace).executeAsOneOrNull() != null

    /** Folds [fromNamespace] into [toNamespace] (matching journals are combined, never duplicated) and clears it. */
    fun mergeNamespace(fromNamespace: String, toNamespace: String) = database.transaction {
        val merged = JournalMerge.mergeCollections(
            target = loadJournals(toNamespace),
            source = loadJournals(fromNamespace),
            deletedJournalIds = queries.selectDeletedJournalIds(toNamespace).executeAsList().toSet(),
            deletedEntryIds = queries.selectDeletedEntryIds(toNamespace).executeAsList().toSet(),
            newId = ::generateRandomId
        )
        replaceJournals(toNamespace, merged, queueChanges = true)
        loadSettings(fromNamespace)?.let { local ->
            val remote = loadSettings(toNamespace)
            saveSettings(toNamespace, remote?.copy(
                defaultJournalId = remote.defaultJournalId ?: local.defaultJournalId,
                lineOptions = (remote.lineOptions + local.lineOptions).distinct(),
                busModels = (remote.busModels + local.busModels).distinct(),
                networkPreferences = mergeNetworkPreferences(remote.networkPreferences, local.networkPreferences)
            ) ?: local, queueChanges = true)
        }
        deleteNamespace(fromNamespace)
    }

    // Registration seeds only the detail level. Established accounts keep their
    // city visibility and defaults while adding any new personal presets.
    private fun mergeNetworkPreferences(account: String, guest: String): String {
        if (account.isBlank()) return guest
        if (guest.isBlank()) return account
        return runCatching {
            val saved = json.parseToJsonElement(account).jsonObject
            val incoming = json.parseToJsonElement(guest).jsonObject
            if (saved.keys == setOf("logDetail")) {
                return@runCatching JsonObject(incoming + saved).toString()
            }
            val merged = saved.toMutableMap()
            fun folded(value: JsonElement?) = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.uppercase()
            for (key in listOf("models", "lines")) {
                val additions = incoming[key] as? JsonArray ?: continue
                val existing = saved[key]?.jsonArray.orEmpty()
                fun identity(item: JsonElement): Pair<String, String>? {
                    if (key == "models") return folded(item)?.let { it to "" }
                    val line = item as? JsonObject ?: return null
                    return (folded(line["number"]) ?: return null) to (folded(line["title"]) ?: return null)
                }
                val seen = existing.mapNotNullTo(mutableSetOf(), ::identity)
                val extra = additions.filter { identity(it)?.let(seen::add) == true }
                if (extra.isNotEmpty()) merged[key] = JsonArray(existing + extra)
            }
            if (merged == saved) account else JsonObject(merged).toString()
        }.getOrDefault(account)
    }

    fun deleteNamespace(namespace: String) = database.transaction {
        queries.deleteNamespaceEntries(namespace)
        queries.deleteNamespaceJournals(namespace)
        queries.deleteNamespaceSettings(namespace)
        queries.deleteNamespaceMutations(namespace)
        queries.deleteNamespaceConflicts(namespace)
        queries.deleteNamespaceMetadata(namespace)
    }

    private fun enqueue(namespace: String, type: String, id: String, operation: String, baseRevision: Long, payload: JsonObject) {
        queries.insertPendingMutation(
            generateRandomId(), namespace, type, id, operation, baseRevision,
            payload.toString(), Clock.System.now().toString()
        )
    }

    private fun applyChange(namespace: String, change: SyncChange, overnightIds: Set<String> = emptySet(),
                            openIds: Set<String> = emptySet()) {
        val p = change.payload
        require(change.entityId.isNotBlank() && change.revision >= 0) { "Invalid sync record" }
        when (change.entityType) {
            "journal" -> queries.upsertJournal(
                namespace, change.entityId, p.string("name") ?: "Untitled journal", change.revision,
                p.string("deletedAt").takeUnless { it.isNullOrBlank() }, p.string("networkId").orEmpty()
            )
            "entry" -> queries.upsertEntry(
                namespace, change.entityId, requireNotNull(p.string("journalId")?.takeIf { it.isNotBlank() }) {
                    "A synced ride is missing its collection."
                },
                p.string("garageNumber") ?: "", p.string("lineNumber") ?: "", p.string("lineTitle") ?: "",
                p.string("busModel") ?: "", p.string("busSize") ?: "", p.string("dateOfSighting") ?: "", p.string("timeOfSighting") ?: "", p.string("exitTime") ?: "",
                stationJson(p["boardingStation"]),
                stationJson(p["exitStation"]),
                p.string("entryKind") ?: "unknown",
                when (p["exitNextDay"]) {
                    null -> change.entityId in overnightIds
                    JsonPrimitive(false) -> false
                    JsonPrimitive(true) -> true
                    else -> error("Invalid next-day confirmation")
                },
                change.revision, p.string("deletedAt").takeUnless { it.isNullOrBlank() },
                p.string("networkId") ?: "novi_sad", p.string("mode") ?: "bus",
                p.string("operatorId").orEmpty(), p.string("vehicleId").orEmpty(),
                p.string("routeId").orEmpty(), p.string("serviceNumber").orEmpty(),
                when (p["isOpen"]) {
                    null -> change.entityId in openIds && p.string("entryKind") == "ride" &&
                        !p.string("timeOfSighting").isNullOrBlank() && p.string("exitTime").isNullOrBlank() &&
                        p["exitStation"] !is JsonObject
                    JsonPrimitive(false) -> false
                    JsonPrimitive(true) -> true
                    else -> error("Invalid open log flag")
                }
            )
            "settings" -> {
                val lines = p["lineOptions"]?.toString() ?: "[]"
                val models = p["busModels"]?.toString() ?: "[]"
                queries.upsertSettings(namespace, p.string("defaultJournalId"), lines, models, change.revision,
                    p.string("networkPreferences") ?: queries.selectSettings(namespace).executeAsOneOrNull()?.network_preferences.orEmpty())
            }
            "conflict" -> {
                val local = p["localPayload"]?.jsonObject ?: JsonObject(emptyMap())
                val cloud = p["cloudPayload"]?.jsonObject ?: JsonObject(emptyMap())
                queries.upsertConflict(
                    p.string("id") ?: change.entityId, namespace, p.string("entityType") ?: "journal",
                    p.string("entityId") ?: "", p["baseRevision"]?.jsonPrimitive?.longOrNull ?: 0,
                    local.toString(), cloud.toString(), p.string("sourceDeviceId") ?: "", p.string("status") ?: "pending"
                )
            }
            else -> error("Unsupported sync record type")
        }
    }

    private fun entryPayload(journalId: String, entry: JournalEntry, previouslyNextDay: Boolean, previouslyOpen: Boolean) = buildJsonObject {
        put("id", entry.id); put("journalId", journalId); put("garageNumber", entry.garageNumber)
        put("lineNumber", entry.lineNumber); put("lineTitle", entry.lineTitle); put("busModel", entry.busModel)
        put("busSize", entry.busSize); put("dateOfSighting", entry.dateOfSighting); put("timeOfSighting", entry.timeOfSighting); put("exitTime", entry.exitTime)
        put("entryKind", entry.entryKind)
        put("networkId", entry.networkId); put("mode", entry.mode)
        put("operatorId", entry.operatorId); put("vehicleId", entry.vehicleId)
        put("routeId", entry.routeId); put("serviceNumber", entry.serviceNumber)
        // Only confirmed overnights and explicit clears require support on the server.
        if (entry.isOpen || previouslyOpen) put("isOpen", entry.isOpen)
        if (entry.exitNextDay || previouslyNextDay) put("exitNextDay", entry.exitNextDay)
        put("boardingStation", encodeStation(entry.boardingStation)?.let(json::parseToJsonElement) ?: JsonNull)
        put("exitStation", encodeStation(entry.exitStation)?.let(json::parseToJsonElement) ?: JsonNull)
    }

    private fun entryRowPayload(row: com.losmi.findmybus.db.Local_entry) = buildJsonObject {
        put("id", row.id); put("journalId", row.journal_id); put("garageNumber", row.garage_number)
        put("lineNumber", row.line_number); put("lineTitle", row.line_title); put("busModel", row.bus_model)
        put("busSize", row.bus_size); put("dateOfSighting", row.date_of_sighting); put("timeOfSighting", row.time_of_sighting); put("exitTime", row.exit_time)
        put("entryKind", row.entry_kind)
        put("networkId", row.network_id); put("mode", row.mode)
        put("operatorId", row.operator_id); put("vehicleId", row.vehicle_id)
        put("routeId", row.route_id); put("serviceNumber", row.service_number)
        if (row.is_open) put("isOpen", true)
        if (row.exit_next_day) put("exitNextDay", true)
        put("boardingStation", row.boarding_station_json?.let(json::parseToJsonElement) ?: JsonNull)
        put("exitStation", row.exit_station_json?.let(json::parseToJsonElement) ?: JsonNull)
    }

    private fun stationJson(value: kotlinx.serialization.json.JsonElement?): String? =
        value?.takeUnless { it == JsonNull }?.let { encodeStation(json.decodeFromJsonElement(RideStationSelection.serializer(), it)) }

    private fun encodeStation(value: RideStationSelection?): String? = value?.let { json.encodeToString(RideStationSelection.serializer(), it) }
    private fun decodeStation(value: String?): RideStationSelection? = value?.let { json.decodeFromString<RideStationSelection>(it) }

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.contentOrNull

    companion object { const val GUEST_NAMESPACE = "guest"; fun accountNamespace(id: String) = "account:$id" }
}
