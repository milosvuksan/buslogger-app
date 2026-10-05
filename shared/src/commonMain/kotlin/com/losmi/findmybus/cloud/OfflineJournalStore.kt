package com.losmi.findmybus.cloud

import com.losmi.findmybus.db.FindMyBusDatabase
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.model.JournalEntry
import com.losmi.findmybus.model.LineOption
import com.losmi.findmybus.platform.generateRandomId
import com.losmi.findmybus.util.JournalMerge
import kotlin.time.Clock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
    val revision: Long = 0
)

class OfflineJournalStore(
    private val database: FindMyBusDatabase,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false }
) {
    private val queries get() = database.findMyBusQueries

    fun loadJournals(namespace: String): List<Journal> {
        val entries = queries.selectEntries(namespace).executeAsList().groupBy { it.journal_id }
        return queries.selectJournals(namespace).executeAsList().map { row ->
            Journal(
                id = row.id,
                name = row.name,
                entries = entries[row.id].orEmpty().map { entry ->
                    JournalEntry(
                        id = entry.id,
                        garageNumber = entry.garage_number,
                        lineNumber = entry.line_number,
                        lineTitle = entry.line_title,
                        busModel = entry.bus_model,
                        busSize = entry.bus_size,
                        dateOfSighting = entry.date_of_sighting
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
                val old = oldJournals[journal.id]
                val changed = old == null || old.name != journal.name
                queries.upsertJournal(namespace, journal.id, journal.name, old?.revision ?: 0, null)
                if (queueChanges && changed) enqueue(
                    namespace, "journal", journal.id, "upsert", old?.revision ?: 0,
                    buildJsonObject { put("id", journal.id); put("name", journal.name) }
                )
                for (entry in journal.entries) {
                    val previous = oldEntries[entry.id]
                    val changedEntry = previous == null || previous.journal_id != journal.id ||
                        previous.garage_number != entry.garageNumber || previous.line_number != entry.lineNumber ||
                        previous.line_title != entry.lineTitle || previous.bus_model != entry.busModel ||
                        previous.bus_size != entry.busSize || previous.date_of_sighting != entry.dateOfSighting
                    queries.upsertEntry(
                        namespace, entry.id, journal.id, entry.garageNumber, entry.lineNumber,
                        entry.lineTitle, entry.busModel, entry.busSize, entry.dateOfSighting,
                        previous?.revision ?: 0, null
                    )
                    if (queueChanges && changedEntry) enqueue(
                        namespace, "entry", entry.id, "upsert", previous?.revision ?: 0,
                        entryPayload(journal.id, entry)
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
                    buildJsonObject { put("id", id); put("name", old.name) }
                )
            }
        }
    }

    fun loadSettings(namespace: String): LocalSettings? = queries.selectSettings(namespace).executeAsOneOrNull()?.let {
        LocalSettings(
            defaultJournalId = it.default_journal_id,
            lineOptions = runCatching { json.decodeFromString(ListSerializer(LineOption.serializer()), it.line_options_json) }.getOrDefault(emptyList()),
            busModels = runCatching { json.decodeFromString(ListSerializer(String.serializer()), it.bus_models_json) }.getOrDefault(emptyList()),
            revision = it.revision
        )
    }

    fun saveSettings(namespace: String, value: LocalSettings, queueChanges: Boolean) {
        val old = queries.selectSettings(namespace).executeAsOneOrNull()
        val lines = json.encodeToString(ListSerializer(LineOption.serializer()), value.lineOptions)
        val models = json.encodeToString(ListSerializer(String.serializer()), value.busModels)
        queries.upsertSettings(namespace, value.defaultJournalId, lines, models, old?.revision ?: value.revision)
        if (queueChanges && (old == null || old.default_journal_id != value.defaultJournalId || old.line_options_json != lines || old.bus_models_json != models)) {
            enqueue(namespace, "settings", "settings", "upsert", old?.revision ?: 0, buildJsonObject {
                value.defaultJournalId?.let { put("defaultJournalId", it) }
                put("lineOptions", json.parseToJsonElement(lines))
                put("busModels", json.parseToJsonElement(models))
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

    fun resetSyncedData(namespace: String) = database.transaction {
        queries.deleteNamespaceEntries(namespace)
        queries.deleteNamespaceJournals(namespace)
        queries.deleteNamespaceSettings(namespace)
        queries.deleteNamespaceConflicts(namespace)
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
                busModels = (remote.busModels + local.busModels).distinct()
            ) ?: local, queueChanges = true)
        }
        deleteNamespace(fromNamespace)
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

    private fun applyChange(namespace: String, change: SyncChange) {
        val p = change.payload
        when (change.entityType) {
            "journal" -> queries.upsertJournal(
                namespace, change.entityId, p.string("name") ?: "Untitled journal", change.revision,
                p.string("deletedAt").takeUnless { it.isNullOrBlank() }
            )
            "entry" -> queries.upsertEntry(
                namespace, change.entityId, p.string("journalId") ?: return,
                p.string("garageNumber") ?: "", p.string("lineNumber") ?: "", p.string("lineTitle") ?: "",
                p.string("busModel") ?: "", p.string("busSize") ?: "", p.string("dateOfSighting") ?: "",
                change.revision, p.string("deletedAt").takeUnless { it.isNullOrBlank() }
            )
            "settings" -> {
                val lines = p["lineOptions"]?.toString() ?: "[]"
                val models = p["busModels"]?.toString() ?: "[]"
                queries.upsertSettings(namespace, p.string("defaultJournalId"), lines, models, change.revision)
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
        }
    }

    private fun entryPayload(journalId: String, entry: JournalEntry) = buildJsonObject {
        put("id", entry.id); put("journalId", journalId); put("garageNumber", entry.garageNumber)
        put("lineNumber", entry.lineNumber); put("lineTitle", entry.lineTitle); put("busModel", entry.busModel)
        put("busSize", entry.busSize); put("dateOfSighting", entry.dateOfSighting)
    }

    private fun entryRowPayload(row: com.losmi.findmybus.db.Local_entry) = buildJsonObject {
        put("id", row.id); put("journalId", row.journal_id); put("garageNumber", row.garage_number)
        put("lineNumber", row.line_number); put("lineTitle", row.line_title); put("busModel", row.bus_model)
        put("busSize", row.bus_size); put("dateOfSighting", row.date_of_sighting)
    }

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.contentOrNull

    companion object { const val GUEST_NAMESPACE = "guest"; fun accountNamespace(id: String) = "account:$id" }
}
