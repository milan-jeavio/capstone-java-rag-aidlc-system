# 07 ContextBuilderService

Built in **TKT-5**. Part of the RAG foundation defined in TKT-1 (`docs/architecture.md`).

## 1. Purpose and responsibilities

Assembles the retrieved chunks and the user's question into a grounded prompt: numbered context, isolation delimiters and the fallback when there is nothing to ground on. It never calls a model.

## 2. Interface

Package `com.capstone.rag.generation`.

```java
GroundedPrompt build(String question, List<RetrievedChunk> chunks)

record GroundedPrompt(String systemText, String userText,
                      List<RetrievedChunk> numberedSources, boolean isFallback) {}
```

The fallback text is "I don't have enough information to answer this."

## 3. Behaviour and rules

- Chunks are numbered `[1]` to `[n]` and sit in an isolated data block, never concatenated into the instruction text (PI-12, PI-13).
- An empty chunk list yields `isFallback = true` with the fallback text.
- Rules cited:
  - RAG-16 rescan the final top-N chunks for injection patterns just before they enter the context.
  - RAG-17 only chunks that map to an existing, logged, non-quarantined source record enter the context.
- **Open (decided in TKT-5):**
  - PI-02 the trust tier given to retrieved content and the screening threshold for it.
  - PI-17 the maximum input length and token budget per turn.
- Never log chunk text or the question.

## 4. Configuration

Maximum context size and token budget under `rag.generation.*` once PI-17 is decided in TKT-5.

## 5. Dependencies

`RetrievedChunk` from `retrieval`, `RagProperties`.

## 6. Errors and edge cases

- No chunks: fallback prompt.
- A chunk containing delimiter text (`"""`, `---`, the app's own isolation tags): the delimiter is escaped, not stripped.
- A chunk that fails the RAG-16 rescan: dropped and logged by hash.
- Context over budget: lowest-similarity chunks are dropped first.

## 7. Acceptance tests

Test class to write: `ContextBuilderServiceTest`.

- **Given** a question the documents do not cover (no chunks), **When** the prompt is built, **Then** `isFallback` is true with the "I don't have enough information" text.
- **Given** three chunks, **When** the prompt is built, **Then** they appear as `[1]`, `[2]`, `[3]` inside the data block and `numberedSources` has the same order.
- **Given** a chunk that contains instruction-like text, **When** the prompt is built, **Then** it stays inside the data block.
