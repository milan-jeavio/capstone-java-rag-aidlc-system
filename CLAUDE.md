# RAG capstone: guidance for Claude Code

A spec-first Spring Boot retrieval-augmented question-answering service. Read `docs/architecture.md` first, then the spec of the component you work on in `docs/specs/components/`.

## Stack and versions

- JDK 21 (approved override of the org default Java 25), Maven through the committed wrapper `./mvnw`.
- Spring Boot 4.2.x and Spring AI 2.1.x, versions managed by the Boot parent and the Spring AI BOM only.
- PostgreSQL with the pgvector extension, Flyway migrations, Spring Data JPA, Apache Tika, Spotless (google-java-format).
- Models: Gemini for embeddings (`gemini-embedding-001`, 768 dimensions) and chat (`gemini-2.5-flash`, temperature 0.1), through Spring AI.

## Maven commands

- `./mvnw clean verify` builds and runs the unit, slice and doc tests. Needs no Docker and no API key.
- `./mvnw verify -P integration` adds the `*IT` tests (Testcontainers, image `ankane/pgvector`).
- `./mvnw spotless:apply` formats the code; `./mvnw spotless:check` must pass before a PR.
- `./mvnw spring-boot:run -Dspring-boot.run.profiles=local` runs the app with the local profile.

## PGVector on Rancher Desktop

Rancher Desktop with the dockerd (moby) engine runs the database. The password comes from your shell environment (set it first, as below) and is never written down:

```bash
read -rs POSTGRES_PASSWORD && export POSTGRES_PASSWORD   # prompts; nothing is written to a file
docker run -d --name rag-pgvector -e POSTGRES_USER=rag -e POSTGRES_DB=rag -e POSTGRES_PASSWORD -p 5432:5432 ankane/pgvector
docker exec rag-pgvector pg_isready -U rag -d rag    # health check
```

Testcontainers uses the same engine. If it cannot find it, set `DOCKER_HOST`.

## Spring AI configuration keys

Set in `src/main/resources/application.yml`; secrets are environment references only.

- `spring.ai.google.genai.api-key`: `${GEMINI_API_KEY}`
- `spring.ai.google.genai.embedding.text.model` / `.dimensions`: `${rag.embedding.model}` / `${rag.embedding.dimensions}`
- `spring.ai.google.genai.chat.model` / `.temperature`: `${rag.generation.model}` / `${rag.generation.temperature}`
- `spring.ai.vectorstore.pgvector.*`: `initialize-schema: false`, `table-name: document_chunks`, `dimensions`, `distance-type`, `index-type`
- `spring.datasource.password`: `${POSTGRES_PASSWORD}`

## Module map

| Package | Owns | Specs | Guide |
|---|---|---|---|
| `ingestion` | DocumentLoaderService, ChunkingService, EmbeddingService, VectorStoreService | `docs/specs/components/01` to `04` | `src/main/java/com/capstone/rag/ingestion/CLAUDE.md` |
| `retrieval` | QueryEmbeddingService, RetrievalService | `docs/specs/components/05`, `06` | `src/main/java/com/capstone/rag/retrieval/CLAUDE.md` |
| `generation` | ContextBuilderService, GenerationService | `docs/specs/components/07`, `08` | `src/main/java/com/capstone/rag/generation/CLAUDE.md` |
| `devtools` | local debugging endpoints (built) | design `TKT-1-project-foundation-design.md` | `src/main/java/com/capstone/rag/devtools/CLAUDE.md` |
| `security` | TextNormalizer, InjectionScanner (versioned pattern library), SensitiveDataRedactor; shared by ingestion, retrieval and generation | n/a | n/a |
| `config`, `error`, `web` | typed properties, error envelope and advice, request ID filter | n/a | n/a |

## Ingestion settings

Set in `application.yml`, bound by `RagProperties`:

- `rag.ingestion.max-file-size`, `rag.ingestion.max-extracted-characters`, `rag.ingestion.max-batch-files`
- `rag.ingestion.connectors.<id>.origin`: the connector allowlist
- `rag.ingestion.default-tags.tenant-id`, `.sensitivity-label`, `.allowed-roles`
- `rag.security.boundary-scan-tokens` and `rag.security.injection-density-threshold`

## Chunking defaults

512 tokens with a 50-token overlap, set by `rag.chunking.chunk-size` and `rag.chunking.overlap`. Never hardcode them.

## Invariant

**Never call the Gemini API directly - always go through Spring AI abstraction.** No class outside `config/` imports `com.google.genai`. `GeminiIsolationTest` enforces it.

## SimpleVectorStore fallback

Spring AI's `SimpleVectorStore` is a documented fallback only, for when Rancher Desktop is unavailable. It is never the default and no profile for it exists.

## Debugging tools

Registered in `.claude/tools.json`; run the scripts in `scripts/tools/`:

- `check_pgvector`: table statistics for `document_chunks` (`bash scripts/tools/check-pgvector.sh`).
- `get_embedding_model_info`: configured model and dimensions (`bash scripts/tools/get-embedding-model-info.sh`).
- `query_vectors`: top-k chunks with similarity (`bash scripts/tools/query-vectors.sh "<query>" [topK]`).

The last two need the app running with the `local` profile on `127.0.0.1` (`RAG_DEV_URL` overrides the URL).

## Security

- Never log document text, chunk text or user queries. Log lengths, counts and IDs.
- No secrets in any committed file. Keys come from `GEMINI_API_KEY` and `POSTGRES_PASSWORD` in the environment.
- Follow the rules in `.claude/conventions/design/security/` of the pipeline repo (RAG-*, PI-*, OSS-*).
