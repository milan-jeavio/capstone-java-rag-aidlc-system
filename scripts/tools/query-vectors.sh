#!/usr/bin/env bash
# Usage: query-vectors.sh <query> [topK]
# Calls the local-profile endpoint GET /internal/dev/vectors and prints its JSON.
set -u

RAG_DEV_URL="${RAG_DEV_URL:-http://127.0.0.1:8080}"

if [ "$#" -lt 1 ] || [ -z "$1" ]; then
  printf '%s\n' '{"error":{"code":"USAGE","message":"query is required"}}'
  exit 2
fi

if ! response="$(curl --silent --show-error --get --max-time 30 \
  --data-urlencode "query=$1" --data-urlencode "topK=${2:-5}" \
  --write-out '\n%{http_code}' "$RAG_DEV_URL/internal/dev/vectors" 2>/dev/null)"; then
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
