#!/bin/sh
set -eu

ROOT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
set -a
. "$ROOT_DIR/.env"
set +a

: "${POCKETBASE_URL:?POCKETBASE_URL must be set in .env}"
case "$POCKETBASE_URL" in
    https://*) ;;
    *) echo "POCKETBASE_URL must use HTTPS" >&2; exit 1 ;;
esac

cd "$ROOT_DIR/iosApp"
xcodegen generate
