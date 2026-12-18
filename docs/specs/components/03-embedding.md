# 03 EmbeddingService

Built in **TKT-3**. Part of the RAG foundation defined in TKT-1 (`docs/architecture.md`).

## 1. Purpose and responsibilities

Turns text into vectors using the configured Gemini embedding model, through Spring AI only. It owns embedding only: it does not store or search.

## 2. Interface

Package `com.capstone.rag.ingestion`.

```java
List<float[]> embed(List<String> texts)      // batched via Spring AI
EmbeddingModelInfo modelInfo()
```

`EmbeddingModelInfo(String provider, String model, int dimensions)` is the record already built in TKT-1 (`com.capstone.rag.devtools`).

## 3. Behaviour and rules

- **Invariant:** Never call the Gemini API directly - always go through Spring AI abstraction. No class outside `config/` imports `com.google.genai` or a Spring AI Google GenAI client class (checked by `GeminiIsolationTest`).
- Calls go through the Spring AI `EmbeddingModel`, batched. The model name and vector size come from `rag.embedding.*`, never hardcoded.
- Any new dependency passes the OSS checks (OSS-01..05, allowed licences in OSS-16) before it is added.
- Never log chunk text or the API key.

## 4. Configuration

`rag.embedding.model` (`gemini-embedding-001`), `rag.embedding.dimensions` (768), and the environment variable `${GEMINI_API_KEY}` read by the Spring AI Google GenAI starter.

## 5. Dependencies

Spring AI `EmbeddingModel` (Google GenAI embedding starter), `RagProperties`.

## 6. Errors and edge cases

- Provider failure or timeout: `ExternalServiceException` (502), cause kept for the log only.
- Returned vector size different from `rag.embedding.dimensions`: fail with a clear message instead of storing it.
- Empty list of texts: returns an empty list without calling the provider.

## 7. Acceptance tests

Test class to write: `EmbeddingServiceTest` (a stub `EmbeddingModel`, no network).

- **Given** a list of texts, **When** they are embedded, **Then** one vector of the configured dimension is returned per text.
- **Given** the provider fails, **When** embedding runs, **Then** an `ExternalServiceException` is raised and no vector is returned.
- **Given** the code, **When** it is reviewed, **Then** there is no direct Gemini call.
