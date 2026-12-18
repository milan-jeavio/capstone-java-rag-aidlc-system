# Project Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Lay the spec-first foundation for the Spring Boot RAG capstone: architecture doc, 8 seven-part component specs, a buildable Maven scaffold, CLAUDE.md guidance files and three local debugging tools.

**Architecture:** One Maven module, base package `com.capstone.rag`, packaged by feature (`ingestion`, `retrieval`, `generation`, `devtools`, `config`, `error`, `web`). Only the foundation is code: typed config, one error advice with the org envelope, a request-ID filter, the Flyway-owned `document_chunks` table and a `@Profile("local")` devtools controller. The 8 services are specified, not built. Tools are bash scripts registered in `.claude/tools.json`.

**Tech Stack:** JDK 21, Spring Boot 4.2.1, Spring AI 2.1.1 (Google GenAI, PGVector, Tika), Spring Data JPA, Flyway, PostgreSQL + pgvector (`ankane/pgvector`), JUnit 5, Testcontainers 2.x, Spotless (google-java-format), Maven wrapper.

**Spec:** `docs/specs/TKT-1-project-foundation-design.md` (approved at `ee8003a`). Read it with this plan: decisions D1-D14, the Interfaces section and the Testing section are binding.

**Project Context:** the repo holds only `.gitignore` at the base commit, so there is no repo CLAUDE.md or `.claude/` to read. Governing sources: the ticket's approved decisions (ADR), the org stack file `backend/java/springboot` (SPRING-01..13, with JDK 21 overriding SPRING-01 per D1), then `design/` and `design/security/`. All code goes on the ticket branch `feature/TKT-1-project-foundation-architecture-specs` in this same repo (it is the docs repo and the only repo).

## Global Constraints

- Java: `maven.compiler.release` 21 (D1, overrides SPRING-01's Java 25). Spring Boot parent 4.2.1, Spring AI BOM 2.1.1. Versions come only from the parent and the BOMs (SPRING-11); the one exception is the Spotless plugin version, held once in a `<properties>` entry.
- Base package `com.capstone.rag`; packages exactly `ingestion`, `retrieval`, `generation`, `devtools`, `config`, `error`, `web`. Constructor injection only (SPRING-03). No field `@Autowired`.
- Never call the Gemini API directly - always go through Spring AI abstraction. No class outside `config/` imports `com.google.genai` or a Spring AI Google GenAI client class.
- No secret value in any committed file. Keys come from env vars: `GEMINI_API_KEY`, `POSTGRES_PASSWORD`. `.env.example` lists variable names with no values.
- Response envelope: `{ "data": …, "meta": { "requestId": "uuid" } }`. Error envelope: `{ "error": { "code", "message", "details": [ { "field", "issue" } ] }, "meta": { "requestId" } }`. Every response carries `X-Request-Id`. A client error never returns 500; no stack traces (`server.error.include-stacktrace: never`).
- Logs never contain query text, chunk or document content, or keys. 4xx logs at WARN, 5xx at ERROR, structured JSON, `requestId` in MDC.
- Devtools endpoints: `@Profile("local")`, `server.address: 127.0.0.1`. `query` 1-1,000 characters after trimming (RAG-22, D11); `topK` integer 1-20, default 5; no rate limit (D12).
- Embedding: `gemini-embedding-001`, 768 dimensions. Chat: `gemini-2.5-flash`, temperature 0.1. Chunking defaults 512 tokens / 50 overlap.
- DB naming: table `document_chunks`, columns snake_case, `created_at`/`updated_at` `TIMESTAMPTZ`, index names `idx_<table>_<columns>`. `spring.jpa.hibernate.ddl-auto: validate`; Spring AI schema init off.
- `./mvnw clean verify` needs no Docker and no API key. `./mvnw verify -P integration` adds Testcontainers.
- `./mvnw spotless:check` must pass (google-java-format). Run `./mvnw spotless:apply` before each commit.
- Commits: Conventional Commits, `type(scope): subject`. File and test names mirror main (`src/test/java/com/capstone/rag/...`).
- Boot 4 / Spring 7 moved packages (for example `@WebMvcTest`, `@AutoConfigureMockMvc`, `@MockitoBean`, Testcontainers 2.x `PostgreSQLContainer`). Take import names from the compiler and the Boot 4 reference, never from Boot 3 habits.

## Dependency check (registry lookups on Maven Central)

All exist, are stable releases published in the last month, and are Apache-2.0, MIT or BSD-2-Clause (OSS-16 allowed). None is a look-alike name. Versions are BOM-managed except Spotless.

| Package | Version | License | Note |
|---|---|---|---|
| `org.springframework.boot:spring-boot-starter-parent` and the starters `-webmvc`, `-validation`, `-actuator`, `-data-jpa`, `-flyway`, `-test`, `-webmvc-test` | 4.2.1 | Apache-2.0 | Design says `spring-boot-starter-web`. Boot 4.2 deprecates it for `-webmvc`, and Flyway auto-config needs `-flyway`. A naming adaptation, not a design change. |
| `org.springframework.ai:spring-ai-bom` and starters `spring-ai-starter-model-google-genai`, `…-google-genai-embedding`, `spring-ai-starter-vector-store-pgvector`, `spring-ai-tika-document-reader` | 2.1.1 | Apache-2.0 | Tika reader brings Apache Tika 4.0.0 (Apache-2.0). |
| `org.postgresql:postgresql` | 42.7.15 | BSD-2-Clause | |
| `org.flywaydb:flyway-core`, `flyway-database-postgresql` | 12.11.0 (Boot-managed) | Apache-2.0 (from `flyway-parent`) | |
| `org.testcontainers:testcontainers-postgresql`, `testcontainers-junit-jupiter` | 2.0.5 (Boot-managed) | MIT | 1.x artifact names (`postgresql`, `junit-jupiter`) are not managed by Boot 4. |
| `com.diffplug.spotless:spotless-maven-plugin` | 3.12.0 | Apache-2.0 | Build plugin. |

## Review Focus

1. Missing, empty or whitespace-only `query` on `/internal/dev/vectors` must answer 400 `VALIDATION_ERROR`, never run a search or return 500 (Task 5).
2. `topK` of `abc`, `0`, `21` or `-1` must answer 400 with `details[].field = "topK"`, not 500 (Task 5).
3. A query of exactly 1,000 characters passes and 1,001 fails, with multi-byte characters (emoji) counted as one character each (Task 5).
4. Without the `local` profile no devtools route exists: `/internal/dev/**` returns the 404 envelope (Task 5).
5. The query text and chunk content never reach the logs, on success or when the store fails (Task 5).

---

## Repo map

| Order | Repo | Tasks | What changes |
|---|---|---|---|
| 1 | capstone-java-rag-aidlc-system | 1–9 | Maven scaffold, typed config, error envelope and request ID, Flyway schema, devtools endpoints, tools, 8 specs, architecture doc, CLAUDE.md files and README |

## Repo 1: capstone-java-rag-aidlc-system

### Task 1 [capstone-java-rag-aidlc-system]: Maven scaffold and wrapper

**Files:**
- Create: `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`
- Create: `src/main/java/com/capstone/rag/Application.java`

**Interfaces:**
- Produces: a building project. `Application` is `@SpringBootApplication` plus `@ConfigurationPropertiesScan`. Later tasks add code under `com.capstone.rag.*`.

- [ ] **Step 1: Write `pom.xml`.**
  - Parent `spring-boot-starter-parent` 4.2.1; `groupId` `com.capstone`, `artifactId` `rag`, `version` `0.1.0-SNAPSHOT`.
  - Properties: `java.version` 21, `maven.compiler.release` 21, `spring-ai.version` 2.1.1, `spotless.version` 3.12.0.
  - `dependencyManagement`: import `org.springframework.ai:spring-ai-bom:${spring-ai.version}` (`type` pom, `scope` import).
  - Compile dependencies, no versions: `spring-boot-starter-webmvc`, `-validation`, `-actuator`, `-data-jpa`, `-flyway`; `org.postgresql:postgresql` (runtime); `org.flywaydb:flyway-core`; `org.flywaydb:flyway-database-postgresql`; `spring-ai-starter-model-google-genai`; `spring-ai-starter-model-google-genai-embedding`; `spring-ai-starter-vector-store-pgvector`; `spring-ai-tika-document-reader`.
  - Test dependencies: `spring-boot-starter-test`, `spring-boot-starter-webmvc-test`, `org.testcontainers:testcontainers-postgresql`, `org.testcontainers:testcontainers-junit-jupiter`.
  - Plugins: `spring-boot-maven-plugin`; `spotless-maven-plugin` with `<googleJavaFormat/>` on `src/**/*.java`, goal `check` bound to phase `validate` so it runs before tests.
  - Profile `integration`: `maven-failsafe-plugin` (version from the parent) with goals `integration-test` and `verify`, `<includes><include>**/*IT.java</include></includes>`. Surefire's defaults already skip `*IT`.
  - Fixed: dependency set and the profile name. Open: element order.
- [ ] **Step 2: Create the wrapper.** Run `mvn -N wrapper:wrapper -Dmaven=3.9.9 -Dtype=only-script`. It writes `mvnw`, `mvnw.cmd` and `.mvn/wrapper/maven-wrapper.properties`; commit all three.
- [ ] **Step 3: Write `Application.java`** with `public static void main(String[] args)` calling `SpringApplication.run`. Run `./mvnw spotless:apply`.
- [ ] **Step 4: Verify the build.** Run `./mvnw -B clean verify`. Expected: `BUILD SUCCESS`, all dependencies resolved, no Docker, no key. If the Spring AI 2.1.1 BOM conflicts with Boot 4.2.1 (a resolution error), stop and report it; do not pin versions to work around it.
- [ ] **Step 5: Commit**

```bash
git add pom.xml mvnw mvnw.cmd .mvn src/main/java/com/capstone/rag/Application.java
git commit -m "build(scaffold): add Spring Boot 4 Maven project with wrapper"
```

### Task 2 [capstone-java-rag-aidlc-system]: Typed configuration, defaults and the Gemini isolation guard

**Files:**
- Create: `src/main/java/com/capstone/rag/config/RagProperties.java`
- Create: `src/main/resources/application.yml`, `src/main/resources/application-local.yml`, `.env.example`
- Test: `src/test/java/com/capstone/rag/config/RagPropertiesTest.java`
- Test: `src/test/java/com/capstone/rag/GeminiIsolationTest.java`

**Interfaces:**
- Consumes: `Application`'s `@ConfigurationPropertiesScan` (Task 1).
- Produces: `RagProperties` bound to prefix `rag`:

```java
@ConfigurationProperties("rag") @Validated
public record RagProperties(
    @Valid @NotNull Embedding embedding, @Valid @NotNull Chunking chunking,
    @Valid @NotNull Retrieval retrieval, @Valid @NotNull Generation generation,
    @Valid @NotNull Devtools devtools) {
  public record Embedding(@NotBlank String model, @Min(1) @Max(2000) int dimensions) {}
  public record Chunking(@Positive int chunkSize, @PositiveOrZero int overlap) {
    @AssertTrue(message = "overlap must be smaller than chunk-size")
    public boolean isOverlapBelowChunkSize() { return overlap < chunkSize; }
  }
  public record Retrieval(@Positive int topK, @DecimalMin("0.0") @DecimalMax("1.0") double similarityThreshold) {}
  public record Generation(@NotBlank String model, @DecimalMin("0.0") @DecimalMax("2.0") double temperature) {}
  public record Devtools(@Positive int maxQueryLength, @Positive int maxTopK) {}
}
```

- [ ] **Step 1: Write the failing tests.**
  - `RagPropertiesTest` uses `ApplicationContextRunner` with a `@EnableConfigurationProperties(RagProperties.class)` configuration and `ConfigDataApplicationContextInitializer` so `application.yml` loads.
    - `defaultsBindFromApplicationYml`: embedding `gemini-embedding-001`/768, chunking 512/50, retrieval 5/0.75, generation `gemini-2.5-flash`/0.1, devtools 1000/20.
    - `rejectsZeroDimensions` (`rag.embedding.dimensions=0`), `rejectsDimensionsAbove2000` (2001, the HNSW limit), `rejectsOverlapNotBelowChunkSize` (`rag.chunking.overlap=512`), `rejectsBlankEmbeddingModel`. Each asserts `context` `hasFailed()` and the failure's stack trace contains the property name.
  - `GeminiIsolationTest` has `static List<Path> violations(Path sourceRoot)`: every `*.java` outside a `config` directory whose text matches `import\s+(static\s+)?(com\.google\.genai|org\.springframework\.ai\.google\.genai)`.
    - `noClassOutsideConfigImportsGeminiClients` calls it on `src/main/java` and asserts empty.
    - `detectsAViolation` writes a seeded file under `@TempDir/foo/Bad.java` importing `com.google.genai.Client` and asserts it is reported, and that the same import under `@TempDir/config/` is not.
- [ ] **Step 2: Run, expect failure.** `./mvnw -B test -Dtest=RagPropertiesTest` → compile error (`RagProperties` missing).
- [ ] **Step 3: Implement `RagProperties`** as above.
- [ ] **Step 4: Write `application.yml`** with the values in the design's Configuration keys table, every row, using relaxed binding names (`rag.chunking.chunk-size` etc.).
  - `${GEMINI_API_KEY}` and `${POSTGRES_PASSWORD}` stay unresolved placeholders: no default, so a running app fails fast. The datasource URL is `jdbc:postgresql://localhost:5432/rag`, user `${POSTGRES_USER:rag}`.
  - Structured logging: `logging.structured.format.console: ecs`.
  - The exact Spring AI 2.x Google GenAI property names (api key, embedding model/dimensions options, chat model/temperature options, PGVector `*` options) come from the Spring AI 2.x reference. Do not guess them; the values are fixed by the design table. Record in a YAML comment which reference page each key came from.
  - `application-local.yml`: `server.address: 127.0.0.1` only.
  - `.env.example`: one `NAME=` line (no value) for `GEMINI_API_KEY`, `POSTGRES_USER`, `POSTGRES_DB`, `POSTGRES_PASSWORD`, `PGVECTOR_CONTAINER`, `RAG_DEV_URL`.
- [ ] **Step 5: Run tests, expect pass.** `./mvnw -B test -Dtest='RagPropertiesTest,GeminiIsolationTest'` → PASS.
- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/capstone/rag/config src/main/resources/application.yml src/main/resources/application-local.yml .env.example src/test/java
git commit -m "feat(config): add typed RagProperties, defaults and Gemini isolation test"
```

### Task 3 [capstone-java-rag-aidlc-system]: Error envelope, advice and request ID

**Files:**
- Create: `src/main/java/com/capstone/rag/web/{Meta,ApiResponse,RequestIdFilter}.java`
- Create: `src/main/java/com/capstone/rag/error/{FieldIssue,ErrorBody,ErrorEnvelope,AppException,ValidationException,NotFoundException,ConflictException,ExternalServiceException,InternalException,GlobalExceptionHandler}.java`
- Test: `src/test/java/com/capstone/rag/web/RequestIdFilterTest.java`
- Test: `src/test/java/com/capstone/rag/error/ErrorAdviceTest.java`, `src/test/java/com/capstone/rag/error/ProbeController.java` (test-only controller)

**Interfaces:**
- Produces (used by Task 5):

```java
public record Meta(String requestId) {}
public record ApiResponse<T>(T data, Meta meta) {
  public static <T> ApiResponse<T> of(T data) {}   // meta from RequestIdFilter.currentRequestId()
}
public final class RequestIdFilter extends OncePerRequestFilter {
  public static final String HEADER = "X-Request-Id";
  public static String currentRequestId() {}        // MDC key "requestId"
}
public record FieldIssue(String field, String issue) {}
public class AppException extends RuntimeException {
  public AppException(HttpStatus status, String code, String message, List<FieldIssue> details, Throwable cause) {}
  public HttpStatus status(); public String code(); public List<FieldIssue> details();
}
public class ValidationException extends AppException {          // 400 VALIDATION_ERROR
  public ValidationException(String message, List<FieldIssue> details) {} }
public class ExternalServiceException extends AppException {     // 502 EXTERNAL_SERVICE_ERROR
  public ExternalServiceException(String message, Throwable cause) {} }
// NotFoundException 404 NOT_FOUND, ConflictException 409 CONFLICT, InternalException 500 INTERNAL_ERROR: (String message[, Throwable cause])
```

- [ ] **Step 1: Write the failing tests.**
  - `RequestIdFilterTest` (plain, `MockHttpServletRequest`/`Response`/`MockFilterChain`): `keepsAValidInboundUuid`; `replacesAnInvalidInboundId` (header value `abc\nforged` is not echoed; response header is a fresh UUID); `setsHeaderAndMdcDuringChainAndClearsAfter` (inside a chain lambda `currentRequestId()` equals the response header, after the call `MDC.get("requestId")` is null).
  - `ErrorAdviceTest` is `@WebMvcTest(ProbeController.class)` importing `GlobalExceptionHandler`. `ProbeController` (test sources) exposes `GET /probe/validation` (throws `ValidationException("bad input", List.of(new FieldIssue("query","required")))`), `GET /probe/external` (throws `ExternalServiceException("upstream failed", new RuntimeException("secret-detail"))`), `GET /probe/boom` (throws `IllegalStateException("db password leaked")`), `GET /probe/number?n=` (`@RequestParam int n`), `POST /probe/body` (`@Valid @RequestBody ProbeBody(@NotBlank String name)`).
    - `unknownRouteReturns404Envelope`: `GET /nope` → 404, `$.error.code` `NOT_FOUND`, `$.error.details` empty array, `$.meta.requestId` matches the UUID regex and equals the `X-Request-Id` header.
    - `wrongMethodReturns405Envelope`: `POST /probe/validation` → 405 `METHOD_NOT_ALLOWED`.
    - `malformedJsonReturns400`: body `{` → 400 `VALIDATION_ERROR`. `unknownJsonPropertyReturns400`: body `{"name":"a","extra":1}` → 400 (proves `fail-on-unknown-properties`).
    - `blankNameReturns400WithFieldDetail`: `$.error.details[0].field` = `name`. `nonNumericParamReturns400WithFieldDetail`: `n=abc` → 400, field `n`.
    - `appExceptionKeepsItsStatusCodeAndDetails`: `/probe/validation` → 400, details `[{field:"query",issue:"required"}]`.
    - `externalFailureReturns502WithoutCauseText`: 502 `EXTERNAL_SERVICE_ERROR`; body does not contain `secret-detail`.
    - `unexpectedExceptionReturns500WithGenericMessage`: 500 `INTERNAL_ERROR`; body contains neither `db password leaked` nor `at com.` nor `trace`.
    - `logsClientErrorsAtWarnAndServerErrorsAtError`: with `OutputCaptureExtension`, the 404 output contains `"log.level":"WARN"` and the `/probe/boom` output contains `"log.level":"ERROR"` (ECS field name; adjust if the format key differs).
- [ ] **Step 2: Run, expect failure.** `./mvnw -B test -Dtest='RequestIdFilterTest,ErrorAdviceTest'` → compile errors.
- [ ] **Step 3: Implement `RequestIdFilter`.** `@Component` with `@Order(Ordered.HIGHEST_PRECEDENCE)`. Accept an inbound `X-Request-Id` only if it parses as a UUID, else generate one. Put it in MDC key `requestId` and the response header before the chain runs; clear MDC in `finally`.
- [ ] **Step 4: Implement the exception classes and `GlobalExceptionHandler`** (`@RestControllerAdvice`, extends `ResponseEntityExceptionHandler`).
  - Override `handleExceptionInternal` so every Spring MVC exception (404, 405, 406, 415, malformed body, missing/mismatched params) returns an `ErrorEnvelope`. Code from status: 400 `VALIDATION_ERROR`, 404 `NOT_FOUND`, 405 `METHOD_NOT_ALLOWED`, 406 `NOT_ACCEPTABLE`, 415 `UNSUPPORTED_MEDIA_TYPE`, other 4xx `BAD_REQUEST`, 5xx `INTERNAL_ERROR`. The message is a fixed sentence per status, never `ex.getMessage()`.
  - Override `handleMethodArgumentNotValid` and `handleTypeMismatch` so `details` carry `{field, issue}` (field = binding field or parameter name).
  - `@ExceptionHandler(AppException.class)` maps status, code, message, details. `@ExceptionHandler(Exception.class)` returns 500 `INTERNAL_ERROR` with message `An internal error occurred.`.
  - Log 4xx at WARN and 5xx at ERROR with the exception attached for 5xx only (cause kept, so ERROR logs have the stack). Never log request bodies or parameters.
- [ ] **Step 5: Run tests, expect pass.** Same command → PASS.
- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/capstone/rag/web src/main/java/com/capstone/rag/error src/test/java
git commit -m "feat(error): add org error envelope advice and request ID filter"
```

### Task 4 [capstone-java-rag-aidlc-system]: Flyway schema and table statistics SQL

**Files:**
- Create: `src/main/resources/db/migration/V1__create_document_chunks.sql`
- Create: `src/main/resources/db/rollback/U1__drop_document_chunks.sql`
- Create: `scripts/tools/sql/table-stats.sql`
- Test: `src/test/java/com/capstone/rag/db/PgVectorSchemaIT.java`

**Interfaces:**
- Produces: table `document_chunks` exactly as the design's Schema section (extension `vector`, columns, HNSW cosine index, `idx_document_chunks_document_id`, dimension through the Flyway placeholder `${embedding_dimensions}`). `table-stats.sql` returns one row, one text column holding JSON with keys `table`, `rowCount`, `documentCount`, `tableSize`, `indexes` (array of names), `embeddingDimensions`, `extensionVersion`.

- [ ] **Step 1: Write the failing integration test** `PgVectorSchemaIT` (JUnit 5, `@Testcontainers`, one `PostgreSQLContainer` from `DockerImageName.parse("ankane/pgvector").asCompatibleSubstituteFor("postgres")`, Testcontainers 2.x package). It runs the migrations with the Flyway API (`locations("classpath:db/migration")`, placeholder `embedding_dimensions` = `768`) and uses plain JDBC. No Spring context.
  - `migrationCreatesTableAndStatsReportOneRow`: insert one row (`INSERT … VALUES (?, ?, ?::jsonb, ?::vector)`, metadata `{"documentId":"doc-1"}`, a 768-element vector literal), run the text of `scripts/tools/sql/table-stats.sql`, read column 1 with `JsonPath` (from `spring-boot-starter-test`). Assert `$.rowCount` = 1, `$.documentCount` = 1, `$.embeddingDimensions` = 768, `$.indexes` contains `idx_document_chunks_embedding` and `idx_document_chunks_document_id`, `$.extensionVersion` not null.
  - `rejectsAVectorOfTheWrongDimension`: inserting a 3-element vector throws `SQLException`.
  - `rollbackScriptDropsTheTable`: execute `db/rollback/U1__drop_document_chunks.sql`, then `SELECT to_regclass('document_chunks')` is null.
- [ ] **Step 2: Run, expect failure.** `./mvnw -B verify -P integration -Dit.test=PgVectorSchemaIT` → FAIL (migration and SQL file missing). Needs the Rancher Desktop dockerd engine running; if Testcontainers cannot find it, set `DOCKER_HOST` and report in the README (Task 9).
- [ ] **Step 3: Write `V1__create_document_chunks.sql`** verbatim from the design's Schema block (`created_at`/`updated_at` default `now()`). Write `U1__drop_document_chunks.sql`: drop the two indexes and the table; leave the extension in place.
- [ ] **Step 4: Write `table-stats.sql`:** a single `SELECT jsonb_build_object(...)::text`. The non-obvious fields: `embeddingDimensions` is `atttypmod` of the `embedding` column from `pg_attribute` (pgvector stores the dimension there), `indexes` is `jsonb_agg(indexname ORDER BY indexname)` from `pg_indexes`, `extensionVersion` is `extversion` from `pg_extension` where `extname = 'vector'`, `tableSize` is `pg_size_pretty(pg_total_relation_size('document_chunks'))`.
- [ ] **Step 5: Run, expect pass.** Same command → PASS. Then `./mvnw -B clean verify` still passes without Docker (the IT is not in the default build).
- [ ] **Step 6: Commit**

```bash
git add src/main/resources/db scripts/tools/sql src/test/java/com/capstone/rag/db
git commit -m "feat(db): add Flyway V1 document_chunks schema and table stats SQL"
```

### Task 5 [capstone-java-rag-aidlc-system]: Local devtools endpoints

**Files:**
- Create: `src/main/java/com/capstone/rag/devtools/{DevToolsController,DevToolsService,EmbeddingModelInfo,VectorMatch}.java`
- Test: `src/test/java/com/capstone/rag/devtools/DevToolsControllerTest.java`, `DevToolsProfileTest.java`, `DevToolsVectorsIT.java`

**Interfaces:**
- Consumes: `RagProperties` (Task 2); `ApiResponse`, `RequestIdFilter` and `ValidationException`, `FieldIssue`, `ExternalServiceException` (Task 3); table `document_chunks` (Task 4).
- Produces:

```java
public record EmbeddingModelInfo(String provider, String model, int dimensions) {}
public record VectorMatch(String chunkId, String documentId, Integer chunkIndex, double similarity, String content) {}

@Service
public class DevToolsService {
  public DevToolsService(VectorStore vectorStore, RagProperties properties) {}
  public EmbeddingModelInfo embeddingModelInfo() {}                 // provider constant "google-genai", rest from RagProperties
  public List<VectorMatch> search(String query, Integer topK) {}    // validates, searches, sorts by similarity desc
}

@RestController @Profile("local") @RequestMapping("/internal/dev")
public class DevToolsController {   // GET /embedding-model, GET /vectors?query=&topK= (both params required=false, validated by the service)
  public ApiResponse<EmbeddingModelInfo> embeddingModel() {}
  public ApiResponse<List<VectorMatch>> vectors(@RequestParam(required = false) String query,
                                                @RequestParam(required = false) Integer topK) {}
}
```
- Contract: HTTP shapes in the design's Interfaces section. Field order of `VectorMatch` is the JSON order.

- [ ] **Step 1: Write the failing slice tests.**
  - `DevToolsControllerTest`: `@WebMvcTest(DevToolsController.class)`, `@ActiveProfiles("local")`, `@Import(DevToolsService.class)`, `@EnableConfigurationProperties(RagProperties.class)`, `@MockitoBean VectorStore vectorStore`.
    - `embeddingModelReturnsConfiguredValues`: 200, `$.data.provider` `google-genai`, `$.data.model` `gemini-embedding-001`, `$.data.dimensions` 768, `X-Request-Id` equals `$.meta.requestId`; `verifyNoInteractions(vectorStore)`.
    - `vectorsReturnSortedMatchesWithFields`: the mock returns documents with scores 0.42 and 0.83 (in that order). Assert order `[0.83, 0.42]`; first has `documentId` `doc-1` and `chunkIndex` 3 from metadata, second has no metadata so both are JSON null. A captured `SearchRequest` has `topK` 5 (the default from `rag.retrieval.top-k`) and `similarityThreshold` 0.0.
    - `emptyStoreReturns200WithEmptyData`: `$.data` is an empty array.
    - `queryBounds`: parameterized. Missing, `""` and `"   "`, and 1,001 ASCII characters → 400 `VALIDATION_ERROR`, `details[0].field` `query`; exactly 1,000 ASCII characters → 200; 1,000 emoji (`"\uD83D\uDE42".repeat(1000)`) → 200; 1,001 emoji → 400. `verifyNoInteractions(vectorStore)` on every 400.
    - `topKBounds`: `0`, `21`, `-1`, `abc` → 400 with `details[0].field` `topK` and no store call; `20` → 200 with captured `topK` 20. A request with both invalid returns two details.
    - `storeFailureMapping`: store throws `RuntimeException("boom-detail")` → 502 `EXTERNAL_SERVICE_ERROR`, body lacks `boom-detail`; store throws `DataAccessResourceFailureException` → 500 `INTERNAL_ERROR`.
    - `logsNeverContainQueryOrContent` (`OutputCaptureExtension`): query `needle-question-text`, chunk content `needle-chunk-content`; after a success and after a store failure the output contains neither string, and the success output contains `queryLength`, `topK`, `resultCount`.
  - `DevToolsProfileTest`: `@WebMvcTest(DevToolsController.class)` with no active profile. `GET /internal/dev/embedding-model` → 404 `NOT_FOUND` envelope. This is Review Focus 4.
  - `DevToolsVectorsIT` (`*IT`, `@SpringBootTest` + `@AutoConfigureMockMvc`, `@ActiveProfiles("local")`, one pgvector Testcontainer wired with `@DynamicPropertySource` for `spring.datasource.url/username/password`). A `@TestConfiguration` provides a `@Primary` stub `EmbeddingModel` returning a fixed 768-element vector (`1.0f` at index 0) for any text, so Gemini is never called; set the Spring AI model selectors so the Google GenAI chat and embedding auto-configurations stay off in this test (names per the Spring AI 2.x reference, typically `spring.ai.model.chat=none`, `spring.ai.model.embedding=none`). Flyway runs V1. Insert one row with the same vector and metadata `{"documentId":"doc-1","chunkIndex":0}`. `GET /internal/dev/vectors?query=anything` → 200, `$.data[0].chunkId` is the row's id, `documentId` `doc-1`, `chunkIndex` 0, `similarity` within 0.001 of 1.0.
- [ ] **Step 2: Run, expect failure.** `./mvnw -B test -Dtest='DevToolsControllerTest,DevToolsProfileTest'` → compile errors.
- [ ] **Step 3: Implement `DevToolsService.search`.**
  - Validate first, collecting every issue into one `ValidationException`: `query` null or blank after `strip()` → `{query, "must not be blank"}`; `strip().codePointCount(...)` above `maxQueryLength` → `{query, "must be at most 1000 characters"}` (use the configured number); `topK` outside `1..maxTopK` → `{topK, "must be between 1 and 20"}`. A null `topK` becomes `properties.retrieval().topK()`.
  - Search with `SearchRequest.builder().query(strippedQuery).topK(k).similarityThreshold(0.0).build()`. Catch `DataAccessException` and rethrow as is (becomes 500). Catch any other `RuntimeException` and throw `ExternalServiceException("Embedding or vector search failed", cause)`.
  - Map each `Document`: `chunkId` = `getId()`, `documentId` = metadata `documentId` as String or null, `chunkIndex` = metadata `chunkIndex` as Integer through a `Number`-or-String helper or null, `similarity` = `getScore()` or 0.0 when null, `content` = `getText()`. Sort by `similarity` descending.
  - Log one INFO line with key-values `queryLength`, `topK`, `resultCount`, `latencyMs` through the SLF4J fluent API. Never log the query or the content; the failure path logs only the exception class and `queryLength`.
- [ ] **Step 4: Implement `DevToolsController`** as the thin signature above: wrap results in `ApiResponse.of(...)`.
- [ ] **Step 5: Run tests, expect pass.** Same command → PASS. Then `./mvnw -B verify -P integration -Dit.test=DevToolsVectorsIT` → PASS.
- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/capstone/rag/devtools src/test/java/com/capstone/rag/devtools
git commit -m "feat(devtools): add local-only embedding model and vector search endpoints"
```

### Task 6 [capstone-java-rag-aidlc-system]: Claude tools and scripts

**Files:**
- Create: `.claude/tools.json`
- Create: `scripts/tools/check-pgvector.sh`, `scripts/tools/query-vectors.sh`, `scripts/tools/get-embedding-model-info.sh`
- Test: `src/test/java/com/capstone/rag/tools/ToolsJsonTest.java`

**Interfaces:**
- Consumes: `scripts/tools/sql/table-stats.sql` (Task 4); endpoint paths and shapes (Task 5).
- Produces: three tools, `check_pgvector`, `query_vectors` (args `query` required, `topK` optional default 5), `get_embedding_model_info`, with the `.claude/tools.json` content copied from the design's Interfaces section.

- [ ] **Step 1: Write the failing test** `ToolsJsonTest` (reads `.claude/tools.json` with `JsonPath`):
  - `declaresExactlyTheThreeTools`: `$.tools[*].name` equals `[check_pgvector, query_vectors, get_embedding_model_info]`.
  - `everyCommandPointsAtAnExistingScript`: each `command` is `bash <path>` and `<path>` exists.
  - `queryVectorsArgs`: `query` required true; `topK` required false, default 5.
  - `everyScriptHasValidBashSyntax`: `bash -n <script>` exits 0 (skipped with `Assumptions.assumeTrue` when `bash` is not on PATH).
- [ ] **Step 2: Run, expect failure.** `./mvnw -B test -Dtest=ToolsJsonTest` → FAIL (file missing).
- [ ] **Step 3: Write `.claude/tools.json`** from the design verbatim. No secret values.
- [ ] **Step 4: Write the scripts.** Each starts `#!/usr/bin/env bash`, uses `set -u` (not `-e`), quotes every expansion, never uses `eval`, and prints JSON only on stdout.
  - `check-pgvector.sh`: defaults `PGVECTOR_CONTAINER=rag-pgvector`, `POSTGRES_USER=rag`, `POSTGRES_DB=rag`. Runs `docker exec -i "$PGVECTOR_CONTAINER" psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -At -v ON_ERROR_STOP=1 -f - < scripts/tools/sql/table-stats.sql` (path resolved from the script's own directory). Any non-zero exit (container down, table missing) prints `{"error":{"code":"PGVECTOR_UNAVAILABLE","message":"PGVector container not running or document_chunks missing"}}` and exits 1. No password: the container's local socket connection needs none.
  - `query-vectors.sh <query> [topK]`: default `RAG_DEV_URL=http://127.0.0.1:8080`. No query → `{"error":{"code":"USAGE","message":"query is required"}}`, exit 2. Calls `curl --silent --show-error --get --max-time 30 --data-urlencode "query=$1" --data-urlencode "topK=${2:-5}" --write-out '\n%{http_code}' "$RAG_DEV_URL/internal/dev/vectors"`, splits the last line as status. Status 2xx → print body, exit 0. Other status → print body, exit 1. curl failure → `{"error":{"code":"APP_UNREACHABLE","message":"Start the app with the local profile"}}`, exit 1.
  - `get-embedding-model-info.sh`: the same call without parameters against `/internal/dev/embedding-model`.
- [ ] **Step 5: Run, expect pass.** Same command → PASS.
- [ ] **Step 6: Commit**

```bash
git add .claude/tools.json scripts/tools src/test/java/com/capstone/rag/tools
git commit -m "feat(tools): add check_pgvector, query_vectors and get_embedding_model_info"
```

### Task 7 [capstone-java-rag-aidlc-system]: The 8 component specs

**Files:**
- Create: `docs/specs/components/01-document-loader.md`, `02-chunking.md`, `03-embedding.md`, `04-vector-store.md`, `05-query-embedding.md`, `06-retrieval.md`, `07-context-builder.md`, `08-generation.md`
- Test: `src/test/java/com/capstone/rag/docs/ComponentSpecsDocTest.java`

**Interfaces:**
- Consumes: the design's "Component signatures" table and "Component specs, the 7 parts" table (rules cited, open decisions); ticket text in `tickets/TKT-2.md` … `TKT-5.md` of the pipeline repo, summarised in this task.
- Produces: exactly these 8 `.md` files in `docs/specs/components/`, nothing else in that folder.

- [ ] **Step 1: Write the failing test** `ComponentSpecsDocTest` (plain JUnit, paths relative to the project directory):
  - `holdsExactlyTheEightSpecFiles`: the folder's `.md` names equal the 8 names above.
  - `everySpecHasTheSevenPartsInOrder`: headings `## 1. Purpose and responsibilities`, `## 2. Interface`, `## 3. Behaviour and rules`, `## 4. Configuration`, `## 5. Dependencies`, `## 6. Errors and edge cases`, `## 7. Acceptance tests` all present, at strictly increasing positions.
  - `interfacePartCarriesTheDesignSignature`: each file contains its signature text from the design table, e.g. `List<Document> load(Resource file, String documentId)`, `List<Document> chunk(List<Document> documents)`, `List<float[]> embed(List<String> texts)`, `int replaceDocument(String documentId, List<Document> chunks)`, `float[] embedQuery(String query)`, `List<RetrievedChunk> retrieve(String query)`, `GroundedPrompt build(String question, List<RetrievedChunk> chunks)`, `RAGResponse generate(GroundedPrompt prompt)`.
  - `behaviourCitesTheAssignedRulesAndOpenDecisions`: per file, every token from the design table appears (01: `RAG-01`, `RAG-02`, `RAG-03`, `RAG-05`, `RAG-06`, `RAG-07`, `RAG-08`; 02: `RAG-04`, `RAG-06`, `Open (decided in TKT-2)`, `RAG-10`, `RAG-11`; 04: `RAG-04`, `RAG-13`, `DATA-03`, `Open (decided in TKT-3)`; 06: `RAG-14`, `RAG-15`, `RAG-20`, `RAG-23`, `RAG-21`, `RAG-22`, `Open (decided in TKT-4)`; 07: `RAG-16`, `RAG-17`, `PI-02`, `PI-17`, `Open (decided in TKT-5)`; 08: `PI-17`, `Open (decided in TKT-5)`; 03 and 08 also contain the text `Never call the Gemini API directly - always go through Spring AI abstraction.`).
  - `noSecretsOrKeys`: no file matches `AIza[0-9A-Za-z_-]{35}`.
- [ ] **Step 2: Run, expect failure.** `./mvnw -B test -Dtest=ComponentSpecsDocTest` → FAIL (folder missing).
- [ ] **Step 3: Write the 8 specs.** Each starts `# <NN> <Component name>`, a line naming its ticket, then the 7 headings. Content to include (each Interface part uses the design's signature; each Acceptance tests part restates the ticket's criteria as Given/When/Then and names the test class to be written):

| Spec | Behaviour and rules | Configuration | Errors and edge cases |
|---|---|---|---|
| 01 DocumentLoader (TKT-2) | Spring AI `TikaDocumentReader` for PDF, DOCX, PPTX, HTML. Sets `documentId`, `documentName`, `page` metadata. Corrupt file → `ValidationException`; the batch caller logs the file name only and continues (AC1). Never log content. Cites RAG-01..03, RAG-05..08 | none of its own | corrupt, empty, unsupported type, password-protected |
| 02 Chunking (TKT-2) | Token-based splitting with `rag.chunking.chunk-size`/`overlap` (512/50), never hardcoded, applied after restart (AC2, AC3). Each chunk carries `documentId`, `chunkIndex`, `startOffset`, `endOffset` and the RAG-04 tags. Cites RAG-04, RAG-06. Open (decided in TKT-2): RAG-10, RAG-11 | `rag.chunking.*` | empty document, document shorter than one chunk, overlap ≥ size rejected at startup |
| 03 Embedding (TKT-3) | Batched `EmbeddingModel` calls, model and dimension from `rag.embedding.*`, never hardcoded. States the invariant. OSS rules for any new dependency. Open: none | `rag.embedding.*`, `${GEMINI_API_KEY}` | provider failure → `ExternalServiceException`; dimension mismatch with the store |
| 04 VectorStore (TKT-3) | `replaceDocument` = delete then insert in one transaction (AC1-AC3); rollback keeps old chunks. Table `document_chunks` is Flyway-owned. Cites RAG-04, RAG-13 (quarantined chunks are not stored retrievably). Open (decided in TKT-3): DATA-03 retention | `spring.ai.vectorstore.pgvector.*` | duplicate ingest, failed insert, unknown document |
| 05 QueryEmbedding (TKT-4) | Same model and dimensions as the chunks (AC1). Startup check compares `rag.embedding.dimensions` with the `embedding` column's dimension and fails with a clear message on mismatch (AC5). Open: none | `rag.embedding.*` | provider failure, blank query |
| 06 Retrieval (TKT-4) | Cosine search, `rag.retrieval.top-k` 5 and `similarity-threshold` 0.75, never hardcoded (AC2, AC4). Nothing above the threshold → empty list, no error (AC3). Cites RAG-14, RAG-15, RAG-20, RAG-23. Open (decided in TKT-4): RAG-21, RAG-22. States that the TKT-1 debug endpoint defers RAG-14/20/23 (D13) | `rag.retrieval.*` | empty store, all below threshold, over-long query |
| 07 ContextBuilder (TKT-5) | Numbered context `[1]…[n]`; empty chunk list → `isFallback=true` with the text `I don't have enough information to answer this.`. Chunks sit in an isolated data block (PI-12, PI-13). Cites RAG-16, RAG-17. Open (decided in TKT-5): PI-02, PI-17 | none | no chunks, chunk containing delimiter text |
| 08 Generation (TKT-5) | Spring AI `ChatClient` only; `rag.generation.model`/`temperature`. Parses `[Sources: 1, 3]` into `Citation`s with document name and page; `latencyMs` measured. Handles model output as untrusted (PI output handling). No content in logs. States the invariant. Open (decided in TKT-5): PI-17. Notes POST /api/query is TKT-5's | `rag.generation.*`, `${GEMINI_API_KEY}` | citation index out of range, model refusal, provider failure → 502 |

- [ ] **Step 4: Run, expect pass.** Same command → PASS.
- [ ] **Step 5: Commit**

```bash
git add docs/specs/components src/test/java/com/capstone/rag/docs
git commit -m "docs(specs): add 7-part specs for the 8 RAG components"
```

### Task 8 [capstone-java-rag-aidlc-system]: Architecture document

**Files:**
- Create: `docs/architecture.md`
- Test: `src/test/java/com/capstone/rag/docs/ArchitectureDocTest.java`

**Interfaces:**
- Consumes: the design's Architecture and Data flow sections; the 8 spec files (Task 7).

- [ ] **Step 1: Write the failing test** `ArchitectureDocTest`:
  - `hasThreeMermaidDiagrams`: at least 3 fenced blocks starting with ```` ```mermaid ````, one each starting `sequenceDiagram` (ingestion), `sequenceDiagram` (query) and `flowchart` (component map).
  - `namesEveryComponent`: all 8 service names appear.
  - `linksEveryComponentSpec`: each `docs/specs/components/NN-name.md` path appears.
  - `statesTheInvariantAndDefaults`: contains the invariant text, `gemini-embedding-001`, `768`, `512`, `50`.
- [ ] **Step 2: Run, expect failure.** `./mvnw -B test -Dtest=ArchitectureDocTest` → FAIL.
- [ ] **Step 3: Write `docs/architecture.md`:** a short overview paragraph, the three Mermaid diagrams, one paragraph per flow (ingestion TKT-2/3, query TKT-4/5, devtools in this ticket), and a table mapping each component to its package and spec file. Content follows the design's diagram and data-flow text.
- [ ] **Step 4: Run, expect pass.** Same command → PASS.
- [ ] **Step 5: Commit**

```bash
git add docs/architecture.md src/test/java/com/capstone/rag/docs/ArchitectureDocTest.java
git commit -m "docs(architecture): add RAG architecture overview with diagrams"
```

### Task 9 [capstone-java-rag-aidlc-system]: CLAUDE.md hierarchy, README and package markers

**Files:**
- Create: `CLAUDE.md`, `README.md`
- Create: `src/main/java/com/capstone/rag/{ingestion,retrieval,generation,devtools}/CLAUDE.md`
- Create: `src/main/java/com/capstone/rag/{ingestion,retrieval,generation}/package-info.java`
- Test: `src/test/java/com/capstone/rag/docs/ClaudeMdDocTest.java`

**Interfaces:**
- Consumes: everything above (commands, config keys, tools, specs).

- [ ] **Step 1: Write the failing test** `ClaudeMdDocTest` (walks the project directory, skipping `target/` and `.git/`):
  - `rootClaudeMdHasEveryRequiredTopic`: headings `## Stack and versions`, `## Maven commands`, `## PGVector on Rancher Desktop`, `## Spring AI configuration keys`, `## Module map`, `## Chunking defaults`, `## Invariant`, `## SimpleVectorStore fallback`, `## Debugging tools`, `## Security`.
  - `rootContainsTheInvariantVerbatim`: `Never call the Gemini API directly - always go through Spring AI abstraction.`; also `rag.chunking.chunk-size`, `512`, `50`.
  - `everyModuleClaudeMdExistsAndRepeatsTheInvariant`: the four module files exist and contain the invariant.
  - `noSecretsInClaudeMdFilesOrToolsJson`: for every `CLAUDE.md` and `.claude/tools.json`, no match for `AIza[0-9A-Za-z_-]{35}`, `(?i)password\s*[:=]\s*(?!\$\{)\S+`, or `(?i)(api[_-]?key|token|secret)\s*[:=]\s*(?!\$\{|<)[A-Za-z0-9_\-]{16,}`. Add `rejectsSeededSecret`: the scanner flags `password: hunter2` and ignores `password: ${POSTGRES_PASSWORD}`.
- [ ] **Step 2: Run, expect failure.** `./mvnw -B test -Dtest=ClaudeMdDocTest` → FAIL.
- [ ] **Step 3: Write the root `CLAUDE.md`** under the 10 headings above. Content per the design's "Root CLAUDE.md, required topics" list: stack and versions; the four Maven commands; the `docker run -d --name rag-pgvector -e POSTGRES_USER=rag -e POSTGRES_DB=rag -e POSTGRES_PASSWORD -p 5432:5432 ankane/pgvector` command (password from the shell env) with the health check and the note that Testcontainers uses the same engine; each Spring AI key shown only as an env-var reference; the module map (package → owned components → spec files → module CLAUDE.md); chunking defaults; the invariant; SimpleVectorStore as a documented fallback only when Rancher Desktop is unavailable, never default; the three tools and how to run them; security pointers (no content in logs, no secrets in committed files).
- [ ] **Step 4: Write the four module `CLAUDE.md` files** (one per package): the components it holds and their spec files, the binding rules (invariant, no content in logs, config never hardcoded), and its tests. Add `package-info.java` with a one-line Javadoc for `ingestion`, `retrieval` and `generation`; these packages hold no service classes.
- [ ] **Step 5: Write `README.md`:** setup, run (`local` profile), test (`clean verify`, `-P integration`, `DOCKER_HOST` hint for Rancher Desktop), and the manual run of the three scripts against a local app with a real key. Include one manual check that `query-vectors.sh "what is a&b? ünïcode"` returns an envelope (URL-encoding).
- [ ] **Step 6: Run the whole build.** `./mvnw -B clean verify` → BUILD SUCCESS with no Docker and no key. `./mvnw -B verify -P integration` → PASS with the container engine running. `./mvnw -B spotless:check` → PASS.
- [ ] **Step 7: Commit**

```bash
git add CLAUDE.md README.md src/main/java/com/capstone/rag src/test/java/com/capstone/rag/docs/ClaudeMdDocTest.java
git commit -m "docs(claude): add CLAUDE.md hierarchy, README and package markers"
```

## Self-Review notes

- **Spec coverage:** AC1 → Tasks 1 and 9 (full build). AC2 → Task 7. AC3 → Task 9. AC4 → Task 4 (`PgVectorSchemaIT`) plus the script in Task 6. AC5 → Task 5 (`embeddingModelReturnsConfiguredValues`). AC6 → Task 5 (`vectorsReturnSortedMatchesWithFields`, `queryBounds`, `topKBounds`, `storeFailureMapping`). Design sections: config table (Task 2), error advice and request ID (Task 3), schema (Task 4), devtools API (Task 5), `tools.json` (Task 6), 7-part specs (Task 7), architecture (Task 8), root and module CLAUDE.md (Task 9), invariant test (Task 2), RagProperties test (Task 2).
- **Names consistent across tasks:** `RagProperties`, `ApiResponse.of`, `RequestIdFilter.currentRequestId`, `ValidationException(String, List<FieldIssue>)`, `ExternalServiceException(String, Throwable)`, `DevToolsService.search(String, Integer)`, `EmbeddingModelInfo`, `VectorMatch`.
- **Plan-level choices the design leaves open:** the 400 for the query and `topK` limits is raised in `DevToolsService` code, because the limits come from `rag.devtools.*` and cannot sit in an annotation; Bean Validation still maps request-body and type errors in the advice. Spring AI wiring in `config/` is property-only (`application.yml`); no `@Configuration` class is added unless a Spring AI 2.x property cannot express a value.
