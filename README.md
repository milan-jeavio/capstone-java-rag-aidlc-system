# RAG capstone

A spec-first Spring Boot retrieval-augmented question-answering service. Start with `docs/architecture.md`; the 8 component specs are in `docs/specs/components/`. See `CLAUDE.md` for the full developer guide.

## Setup

1. JDK 21 and Docker (Rancher Desktop with the dockerd engine works).
2. Copy the variable names from `.env.example` into your shell and set values locally. Never commit values: `GEMINI_API_KEY`, `POSTGRES_PASSWORD`, `POSTGRES_USER`, `POSTGRES_DB`, `PGVECTOR_CONTAINER`, `RAG_DEV_URL`.
3. Start the database:

   ```bash
   docker run -d --name rag-pgvector -e POSTGRES_USER=rag -e POSTGRES_DB=rag -e POSTGRES_PASSWORD -p 5432:5432 ankane/pgvector
   ```

## Run

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

The `local` profile binds to `127.0.0.1` and enables the debugging endpoints. Flyway creates the `document_chunks` table on start.

## Test

- `./mvnw clean verify`: Spotless check, unit, slice and doc tests. No Docker and no API key needed.
- `./mvnw verify -P integration`: also runs the `*IT` tests with Testcontainers. If Testcontainers cannot find the container engine (Rancher Desktop), set `DOCKER_HOST`, for example `export DOCKER_HOST=npipe:////./pipe/docker_engine` on Windows or the socket path shown by `docker context ls` elsewhere.

## Debugging tools

With the app running on the `local` profile and a real `GEMINI_API_KEY`:

```bash
bash scripts/tools/check-pgvector.sh
bash scripts/tools/get-embedding-model-info.sh
bash scripts/tools/query-vectors.sh "what is a RAG system?" 5
```

Manual check of URL-encoding: `bash scripts/tools/query-vectors.sh "what is a&b? ünïcode"` must return a JSON envelope (either `data` or an `error`), not a shell or HTTP parsing failure.
