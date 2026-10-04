"use client";

import { FormEvent, useEffect, useMemo, useState } from "react";
import { loadMyEntries, logBus, publicProfiles, signIn, updatePublicSettings } from "../lib/api";
import { mockProfiles } from "../lib/mock-data";
import type { Periods, Point, PublicProfile, RecentLog, Session } from "../lib/types";

type Dialog = "signin" | "log" | "account" | null;

function Bars({ points }: { points: Point[] }) {
  const max = Math.max(...points.map((point) => point.value), 1);
  return <div className="bars">{points.map((point) => <div className="bar-row" key={point.label}><span>{point.label}</span><i><b style={{ width: `${Math.max(5, point.value / max * 100)}%` }} /></i><strong>{point.value}</strong></div>)}</div>;
}

function ProfileDialog({ profile, onClose }: { profile: PublicProfile; onClose: () => void }) {
  const maxMonth = Math.max(...profile.monthlyActivity.map((point) => point.value), 1);
  return <div className="modal-backdrop" role="presentation" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
    <section className="profile-dialog" role="dialog" aria-modal="true" aria-label={`${profile.displayName} statistics`}>
      <button className="close-button" onClick={onClose} aria-label="Close profile">×</button>
      <div className="profile-cover"><span className="profile-avatar large">{profile.initials}</span><div><span className="public-pill"><i /> Public profile</span><h2>{profile.displayName}</h2><p>@{profile.username}</p></div></div>
      <p className="profile-bio">{profile.bio}</p>
      <div className="metric-grid">
        <article><span>Total sightings</span><strong>{profile.totalLogs.toLocaleString()}</strong><small>All time</small></article>
        <article><span>Unique buses</span><strong>{profile.uniqueBuses}</strong><small>Fleet discovered</small></article>
        <article><span>Routes covered</span><strong>{profile.uniqueLines}</strong><small>Distinct lines</small></article>
        <article><span>Current streak</span><strong>{profile.currentStreak}<em> days</em></strong><small>{profile.repeatRatePercent}% repeat rate</small></article>
      </div>
      <div className="analytics-grid">
        <article className="analytics-card"><div className="card-title"><div><span>ACTIVITY</span><h3>Monthly sightings</h3></div><b>{profile.busiestMonthLabel}</b></div><div className="month-chart">{profile.monthlyActivity.map((point) => <div key={point.label}><i style={{ height: `${Math.max(10, point.value / maxMonth * 100)}%` }} title={`${point.value} logs`} /><span>{point.label}</span></div>)}</div></article>
        <article className="analytics-card"><div className="card-title"><div><span>TOP ROUTES</span><h3>Most frequently logged</h3></div></div><Bars points={profile.topLines} /></article>
        <article className="analytics-card"><div className="card-title"><div><span>FLEET</span><h3>Favorite bus models</h3></div></div><Bars points={profile.topModels} /></article>
        <article className="analytics-card"><div className="card-title"><div><span>WEEKLY RHYTHM</span><h3>Sightings by day</h3></div></div><Bars points={profile.weekdayActivity} /></article>
      </div>
      <div className="recent-panel"><div className="card-title"><div><span>LATEST</span><h3>Recent sightings</h3></div></div>{profile.recentLogs.map((entry) => <div className="recent-row" key={entry.id}><b>#{entry.garageNumber}</b><span className="line-badge">{entry.lineNumber || "—"}</span><div><strong>{entry.busModel || "Unknown model"}</strong><small>{entry.lineTitle || entry.busSize}</small></div><time>{entry.dateOfSighting}</time></div>)}</div>
    </section>
  </div>;
}

function SignInDialog({ onClose, onSignedIn }: { onClose: () => void; onSignedIn: (session: Session) => void }) {
  const [error, setError] = useState(""); const [busy, setBusy] = useState(false);
  async function submit(event: FormEvent<HTMLFormElement>) { event.preventDefault(); setBusy(true); setError(""); const data = new FormData(event.currentTarget); try { const session = await signIn(String(data.get("email")), String(data.get("password"))); localStorage.setItem("findmybus-session", JSON.stringify(session)); onSignedIn(session); } catch (reason) { setError(reason instanceof Error ? reason.message : "Sign-in failed."); } finally { setBusy(false); } }
  return <div className="modal-backdrop"><form className="form-dialog compact-dialog" onSubmit={submit}><button type="button" className="close-button" onClick={onClose} aria-label="Close sign in">×</button><span className="dialog-icon">→</span><span className="section-kicker">WELCOME BACK</span><h2>Sign in to your logbook</h2><p>Use the same email and password as the mobile app.</p><label>Email<input name="email" type="email" autoComplete="email" required placeholder="you@example.com" /></label><label>Password<input name="password" type="password" autoComplete="current-password" required placeholder="Your password" /></label>{error && <p className="form-error">{error}</p>}<button className="submit-button" disabled={busy}>{busy ? "Signing in…" : "Sign in"}</button><small>New accounts are created in the mobile app so your journals start in one place.</small></form></div>;
}

function LogDialog({ session, onClose }: { session: Session; onClose: () => void }) {
  const [status, setStatus] = useState(""); const [busy, setBusy] = useState(false);
  async function submit(event: FormEvent<HTMLFormElement>) { event.preventDefault(); setBusy(true); setStatus(""); const data = new FormData(event.currentTarget); try { await logBus(session.token, { garageNumber: String(data.get("garageNumber")), lineNumber: String(data.get("lineNumber")), lineTitle: String(data.get("lineTitle")), busModel: String(data.get("busModel")), busSize: String(data.get("busSize")), dateOfSighting: String(data.get("dateOfSighting")) }); setStatus("Bus added to your synced logbook."); event.currentTarget.reset(); } catch (reason) { setStatus(reason instanceof Error ? reason.message : "Could not log this bus."); } finally { setBusy(false); } }
  return <div className="modal-backdrop"><form className="form-dialog" onSubmit={submit}><button type="button" className="close-button" onClick={onClose} aria-label="Close bus logger">×</button><span className="section-kicker">QUICK SIGHTING</span><h2>Log a bus</h2><p>This will be saved into your first journal and synced with the mobile app.</p><div className="form-grid"><label>Garage number<input name="garageNumber" required placeholder="e.g. 1247" /></label><label>Line number<input name="lineNumber" placeholder="e.g. 7A" /></label><label className="wide">Line title<input name="lineTitle" placeholder="Railway Station – Liman" /></label><label>Bus model<input name="busModel" placeholder="Solaris Urbino 12" /></label><label>Bus size<select name="busSize" defaultValue="Single"><option>Single</option><option>Double</option><option>Minibus</option></select></label><label className="wide">Date<input name="dateOfSighting" type="date" required defaultValue={new Date().toISOString().slice(0, 10)} /></label></div>{status && <p className={status.startsWith("Bus added") ? "form-success" : "form-error"}>{status}</p>}<button className="submit-button" disabled={busy}>{busy ? "Saving…" : "Add to logbook"}</button></form></div>;
}

function AccountDialog({ session, onClose, onSignOut }: { session: Session; onClose: () => void; onSignOut: () => void }) {
  const [status, setStatus] = useState("");
  async function submit(event: FormEvent<HTMLFormElement>) { event.preventDefault(); const data = new FormData(event.currentTarget); try { await updatePublicSettings(session.token, { username: String(data.get("username")), bio: String(data.get("bio")), isPublic: data.get("isPublic") === "on" }); setStatus("Public profile settings saved."); } catch (reason) { setStatus(reason instanceof Error ? reason.message : "Settings could not be saved."); } }
  return <div className="modal-backdrop"><form className="form-dialog compact-dialog" onSubmit={submit}><button type="button" className="close-button" onClick={onClose} aria-label="Close account settings">×</button><span className="section-kicker">YOUR ACCOUNT</span><h2>{session.record.display_name || session.record.email}</h2><p>Choose how your statistics appear to the community. Your email and journals always stay private.</p><label>Public username<input name="username" required defaultValue={session.record.username || ""} placeholder="transitfan" pattern="[a-z0-9_-]{3,30}" /></label><label>Profile bio<textarea name="bio" rows={3} maxLength={240} placeholder="Tell other spotters what you log…" /></label><div className="toggle-row"><input id="public-statistics" name="isPublic" type="checkbox" defaultChecked={session.record.is_public} /><label htmlFor="public-statistics"><b>Public statistics</b><small>Allow anyone to see your aggregated stats and recent sightings.</small></label></div>{status && <p className={status.startsWith("Public") ? "form-success" : "form-error"}>{status}</p>}<button className="submit-button">Save profile</button><button className="text-button" type="button" onClick={onSignOut}>Sign out on this device</button></form></div>;
}

type RangeKey = "today" | "week" | "month" | "all";

export default function BusPlatform() {
  const [profiles, setProfiles] = useState(mockProfiles);
  const [query, setQuery] = useState("");
  const [range, setRange] = useState<RangeKey>("week");
  const [selected, setSelected] = useState<PublicProfile | null>(null);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [session, setSession] = useState<Session | null>(null);
  const [myEntries, setMyEntries] = useState<RecentLog[]>([]);
  const [serverPeriods, setServerPeriods] = useState<Periods | null>(null);

  useEffect(() => {
    try { const saved = localStorage.getItem("findmybus-session"); if (saved) setTimeout(() => setSession(JSON.parse(saved)), 0); } catch { /* Ignore invalid saved sessions. */ }
    publicProfiles().then((value) => { if (value.items.length) setProfiles(value.items); if (value.periods) setServerPeriods(value.periods); }).catch(() => {});
  }, []);
  useEffect(() => { if (session) loadMyEntries(session.token).then(setMyEntries).catch(() => setMyEntries([])); }, [session]);
  useEffect(() => { const close = (event: KeyboardEvent) => { if (event.key === "Escape") { setSelected(null); setDialog(null); } }; window.addEventListener("keydown", close); return () => window.removeEventListener("keydown", close); }, []);

  const activity = useMemo(() => profiles.flatMap((profile) => profile.recentLogs.map((log) => ({ ...log, owner: profile }))).sort((a, b) => b.dateOfSighting.localeCompare(a.dateOfSighting)), [profiles]);
  const rangedActivity = useMemo(() => {
    if (range === "all") return activity;
    const days = range === "today" ? 1 : range === "week" ? 7 : 30;
    const cutoff = new Date(); cutoff.setHours(0, 0, 0, 0); cutoff.setDate(cutoff.getDate() - days + 1);
    return activity.filter((log) => new Date(`${log.dateOfSighting.slice(0, 10)}T00:00:00`) >= cutoff);
  }, [activity, range]);
  const searchedProfiles = useMemo(() => profiles.filter((profile) => `${profile.displayName} ${profile.username} ${profile.bio}`.toLowerCase().includes(query.toLowerCase())), [profiles, query]);
  const uniqueBuses = new Set(rangedActivity.map((log) => log.garageNumber)).size;
  const uniqueRoutes = new Set(rangedActivity.map((log) => log.lineNumber).filter(Boolean)).size;
  const activeSpotters = new Set(rangedActivity.map((log) => log.owner.username)).size;
  const periodSummary = serverPeriods?.[range];
  const myUniqueBuses = new Set(myEntries.map((entry) => entry.garageNumber).filter(Boolean)).size;
  const myRoutes = new Set(myEntries.map((entry) => entry.lineNumber).filter(Boolean)).size;
  const chartDays = Array.from({ length: 7 }, (_, index) => { const date = new Date(); date.setDate(date.getDate() - (6 - index)); const iso = date.toISOString().slice(0, 10); return { label: date.toLocaleDateString("en", { weekday: "short" }), value: activity.filter((log) => log.dateOfSighting.startsWith(iso)).length }; });
  const chartMax = Math.max(...chartDays.map((day) => day.value), 1);
  const openLogger = () => setDialog(session ? "log" : "signin");

  return <main className="dashboard-shell">
    <header className="site-header"><a className="brand" href="#top" aria-label="Find My Bus dashboard"><span className="brand-mark">→</span><span>Find My <b>Bus</b></span></a><nav className="desktop-nav"><a className="active" href="#activity">Activity</a><a href="#spotters">Public accounts</a><a href="#personal">My stats</a></nav><div className="header-actions">{session ? <button className="button button-ghost account-button" onClick={() => setDialog("account")}><span className="mini-avatar">{(session.record.display_name || session.record.email).slice(0, 1).toUpperCase()}</span><span className="account-label">Account</span></button> : <button className="button button-ghost" onClick={() => setDialog("signin")}>Sign in</button>}<button className="button button-primary" onClick={openLogger}>Log bus <span>+</span></button></div></header>

    <div className="dashboard-page" id="top">
      <section className="dashboard-heading" id="activity"><div><span className="live-label"><i /> Public activity</span><h1>Community dashboard</h1><p>Latest sightings and activity from accounts that chose to be public.</p></div><div className="range-tabs" aria-label="Statistics period">{(["today", "week", "month", "all"] as RangeKey[]).map((item) => <button className={range === item ? "active" : ""} onClick={() => setRange(item)} key={item}>{item === "week" ? "7 days" : item === "month" ? "30 days" : item === "all" ? "All time" : "Today"}</button>)}</div></section>

      <section className="summary-grid" aria-label="Community summary">
        <article><span>Logged buses</span><strong>{(periodSummary?.logs ?? (range === "all" ? profiles.reduce((sum, profile) => sum + profile.totalLogs, 0) : rangedActivity.length)).toLocaleString()}</strong><small>in selected period</small></article>
        <article><span>Unique vehicles</span><strong>{periodSummary?.uniqueBuses ?? (range === "all" ? new Set(profiles.flatMap((profile) => profile.recentLogs.map((log) => log.garageNumber))).size : uniqueBuses)}</strong><small>garage numbers</small></article>
        <article><span>Active spotters</span><strong>{periodSummary?.activeSpotters ?? (range === "all" ? profiles.length : activeSpotters)}</strong><small>public accounts</small></article>
        <article><span>Routes seen</span><strong>{periodSummary?.uniqueLines ?? (range === "all" ? Math.max(...profiles.map((profile) => profile.uniqueLines), 0) : uniqueRoutes)}</strong><small>distinct lines</small></article>
      </section>

      <section className="dashboard-grid">
        <article className="panel latest-panel"><div className="panel-heading"><div><span>LATEST LOGS</span><h2>Recently spotted</h2></div><span>{rangedActivity.length} entries</span></div><div className="log-table"><div className="log-head"><span>Bus</span><span>Route</span><span>Model</span><span>Logged by</span><span>Date</span></div>{rangedActivity.slice(0, 12).map((log) => <button className="log-row" key={`${log.owner.username}-${log.id}`} onClick={() => setSelected(log.owner)}><b>#{log.garageNumber}</b><span className="line-badge">{log.lineNumber || "—"}</span><div><strong>{log.busModel || "Unknown model"}</strong><small>{log.busSize || log.lineTitle}</small></div><div className="logger-cell"><span className="profile-avatar tiny">{log.owner.initials}</span><span>{log.owner.displayName}</span></div><time>{log.dateOfSighting.slice(0, 10)}</time></button>)}{rangedActivity.length === 0 && <div className="empty-state"><b>No public logs in this period</b><p>Try a wider date range.</p></div>}</div></article>
        <aside className="panel weekly-panel"><div className="panel-heading"><div><span>LAST 7 DAYS</span><h2>Logging activity</h2></div></div><div className="daily-chart">{chartDays.map((day) => <div key={day.label}><span>{day.value}</span><i><b style={{ height: `${Math.max(5, day.value / chartMax * 100)}%` }} /></i><small>{day.label}</small></div>)}</div><div className="panel-divider" /><div className="panel-heading compact"><div><span>BUS SIZES</span><h2>Fleet mix</h2></div></div><Bars points={[{ label: "Single", value: activity.filter((log) => log.busSize === "Single").length }, { label: "Double", value: activity.filter((log) => log.busSize === "Double").length }, { label: "Other", value: activity.filter((log) => !["Single", "Double"].includes(log.busSize)).length }]} /></aside>
      </section>

      <section className="spotters-section" id="spotters"><div className="section-heading"><div><span className="section-kicker">PUBLIC ACCOUNTS</span><h2>Community statistics</h2></div><label className="profile-search"><span aria-hidden="true">⌕</span><span className="sr-only">Search public accounts</span><input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search public accounts" /></label></div><div className="profile-grid">{searchedProfiles.map((profile, index) => <button type="button" className="profile-card" key={profile.username} onClick={() => setSelected(profile)}><span className="profile-head"><span className={`profile-avatar accent-${index % 3}`}>{profile.initials}</span><span><h3>{profile.displayName}</h3><p>@{profile.username}</p></span><span className="streak-pill">{profile.currentStreak} day streak</span></span><span className="profile-stats"><span><strong>{profile.totalLogs.toLocaleString()}</strong><span>Logs</span></span><span><strong>{profile.uniqueBuses}</strong><span>Buses</span></span><span><strong>{profile.uniqueLines}</strong><span>Routes</span></span></span><span className="profile-link">Open full statistics <span>→</span></span></button>)}</div></section>

      <section className="personal-section panel" id="personal">{session ? <><div className="personal-copy"><span className="section-kicker">MY LOGBOOK</span><h2>{session.record.display_name || "Your personal statistics"}</h2><p>Synced with the same journals used by the mobile app.</p><div className="personal-metrics"><div><strong>{myEntries.length}</strong><span>Total logs</span></div><div><strong>{myUniqueBuses}</strong><span>Unique buses</span></div><div><strong>{myRoutes}</strong><span>Routes</span></div></div></div><div className="personal-actions"><button className="button button-primary" onClick={() => setDialog("log")}>Log a bus +</button><button className="button button-ghost" onClick={() => setDialog("account")}>Public profile settings</button></div></> : <><div className="personal-copy"><span className="section-kicker">MY LOGBOOK</span><h2>Your stats, when you need them</h2><p>Sign in with your app account to see personal totals and add sightings from the web.</p></div><button className="button button-primary" onClick={() => setDialog("signin")}>Sign in to view my stats</button></>}</section>
    </div>

    <footer><a className="brand" href="#top"><span className="brand-mark">→</span><span>Find My <b>Bus</b></span></a><p>Self-hosted transit logging dashboard.</p><div><span>Private journals stay private</span><span>© 2026</span></div></footer>
    {selected && <ProfileDialog profile={selected} onClose={() => setSelected(null)} />}
    {dialog === "signin" && <SignInDialog onClose={() => setDialog(null)} onSignedIn={(value) => { setSession(value); setDialog(null); }} />}
    {dialog === "log" && session && <LogDialog session={session} onClose={() => setDialog(null)} />}
    {dialog === "account" && session && <AccountDialog session={session} onClose={() => setDialog(null)} onSignOut={() => { localStorage.removeItem("findmybus-session"); setSession(null); setMyEntries([]); setDialog(null); }} />}
  </main>;
}
