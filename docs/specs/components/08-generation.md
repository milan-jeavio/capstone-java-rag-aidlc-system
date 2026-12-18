# 08 GenerationService

Built in **TKT-5**. Part of the RAG foundation defined in TKT-1 (`docs/architecture.md`).

## 1. Purpose and responsibilities

Sends the grounded prompt to Gemini and returns a cited answer. It also owns the `POST /api/query` endpoint's orchestration.

## 2. Interface

Package `com.capstone.rag.generation`.

```java
RAGResponse generate(GroundedPrompt prompt)

record RAGResponse(String answer, List<Citation> sources, long latencyMs) {}
record Citation(int index, String chunkId, String documentName, Integer page) {}
```

`POST /api/query` accepts `{ "question": "..." }` and is built in TKT-5, not in TKT-1.

## 3. Behaviour and rules

- **Invariant:** Never call the Gemini API directly - always go through Spring AI abstraction. The call goes through the Spring AI `ChatClient` only.
- Model and temperature come from `rag.generation.model` (`gemini-2.5-flash`) and `rag.generation.temperature` (0.1).
- A fallback prompt is answered without a model call.
- Citations such as `[Sources: 1, 3]` are parsed and mapped to document name and page through `numberedSources`. `latencyMs` is measured around the call.
- Model output is untrusted (prompt-injection output handling): it is validated and scanned before it is returned.
- **Open (decided in TKT-5):** PI-17, the input length limit and token budget per turn.
- Never log the question, the prompt, chunk content or the answer text.

## 4. Configuration

`rag.generation.model`, `rag.generation.temperature`, `${GEMINI_API_KEY}`.

## 5. Dependencies

`ContextBuilderService`, Spring AI `ChatClient`, `RagProperties`.

## 6. Errors and edge cases

- Citation index out of range: ignored, never mapped to a wrong source.
- Model refusal or empty answer: the fallback answer.
- Provider failure: `ExternalServiceException` (502).
- Blank or missing question on `POST /api/query`: 400 `VALIDATION_ERROR`.

## 7. Acceptance tests

Test class to write: `GenerationServiceTest` and `QueryControllerTest`.

- **Given** a question the documents answer, **When** it is posted, **Then** the response has a non-empty answer, citations resolving to real chunks, and `latencyMs`.
- **Given** a question the documents do not cover, **When** it is posted, **Then** the answer is the "I don't have enough information" fallback.
- **Given** a missing or blank question, **When** it is posted, **Then** a 400 is returned.
- **Given** the code, **When** it is reviewed, **Then** there is no direct Gemini call.
