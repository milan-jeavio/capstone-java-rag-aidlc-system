# 05 QueryEmbeddingService

Built in **TKT-4**. Part of the RAG foundation defined in TKT-1 (`docs/architecture.md`).

## 1. Purpose and responsibilities

Embeds an incoming user question with the same model and dimensions as the stored chunks, so that similarity search compares like with like.

## 2. Interface

Package `com.capstone.rag.retrieval`.

```java
float[] embedQuery(String query)
```

## 3. Behaviour and rules

- Uses the Spring AI `EmbeddingModel` with `rag.embedding.model` and `rag.embedding.dimensions`: identical to the ingestion side.
- At startup it compares `rag.embedding.dimensions` with the dimension of the `embedding` column and fails with a clear message on a mismatch, so a changed model against an existing index is detected and reported.
- Never call the Gemini API directly - always go through Spring AI abstraction.
- Never log the query text.

## 4. Configuration

`rag.embedding.model`, `rag.embedding.dimensions`, `${GEMINI_API_KEY}`.

## 5. Dependencies

Spring AI `EmbeddingModel`, `RagProperties`, the `document_chunks` table metadata (for the startup check).

## 6. Errors and edge cases

- Provider failure: `ExternalServiceException` (502).
- Blank query: `ValidationException` (400) before any model call.
- Dimension mismatch between config and the column: application fails to start with a message naming both values.

## 7. Acceptance tests

Test class to write: `QueryEmbeddingServiceTest`.

- **Given** a query, **When** it is embedded, **Then** the model and dimensions match the chunk embeddings.
- **Given** the embedding model config changed against an existing index, **When** the app starts, **Then** the model or dimension mismatch is detected and reported.
