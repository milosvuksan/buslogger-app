# Find My Bus PocketBase backend

This directory contains the reproducible schema, sync API, history/restore API,
conflict handling, retention job, and production deployment examples. Runtime
data and credentials are intentionally excluded from Git.

## Local development

1. Download the pinned PocketBase release listed in `VERSION`, extract the
   `pocketbase` executable into this directory, and make it executable.
2. Run `./pocketbase serve --http=127.0.0.1:8090`.
3. Open `http://127.0.0.1:8090/_/`, create the first superuser, and configure
   the application URL and SMTP sender.
4. For an Android emulator use `http://10.0.2.2:8090` in a debug build. iOS
   Simulator can use `http://127.0.0.1:8090`. Release builds must use HTTPS.

The migration runs automatically and creates all collections. Synced
collections allow owner-scoped reads/realtime subscriptions but lock direct
writes. All writes go through `/api/findmybus/*` so revision checks, events,
and journal snapshots are atomic.

## Production

1. Create an unprivileged `pocketbase` system user, `/opt/findmybus-pocketbase`
   for the binary/hooks/migrations, and `/var/lib/findmybus-pocketbase/pb_data`
   for writable state.
2. Install the pinned executable plus `pb_hooks` and `pb_migrations` under
   `/opt/findmybus-pocketbase`.
3. Install the environment and systemd examples, replace the encryption key,
   then enable and start the service.
4. Point DNS at the VPS, replace `sync.example.com` in the Caddyfile, and reload
   Caddy. Do not expose port 8090 publicly.
5. In the dashboard configure SMTP, require verification, enable rate limits,
   restrict superuser IPs, and enable superuser MFA.
6. In Settings > Backups configure a dedicated S3-compatible bucket with cron
   `0 3 * * *` and `cronMaxKeep` 30. Perform restore drills against a separate
   staging instance.

Before every PocketBase upgrade, create a backup, read all changelog entries
between the pinned and target versions, test migrations/hooks on staging, and
only then replace the production binary.

## API summary

- `POST /api/findmybus/sync` — pass `snapshot: true` to get the full current state
  instead of the event log (the web client does this on first sync)
- `GET /api/findmybus/history/{journalId}`
- `POST /api/findmybus/history/{versionId}/restore`
- `POST /api/findmybus/conflicts/{conflictId}/resolve` — `choice` is `local`
  (re-apply this device's version, including deletes), `cloud` (keep the
  server copy) or `delete`; resolving an already-resolved conflict succeeds

A revision mismatch only becomes a conflict when the versions really differ:
deleting an already-deleted or missing record, or re-sending identical
content, is accepted silently. Resolving a conflict emits a `conflict` event
with the new status so every device drops it.

All routes require a verified `users` auth token in the `Authorization` header.
Never distribute superuser credentials or impersonation tokens in a client app.
