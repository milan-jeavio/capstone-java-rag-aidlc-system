#!/usr/bin/env bash
# Prints table statistics for document_chunks as one JSON object. No password is needed:
# psql runs inside the container over its local socket.
set -u

PGVECTOR_CONTAINER="${PGVECTOR_CONTAINER:-rag-pgvector}"
POSTGRES_USER="${POSTGRES_USER:-rag}"
POSTGRES_DB="${POSTGRES_DB:-rag}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if output="$(docker exec -i "$PGVECTOR_CONTAINER" psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -At -v ON_ERROR_STOP=1 -f - < "$SCRIPT_DIR/sql/table-stats.sql" 2>/dev/null)"; then
  printf '%s\n' "$output"
else
  printf '%s\n' '{"error":{"code":"PGVECTOR_UNAVAILABLE","message":"PGVector container not running or document_chunks missing"}}'
  exit 1
fi
