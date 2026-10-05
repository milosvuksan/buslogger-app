/// <reference path="../pb_data/types.d.ts" />

// Route handlers run in isolated contexts, so shared code lives in lib/findmybus.js and is required per handler.
const APP_PREFIX = "/api/findmybus"

routerAdd("POST", APP_PREFIX + "/sync", (e) => {
  const { requireVerifiedUser, bodyOf, findOwned, applyMutation, touchDevice, serializeEvent, fullState } = require(`${__hooks}/lib/findmybus.js`)
  const MAX_SYNC_EVENTS = 500
  const user = requireVerifiedUser(e)
  const body = bodyOf(e)
  const cursor = Math.max(0, Number(body.cursor || 0))
  const mutations = Array.isArray(body.mutations) ? body.mutations : []
  if (mutations.length > 250) throw new BadRequestError("At most 250 mutations are allowed per request")

  const results = []
  e.app.runInTransaction((tx) => {
    touchDevice(tx, user.id, body.deviceId, body.platform, body.deviceName)
    for (const mutation of mutations) results.push(applyMutation(tx, user.id, mutation, body.deviceId, false))
  })

  const state = findOwned(e.app, "sync_state", user.id, "owner", user.id)
  const latestCursor = state ? state.getInt("sequence") : 0
  const oldest = e.app.findRecordsByFilter("sync_events", "owner = {:owner}", "sequence", 1, 0, { owner: user.id })
  // `snapshot: true` asks for the full current state instead of the event log (used by the web client).
  const fullResync = body.snapshot === true ||
    (cursor > 0 && latestCursor > cursor && (!oldest.length || cursor < oldest[0].getInt("sequence") - 1))
  if (fullResync) {
    return e.json(200, { cursor: latestCursor, hasMore: false, fullResync: true, changes: fullState(e.app, user.id, latestCursor), results })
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
  const { requireVerifiedUser, bodyOf, jsonField, findOwned, recordPayload, addEvent, snapshotJournal } = require(`${__hooks}/lib/findmybus.js`)
  const user = requireVerifiedUser(e)
  const versionId = e.request.pathValue("versionId")
  const body = bodyOf(e)
  let version
  try { version = e.app.findRecordById("journal_versions", versionId) } catch (_) { throw new NotFoundError("Version not found") }
  if (version.getString("owner") !== user.id) throw new NotFoundError("Version not found")
  const snapshot = jsonField(version, "snapshot")
  const journalData = snapshot.journal || {}
  if (!journalData.id) throw new BadRequestError("This version has no collection data")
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
    addEvent(tx, user.id, "restore:" + versionId + ":journal:" + Date.now(), "journal", journalData.id, journalData.deletedAt ? "delete" : "upsert", journal.getInt("revision"), recordPayload(journal, "journal", tx))

    const wanted = {}
    for (const item of entryData) wanted[item.id] = item
    const current = tx.findRecordsByFilter("entries", "owner = {:owner} && journal = {:journal}", "", 10000, 0, { owner: user.id, journal: journal.id })
    for (const entry of current) {
      if (!wanted[entry.getString("client_id")] && !entry.getString("deleted_at")) {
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
      entry.set("garage_number", item.garageNumber || "?")
      entry.set("line_number", item.lineNumber || "")
      entry.set("line_title", item.lineTitle || "")
      entry.set("bus_model", item.busModel || "")
      entry.set("bus_size", item.busSize || "")
      entry.set("date_of_sighting", item.dateOfSighting || new Date().toISOString().slice(0, 10))
      entry.set("deleted_at", item.deletedAt || "")
      entry.set("revision", entry.getInt("revision") + 1)
      tx.save(entry)
      addEvent(tx, user.id, "restore:" + versionId + ":entry:" + entry.id + ":" + Date.now(), "entry", item.id, item.deletedAt ? "delete" : "upsert", entry.getInt("revision"), recordPayload(entry, "entry", tx))
    }
    snapshotJournal(tx, user.id, journalData.id, "restore", body.deviceId || "", versionId)
  })
  return e.json(200, { success: true })
}, $apis.requireAuth("users"))

routerAdd("POST", APP_PREFIX + "/conflicts/{conflictId}/resolve", (e) => {
  const { requireVerifiedUser, bodyOf, resolveConflict } = require(`${__hooks}/lib/findmybus.js`)
  const user = requireVerifiedUser(e)
  const body = bodyOf(e)
  return e.json(200, resolveConflict(e.app, user.id, e.request.pathValue("conflictId"), body.choice, body.deviceId || ""))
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
  const oldConflicts = $app.findRecordsByFilter("sync_conflicts", "status != 'pending' && updated < {:cutoff}", "updated", 100000, 0, { cutoff: tombstoneCutoff.toISOString() })
  for (const conflict of oldConflicts) $app.delete(conflict)
})
