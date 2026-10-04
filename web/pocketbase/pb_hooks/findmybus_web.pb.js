/// <reference path="../pb_data/types.d.ts" />

const WEB_PREFIX = "/api/findmybus/public"

function countPoints(values, limit) {
  const counts = {}
  for (const value of values) if (value) counts[value] = (counts[value] || 0) + 1
  return Object.keys(counts).map((label) => ({ label, value: counts[label] })).sort((a, b) => b.value - a.value).slice(0, limit || 100)
}

function dateParts(value) {
  const date = new Date(String(value).slice(0, 10) + "T00:00:00Z")
  return Number.isNaN(date.getTime()) ? null : date
}

function communitySummary(records, days) {
  let filtered = records
  if (days) {
    const cutoff = new Date(); cutoff.setUTCHours(0, 0, 0, 0); cutoff.setUTCDate(cutoff.getUTCDate() - days + 1)
    filtered = records.filter((item) => { const date = dateParts(item.entry.getString("date_of_sighting")); return date && date >= cutoff })
  }
  return {
    logs: filtered.length,
    uniqueBuses: new Set(filtered.map((item) => item.entry.getString("garage_number")).filter(Boolean)).size,
    uniqueLines: new Set(filtered.map((item) => item.entry.getString("line_number")).filter(Boolean)).size,
    activeSpotters: new Set(filtered.map((item) => item.owner)).size,
  }
}

function profileStats(app, user) {
  const entries = app.findRecordsByFilter("entries", "owner = {:owner} && deleted_at = ''", "-date_of_sighting,-created", 100000, 0, { owner: user.id })
  const uniqueBuses = new Set(entries.map((entry) => entry.getString("garage_number")).filter(Boolean))
  const uniqueLines = new Set(entries.map((entry) => entry.getString("line_number")).filter(Boolean))
  const dates = [...new Set(entries.map((entry) => entry.getString("date_of_sighting").slice(0, 10)).filter(Boolean))].sort().reverse()
  let streak = dates.length ? 1 : 0
  for (let index = 0; index < dates.length - 1; index++) {
    const current = dateParts(dates[index]); const next = dateParts(dates[index + 1])
    if (!current || !next || Math.round((current - next) / 86400000) !== 1) break
    streak++
  }
  const monthNames = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
  const monthLabels = entries.map((entry) => dateParts(entry.getString("date_of_sighting"))).filter(Boolean).map((date) => `${monthNames[date.getUTCMonth()]} ${date.getUTCFullYear()}`)
  const months = countPoints(monthLabels)
  const weekdayOrder = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
  const weekdayValues = entries.map((entry) => dateParts(entry.getString("date_of_sighting"))).filter(Boolean).map((date) => weekdayOrder[(date.getUTCDay() + 6) % 7])
  const weekdayCounts = countPoints(weekdayValues).reduce((map, point) => { map[point.label] = point.value; return map }, {})
  const recentMonths = [...new Set(monthLabels)].slice(0, 6).reverse()
  const monthCounts = countPoints(monthLabels).reduce((map, point) => { map[point.label] = point.value; return map }, {})
  const displayName = user.getString("display_name") || user.getString("username")
  return {
    username: user.getString("username"), displayName, bio: user.getString("bio"),
    initials: displayName.split(/\s+/).slice(0, 2).map((part) => part.charAt(0).toUpperCase()).join(""),
    totalLogs: entries.length, uniqueBuses: uniqueBuses.size, uniqueLines: uniqueLines.size, currentStreak: streak,
    repeatRatePercent: entries.length ? Math.round(Math.max(0, entries.length - uniqueBuses.size) / entries.length * 100) : 0,
    busiestMonthLabel: months[0] ? months[0].label : "No data", busiestMonthCount: months[0] ? months[0].value : 0,
    topLines: countPoints(entries.map((entry) => entry.getString("line_number")), 6),
    topModels: countPoints(entries.map((entry) => entry.getString("bus_model") || "Unknown"), 6),
    sizeBreakdown: countPoints(entries.map((entry) => entry.getString("bus_size") || "Unknown"), 6),
    weekdayActivity: weekdayOrder.map((label) => ({ label, value: weekdayCounts[label] || 0 })),
    monthlyActivity: recentMonths.map((label) => ({ label: label.split(" ")[0], value: monthCounts[label] || 0 })),
    recentLogs: entries.slice(0, 12).map((entry) => ({ id: entry.getString("client_id"), garageNumber: entry.getString("garage_number"), lineNumber: entry.getString("line_number"), lineTitle: entry.getString("line_title"), busModel: entry.getString("bus_model"), busSize: entry.getString("bus_size"), dateOfSighting: entry.getString("date_of_sighting") })),
  }
}

routerAdd("GET", WEB_PREFIX + "/profiles", (e) => {
  const search = String(e.request.url.query().get("search") || "").toLowerCase().trim()
  const users = e.app.findRecordsByFilter("users", "is_public = true && username != ''", "-updated", 200, 0)
  const items = users.map((user) => profileStats(e.app, user)).filter((profile) => !search || `${profile.displayName} ${profile.username} ${profile.bio}`.toLowerCase().includes(search))
  const records = []
  for (const user of users) {
    const entries = e.app.findRecordsByFilter("entries", "owner = {:owner} && deleted_at = ''", "-date_of_sighting", 100000, 0, { owner: user.id })
    for (const entry of entries) records.push({ entry, owner: user.id })
  }
  return e.json(200, { items, periods: { today: communitySummary(records, 1), week: communitySummary(records, 7), month: communitySummary(records, 30), all: communitySummary(records, 0) } })
})

routerAdd("GET", WEB_PREFIX + "/profiles/{username}", (e) => {
  let user
  try { user = e.app.findFirstRecordByFilter("users", "is_public = true && username = {:username}", { username: e.request.pathValue("username") }) }
  catch (_) { throw new NotFoundError("Public profile not found") }
  return e.json(200, profileStats(e.app, user))
})

routerAdd("PATCH", WEB_PREFIX + "/profile", (e) => {
  if (!e.auth || e.auth.collection().name !== "users") throw new UnauthorizedError("Sign in required")
  const body = e.requestInfo().body || {}
  const username = String(body.username || "").toLowerCase().trim()
  if (!/^[a-z0-9_-]{3,30}$/.test(username)) throw new BadRequestError("Username must be 3–30 lowercase letters, numbers, underscores, or dashes.")
  try {
    const existing = e.app.findFirstRecordByFilter("users", "username = {:username} && id != {:id}", { username, id: e.auth.id })
    if (existing) throw new BadRequestError("That username is already taken.")
  } catch (error) { if (error instanceof BadRequestError) throw error }
  e.auth.set("username", username); e.auth.set("bio", String(body.bio || "").slice(0, 240)); e.auth.set("is_public", Boolean(body.isPublic)); e.app.save(e.auth)
  return e.json(200, { username, bio: e.auth.getString("bio"), isPublic: e.auth.getBool("is_public") })
}, $apis.requireAuth("users"))
