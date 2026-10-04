/// <reference path="../pb_data/types.d.ts" />

const APP_PREFIX = "/api/findmybus"
const MAX_SYNC_EVENTS = 500

function requireVerifiedUser(e) {
  if (!e.auth || e.auth.collection().name !== "users") throw new UnauthorizedError("Sign in required")
  if (!e.auth.getBool("verified")) throw new ForbiddenError("Verify your email before enabling sync")
  return e.auth
}

function bodyOf(e) {
  return e.requestInfo().body || {}
}

function findOwned(app, collection, ownerId, field, value) {
  try {
    return app.findFirstRecordByFilter(
      collection,
      "owner = {:owner} && " + field + " = {:value}",
      { owner: ownerId, value: value },
    )
  } catch (_) {
    return null
  }
}

function recordPayload(record, entityType, app) {
  if (!record) return {}
  if (entityType === "journal") return {
    id: record.getString("client_id"),
    name: record.getString("name"),
    revision: record.getInt("revision"),
    deletedAt: record.getString("deleted_at"),
  }
  if (entityType === "entry") {
    const journal = app.findRecordById("journals", record.getString("journal"))
    return {
      id: record.getString("client_id"),
      journalId: journal.getString("client_id"),
      garageNumber: record.getString("garage_number"),
      lineNumber: record.getString("line_number"),
      lineTitle: record.getString("line_title"),
      busModel: record.getString("bus_model"),
      busSize: record.getString("bus_size"),
      dateOfSighting: record.getString("date_of_sighting"),
      revision: record.getInt("revision"),
      deletedAt: record.getString("deleted_at"),
    }
  }
  return {
    defaultJournalId: record.getString("default_journal_id"),
    lineOptions: record.get("line_options") || [],
    busModels: record.get("bus_models") || [],
    revision: record.getInt("revision"),
  }
}

function nextSequence(app, ownerId) {
  let state = findOwned(app, "sync_state", ownerId, "owner", ownerId)
  if (!state) {
    state = new Record(app.findCollectionByNameOrId("sync_state"))
    state.set("owner", ownerId)
    state.set("sequence", 0)
  }
  const sequence = state.getInt("sequence") + 1
  state.set("sequence", sequence)
  app.save(state)
  return sequence
}

function addEvent(app, ownerId, mutationId, entityType, entityId, action, revision, payload) {
  const event = new Record(app.findCollectionByNameOrId("sync_events"))
  event.set("owner", ownerId)
  event.set("sequence", nextSequence(app, ownerId))
  event.set("mutation_id", mutationId)
  event.set("entity_type", entityType)
  event.set("entity_id", entityId)
  event.set("action", action)
  event.set("revision", revision)
  event.set("payload", payload || {})
  app.save(event)
  return event
}

function snapshotJournal(app, ownerId, journalClientId, reason, deviceId, restoredFrom) {
  const journal = findOwned(app, "journals", ownerId, "client_id", journalClientId)
  if (!journal) return null
  const entries = app.findRecordsByFilter(
    "entries",
    "owner = {:owner} && journal = {:journal}",
    "date_of_sighting,client_id",
    10000,
    0,
    { owner: ownerId, journal: journal.id },
  )
  let versionNumber = 1
  const previous = app.findRecordsByFilter(
    "journal_versions",
    "owner = {:owner} && journal_client_id = {:journal}",
    "-version",
    1,
    0,
    { owner: ownerId, journal: journalClientId },
  )
  if (previous.length) versionNumber = previous[0].getInt("version") + 1

  const version = new Record(app.findCollectionByNameOrId("journal_versions"))
  version.set("owner", ownerId)
  version.set("journal_client_id", journalClientId)
  version.set("version", versionNumber)
  version.set("snapshot", {
    journal: recordPayload(journal, "journal", app),
    entries: entries.map((entry) => recordPayload(entry, "entry", app)),
  })
  version.set("reason", reason || "save")
  version.set("source_device_id", deviceId || "")
  version.set("restored_from", restoredFrom || "")
  app.save(version)
  return version
}

function createConflict(app, ownerId, mutation, cloudPayload, deviceId) {
  const conflict = new Record(app.findCollectionByNameOrId("sync_conflicts"))
  conflict.set("owner", ownerId)
  conflict.set("entity_type", mutation.entityType)
  conflict.set("entity_id", mutation.entityId)
  conflict.set("base_revision", Number(mutation.baseRevision || 0))
  conflict.set("local_payload", mutation.payload || {})
  conflict.set("cloud_payload", cloudPayload || {})
  conflict.set("source_device_id", deviceId || "")
  conflict.set("status", "pending")
  app.save(conflict)
  addEvent(app, ownerId, mutation.mutationId, "conflict", conflict.id, "conflict", 0, {
    id: conflict.id,
    entityType: mutation.entityType,
    entityId: mutation.entityId,
    baseRevision: Number(mutation.baseRevision || 0),
    localPayload: mutation.payload || {},
    cloudPayload: cloudPayload || {},
    sourceDeviceId: deviceId || "",
    status: "pending",
  })
  return conflict
}

function applyMutation(app, ownerId, mutation, deviceId) {
  if (!mutation.mutationId || !mutation.entityType || !mutation.entityId) {
    throw new BadRequestError("Each mutation requires mutationId, entityType, and entityId")
  }
  const alreadyProcessed = findOwned(app, "sync_events", ownerId, "mutation_id", mutation.mutationId)
  if (alreadyProcessed) return { duplicate: true }

  const entityType = mutation.entityType
  const collectionName = entityType === "journal" ? "journals" : entityType === "entry" ? "entries" : entityType === "settings" ? "user_settings" : ""
  if (!collectionName) throw new BadRequestError("Unsupported entityType")
  const lookupField = entityType === "settings" ? "owner" : "client_id"
  const lookupValue = entityType === "settings" ? ownerId : mutation.entityId
  let record = findOwned(app, collectionName, ownerId, lookupField, lookupValue)
  const currentRevision = record ? record.getInt("revision") : 0
  const baseRevision = Number(mutation.baseRevision || 0)
  if (currentRevision !== baseRevision) {
    return { conflict: createConflict(app, ownerId, mutation, recordPayload(record, entityType, app), deviceId) }
  }

  if (!record) {
    record = new Record(app.findCollectionByNameOrId(collectionName))
    record.set("owner", ownerId)
    if (entityType !== "settings") record.set("client_id", mutation.entityId)
  }
  const payload = mutation.payload || {}
  const deleting = mutation.operation === "delete"

  if (entityType === "journal") {
    record.set("name", payload.name || record.getString("name") || "Untitled journal")
    record.set("deleted_at", deleting ? new Date().toISOString() : "")
  } else if (entityType === "entry") {
    const journalId = payload.journalId
    const journal = findOwned(app, "journals", ownerId, "client_id", journalId)
    if (!journal) throw new BadRequestError("Entry journal does not exist")
    record.set("journal", journal.id)
    record.set("garage_number", payload.garageNumber || "")
    record.set("line_number", payload.lineNumber || "")
    record.set("line_title", payload.lineTitle || "")
    record.set("bus_model", payload.busModel || "")
    record.set("bus_size", payload.busSize || "")
    record.set("date_of_sighting", payload.dateOfSighting || "")
    record.set("deleted_at", deleting ? new Date().toISOString() : "")
  } else {
    record.set("default_journal_id", payload.defaultJournalId || "")
    record.set("line_options", payload.lineOptions || [])
    record.set("bus_models", payload.busModels || [])
  }

  const newRevision = currentRevision + 1
  record.set("revision", newRevision)
  app.save(record)
  const eventPayload = recordPayload(record, entityType, app)
  addEvent(app, ownerId, mutation.mutationId, entityType, mutation.entityId, deleting ? "delete" : "upsert", newRevision, eventPayload)

  const affectedJournal = entityType === "journal" ? mutation.entityId : entityType === "entry" ? eventPayload.journalId : ""
  if (affectedJournal) snapshotJournal(app, ownerId, affectedJournal, deleting ? "delete" : "save", deviceId, "")
  return { revision: newRevision }
}

function touchDevice(app, ownerId, deviceId, platform, displayName) {
  if (!deviceId) throw new BadRequestError("deviceId is required")
  let device = findOwned(app, "devices", ownerId, "device_id", deviceId)
  if (!device) {
    device = new Record(app.findCollectionByNameOrId("devices"))
    device.set("owner", ownerId)
    device.set("device_id", deviceId)
  }
  device.set("platform", platform === "ios" ? "ios" : "android")
  device.set("display_name", displayName || "")
  device.set("last_seen", new Date().toISOString())
  app.save(device)
}

function serializeEvent(event) {
  return {
    cursor: event.getInt("sequence"),
    entityType: event.getString("entity_type"),
    entityId: event.getString("entity_id"),
    action: event.getString("action"),
    revision: event.getInt("revision"),
    payload: event.get("payload") || {},
  }
}

routerAdd("POST", APP_PREFIX + "/sync", (e) => {
  const { requireVerifiedUser, bodyOf, findOwned, recordPayload, applyMutation, touchDevice, serializeEvent } = require(`${__hooks}/lib/findmybus.js`)
  const MAX_SYNC_EVENTS = 500
  const user = requireVerifiedUser(e)
  const body = bodyOf(e)
  const cursor = Math.max(0, Number(body.cursor || 0))
  const mutations = Array.isArray(body.mutations) ? body.mutations : []
  if (mutations.length > 250) throw new BadRequestError("At most 250 mutations are allowed per request")

  const results = []
  e.app.runInTransaction((tx) => {
    touchDevice(tx, user.id, body.deviceId, body.platform, body.deviceName)
    for (const mutation of mutations) results.push(applyMutation(tx, user.id, mutation, body.deviceId))
  })

  const state = findOwned(e.app, "sync_state", user.id, "owner", user.id)
  const latestCursor = state ? state.getInt("sequence") : 0
  const oldest = e.app.findRecordsByFilter("sync_events", "owner = {:owner}", "sequence", 1, 0, { owner: user.id })
  const fullResync = cursor > 0 && latestCursor > cursor && (!oldest.length || cursor < oldest[0].getInt("sequence") - 1)

  if (fullResync) {
    const changes = []
    const journals = e.app.findRecordsByFilter("journals", "owner = {:owner}", "client_id", 100000, 0, { owner: user.id })
    const entries = e.app.findRecordsByFilter("entries", "owner = {:owner}", "client_id", 100000, 0, { owner: user.id })
    const settings = e.app.findRecordsByFilter("user_settings", "owner = {:owner}", "", 1, 0, { owner: user.id })
    const conflicts = e.app.findRecordsByFilter("sync_conflicts", "owner = {:owner} && status = 'pending'", "created", 100000, 0, { owner: user.id })
    for (const record of journals) changes.push({ cursor: latestCursor, entityType: "journal", entityId: record.getString("client_id"), action: record.getString("deleted_at") ? "delete" : "upsert", revision: record.getInt("revision"), payload: recordPayload(record, "journal", e.app) })
    for (const record of entries) changes.push({ cursor: latestCursor, entityType: "entry", entityId: record.getString("client_id"), action: record.getString("deleted_at") ? "delete" : "upsert", revision: record.getInt("revision"), payload: recordPayload(record, "entry", e.app) })
    for (const record of settings) changes.push({ cursor: latestCursor, entityType: "settings", entityId: user.id, action: "upsert", revision: record.getInt("revision"), payload: recordPayload(record, "settings", e.app) })
    for (const record of conflicts) changes.push({ cursor: latestCursor, entityType: "conflict", entityId: record.id, action: "conflict", revision: 0, payload: { id: record.id, entityType: record.getString("entity_type"), entityId: record.getString("entity_id"), baseRevision: record.getInt("base_revision"), localPayload: record.get("local_payload") || {}, cloudPayload: record.get("cloud_payload") || {}, sourceDeviceId: record.getString("source_device_id"), status: record.getString("status") } })
    return e.json(200, { cursor: latestCursor, hasMore: false, fullResync: true, changes, results })
  }

  const events = e.app.findRecordsByFilter(
    "sync_events",
    "owner = {:owner} && sequence > {:cursor}",
    "sequence",
    MAX_SYNC_EVENTS + 1,
    0,
    { owner: user.id, cursor: cursor },
  )
  const hasMore = events.length > MAX_SYNC_EVENTS
  const page = hasMore ? events.slice(0, MAX_SYNC_EVENTS) : events
  const nextCursor = page.length ? page[page.length - 1].getInt("sequence") : cursor
  return e.json(200, { cursor: nextCursor, hasMore, fullResync: false, changes: page.map(serializeEvent), results })
}, $apis.requireAuth("users"))

routerAdd("GET", APP_PREFIX + "/history/{journalId}", (e) => {
  const { requireVerifiedUser } = require(`${__hooks}/lib/findmybus.js`)
  const user = requireVerifiedUser(e)
  const journalId = e.request.pathValue("journalId")
  const page = Math.max(1, Number(e.request.url.query().get("page") || 1))
  const perPage = Math.min(100, Math.max(1, Number(e.request.url.query().get("perPage") || 30)))
  const result = e.app.findRecordsByFilter(
    "journal_versions",
    "owner = {:owner} && journal_client_id = {:journal}",
    "-version",
    perPage,
    (page - 1) * perPage,
    { owner: user.id, journal: journalId },
  )
  return e.json(200, {
    page,
    items: result.map((record) => ({
      id: record.id,
      journalId: record.getString("journal_client_id"),
      version: record.getInt("version"),
      snapshot: record.get("snapshot"),
      reason: record.getString("reason"),
      sourceDeviceId: record.getString("source_device_id"),
      restoredFrom: record.getString("restored_from"),
      created: record.getString("created"),
    })),
  })
}, $apis.requireAuth("users"))

routerAdd("POST", APP_PREFIX + "/history/{versionId}/restore", (e) => {
  const { requireVerifiedUser, bodyOf, findOwned, recordPayload, addEvent, snapshotJournal } = require(`${__hooks}/lib/findmybus.js`)
  const user = requireVerifiedUser(e)
  const versionId = e.request.pathValue("versionId")
  const body = bodyOf(e)
  const version = e.app.findRecordById("journal_versions", versionId)
  if (version.getString("owner") !== user.id) throw new NotFoundError("Version not found")
  const snapshot = version.get("snapshot") || {}
  const journalData = snapshot.journal || {}
  const entryData = Array.isArray(snapshot.entries) ? snapshot.entries : []

  e.app.runInTransaction((tx) => {
    let journal = findOwned(tx, "journals", user.id, "client_id", journalData.id)
    if (!journal) {
      journal = new Record(tx.findCollectionByNameOrId("journals"))
      journal.set("owner", user.id)
      journal.set("client_id", journalData.id)
      journal.set("revision", 0)
    }
    journal.set("name", journalData.name || "Restored journal")
    journal.set("deleted_at", journalData.deletedAt || "")
    journal.set("revision", journal.getInt("revision") + 1)
    tx.save(journal)
    addEvent(tx, user.id, "restore:" + versionId + ":journal:" + Date.now(), "journal", journalData.id, "upsert", journal.getInt("revision"), recordPayload(journal, "journal", tx))

    const wanted = {}
    for (const item of entryData) wanted[item.id] = item
    const current = tx.findRecordsByFilter("entries", "owner = {:owner} && journal = {:journal}", "", 10000, 0, { owner: user.id, journal: journal.id })
    for (const entry of current) {
      if (!wanted[entry.getString("client_id")]) {
        entry.set("deleted_at", new Date().toISOString())
        entry.set("revision", entry.getInt("revision") + 1)
        tx.save(entry)
        addEvent(tx, user.id, "restore:" + versionId + ":delete:" + entry.id + ":" + Date.now(), "entry", entry.getString("client_id"), "delete", entry.getInt("revision"), recordPayload(entry, "entry", tx))
      }
    }
    for (const item of entryData) {
      let entry = findOwned(tx, "entries", user.id, "client_id", item.id)
      if (!entry) {
        entry = new Record(tx.findCollectionByNameOrId("entries"))
        entry.set("owner", user.id)
        entry.set("client_id", item.id)
        entry.set("revision", 0)
      }
      entry.set("journal", journal.id)
      entry.set("garage_number", item.garageNumber || "")
      entry.set("line_number", item.lineNumber || "")
      entry.set("line_title", item.lineTitle || "")
      entry.set("bus_model", item.busModel || "")
      entry.set("bus_size", item.busSize || "")
      entry.set("date_of_sighting", item.dateOfSighting || "")
      entry.set("deleted_at", item.deletedAt || "")
      entry.set("revision", entry.getInt("revision") + 1)
      tx.save(entry)
      addEvent(tx, user.id, "restore:" + versionId + ":entry:" + entry.id + ":" + Date.now(), "entry", item.id, "upsert", entry.getInt("revision"), recordPayload(entry, "entry", tx))
    }
    snapshotJournal(tx, user.id, journalData.id, "restore", body.deviceId || "", versionId)
  })
  return e.json(200, { success: true })
}, $apis.requireAuth("users"))

routerAdd("POST", APP_PREFIX + "/conflicts/{conflictId}/resolve", (e) => {
  const { requireVerifiedUser, bodyOf, findOwned, applyMutation } = require(`${__hooks}/lib/findmybus.js`)
  const user = requireVerifiedUser(e)
  const conflictId = e.request.pathValue("conflictId")
  const body = bodyOf(e)
  if (body.choice !== "local" && body.choice !== "cloud") throw new BadRequestError("choice must be local or cloud")
  const conflict = e.app.findRecordById("sync_conflicts", conflictId)
  if (conflict.getString("owner") !== user.id || conflict.getString("status") !== "pending") throw new NotFoundError("Pending conflict not found")
  const entityType = conflict.getString("entity_type")
  const entityId = conflict.getString("entity_id")
  const collection = entityType === "journal" ? "journals" : entityType === "entry" ? "entries" : "user_settings"
  const record = findOwned(e.app, collection, user.id, entityType === "settings" ? "owner" : "client_id", entityType === "settings" ? user.id : entityId)
  const currentRevision = record ? record.getInt("revision") : 0
  const payload = body.choice === "local" ? conflict.get("local_payload") : conflict.get("cloud_payload")
  const mutation = {
    mutationId: "resolve:" + conflictId + ":" + Date.now(),
    entityType,
    entityId,
    operation: payload && payload.deletedAt ? "delete" : "upsert",
    baseRevision: currentRevision,
    payload: payload || {},
  }
  e.app.runInTransaction((tx) => {
    applyMutation(tx, user.id, mutation, body.deviceId || conflict.getString("source_device_id"))
    const pending = tx.findRecordById("sync_conflicts", conflictId)
    pending.set("status", body.choice === "local" ? "resolved_local" : "resolved_cloud")
    tx.save(pending)
  })
  return e.json(200, { success: true })
}, $apis.requireAuth("users"))

cronAdd("findmybusHistoryRetention", "17 3 * * *", () => {
  const cutoff = new Date()
  cutoff.setUTCDate(cutoff.getUTCDate() - 90)
  const oldVersions = $app.findRecordsByFilter("journal_versions", "created < {:cutoff}", "created", 10000, 0, { cutoff: cutoff.toISOString() })
  for (const version of oldVersions) $app.delete(version)

  const journals = $app.findRecordsByFilter("journals", "", "", 100000, 0)
  for (const journal of journals) {
    const overflow = $app.findRecordsByFilter(
      "journal_versions",
      "owner = {:owner} && journal_client_id = {:journal}",
      "-version",
      10000,
      100,
      { owner: journal.getString("owner"), journal: journal.getString("client_id") },
    )
    for (const version of overflow) $app.delete(version)
  }

  const tombstoneCutoff = new Date()
  tombstoneCutoff.setUTCDate(tombstoneCutoff.getUTCDate() - 365)
  const oldEntries = $app.findRecordsByFilter("entries", "deleted_at != '' && deleted_at < {:cutoff}", "deleted_at", 100000, 0, { cutoff: tombstoneCutoff.toISOString() })
  for (const entry of oldEntries) $app.delete(entry)
  const oldJournals = $app.findRecordsByFilter("journals", "deleted_at != '' && deleted_at < {:cutoff}", "deleted_at", 100000, 0, { cutoff: tombstoneCutoff.toISOString() })
  for (const journal of oldJournals) $app.delete(journal)
  const oldEvents = $app.findRecordsByFilter("sync_events", "created < {:cutoff}", "created", 100000, 0, { cutoff: tombstoneCutoff.toISOString() })
  for (const event of oldEvents) $app.delete(event)
})
