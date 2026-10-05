function requireVerifiedUser(e) {
  if (!e.auth || e.auth.collection().name !== "users") throw new UnauthorizedError("Sign in required")
  if (!e.auth.getBool("verified")) throw new ForbiddenError("Verify your email before enabling sync")
  return e.auth
}

function bodyOf(e) { return e.requestInfo().body || {} }

/** JSON fields come back from record.get() as raw bytes; parse them before reading properties. */
function jsonField(record, field, fallback) {
  const empty = fallback === undefined ? {} : fallback
  try { return JSON.parse(record.getString(field) || "null") || empty } catch (_) { return empty }
}

function findOwned(app, collection, ownerId, field, value) {
  try {
    return app.findFirstRecordByFilter(collection, "owner = {:owner} && " + field + " = {:value}", { owner: ownerId, value })
  } catch (_) { return null }
}

function collectionFor(type) {
  return type === "journal" ? "journals" : type === "entry" ? "entries" : type === "settings" ? "user_settings" : ""
}

function findEntity(app, ownerId, type, entityId) {
  return type === "settings"
    ? findOwned(app, "user_settings", ownerId, "owner", ownerId)
    : findOwned(app, collectionFor(type), ownerId, "client_id", entityId)
}

function recordPayload(record, entityType, app) {
  if (!record) return {}
  if (entityType === "journal") return {
    id: record.getString("client_id"), name: record.getString("name"),
    revision: record.getInt("revision"), deletedAt: record.getString("deleted_at"),
  }
  if (entityType === "entry") {
    let journalId = ""
    try { journalId = app.findRecordById("journals", record.getString("journal")).getString("client_id") } catch (_) {}
    return {
      id: record.getString("client_id"), journalId,
      garageNumber: record.getString("garage_number"), lineNumber: record.getString("line_number"),
      lineTitle: record.getString("line_title"), busModel: record.getString("bus_model"),
      busSize: record.getString("bus_size"), dateOfSighting: record.getString("date_of_sighting"),
      revision: record.getInt("revision"), deletedAt: record.getString("deleted_at"),
    }
  }
  return {
    defaultJournalId: record.getString("default_journal_id"),
    lineOptions: jsonField(record, "line_options", []), busModels: jsonField(record, "bus_models", []),
    revision: record.getInt("revision"),
  }
}

/** The user-visible fields of each entity type; revision and deletedAt are bookkeeping. */
const CONTENT_FIELDS = {
  journal: ["name"],
  entry: ["journalId", "garageNumber", "lineNumber", "lineTitle", "busModel", "busSize", "dateOfSighting"],
  settings: ["defaultJournalId", "lineOptions", "busModels"],
}

function sameContent(type, a, b) {
  for (const field of CONTENT_FIELDS[type] || []) {
    const left = a[field] === undefined || a[field] === null ? "" : a[field]
    const right = b[field] === undefined || b[field] === null ? "" : b[field]
    if (JSON.stringify(left) !== JSON.stringify(right)) return false
  }
  return true
}

function nextSequence(app, ownerId) {
  let state = findOwned(app, "sync_state", ownerId, "owner", ownerId)
  if (!state) {
    state = new Record(app.findCollectionByNameOrId("sync_state"))
    state.set("owner", ownerId); state.set("sequence", 0)
  }
  const sequence = state.getInt("sequence") + 1
  state.set("sequence", sequence); app.save(state)
  return sequence
}

function addEvent(app, ownerId, mutationId, entityType, entityId, action, revision, payload) {
  const event = new Record(app.findCollectionByNameOrId("sync_events"))
  event.set("owner", ownerId); event.set("sequence", nextSequence(app, ownerId))
  event.set("mutation_id", mutationId); event.set("entity_type", entityType)
  event.set("entity_id", entityId); event.set("action", action)
  event.set("revision", revision); event.set("payload", payload || {})
  app.save(event)
  return event
}

function emitRecord(app, ownerId, mutationId, type, entityId, record) {
  const payload = recordPayload(record, type, app)
  addEvent(app, ownerId, mutationId, type, entityId, payload.deletedAt ? "delete" : "upsert", record.getInt("revision"), payload)
  return payload
}

function snapshotJournal(app, ownerId, journalClientId, reason, deviceId, restoredFrom) {
  const journal = findOwned(app, "journals", ownerId, "client_id", journalClientId)
  if (!journal) return null
  const entries = app.findRecordsByFilter(
    "entries", "owner = {:owner} && journal = {:journal}", "date_of_sighting,client_id", 10000, 0,
    { owner: ownerId, journal: journal.id },
  )
  const previous = app.findRecordsByFilter(
    "journal_versions", "owner = {:owner} && journal_client_id = {:journal}", "-version", 1, 0,
    { owner: ownerId, journal: journalClientId },
  )
  const version = new Record(app.findCollectionByNameOrId("journal_versions"))
  version.set("owner", ownerId); version.set("journal_client_id", journalClientId)
  version.set("version", previous.length ? previous[0].getInt("version") + 1 : 1)
  version.set("snapshot", { journal: recordPayload(journal, "journal", app), entries: entries.map((x) => recordPayload(x, "entry", app)) })
  version.set("reason", reason || "save"); version.set("source_device_id", deviceId || "")
  version.set("restored_from", restoredFrom || ""); app.save(version)
  return version
}

function conflictPayload(conflict) {
  const local = jsonField(conflict, "local_payload")
  return {
    id: conflict.id, entityType: conflict.getString("entity_type"), entityId: conflict.getString("entity_id"),
    baseRevision: conflict.getInt("base_revision"), localPayload: local,
    cloudPayload: jsonField(conflict, "cloud_payload"), sourceDeviceId: conflict.getString("source_device_id"),
    localOperation: local.deletedAt ? "delete" : "upsert", status: conflict.getString("status"),
  }
}

function createConflict(app, ownerId, mutation, cloudPayload, deviceId) {
  const local = Object.assign({}, mutation.payload || {})
  // Deletes carry no deletedAt of their own; record it so "keep mine" deletes instead of restoring.
  if (mutation.operation === "delete" && !local.deletedAt) local.deletedAt = new Date().toISOString()
  const conflict = new Record(app.findCollectionByNameOrId("sync_conflicts"))
  conflict.set("owner", ownerId); conflict.set("entity_type", mutation.entityType)
  conflict.set("entity_id", mutation.entityId); conflict.set("base_revision", Number(mutation.baseRevision || 0))
  conflict.set("local_payload", local); conflict.set("cloud_payload", cloudPayload || {})
  conflict.set("source_device_id", deviceId || ""); conflict.set("status", "pending"); app.save(conflict)
  addEvent(app, ownerId, mutation.mutationId, "conflict", conflict.id, "conflict", 0, conflictPayload(conflict))
  return conflict
}

function text(value, max) { return String(value === undefined || value === null ? "" : value).slice(0, max) }

/** Returns the journal an entry belongs to, recreating a missing one and reviving a deleted one. */
function journalForEntry(app, ownerId, journalId, mutationId) {
  if (!journalId) throw new BadRequestError("Entry journalId is required")
  let journal = findOwned(app, "journals", ownerId, "client_id", journalId)
  if (journal && !journal.getString("deleted_at")) return journal
  if (!journal) {
    journal = new Record(app.findCollectionByNameOrId("journals"))
    journal.set("owner", ownerId); journal.set("client_id", journalId)
    journal.set("name", "Recovered rides"); journal.set("revision", 0)
  }
  journal.set("deleted_at", "")
  journal.set("revision", journal.getInt("revision") + 1)
  app.save(journal)
  emitRecord(app, ownerId, mutationId + ":journal", "journal", journalId, journal)
  return journal
}

/**
 * Applies one client mutation. A revision mismatch only becomes a conflict when both sides really
 * disagree: deleting something already deleted, re-sending identical content, or touching a record
 * the cloud no longer has are accepted silently. `force` skips the revision check (conflict resolution).
 */
function applyMutation(app, ownerId, mutation, deviceId, force) {
  if (!mutation.mutationId || !mutation.entityType || !mutation.entityId) throw new BadRequestError("Each mutation requires mutationId, entityType, and entityId")
  if (findOwned(app, "sync_events", ownerId, "mutation_id", mutation.mutationId)) return { duplicate: true }
  const type = mutation.entityType
  const collectionName = collectionFor(type)
  if (!collectionName) throw new BadRequestError("Unsupported entityType")
  const p = mutation.payload || {}
  const deleting = mutation.operation === "delete" && type !== "settings"
  let record = findEntity(app, ownerId, type, mutation.entityId)
  const currentRevision = record ? record.getInt("revision") : 0

  if (deleting && !record) return { revision: 0, skipped: "missing" }
  if (record && !force && currentRevision !== Number(mutation.baseRevision || 0)) {
    const cloud = recordPayload(record, type, app)
    if (deleting && cloud.deletedAt) return { revision: currentRevision, skipped: "already_deleted" }
    if (!deleting && !cloud.deletedAt && sameContent(type, p, cloud)) return { revision: currentRevision, skipped: "unchanged" }
    return { conflict: createConflict(app, ownerId, mutation, cloud, deviceId).id }
  }

  if (!record) {
    record = new Record(app.findCollectionByNameOrId(collectionName)); record.set("owner", ownerId)
    if (type !== "settings") record.set("client_id", mutation.entityId)
  }
  if (deleting) {
    record.set("deleted_at", p.deletedAt || new Date().toISOString())
  } else if (type === "journal") {
    record.set("name", text(p.name, 200).trim() || record.getString("name") || "Untitled journal")
    record.set("deleted_at", "")
  } else if (type === "entry") {
    const garage = text(p.garageNumber, 50).trim()
    if (!garage) throw new BadRequestError("Entry garageNumber is required")
    record.set("journal", journalForEntry(app, ownerId, p.journalId, mutation.mutationId).id)
    record.set("garage_number", garage); record.set("line_number", text(p.lineNumber, 50))
    record.set("line_title", text(p.lineTitle, 300)); record.set("bus_model", text(p.busModel, 200))
    record.set("bus_size", text(p.busSize, 50))
    record.set("date_of_sighting", text(p.dateOfSighting, 40) || new Date().toISOString().slice(0, 10))
    record.set("deleted_at", "")
  } else {
    record.set("default_journal_id", text(p.defaultJournalId, 100))
    record.set("line_options", p.lineOptions || []); record.set("bus_models", p.busModels || [])
  }
  const revision = currentRevision + 1; record.set("revision", revision); app.save(record)
  const payload = emitRecord(app, ownerId, mutation.mutationId, type, mutation.entityId, record)
  const journalId = type === "journal" ? mutation.entityId : type === "entry" ? payload.journalId : ""
  if (journalId) snapshotJournal(app, ownerId, journalId, deleting ? "delete" : "save", deviceId, "")
  return { revision }
}

/**
 * Resolves a conflict. "local" re-applies this device's version (including deletes), "cloud" keeps
 * what the server has now, and "delete" removes the record either way. Other pending conflicts for
 * the same record are closed too, and every client is told so the conflict disappears everywhere.
 */
function resolveConflict(app, ownerId, conflictId, choice, deviceId) {
  if (choice !== "local" && choice !== "cloud" && choice !== "delete") throw new BadRequestError("choice must be local, cloud or delete")
  let conflict
  try { conflict = app.findRecordById("sync_conflicts", conflictId) } catch (_) { throw new NotFoundError("Conflict not found") }
  if (conflict.getString("owner") !== ownerId) throw new NotFoundError("Conflict not found")
  if (conflict.getString("status") !== "pending") return { success: true, alreadyResolved: true, status: conflict.getString("status") }

  const type = conflict.getString("entity_type")
  const entityId = conflict.getString("entity_id")
  const source = deviceId || conflict.getString("source_device_id")
  const stamp = "resolve:" + conflictId + ":" + Date.now()
  app.runInTransaction((tx) => {
    const record = findEntity(tx, ownerId, type, entityId)
    const local = jsonField(conflict, "local_payload")
    if (choice === "local") {
      applyMutation(tx, ownerId, { mutationId: stamp, entityType: type, entityId, operation: local.deletedAt ? "delete" : "upsert", payload: local }, source, true)
    } else if (!record) {
      // The cloud has no copy at all: tell every device to drop its local one too.
      if (type !== "settings") addEvent(tx, ownerId, stamp, type, entityId, "delete", 0, Object.assign({}, local, { revision: 0, deletedAt: local.deletedAt || new Date().toISOString() }))
    } else if (choice === "delete" && type !== "settings" && !record.getString("deleted_at")) {
      applyMutation(tx, ownerId, { mutationId: stamp, entityType: type, entityId, operation: "delete", payload: {} }, source, true)
    } else {
      // Re-announce the cloud copy so the device that conflicted overwrites its local version.
      emitRecord(tx, ownerId, stamp, type, entityId, record)
    }
    const status = choice === "cloud" ? "resolved_cloud" : "resolved_local"
    const pending = tx.findRecordsByFilter(
      "sync_conflicts", "owner = {:owner} && entity_type = {:type} && entity_id = {:entity} && status = 'pending'", "created", 1000, 0,
      { owner: ownerId, type, entity: entityId },
    )
    for (const item of pending) {
      item.set("status", status); tx.save(item)
      addEvent(tx, ownerId, stamp + ":" + item.id, "conflict", item.id, "conflict", 0, conflictPayload(item))
    }
  })
  return { success: true }
}

function touchDevice(app, ownerId, deviceId, platform, displayName) {
  if (!deviceId) throw new BadRequestError("deviceId is required")
  let device = findOwned(app, "devices", ownerId, "device_id", deviceId)
  if (!device) {
    device = new Record(app.findCollectionByNameOrId("devices")); device.set("owner", ownerId); device.set("device_id", text(deviceId, 100))
  }
  const field = device.collection().fields.getByName("platform")
  const allowed = field && field.values ? field.values : ["android", "ios"]
  device.set("platform", allowed.includes(platform) ? platform : platform === "ios" ? "ios" : "android")
  device.set("display_name", text(displayName, 100)); device.set("last_seen", new Date().toISOString()); app.save(device)
}

function serializeEvent(event) {
  return { cursor: event.getInt("sequence"), entityType: event.getString("entity_type"), entityId: event.getString("entity_id"), action: event.getString("action"), revision: event.getInt("revision"), payload: event.get("payload") || {} }
}

/** Every current journal, entry, setting and pending conflict, for clients starting from scratch. */
function fullState(app, ownerId, cursor) {
  const changes = []
  const journals = app.findRecordsByFilter("journals", "owner = {:owner}", "client_id", 100000, 0, { owner: ownerId })
  const journalIds = {}
  for (const record of journals) {
    journalIds[record.id] = record.getString("client_id")
    const payload = recordPayload(record, "journal", app)
    changes.push({ cursor, entityType: "journal", entityId: payload.id, action: payload.deletedAt ? "delete" : "upsert", revision: payload.revision, payload })
  }
  const entries = app.findRecordsByFilter("entries", "owner = {:owner}", "client_id", 100000, 0, { owner: ownerId })
  for (const record of entries) {
    const payload = {
      id: record.getString("client_id"), journalId: journalIds[record.getString("journal")] || "",
      garageNumber: record.getString("garage_number"), lineNumber: record.getString("line_number"),
      lineTitle: record.getString("line_title"), busModel: record.getString("bus_model"),
      busSize: record.getString("bus_size"), dateOfSighting: record.getString("date_of_sighting"),
      revision: record.getInt("revision"), deletedAt: record.getString("deleted_at"),
    }
    changes.push({ cursor, entityType: "entry", entityId: payload.id, action: payload.deletedAt ? "delete" : "upsert", revision: payload.revision, payload })
  }
  const settings = app.findRecordsByFilter("user_settings", "owner = {:owner}", "", 1, 0, { owner: ownerId })
  for (const record of settings) changes.push({ cursor, entityType: "settings", entityId: ownerId, action: "upsert", revision: record.getInt("revision"), payload: recordPayload(record, "settings", app) })
  const conflicts = app.findRecordsByFilter("sync_conflicts", "owner = {:owner} && status = 'pending'", "created", 100000, 0, { owner: ownerId })
  for (const record of conflicts) changes.push({ cursor, entityType: "conflict", entityId: record.id, action: "conflict", revision: 0, payload: conflictPayload(record) })
  return changes
}

module.exports = {
  requireVerifiedUser, bodyOf, jsonField, findOwned, recordPayload, addEvent, snapshotJournal, applyMutation,
  resolveConflict, touchDevice, serializeEvent, fullState,
}
