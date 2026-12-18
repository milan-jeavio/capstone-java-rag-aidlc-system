#!/usr/bin/env bash
# Calls the local-profile endpoint GET /internal/dev/embedding-model and prints its JSON.
set -u

RAG_DEV_URL="${RAG_DEV_URL:-http://127.0.0.1:8080}"

if ! response="$(curl --silent --show-error --get --max-time 30 \
  --write-out '\n%{http_code}' "$RAG_DEV_URL/internal/dev/embedding-model" 2>/dev/null)"; then
  printf '%s\n' '{"error":{"code":"APP_UNREACHABLE","message":"Start the app with the local profile"}}'
  exit 1
fi

status="${response##*$'\n'}"
body="${response%$'\n'*}"
printf '%s\n' "$body"
case "$status" in
  2??) exit 0 ;;
  *) exit 1 ;;
esac
