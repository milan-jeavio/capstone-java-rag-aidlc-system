# 06 RetrievalService

Built in **TKT-4**. Part of the RAG foundation defined in TKT-1 (`docs/architecture.md`).

## 1. Purpose and responsibilities

Finds the stored chunks most relevant to a question by cosine similarity and returns them with their source details. It owns search and post-retrieval checks, not prompt building.

## 2. Interface

Package `com.capstone.rag.retrieval`.

```java
List<RetrievedChunk> retrieve(String query)

record RetrievedChunk(String chunkId, String documentId, String documentName, Integer page,
                      int chunkIndex, String content, double similarity) {}
```

## 3. Behaviour and rules

- Cosine similarity search with `rag.retrieval.top-k` (5) and `rag.retrieval.similarity-threshold` (0.75), never hardcoded. At most `top-k` chunks come back, each at or above the threshold. Nothing above the threshold gives an empty list, not an error.
- Rules cited:
  - RAG-14 tenant, sensitivity and role filters are hard constraints inside the search call, never a post-filter.
  - RAG-15 re-check each chunk after retrieval and drop any that is above the requester's clearance or quarantined since ingestion.
  - RAG-20 scan the user query for injection patterns before it reaches the vector store.
  - RAG-23 emit a structured retrieval audit log per query (query hash, chunks retrieved, filters, chunks injected). The log never holds the query text.
- **Open (decided in TKT-4):** RAG-21 (rate limit per user and tenant, starting point none) and RAG-22 (maximum query length at the API boundary, starting point none).
- The TKT-1 debug endpoint `GET /internal/dev/vectors` defers RAG-14, RAG-20 and RAG-23 (decision D13): it is local-profile only, feeds no LLM and reads a single-tenant store. This service does not inherit that deferral.

## 4. Configuration

`rag.retrieval.top-k`, `rag.retrieval.similarity-threshold`, and the `spring.ai.vectorstore.pgvector.*` settings.

## 5. Dependencies

`QueryEmbeddingService`, Spring AI `VectorStore`, `RagProperties`.

## 6. Errors and edge cases

- Empty store: empty list.
- All chunks below the threshold: empty list, no error.
- Over-long query: rejected at the boundary (limit set under RAG-22).
- Store failure: `ExternalServiceException` or the data-access exception, never a partial result.

## 7. Acceptance tests

Test class to write: `RetrievalServiceTest` and `RetrievalServiceIT`.

- **Given** an ingested corpus and k=5, **When** a query runs, **Then** at most 5 chunks are returned, each with similarity of 0.75 or higher.
- **Given** no chunk reaches the threshold, **When** a query runs, **Then** an empty result is returned without an error.
- **Given** a changed k or threshold in config, **When** the service restarts, **Then** the new values apply.
