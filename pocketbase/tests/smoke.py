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
        print("PocketBase smoke test passed")
    finally:
        server.terminate()
        server.wait(timeout=5)
        shutil.rmtree(temp)


if __name__ == "__main__":
    main()
