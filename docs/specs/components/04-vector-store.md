# 04 VectorStoreService

Built in **TKT-3**. Part of the RAG foundation defined in TKT-1 (`docs/architecture.md`).

## 1. Purpose and responsibilities

Writes chunks and their vectors to PGVector and reads or deletes them by document. It owns the `document_chunks` table contents: the table itself is created by the Flyway migration `V1__create_document_chunks.sql`.

## 2. Interface

Package `com.capstone.rag.ingestion`.

```java
int replaceDocument(String documentId, List<Document> chunks)   // delete then insert, one transaction
void deleteDocument(String documentId)
long countChunks(String documentId)
```

`replaceDocument` returns the number of chunks inserted.

## 3. Behaviour and rules

- Built on the Spring AI `PgVectorStore` (table `document_chunks`, schema init off, cosine distance, HNSW index).
- Re-ingesting a document deletes all its chunks and inserts the new ones in a single transaction. If the insert fails the transaction rolls back and the old chunks stay.
- Rules cited: RAG-04 (chunks without `tenantId`, `sensitivityLabel`, `allowedRoles` are not stored) and RAG-13 (quarantined chunks are kept out of the retrievable store until a person has reviewed them).
- **Open (decided in TKT-3):** DATA-03, the retention period for stored document content. Starting point: none.
- Never log chunk content.

## 4. Configuration

`spring.ai.vectorstore.pgvector.*` (`initialize-schema: false`, `table-name: document_chunks`, `dimensions`, `distance-type: COSINE_DISTANCE`, `index-type: HNSW`) and `spring.datasource.*` with `${POSTGRES_PASSWORD}`.

## 5. Dependencies

Spring AI `VectorStore` / `PgVectorStore`, `EmbeddingService`, Spring transaction management, PostgreSQL with pgvector.

## 6. Errors and edge cases

- Duplicate ingest of the same document: no duplicate chunks (replace, not append).
- Insert fails midway: roll back, old chunks remain, `InternalException` or the underlying data-access exception is surfaced as 500.
- Unknown document ID on delete: deletes nothing, returns normally.
- Vector of the wrong dimension: rejected by the column type; surfaced as an error, never silently truncated.

## 7. Acceptance tests

Test class to write: `VectorStoreServiceIT` (Testcontainers, `ankane/pgvector`, run with `-P integration`).

- **Given** a chunked document, **When** ingestion runs, **Then** the chunk count in PGVector equals the chunks produced.
- **Given** the same document is ingested twice, **When** the second run finishes, **Then** there are no duplicate chunks.
- **Given** the insert fails, **When** the transaction rolls back, **Then** the old chunks are still present.
