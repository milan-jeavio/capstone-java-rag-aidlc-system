# TKT-1 — Project foundation: design

## Summary for product

**What the customer can do** (the "customer" here is a developer on this project)
- Clone the project and build it with one command. No database, internet model access or keys are needed just to build and run the checks.
- Read one overview of how the question-answering system works, and one specification for each of its 8 building blocks, before anyone builds them.
- Ask three helper tools, while working locally, whether the database is up and what it holds, which AI model and vector size the project uses, and which stored text passages are closest to a test question, with a closeness score for each.

**What they'll see**
- A project guide file at the top of the project, plus a smaller guide in each main area, covering versions, build commands, how to start the local database, the settings names (never the secret values), how the areas fit together, and the default passage size and overlap.
- An architecture page with a diagram showing how documents flow in and how questions flow out.
- A folder with exactly 8 specifications, each written in the same 7 parts.
- Helper tool answers that are short structured results a developer or the AI coding assistant can read.

**Rules and limits**
- All AI model calls go through the project's standard AI framework and Google's Gemini models. Nothing calls Gemini directly.
- No secret, password or key is ever written into the project. Keys come from the developer's own environment.
- The test-question helper only works on the developer's own machine and only while the app runs in local mode. It accepts questions up to 1,000 characters and returns at most 20 passages.
- Stored passages are measured in 768-number vectors, which keeps search fast.

**Not included**
- None of the 8 building blocks is actually built yet. Loading, splitting, storing, searching and answering arrive in later tickets.
- No public question endpoint, no document upload, no screens.

**Decisions that affect the product**
- The project uses the current major versions of its framework (newer than the ticket said), so it keeps getting security fixes.
- Gemini is used for both understanding text and writing answers. Claude is not used inside the app.
- Text passages are stored at a compact size (768) that keeps search fast at the cost of a little precision.
- The helper tools only run locally, so they have no usage limit.

## Context

The capstone builds a retrieval-augmented question-answering service (RAG): documents are loaded, split into overlapping chunks, embedded and stored in PGVector. A question is embedded, matched against the chunks, and answered by Gemini from the matched chunks only, with citations. TKT-2..TKT-10 build this one slice at a time, spec-first. TKT-1 lays the foundation they all rely on: the architecture, one specification per component, a buildable Spring Boot project, the CLAUDE.md files that guide Claude Code in this repo, and three local debugging tools.

The repo is new. At `9b8d313` it holds only `.gitignore`, so the org Spring Boot stack guide (`backend/java/springboot`) applies, with one approved deviation (JDK 21, see Decisions). The local container runtime is Rancher Desktop with the dockerd (moby) engine. The developer machine has JDK 21 and Maven 3.9.9 on the PATH.

## Repos

| Order | Repo | What changes | Stack |
|---|---|---|---|
| 1 | capstone-java-rag-aidlc-system | Architecture doc, 8 component specs, Spring Boot Maven scaffold, Flyway V1 schema, root and module CLAUDE.md files, `.claude/tools.json` and its scripts, local devtools endpoints. It also carries this design and the plan. | `. → Spring Boot` |

## Decisions made during design

| # | Decision | Chosen | Why / source |
|---|---|---|---|
| D1 | Java version | JDK 21 | Human's choice, already set on the machine. Overrides stack rule SPRING-01 (Java 25) for this repo. |
| D2 | Framework line | Spring Boot 4.x + Spring AI 2.x (BOM-managed) | Human's choice. Follows the org guide and OSS-04/06 (supported versions). Supersedes the ticket's "Spring Boot 3". |
| D3 | Model provider | Gemini for both embeddings and chat, via Spring AI's Google GenAI starter, key `GEMINI_API_KEY` | Human's choice (ticket). Claude/Anthropic is not used in the app. Anthropic has no embeddings API. |
| D4 | Embedding model and size | `gemini-embedding-001`, 768 dimensions | Human's choice. HNSW-indexable (≤ 2000). Answers the ticket's open question. |
| D5 | Chat model defaults | `gemini-2.5-flash`, temperature 0.1, in `application.yml` | TKT-5's values, recorded now so the config keys exist. |
| D6 | Tool mechanism | Bash scripts in `scripts/tools/`, registered in `.claude/tools.json`. App-side tools call a `@Profile("local")` controller bound to 127.0.0.1. | Human's choice ("scripts + local-only endpoints"). A controller rather than Actuator endpoints, so the org error envelope and request IDs apply (accepted in part 2). |
| D7 | Spec format | 7 parts: Purpose and responsibilities, Interface, Behaviour and rules, Configuration, Dependencies, Errors and edge cases, Acceptance tests | Human's choice. |
| D8 | Layout | One Maven module, base package `com.capstone.rag`, packages `ingestion`, `retrieval`, `generation`, `devtools`, `config`, `error`, `web` | Accepted in part 1. Package by feature (SPRING-02). |
| D9 | Store table | Flyway-owned `document_chunks` (Spring AI PgVectorStore table, renamed), Spring AI schema init off | Accepted in part 1. SPRING-10, DB naming conventions. |
| D10 | Build without Docker | `mvn clean verify` runs Spotless + unit/slice/doc tests only. `mvn verify -P integration` adds Testcontainers. | Accepted in part 1. AC1 must pass on a fresh clone. TKT-3 already uses `-P integration`. |
| D11 | RAG-22 query length (debug endpoint) | 1,000 characters | Human's choice (per-ticket decision). |
| D12 | RAG-21 rate limit (debug endpoint) | None | Human's choice: local profile only, 127.0.0.1, single user. |
| D13 | RAG-14/20/23 on the debug endpoint | Deferred to TKT-4/TKT-5 | Accepted in part 2: the endpoint is local-only, feeds no LLM, and the store is single-tenant. The RetrievalService spec requires them. |
| D14 | PGVector image | `ankane/pgvector`, as the ticket specifies | Ticket constraint. It's an older image name but includes HNSW. TKT-10's compose file may move to `pgvector/pgvector`. |

## Architecture

```
 Ingestion (TKT-2, TKT-3)                                     Query (TKT-4, TKT-5)
 ───────────────────────                                      ────────────────────
 file ─► DocumentLoaderService ─► ChunkingService             question
           (Spring AI Tika)        (512 tokens / 50 overlap)     │
                                      │                          ▼
                                      ▼                   QueryEmbeddingService ──┐
                               EmbeddingService ──────────────┐   (same model)    │
                                (gemini-embedding-001, 768)   │                   ▼
                                      │                       │            RetrievalService
                                      ▼                       │        (cosine, k=5, ≥0.75)
                               VectorStoreService ◄───────────┘                   │
                         (PgVectorStore → document_chunks) ◄──────────────────────┘
                                                                                  ▼
                                                                       ContextBuilderService
                                                                   (numbered context + fallback)
                                                                                  │
                                                                                  ▼
                                                                        GenerationService
                                                             (ChatClient → gemini-2.5-flash, citations)
                                                                                  │
                                                                                  ▼
                                                                  RAGResponse(answer, sources, latencyMs)

 Devtools (this ticket, local profile only)
   check_pgvector ─► docker exec psql ─► document_chunks stats
   get_embedding_model_info ─► GET /internal/dev/embedding-model ─► config
   query_vectors ─► GET /internal/dev/vectors ─► EmbeddingModel + VectorStore (Spring AI)
```

`docs/architecture.md` holds the same flows as Mermaid diagrams (an ingestion sequence, a query sequence and a component map), with a short paragraph per flow. Every model call in every flow goes through Spring AI abstractions (`EmbeddingModel`, `ChatClient`, `VectorStore`). No class outside `config` imports the Google GenAI SDK.

## Components

Files this ticket creates (repo-relative):

- **Build:** `pom.xml` (Spring Boot 4.x parent, Spring AI 2.x BOM, `maven.compiler.release` 21, Spotless with google-java-format, an `integration` profile running `*IT` tests through Failsafe), `mvnw`, `mvnw.cmd`, `.mvn/wrapper/`. Direct dependencies: `spring-boot-starter-web`, `spring-boot-starter-validation`, `spring-boot-starter-actuator`, `spring-boot-starter-data-jpa`, `org.postgresql:postgresql`, `flyway-core` + `flyway-database-postgresql`, Spring AI Google GenAI chat and embedding starters, Spring AI PGVector store starter, Spring AI Tika document reader. Test: `spring-boot-starter-test`, Testcontainers (`postgresql`, `junit-jupiter`). Versions come from the BOMs only (SPRING-11). Every new dependency goes through the OSS checks (OSS-01..05, licences in OSS-16).
- **Config:** `src/main/resources/application.yml` (non-secret defaults, see Interfaces), `application-local.yml` (`server.address: 127.0.0.1`, devtools on), `.env.example` (every variable, no values).
- **Schema:** `src/main/resources/db/migration/V1__create_document_chunks.sql`, plus `src/main/resources/db/rollback/U1__drop_document_chunks.sql` (the documented down step, run by hand). Flyway Community doesn't run undo files.
- **Code:** `Application.java`. `config/` holds `RagProperties` (a `@ConfigurationProperties("rag")` `@Validated` record) and the Spring AI wiring. `error/` holds the `AppException` hierarchy (`ValidationException`, `ExternalServiceException`, …) and one `@RestControllerAdvice` mapping every error (404, 405, malformed input included) to the org envelope (SPRING-06). `web/` holds `RequestIdFilter` (MDC + `X-Request-Id`, SPRING-07) and JSON logging config. `devtools/` holds `DevToolsController`, `DevToolsService`, and the `EmbeddingModelInfo` and `VectorMatch` records. `ingestion/`, `retrieval/` and `generation/` hold only their `CLAUDE.md` and a `package-info.java`. No service classes.
- **Docs:** `docs/architecture.md` and `docs/specs/components/01-document-loader.md`, `02-chunking.md`, `03-embedding.md`, `04-vector-store.md`, `05-query-embedding.md`, `06-retrieval.md`, `07-context-builder.md`, `08-generation.md`. Exactly these 8 files in that folder. `README.md` covers setup, run and test.
- **Claude Code guidance:** `CLAUDE.md` (root) and `src/main/java/com/capstone/rag/{ingestion,retrieval,generation,devtools}/CLAUDE.md`.
- **Tools:** `.claude/tools.json`, `scripts/tools/check-pgvector.sh`, `scripts/tools/query-vectors.sh`, `scripts/tools/get-embedding-model-info.sh`, and `scripts/tools/sql/table-stats.sql` (shared by the script and the integration test).

### Root CLAUDE.md, required topics

1. Stack and versions: JDK 21, Spring Boot 4.x, Spring AI 2.x, PostgreSQL + pgvector, Tika, Maven wrapper.
2. Maven commands: `./mvnw clean verify`, `./mvnw verify -P integration`, `./mvnw spotless:apply`, `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`.
3. PGVector on Rancher Desktop (dockerd/moby): `docker run -d --name rag-pgvector -e POSTGRES_USER=rag -e POSTGRES_DB=rag -e POSTGRES_PASSWORD -p 5432:5432 ankane/pgvector` (the password comes from the shell environment and is never written down). Also the health check, and that Testcontainers uses the same engine.
4. Spring AI config keys, each shown with an env-var reference only (`${GEMINI_API_KEY}`, `${POSTGRES_PASSWORD}`).
5. Module map: each package, what it owns, which component specs it implements, and its module CLAUDE.md.
6. Chunking defaults: 512 tokens, 50 overlap, keys `rag.chunking.chunk-size` / `rag.chunking.overlap`.
7. The invariant, verbatim: **"Never call the Gemini API directly - always go through Spring AI abstraction."**
8. SimpleVectorStore is a documented fallback only, used when Rancher Desktop is unavailable, and never the default.
9. The three tools and how to run them.
10. Security pointers: never log document or chunk text or queries; no secrets in any committed file.

Each module CLAUDE.md covers that package's components, their spec files, the rules that bind them (the invariant, no content in logs, config never hardcoded), and its tests.

### Component specs, the 7 parts

Every spec has these headings in this order: `## 1. Purpose and responsibilities`, `## 2. Interface`, `## 3. Behaviour and rules`, `## 4. Configuration`, `## 5. Dependencies`, `## 6. Errors and edge cases`, `## 7. Acceptance tests`. Each spec takes its content from its ticket (TKT-2..TKT-5) and its Interface part uses the signatures in Interfaces below. Under Behaviour, each spec cites the org security rules its ticket must meet, and lists its ticket's own per-ticket security decisions as **Open (decided in TKT-n)**:

| Spec | Ticket | Rules cited | Open per-ticket decisions |
|---|---|---|---|
| 01 DocumentLoader | TKT-2 | RAG-01..03, RAG-05..08 | none |
| 02 Chunking | TKT-2 | RAG-04 metadata tags, RAG-06 | RAG-10, RAG-11 |
| 03 Embedding | TKT-3 | invariant, OSS | none |
| 04 VectorStore | TKT-3 | RAG-04, RAG-13, transactional replace | DATA-03 |
| 05 QueryEmbedding | TKT-4 | same model and dimensions as the chunks | none |
| 06 Retrieval | TKT-4 | RAG-14, RAG-15, RAG-20, RAG-23 | RAG-21, RAG-22 |
| 07 ContextBuilder | TKT-5 | RAG-16, RAG-17, prompt-injection rules (PI-*) | PI-02, PI-17 |
| 08 Generation | TKT-5 | invariant, PI-* output handling, no content in logs | PI-17 |

## Interfaces

Single repo, so there are no cross-repo interfaces. These are the contracts inside the repo that later tickets build against.

### Local devtools HTTP API (`@Profile("local")`, `server.address: 127.0.0.1`)

**`GET /internal/dev/embedding-model`** returns `200`. The values come from configuration, and Gemini is not called:
```json
{ "data": { "provider": "google-genai", "model": "gemini-embedding-001", "dimensions": 768 },
  "meta": { "requestId": "uuid" } }
```

**`GET /internal/dev/vectors?query=<text>&topK=<n>`** embeds `query` through Spring AI `EmbeddingModel` / `VectorStore.similaritySearch` (no threshold, cosine) and returns `200`:
```json
{ "data": [ { "chunkId": "uuid", "documentId": "string|null", "chunkIndex": 0, "similarity": 0.83, "content": "..." } ],
  "meta": { "requestId": "uuid" } }
```
- Results come sorted by `similarity` (`1 - cosine distance`, 0–1), highest first. `documentId`/`chunkIndex` come from chunk metadata and are `null` when absent.
- `query` is required, 1–1,000 characters after trimming (RAG-22). `topK` is an integer 1–20, default 5. A violation returns `400` with `VALIDATION_ERROR` and `details[{field, issue}]`.
- A Spring AI / Gemini failure returns `502` with `EXTERNAL_SERVICE_ERROR`. A database failure returns `500` with `INTERNAL_ERROR`. An empty store returns `200` with `data: []`.
- Every response carries `X-Request-Id`. Logs record query length, topK, result count and latency, never the query or chunk text.

Error envelope (org shape): `{ "error": { "code", "message", "details": [] }, "meta": { "requestId" } }`.

### `.claude/tools.json`

```json
{ "tools": [
  { "name": "check_pgvector", "description": "Table stats for document_chunks in the local PGVector container",
    "command": "bash scripts/tools/check-pgvector.sh", "args": [],
    "returns": "{table,rowCount,documentCount,tableSize,indexes[],embeddingDimensions,extensionVersion}" },
  { "name": "query_vectors", "description": "Top-k chunks with similarity scores for a debugging query (app must run with profile local)",
    "command": "bash scripts/tools/query-vectors.sh", "args": [ { "name": "query", "required": true }, { "name": "topK", "required": false, "default": 5 } ],
    "returns": "the /internal/dev/vectors response" },
  { "name": "get_embedding_model_info", "description": "Configured Gemini embedding model name and dimensions (app must run with profile local)",
    "command": "bash scripts/tools/get-embedding-model-info.sh", "args": [],
    "returns": "the /internal/dev/embedding-model response" } ] }
```
- Scripts read `PGVECTOR_CONTAINER` (default `rag-pgvector`), `POSTGRES_USER`/`POSTGRES_DB` (default `rag`) and `RAG_DEV_URL` (default `http://127.0.0.1:8080`). `query-vectors.sh` URL-encodes its arguments. There are no secrets in the file or the scripts.
- `check-pgvector.sh` runs `docker exec "$PGVECTOR_CONTAINER" psql -U … -d … -At -f -` with `sql/table-stats.sql` and prints its one JSON row. If the container isn't running or the table is missing, it prints `{"error":{"code":"PGVECTOR_UNAVAILABLE","message":…}}` to stdout and exits 1. The app-side scripts print the endpoint's JSON and exit non-zero on a non-2xx status or when the app isn't reachable.

### Schema (Flyway V1)

```sql
CREATE EXTENSION IF NOT EXISTS vector;
CREATE TABLE document_chunks (
  id          UUID PRIMARY KEY,
  content     TEXT NOT NULL,
  metadata    JSONB NOT NULL DEFAULT '{}'::jsonb,
  embedding   vector(${embedding_dimensions}) NOT NULL,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_document_chunks_embedding ON document_chunks USING hnsw (embedding vector_cosine_ops);
CREATE INDEX idx_document_chunks_document_id ON document_chunks ((metadata->>'documentId'));
```
`embedding_dimensions` is a Flyway placeholder bound to `rag.embedding.dimensions`. Chunk metadata keys reserved for TKT-2/3: `documentId`, `documentName`, `chunkIndex`, `startOffset`, `endOffset`, `page`, and RAG-04's `tenantId`, `sensitivityLabel`, `allowedRoles`.

### Configuration keys (`application.yml`, non-secret defaults)

| Key | Default |
|---|---|
| `rag.embedding.model` | `gemini-embedding-001` |
| `rag.embedding.dimensions` | `768` |
| `rag.chunking.chunk-size` / `rag.chunking.overlap` | `512` / `50` |
| `rag.retrieval.top-k` / `rag.retrieval.similarity-threshold` | `5` / `0.75` |
| `rag.generation.model` / `rag.generation.temperature` | `gemini-2.5-flash` / `0.1` |
| `rag.devtools.max-query-length` / `rag.devtools.max-top-k` | `1000` / `20` |
| Spring AI Google GenAI API key (chat and embedding) | `${GEMINI_API_KEY}` |
| Spring AI embedding model options (model, dimensions) | `${rag.embedding.model}`, `${rag.embedding.dimensions}` |
| Spring AI chat options (model, temperature) | `${rag.generation.model}`, `${rag.generation.temperature}` |
| `spring.ai.vectorstore.pgvector.*` | `initialize-schema: false`, `table-name: document_chunks`, `dimensions: ${rag.embedding.dimensions}`, `distance-type: COSINE_DISTANCE`, `index-type: HNSW` |
| `spring.datasource.*` | `jdbc:postgresql://localhost:5432/rag`, `${POSTGRES_USER:rag}`, `${POSTGRES_PASSWORD}` |
| `spring.jpa.hibernate.ddl-auto` | `validate` |
| `spring.flyway.placeholders.embedding_dimensions` | `${rag.embedding.dimensions}` |
| `spring.jackson.deserialization.fail-on-unknown-properties` / `server.error.include-stacktrace` / `server.server-header` | `true` / `never` / empty |
| `management.endpoints.web.exposure.include` | empty (nothing exposed. TKT-10 adds health and metrics) |

The exact Spring AI 2.x property names for the Google GenAI options are taken from the Spring AI 2.x reference when coding. The values are fixed above.

### Component signatures (the specs' Interface part)

Spring AI `Document` is the chunk carrier. Records live in the component's package.

| Component | Package | Signature |
|---|---|---|
| DocumentLoaderService | ingestion | `List<Document> load(Resource file, String documentId)`. Throws `ValidationException` for unsupported or corrupt files. |
| ChunkingService | ingestion | `List<Document> chunk(List<Document> documents)`. Each chunk carries `documentId`, `chunkIndex`, `startOffset`, `endOffset`. |
| EmbeddingService | ingestion | `List<float[]> embed(List<String> texts)` (batched via Spring AI), `EmbeddingModelInfo modelInfo()` |
| VectorStoreService | ingestion | `int replaceDocument(String documentId, List<Document> chunks)` (delete then insert, one transaction), `void deleteDocument(String documentId)`, `long countChunks(String documentId)` |
| QueryEmbeddingService | retrieval | `float[] embedQuery(String query)` |
| RetrievalService | retrieval | `List<RetrievedChunk> retrieve(String query)`, with `record RetrievedChunk(String chunkId, String documentId, String documentName, Integer page, int chunkIndex, String content, double similarity)` |
| ContextBuilderService | generation | `GroundedPrompt build(String question, List<RetrievedChunk> chunks)`, with `record GroundedPrompt(String systemText, String userText, List<RetrievedChunk> numberedSources, boolean isFallback)` and fallback text "I don't have enough information to answer this." |
| GenerationService | generation | `RAGResponse generate(GroundedPrompt prompt)`, with `record RAGResponse(String answer, List<Citation> sources, long latencyMs)` and `record Citation(int index, String chunkId, String documentName, Integer page)` |

Later tickets may add parameters only through their own approved design. Renaming or removing one is a design change.

## Data flow

1. **Ingestion (TKT-2/3):** file → `DocumentLoaderService.load` → `ChunkingService.chunk` → `VectorStoreService.replaceDocument`, which embeds through `EmbeddingService`/Spring AI and writes `document_chunks` in one transaction.
2. **Query (TKT-4/5):** question → `RetrievalService.retrieve` (uses `QueryEmbeddingService`, then cosine search with k and threshold) → `ContextBuilderService.build` → `GenerationService.generate` (ChatClient → Gemini) → `RAGResponse`.
3. **Devtools (this ticket):** `query_vectors` script → `GET /internal/dev/vectors` → `DevToolsService` → Spring AI `VectorStore.similaritySearch` (which calls `EmbeddingModel`) → `document_chunks`. `get_embedding_model_info` → `GET /internal/dev/embedding-model` → `RagProperties`. `check_pgvector` → `docker exec psql` → `table-stats.sql`.

## Error handling

- One `@RestControllerAdvice` maps the `AppException` hierarchy and Spring's own errors to the org envelope. A client error never returns 500, and there are never stack traces.
- Devtools: bean validation gives 400 `VALIDATION_ERROR`. A Spring AI call failure (wrapped with context and the cause kept) gives 502 `EXTERNAL_SERVICE_ERROR`, logged at ERROR. Validation failures log at WARN.
- 4xx logs at WARN and 5xx at ERROR, with requestId in MDC. Logs never contain query text, chunk content, or keys.
- Startup: a missing `GEMINI_API_KEY` or `POSTGRES_PASSWORD` fails fast when running the app (`@Validated` properties / Spring AI). Tests never need them.
- Scripts: structured error JSON and a non-zero exit, with no shell stack noise on stdout.

## Testing

`./mvnw clean verify` (no Docker, no key) runs Spotless check, then JUnit 5:

- **AC1:** the build itself. All dependencies resolve and every test below passes.
- **AC2:** `ComponentSpecsDocTest` checks that `docs/specs/components/` holds exactly 8 `.md` files, one per component, each containing the 7 part headings in order.
- **AC3:** `ClaudeMdDocTest` checks that the root `CLAUDE.md` contains each required topic heading and the invariant verbatim, and that no committed `CLAUDE.md` or `.claude/tools.json` matches secret patterns (e.g. `AIza[0-9A-Za-z_-]{35}`, `password\s*[:=]\s*\S+` other than `${…}` references).
- **AC5:** a `DevToolsController` `@WebMvcTest` checks that `GET /internal/dev/embedding-model` returns the configured model and 768 in the envelope with `X-Request-Id`.
- **AC6:** a `@WebMvcTest` with a mocked `VectorStore` returning scored documents checks the order, the fields and the default topK 5. It also checks 400 for an empty query, a 1,001-character query, and topK 0 or 21, and 502 when the store throws.
- **Invariant:** `GeminiIsolationTest` scans `src/main/java` and fails if any file outside `config/` imports `com.google.genai` or a Google GenAI client class.
- **Config:** `RagPropertiesTest` checks that defaults bind and that invalid values (dimensions 0, overlap ≥ chunk size) fail validation.
- **Error advice:** unknown route returns 404 and malformed input returns 400, both in the envelope.

`./mvnw verify -P integration` (Testcontainers on Rancher Desktop dockerd, image `ankane/pgvector`):

- **AC4:** `PgVectorSchemaIT` applies Flyway V1, inserts one row with a 768-dim vector, runs `scripts/tools/sql/table-stats.sql` over JDBC and checks `rowCount = 1`, `embeddingDimensions = 768`, and that the HNSW index is listed.
- `DevToolsVectorsIT` uses a stub `EmbeddingModel` bean (no Gemini call) and real pgvector, and checks that `/internal/dev/vectors` returns the inserted chunk with similarity close to 1.0.

Manual (documented in README, not CI): run the three scripts against a local app with a real key.

## Out of scope

- Any implementation of the 8 services (TKT-2..TKT-5), `POST /api/query`, ingest/document endpoints (TKT-9), metrics and compose (TKT-10), evals (TKT-6..TKT-8).
- RAG-14 / RAG-20 / RAG-23 controls on the debug endpoint (deferred, D13). Rate limiting (D12).
- A SimpleVectorStore fallback profile. It's documented only.
- CI pipeline configuration.
