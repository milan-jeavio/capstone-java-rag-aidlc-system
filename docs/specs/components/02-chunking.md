# 02 ChunkingService

Built in **TKT-2**. Part of the RAG foundation defined in TKT-1 (`docs/architecture.md`).

## 1. Purpose and responsibilities

Splits loaded documents into overlapping, token-sized chunks and tags each with the metadata that later stages need. It owns splitting only.

## 2. Interface

Package `com.capstone.rag.ingestion`.

```java
List<Document> chunk(List<Document> documents)
```

Each returned chunk is a Spring AI `Document` carrying metadata `documentId`, `chunkIndex`, `startOffset` and `endOffset`, plus the RAG-04 tags `tenantId`, `sensitivityLabel` and `allowedRoles`.

## 3. Behaviour and rules

- Token-based splitting with `rag.chunking.chunk-size` and `rag.chunking.overlap`. Defaults are 512 and 50 tokens. The values are read from configuration and never hardcoded, so a restart with changed values applies them with no code change.
- Windows are word-aligned and counted with Spring AI `JTokkitTokenCountEstimator`; the overlap is at most `overlap` tokens (slightly less when a word straddles the cut). A single word longer than a window is hard-split without cutting a surrogate pair. Chunks never span pages (D6, D8, D9).
- `chunkIndex` is zero-based and contiguous over the whole input, so a blank page leaves no gap. `startOffset` and `endOffset` are exact character offsets into that page's text (end exclusive), so `substring(startOffset, endOffset)` equals the chunk text.
- Rules cited: RAG-04 (tag every chunk at ingestion; reject or quarantine a chunk missing a tag) and RAG-06 (scan each chunk after chunking with the shared injection pattern library).
- **Decided in TKT-2:**
  - RAG-10: the span across each chunk boundary is the last 50 plus the first 50 tokens (`rag.security.boundary-scan-tokens: 50`). A strong injection match in it gives `INJECTION_BOUNDARY`.
  - RAG-11: a chunk is flagged when injection-phrase tokens exceed 5% of its tokens (`rag.security.injection-density-threshold: 0.05`), giving `INJECTION_DENSITY`.
- Any flagged chunk (`MISSING_ACCESS_TAG`, `INJECTION_CHUNK`, `INJECTION_DENSITY`, `INJECTION_BOUNDARY`) quarantines the whole document with `DocumentQuarantinedException`.

## 4. Configuration

`rag.chunking.chunk-size` (512) and `rag.chunking.overlap` (50), bound by `RagProperties.Chunking`. Startup fails if overlap is not smaller than chunk size. `rag.security.boundary-scan-tokens` (50) and `rag.security.injection-density-threshold` (0.05) are bound by `RagProperties.Security`.

## 5. Dependencies

Spring AI `JTokkitTokenCountEstimator` (a `TokenCountEstimator` bean; no `TokenTextSplitter`), the shared `security` package (`InjectionScanner`), `RagProperties`. No model calls.

## 6. Errors and edge cases

- Empty document: returns an empty list.
- Document shorter than one chunk: returns exactly one chunk.
- Overlap greater than or equal to chunk size: rejected at startup.
- Chunk missing a RAG-04 tag: quarantined, never passed on.

## 7. Acceptance tests

Test class to write: `ChunkingServiceTest`.

- **Given** a 10-page PDF, **When** it is chunked with defaults, **Then** each chunk is at most 512 tokens with 50 tokens of overlap and carries document ID, index and offsets.
- **Given** changed chunk settings in `application.yml`, **When** the service restarts, **Then** the new values apply with no code change.
- **Given** an empty document, **When** it is chunked, **Then** the result is empty.
