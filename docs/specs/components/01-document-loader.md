# 01 DocumentLoaderService

Built in **TKT-2**. Part of the RAG foundation defined in TKT-1 (`docs/architecture.md`).

## 1. Purpose and responsibilities

Turns an uploaded file into plain-text Spring AI `Document`s, one per page or section, so that chunking can run on them. It owns parsing only: no splitting, no embedding, no storage.

## 2. Interface

Package `com.capstone.rag.ingestion`.

```java
List<Document> load(Resource file, String documentId)
```

Throws `ValidationException` for an unsupported, empty, password-protected or corrupt file. Each returned `Document` carries metadata `documentId`, `documentName` and `page` (when the format has pages).

## 3. Behaviour and rules

- Parsing uses the Spring AI `TikaDocumentReader` for PDF, DOCX, PPTX and HTML.
- A batch caller (TKT-2's ingestion runner) catches the `ValidationException` per file, logs the file name only, and carries on with the remaining files.
- Security rules this ticket must meet (see `.claude/conventions/design/security/rag-vector-security-conventions.md`):
  - RAG-01 ingest only through an allowlisted connector.
  - RAG-02 check the document's source identity and checksum.
  - RAG-03 extract text with a safe parser and reject a document that fails extraction.
  - RAG-05 write an ingestion audit record per document (connector, hash, scan results, decision).
  - RAG-06 scan the full document text for injection patterns before chunking.
  - RAG-07 scan metadata fields (title, author, description, keywords, comments).
  - RAG-08 detect and scan hidden text (zero-width characters, white-on-white text, HTML comments).
- Never log document content. Logs may carry the file name, the document ID, sizes and counts.

## 4. Configuration

No keys of its own. Allowed connectors and maximum file size are decided with the ingestion runner in TKT-2 and live under `rag.ingestion.*`.

## 5. Dependencies

Spring AI `TikaDocumentReader` (Apache Tika), `ValidationException` from `com.capstone.rag.error`. It does not call any model.

## 6. Errors and edge cases

- Corrupt file: `ValidationException`; the batch continues.
- Empty file or a file with no extractable text: `ValidationException`.
- Unsupported type: `ValidationException`.
- Password-protected file: `ValidationException`; the password is never requested.
- A file whose text matches an injection pattern is flagged and quarantined (RAG-06, RAG-13), not returned.

## 7. Acceptance tests

Test class to write: `DocumentLoaderServiceTest`.

- **Given** a batch containing a corrupt file, **When** it is ingested, **Then** the corrupt file is logged (name only) and skipped and the remaining files are processed.
- **Given** a PDF, DOCX, PPTX and HTML file, **When** each is loaded, **Then** a non-empty list of `Document`s with `documentId` and `documentName` metadata is returned.
- **Given** a load, **When** the logs are inspected, **Then** no document text appears.
