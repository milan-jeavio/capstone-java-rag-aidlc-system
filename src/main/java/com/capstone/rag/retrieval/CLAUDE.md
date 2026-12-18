# retrieval package

Holds: QueryEmbeddingService, RetrievalService (specified in TKT-1, built in TKT-4; no service classes yet).
Specs: `docs/specs/components/05-query-embedding.md`, `06-retrieval.md`

## Rules that bind this package

- Never call the Gemini API directly - always go through Spring AI abstraction.
- Never log document text, chunk text or queries.
- Settings come from `RagProperties` (`rag.*`); never hardcode a model name, size, threshold or limit.
- Controllers stay thin; services use no web types.

## Tests

Mirror this package under `src/test/java/com/capstone/rag/retrieval`. Search tests against a real store are `*IT`.
