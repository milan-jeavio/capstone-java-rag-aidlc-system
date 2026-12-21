# RAG architecture

This project is a retrieval-augmented question-answering service. Documents are loaded, split into overlapping chunks, embedded and stored in PGVector. A question is embedded, matched against the stored chunks, and answered by Gemini from the matched chunks only, with citations.

Every model call goes through Spring AI (`EmbeddingModel`, `ChatClient`, `VectorStore`). **Never call the Gemini API directly - always go through Spring AI abstraction.** Defaults: embeddings use `gemini-embedding-001` at 768 dimensions; chat uses `gemini-2.5-flash` at temperature 0.1; chunks are 512 tokens with a 50-token overlap. All of them are configured in `application.yml`.

The 8 components are specified in `docs/specs/components/`. They are built spec-first in TKT-2 to TKT-5. TKT-1 delivers the foundation and the specs.

## Component map

```mermaid
flowchart LR
  subgraph Ingestion
    DL[DocumentLoaderService] --> CH[ChunkingService]
    CH --> EM[EmbeddingService]
    EM --> VS[VectorStoreService]
  end
  subgraph Query
    QE[QueryEmbeddingService] --> RT[RetrievalService]
    RT --> CB[ContextBuilderService]
    CB --> GN[GenerationService]
  end
  VS --> DB[(PGVector: document_chunks)]
  RT --> DB
  EM -. Spring AI .-> GEM[Gemini]
  QE -. Spring AI .-> GEM
  GN -. Spring AI ChatClient .-> GEM
```

## Ingestion flow (TKT-2, TKT-3)

```mermaid
sequenceDiagram
  participant Admin
  participant BS as IngestionBatchService
  participant DL as DocumentLoaderService
  participant SC as Screening (hidden text, scan, redact)
  participant CH as ChunkingService
  participant VS as VectorStoreService
  participant EM as EmbeddingService
  participant DB as PGVector
  Admin->>BS: batch (connector, files)
  BS->>DL: each file (origin and checksum checked)
  DL->>SC: pages
  SC-->>DL: cleaned, redacted pages or quarantine
  DL->>CH: Documents (text + metadata + access tags)
  CH->>CH: chunk scans (tags, injection, density, boundaries)
  CH->>VS: chunks (512 tokens, 50 overlap)
  VS->>EM: embed(texts)
  EM-->>VS: vectors (768)
  VS->>DB: delete old chunks, insert new (one transaction)
```

A file is parsed with Tika, screened (hidden text, injection scan, PII and secret redaction), split into overlapping chunks that are screened again, embedded and stored. `IngestionBatchService` runs the batch file by file and writes one audit record per file; a file that is corrupt, unsupported or quarantined is skipped or held and the rest carry on. Re-ingesting a document replaces its chunks in one transaction, so a failure keeps the old chunks. A corrupt file in a batch is logged by name and skipped.

## Query flow (TKT-4, TKT-5)

```mermaid
sequenceDiagram
  participant User
  participant RT as RetrievalService
  participant QE as QueryEmbeddingService
  participant DB as PGVector
  participant CB as ContextBuilderService
  participant GN as GenerationService
  User->>RT: question
  RT->>QE: embedQuery(question)
  QE-->>RT: vector
  RT->>DB: cosine search (k=5, threshold 0.75)
  DB-->>RT: chunks
  RT->>CB: chunks
  CB->>GN: grounded prompt (numbered context, or fallback)
  GN-->>User: answer, citations, latencyMs
```

The question is embedded with the same model as the chunks, the closest chunks above the threshold are retrieved, and a numbered, isolated context is built. With no chunks the answer is the fallback "I don't have enough information to answer this." Generation parses `[Sources: 1, 3]` into citations.

## Devtools flow (this ticket)

Three local tools help debug the store. `check_pgvector` runs `docker exec psql` with `scripts/tools/sql/table-stats.sql`. `get_embedding_model_info` and `query_vectors` call the `@Profile("local")` endpoints `GET /internal/dev/embedding-model` and `GET /internal/dev/vectors` on `127.0.0.1`. They are registered in `.claude/tools.json`.

## Components, packages and specs

| Component | Package | Spec |
|---|---|---|
| DocumentLoaderService | `ingestion` | `docs/specs/components/01-document-loader.md` |
| ChunkingService | `ingestion` | `docs/specs/components/02-chunking.md` |
| EmbeddingService | `ingestion` | `docs/specs/components/03-embedding.md` |
| VectorStoreService | `ingestion` | `docs/specs/components/04-vector-store.md` |
| QueryEmbeddingService | `retrieval` | `docs/specs/components/05-query-embedding.md` |
| RetrievalService | `retrieval` | `docs/specs/components/06-retrieval.md` |
| ContextBuilderService | `generation` | `docs/specs/components/07-context-builder.md` |
| GenerationService | `generation` | `docs/specs/components/08-generation.md` |
