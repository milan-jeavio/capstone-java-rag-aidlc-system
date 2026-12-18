# ingestion package

Holds: DocumentLoaderService, ChunkingService and IngestionBatchService (built in TKT-2); EmbeddingService and VectorStoreService (specified in TKT-1, built in TKT-3).
Specs: `docs/specs/components/01-document-loader.md` to `04-vector-store.md`

## Rules that bind this package

- Never call the Gemini API directly - always go through Spring AI abstraction.
- Never log document text, chunk text or queries.
- Text is screened in a fixed order: hidden text, clean, scan, redact, chunk. Never reorder it. The scanning and redaction code lives in the shared `security` package.
- Settings come from `RagProperties` (`rag.*`); never hardcode a model name, size, threshold or limit.
- Controllers stay thin; services use no web types.

## Tests

Mirror this package under `src/test/java/com/capstone/rag/ingestion`. Storage tests are `*IT` and run with `-P integration`.
