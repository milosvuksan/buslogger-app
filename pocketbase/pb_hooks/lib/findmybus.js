function requireVerifiedUser(e) {
  if (!e.auth || e.auth.collection().name !== "users") throw new UnauthorizedError("Sign in required")
  if (!e.auth.getBool("verified")) throw new ForbiddenError("Verify your email before enabling sync")
  return e.auth
}

function bodyOf(e) { return e.requestInfo().body || {} }

function findOwned(app, collection, ownerId, field, value) {
  try {
    return app.findFirstRecordByFilter(collection, "owner = {:owner} && " + field + " = {:value}", { owner: ownerId, value })
  } catch (_) { return null }
}

function recordPayload(record, entityType, app) {
  if (!record) return {}
  if (entityType === "journal") return {
    id: record.getString("client_id"), name: record.getString("name"),
    revision: record.getInt("revision"), deletedAt: record.getString("deleted_at"),
  }
  if (entityType === "entry") {
    const journal = app.findRecordById("journals", record.getString("journal"))
    return {
      id: record.getString("client_id"), journalId: journal.getString("client_id"),
      garageNumber: record.getString("garage_number"), lineNumber: record.getString("line_number"),
      lineTitle: record.getString("line_title"), busModel: record.getString("bus_model"),
      busSize: record.getString("bus_size"), dateOfSighting: record.getString("date_of_sighting"),
      revision: record.getInt("revision"), deletedAt: record.getString("deleted_at"),
    }
  }
  return {
    defaultJournalId: record.getString("default_journal_id"),
    lineOptions: record.get("line_options") || [], busModels: record.get("bus_models") || [],
    revision: record.getInt("revision"),
  }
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

function createConflict(app, ownerId, mutation, cloudPayload, deviceId) {
  const conflict = new Record(app.findCollectionByNameOrId("sync_conflicts"))
  conflict.set("owner", ownerId); conflict.set("entity_type", mutation.entityType)
  conflict.set("entity_id", mutation.entityId); conflict.set("base_revision", Number(mutation.baseRevision || 0))
  conflict.set("local_payload", mutation.payload || {}); conflict.set("cloud_payload", cloudPayload || {})
  conflict.set("source_device_id", deviceId || ""); conflict.set("status", "pending"); app.save(conflict)
  addEvent(app, ownerId, mutation.mutationId, "conflict", conflict.id, "conflict", 0, {
    id: conflict.id, entityType: mutation.entityType, entityId: mutation.entityId,
    baseRevision: Number(mutation.baseRevision || 0), localPayload: mutation.payload || {},
    cloudPayload: cloudPayload || {}, sourceDeviceId: deviceId || "", status: "pending",
  })
  return conflict
}

function applyMutation(app, ownerId, mutation, deviceId) {
  if (!mutation.mutationId || !mutation.entityType || !mutation.entityId) throw new BadRequestError("Each mutation requires mutationId, entityType, and entityId")
  if (findOwned(app, "sync_events", ownerId, "mutation_id", mutation.mutationId)) return { duplicate: true }
  const type = mutation.entityType
  const collectionName = type === "journal" ? "journals" : type === "entry" ? "entries" : type === "settings" ? "user_settings" : ""
  if (!collectionName) throw new BadRequestError("Unsupported entityType")
  const field = type === "settings" ? "owner" : "client_id"
  const value = type === "settings" ? ownerId : mutation.entityId
  let record = findOwned(app, collectionName, ownerId, field, value)
  const currentRevision = record ? record.getInt("revision") : 0
  if (currentRevision !== Number(mutation.baseRevision || 0)) {
    return { conflict: createConflict(app, ownerId, mutation, recordPayload(record, type, app), deviceId) }
  }
  if (!record) {
    record = new Record(app.findCollectionByNameOrId(collectionName)); record.set("owner", ownerId)
    if (type !== "settings") record.set("client_id", mutation.entityId)
  }
  const p = mutation.payload || {}; const deleting = mutation.operation === "delete"
  if (type === "journal") {
    record.set("name", p.name || record.getString("name") || "Untitled journal")
    record.set("deleted_at", deleting ? new Date().toISOString() : "")
  } else if (type === "entry") {
    const journal = findOwned(app, "journals", ownerId, "client_id", p.journalId)
    if (!journal) throw new BadRequestError("Entry journal does not exist")
    record.set("journal", journal.id); record.set("garage_number", p.garageNumber || "")
    record.set("line_number", p.lineNumber || ""); record.set("line_title", p.lineTitle || "")
    record.set("bus_model", p.busModel || ""); record.set("bus_size", p.busSize || "")
    record.set("date_of_sighting", p.dateOfSighting || ""); record.set("deleted_at", deleting ? new Date().toISOString() : "")
  } else {
    record.set("default_journal_id", p.defaultJournalId || "")
    record.set("line_options", p.lineOptions || []); record.set("bus_models", p.busModels || [])
  }
  const revision = currentRevision + 1; record.set("revision", revision); app.save(record)
  const payload = recordPayload(record, type, app)
  addEvent(app, ownerId, mutation.mutationId, type, mutation.entityId, deleting ? "delete" : "upsert", revision, payload)
  const journalId = type === "journal" ? mutation.entityId : type === "entry" ? payload.journalId : ""
  if (journalId) snapshotJournal(app, ownerId, journalId, deleting ? "delete" : "save", deviceId, "")
  return { revision }
}

function touchDevice(app, ownerId, deviceId, platform, displayName) {
  if (!deviceId) throw new BadRequestError("deviceId is required")
  let device = findOwned(app, "devices", ownerId, "device_id", deviceId)
  if (!device) {
    device = new Record(app.findCollectionByNameOrId("devices")); device.set("owner", ownerId); device.set("device_id", deviceId)
  }
  device.set("platform", platform === "ios" ? "ios" : "android")
  device.set("display_name", displayName || ""); device.set("last_seen", new Date().toISOString()); app.save(device)
}

function serializeEvent(event) {
  return { cursor: event.getInt("sequence"), entityType: event.getString("entity_type"), entityId: event.getString("entity_id"), action: event.getString("action"), revision: event.getInt("revision"), payload: event.get("payload") || {} }
}

module.exports = { requireVerifiedUser, bodyOf, findOwned, recordPayload, addEvent, snapshotJournal, applyMutation, touchDevice, serializeEvent }
