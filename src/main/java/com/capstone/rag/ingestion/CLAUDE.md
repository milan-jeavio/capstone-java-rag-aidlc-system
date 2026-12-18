# ingestion package

Holds: DocumentLoaderService, ChunkingService, EmbeddingService, VectorStoreService (specified in TKT-1, built in TKT-2 and TKT-3; no service classes yet).
Specs: `docs/specs/components/01-document-loader.md` to `04-vector-store.md`

## Rules that bind this package

- Never call the Gemini API directly - always go through Spring AI abstraction.
- Never log document text, chunk text or queries.
- Settings come from `RagProperties` (`rag.*`); never hardcode a model name, size, threshold or limit.
- Controllers stay thin; services use no web types.

## Tests

Mirror this package under `src/test/java/com/capstone/rag/ingestion`. Storage tests are `*IT` and run with `-P integration`.
