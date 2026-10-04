import type { Periods, PublicProfile, RecentLog, Session } from "./types";

const API = "/api/pocketbase";
type SyncChange = { entityType: string; entityId: string; action: string; payload: Record<string, unknown> };
type SyncResponse = { cursor: number; changes: SyncChange[] };
type SyncMutation = { mutationId: string; entityType: "journal" | "entry"; entityId: string; operation: "upsert"; baseRevision: number; payload: Record<string, unknown> };

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API}${path}`, init);
  const body: unknown = await response.json().catch(() => ({}));
  const message = typeof body === "object" && body !== null && "message" in body ? String(body.message) : "The server could not complete that request.";
  if (!response.ok) throw new Error(message);
  return body as T;
}

export const publicProfiles = (search = "") => request<{ items: PublicProfile[]; periods?: Periods }>(`/api/findmybus/public/profiles?search=${encodeURIComponent(search)}`);
export const publicProfile = (username: string) => request<PublicProfile>(`/api/findmybus/public/profiles/${encodeURIComponent(username)}`);

export const signIn = (identity: string, password: string) => request<Session>("/api/collections/users/auth-with-password", {
  method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ identity, password }),
});

export async function logBus(token: string, input: { garageNumber: string; lineNumber: string; lineTitle: string; busModel: string; busSize: string; dateOfSighting: string }) {
  const headers = { "Content-Type": "application/json", Authorization: token };
  const deviceId = getDeviceId();
  const snapshot = await request<SyncResponse>("/api/findmybus/sync", { method: "POST", headers, body: JSON.stringify({ deviceId, platform: "web", cursor: 0, mutations: [] }) });
  const journals = (snapshot.changes || []).filter((change) => change.entityType === "journal" && change.action !== "delete");
  let journalId = journals[0]?.entityId;
  const mutations: SyncMutation[] = [];
  if (!journalId) {
    journalId = crypto.randomUUID();
    mutations.push({ mutationId: crypto.randomUUID(), entityType: "journal", entityId: journalId, operation: "upsert", baseRevision: 0, payload: { id: journalId, name: "Web sightings" } });
  }
  mutations.push({ mutationId: crypto.randomUUID(), entityType: "entry", entityId: crypto.randomUUID(), operation: "upsert", baseRevision: 0, payload: { id: crypto.randomUUID(), journalId, ...input } });
  return request<SyncResponse>("/api/findmybus/sync", { method: "POST", headers, body: JSON.stringify({ deviceId, platform: "web", cursor: snapshot.cursor || 0, mutations }) });
}

export async function loadMyEntries(token: string) {
  const headers = { "Content-Type": "application/json", Authorization: token };
  const snapshot = await request<SyncResponse>("/api/findmybus/sync", { method: "POST", headers, body: JSON.stringify({ deviceId: getDeviceId(), platform: "web", cursor: 0, mutations: [] }) });
  return (snapshot.changes || []).filter((change) => change.entityType === "entry" && change.action !== "delete").map((change) => change.payload as unknown as RecentLog);
}

export const updatePublicSettings = (token: string, payload: { username: string; bio: string; isPublic: boolean }) => request<{ username: string; bio: string; isPublic: boolean }>("/api/findmybus/public/profile", {
  method: "PATCH", headers: { "Content-Type": "application/json", Authorization: token }, body: JSON.stringify(payload),
});

function getDeviceId() {
  const key = "findmybus-web-device";
  let id = localStorage.getItem(key);
  if (!id) { id = crypto.randomUUID(); localStorage.setItem(key, id); }
  return id;
}
