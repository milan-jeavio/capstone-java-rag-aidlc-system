# generation package

Holds: ContextBuilderService, GenerationService and POST /api/query (specified in TKT-1, built in TKT-5; no service classes yet).
Specs: `docs/specs/components/07-context-builder.md`, `08-generation.md`

## Rules that bind this package

- Never call the Gemini API directly - always go through Spring AI abstraction.
- Never log document text, chunk text or queries.
- Settings come from `RagProperties` (`rag.*`); never hardcode a model name, size, threshold or limit.
- Controllers stay thin; services use no web types.

## Tests

Mirror this package under `src/test/java/com/capstone/rag/generation`. Use a stub `ChatClient`; tests never call Gemini.
