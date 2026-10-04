# Find My Bus — self-hosted web platform

A mobile-friendly dashboard companion to the Find My Bus apps. The home screen shows recent sightings from public accounts, period summaries for today / 7 days / 30 days / all time, activity charts, and public profile statistics. App users can sign in to view personal totals, log a bus, and control profile visibility.

## Run locally

1. Copy `.env.example` to `.env.local` and set `POCKETBASE_URL` to the existing Find My Bus PocketBase server.
2. Run `pnpm install`.
3. Run `pnpm dev`.

For production, run `pnpm build` followed by `pnpm start`. Put the standard Node server behind your preferred reverse proxy; there is no platform-specific hosting runtime.

When PocketBase is unavailable, the dashboard uses representative sample data for UI preview. Sign-in, personal statistics, profile settings, and bus logging require a configured server.

## PocketBase extension

Copy the contents of this project’s `pocketbase/pb_migrations/` and `pocketbase/pb_hooks/` directories into the matching directories of the existing PocketBase deployment, then restart PocketBase. The extension adds opt-in public profile fields, privacy-safe aggregate endpoints, authenticated profile settings, and `web` as a sync device platform. Email addresses and private journal metadata are never returned publicly.

## Checks

- `pnpm build`
- `pnpm test`
- `pnpm lint`
