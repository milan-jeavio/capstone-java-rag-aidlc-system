# devtools package

Holds: DevToolsController, DevToolsService, EmbeddingModelInfo, VectorMatch: local-only debugging endpoints under `/internal/dev`, active only with the `local` profile and bound to 127.0.0.1.
Specs: design `docs/specs/TKT-1-project-foundation-design.md` (Local devtools HTTP API)

## Rules that bind this package

- Never call the Gemini API directly - always go through Spring AI abstraction.
- Never log document text, chunk text or queries.
- Settings come from `RagProperties` (`rag.*`); never hardcode a model name, size, threshold or limit.
- Controllers stay thin; services use no web types.

## Tests

`DevToolsControllerTest`, `DevToolsProfileTest` (slice tests) and `DevToolsVectorsIT` (integration).
