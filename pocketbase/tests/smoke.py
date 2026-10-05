#!/usr/bin/env python3
"""PocketBase black-box smoke test for auth, security, sync, conflicts and history."""

import json
import pathlib
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request


ROOT = pathlib.Path(__file__).resolve().parents[1]
PORT = 18091
BASE = f"http://127.0.0.1:{PORT}"


def request(method, path, body=None, token=None, expected=200):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = token
    data = json.dumps(body).encode() if body is not None else None
    try:
        with urllib.request.urlopen(urllib.request.Request(BASE + path, data=data, headers=headers, method=method)) as response:
            status = response.status
            payload = response.read()
    except urllib.error.HTTPError as error:
        status = error.code
        payload = error.read()
    assert status == expected, f"{method} {path}: expected {expected}, got {status}: {payload.decode()}"
    return json.loads(payload) if payload else None


def sync(token, device, cursor, *mutations, snapshot=False):
    return request("POST", "/api/findmybus/sync", {
        "deviceId": device, "platform": "android", "cursor": cursor, "snapshot": snapshot, "mutations": list(mutations),
    }, token)


def entry(mutation_id, entry_id, base, operation="upsert", **fields):
    payload = {"id": entry_id, "journalId": "journal-2", "garageNumber": "1100", "dateOfSighting": "2026-10-01", **fields}
    return {"mutationId": mutation_id, "entityType": "entry", "entityId": entry_id, "operation": operation, "baseRevision": base, "payload": payload}


def check_deletion_conflicts(token):
    journal = {"mutationId": "d0", "entityType": "journal", "entityId": "journal-2", "operation": "upsert", "baseRevision": 0, "payload": {"name": "Rides"}}
    created = sync(token, "device-a", 0, journal, entry("d1", "ride-1", 0, lineNumber="7A"))
    assert created["results"][1]["revision"] == 1

    # Re-sending identical content from a stale revision is not a conflict.
    same = sync(token, "device-a", 0, entry("d2", "ride-1", 0, lineNumber="7A"))
    assert same["results"][0].get("skipped") == "unchanged", same["results"]

    # Another device edits the ride, then this device deletes its stale copy: a real conflict.
    sync(token, "device-b", 0, entry("d3", "ride-1", 1, lineNumber="7B"))
    clash = sync(token, "device-a", 0, entry("d4", "ride-1", 1, operation="delete", lineNumber="7A"))
    conflict_id = clash["results"][0]["conflict"]
    event = next(c for c in clash["changes"] if c["entityType"] == "conflict" and c["entityId"] == conflict_id)
    assert event["payload"]["localOperation"] == "delete" and event["payload"]["localPayload"]["deletedAt"]

    # "Keep mine" on a delete conflict deletes the ride instead of restoring it.
    cursor = clash["cursor"]
    request("POST", f"/api/findmybus/conflicts/{conflict_id}/resolve", {"choice": "local", "deviceId": "device-a"}, token)
    after = sync(token, "device-a", cursor)
    ride = [c for c in after["changes"] if c["entityType"] == "entry" and c["entityId"] == "ride-1"]
    assert ride and ride[-1]["action"] == "delete", after["changes"]
    resolved = [c for c in after["changes"] if c["entityType"] == "conflict" and c["entityId"] == conflict_id]
    assert resolved and resolved[-1]["payload"]["status"] == "resolved_local"

    # Resolving again (e.g. from a second device) succeeds instead of leaving it stuck.
    again = request("POST", f"/api/findmybus/conflicts/{conflict_id}/resolve", {"choice": "cloud", "deviceId": "device-b"}, token)
    assert again["alreadyResolved"] is True

    # Deleting something that is already deleted, or never reached the cloud, is accepted silently.
    stale_delete = sync(token, "device-b", 0, entry("d5", "ride-1", 2, operation="delete"))
    assert stale_delete["results"][0].get("skipped") == "already_deleted"
    missing = sync(token, "device-b", 0, entry("d6", "never-synced", 4, operation="delete"))
    assert missing["results"][0].get("skipped") == "missing"

    # Legacy conflicts (delete payload without deletedAt) can be closed with an explicit delete.
    sync(token, "device-a", 0, entry("d7", "ride-2", 0))
    sync(token, "device-b", 0, entry("d8", "ride-2", 1, lineNumber="3"))
    legacy = sync(token, "device-a", 0, entry("d9", "ride-2", 1, lineNumber="4"))
    request("POST", f"/api/findmybus/conflicts/{legacy['results'][0]['conflict']}/resolve", {"choice": "delete", "deviceId": "device-a"}, token)

    # A ride whose collection is missing recreates the collection instead of failing every sync.
    orphan = sync(token, "device-a", 0, {**entry("d10", "ride-3", 0), "payload": {"id": "ride-3", "journalId": "lost-journal", "garageNumber": "800"}})
    assert orphan["results"][0]["revision"] == 1

    state = sync(token, "web", 0, snapshot=True)
    assert state["fullResync"] is True
    rides = {c["entityId"]: c for c in state["changes"] if c["entityType"] == "entry"}
    assert rides["ride-1"]["action"] == "delete" and rides["ride-2"]["action"] == "delete" and rides["ride-3"]["action"] == "upsert"
    assert any(c["entityType"] == "journal" and c["entityId"] == "lost-journal" for c in state["changes"])
    assert not [c for c in state["changes"] if c["entityType"] == "conflict" and c["entityId"] in (conflict_id, legacy["results"][0]["conflict"])]

    # Restoring an older version brings the deleted ride back.
    versions = request("GET", "/api/findmybus/history/journal-2?perPage=100", token=token)["items"]
    with_ride = next(v for v in versions if any(e["id"] == "ride-1" and not e["deletedAt"] for e in v["snapshot"]["entries"]))
    request("POST", f"/api/findmybus/history/{with_ride['id']}/restore", {"deviceId": "device-a"}, token)
    restored = {c["entityId"]: c for c in sync(token, "web", 0, snapshot=True)["changes"] if c["entityType"] == "entry"}
    assert restored["ride-1"]["action"] == "upsert"

    # Settings with identical content from a stale revision are not a conflict either.
    settings = {"mutationId": "s1", "entityType": "settings", "entityId": "settings", "operation": "upsert", "baseRevision": 0,
                "payload": {"lineOptions": [{"number": "1", "title": "A"}], "busModels": ["Neobus"]}}
    sync(token, "device-a", 0, settings)
    again = sync(token, "device-b", 0, {**settings, "mutationId": "s2"})
    assert again["results"][0].get("skipped") == "unchanged", again["results"]


def main():
    if len(sys.argv) != 2:
        raise SystemExit("usage: smoke.py /path/to/pocketbase")
    binary = pathlib.Path(sys.argv[1]).resolve()
    if not binary.is_file():
        raise SystemExit(f"PocketBase binary not found: {binary}")

    temp = pathlib.Path(tempfile.mkdtemp(prefix="findmybus-pocketbase-test-"))
    data_dir = temp / "pb_data"
    common = [
        f"--dir={data_dir}",
        f"--hooksDir={ROOT / 'pb_hooks'}",
        f"--migrationsDir={ROOT / 'pb_migrations'}",
    ]
    subprocess.run([binary, "migrate", "up", *common], check=True, stdout=subprocess.DEVNULL)
    subprocess.run(
        [binary, "superuser", "upsert", "admin@example.com", "admin-password-123", f"--dir={data_dir}"],
        check=True,
        stdout=subprocess.DEVNULL,
    )
    server = subprocess.Popen(
        [binary, "serve", f"--http=127.0.0.1:{PORT}", *common],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.STDOUT,
    )
    try:
        for _ in range(100):
            try:
                urllib.request.urlopen(BASE + "/api/health", timeout=0.1)
                break
            except Exception:
                time.sleep(0.05)
        else:
            raise AssertionError("PocketBase did not start")

        user = request("POST", "/api/collections/users/records", {
            "email": "user@example.com",
            "password": "user-password-123",
            "passwordConfirm": "user-password-123",
            "display_name": "Test User",
        })
        admin = request("POST", "/api/collections/_superusers/auth-with-password", {
            "identity": "admin@example.com", "password": "admin-password-123",
        })
        request("PATCH", f"/api/collections/users/records/{user['id']}", {"verified": True}, admin["token"])
        auth = request("POST", "/api/collections/users/auth-with-password", {
            "identity": "user@example.com", "password": "user-password-123",
        })
        token = auth["token"]

        request("POST", "/api/collections/journals/records", {"name": "Bypass"}, token, expected=403)
        first = request("POST", "/api/findmybus/sync", {
            "deviceId": "device-a", "platform": "android", "cursor": 0,
            "mutations": [{
                "mutationId": "m1", "entityType": "journal", "entityId": "journal-1",
                "operation": "upsert", "baseRevision": 0, "payload": {"name": "Journal"},
            }],
        }, token)
        assert first["cursor"] == 1 and first["changes"][0]["revision"] == 1

        duplicate = request("POST", "/api/findmybus/sync", {
            "deviceId": "device-a", "platform": "android", "cursor": 0,
            "mutations": [{
                "mutationId": "m1", "entityType": "journal", "entityId": "journal-1",
                "operation": "upsert", "baseRevision": 0, "payload": {"name": "Journal"},
            }],
        }, token)
        assert duplicate["results"][0]["duplicate"] is True

        conflict = request("POST", "/api/findmybus/sync", {
            "deviceId": "device-b", "platform": "ios", "cursor": 1,
            "mutations": [{
                "mutationId": "m2", "entityType": "journal", "entityId": "journal-1",
                "operation": "upsert", "baseRevision": 0, "payload": {"name": "Offline edit"},
            }],
        }, token)
        assert conflict["changes"][0]["action"] == "conflict"

        history = request("GET", "/api/findmybus/history/journal-1", token=token)
        assert history["items"][0]["version"] == 1
        assert history["items"][0]["created"]

        other = request("POST", "/api/collections/users/records", {
            "email": "other@example.com",
            "password": "other-password-123",
            "passwordConfirm": "other-password-123",
        })
        request("PATCH", f"/api/collections/users/records/{other['id']}", {"verified": True}, admin["token"])
        other_auth = request("POST", "/api/collections/users/auth-with-password", {
            "identity": "other@example.com", "password": "other-password-123",
        })
        other_token = other_auth["token"]
        assert request("GET", "/api/collections/journals/records", token=other_token)["items"] == []
        assert request("GET", "/api/findmybus/history/journal-1", token=other_token)["items"] == []
        request("POST", f"/api/findmybus/history/{history['items'][0]['id']}/restore", {
            "deviceId": "other-device",
        }, other_token, expected=404)
        conflict_id = conflict["changes"][0]["payload"]["id"]
        request("POST", f"/api/findmybus/conflicts/{conflict_id}/resolve", {
            "choice": "cloud", "deviceId": "other-device",
        }, other_token, expected=404)
        check_deletion_conflicts(token)
        print("PocketBase smoke test passed")
    finally:
        server.terminate()
        server.wait(timeout=5)
        shutil.rmtree(temp)


if __name__ == "__main__":
    main()
