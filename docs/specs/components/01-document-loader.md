# 01 DocumentLoaderService

Built in **TKT-2**. Part of the RAG foundation defined in TKT-1 (`docs/architecture.md`).

## 1. Purpose and responsibilities

Turns an uploaded file into plain-text Spring AI `Document`s, one per page or section, so that chunking can run on them. It owns parsing only: no splitting, no embedding, no storage.

## 2. Interface

Package `com.capstone.rag.ingestion`.

```java
List<Document> load(Resource file, String documentId)
LoadedDocument loadWithReport(Resource file, String documentId)
```

`loadWithReport` returns the pages with the file's SHA-256 `contentHash` and a `ScreeningReport` (hidden-text types, injection match counts by category, redaction counts, pattern library version). `load` returns the same pages without the report.

Throws `DocumentSkippedException` (a `ValidationException`, 400) for a file that cannot be ingested, with a reason code: `UNSUPPORTED_TYPE`, `TOO_LARGE`, `TEXT_LIMIT_EXCEEDED`, `PARSE_FAILED`, `EMPTY`. Throws `DocumentQuarantinedException` (422, code `DOCUMENT_QUARANTINED`, generic message) for a file held for review, with reason codes `INJECTION_TEXT`, `INJECTION_METADATA` or `HIDDEN_TEXT`. Each returned `Document` carries metadata `documentId`, `documentName`, `contentHash` and `page` (1-based, PDF and PPTX only).

## 3. Behaviour and rules

- Parsing uses the Spring AI `TikaDocumentReader` for PDF, DOCX, PPTX and HTML, with an own SAX `PageSplittingContentHandler` that gives one `Document` per PDF page or PPTX slide, captures `<meta>` and title values, and stops at the extracted-text cap (D2, D3).
- The file type is the extension confirmed by the content (magic bytes); a mismatch is `UNSUPPORTED_TYPE` (D7).
- The order per file is: read within the size limit, detect the type, hash, parse, detect hidden text, clean, scan text, metadata and hidden content, then redact PII and secrets with typed markers such as `[REDACTED:EMAIL]` (D10, D12, D13). Any injection match in the text or metadata, or any hidden text, quarantines the whole document.
- `IngestionBatchService.ingest(IngestionBatch)` runs a batch file by file. It checks the connector allowlist, the file count and the document IDs for the whole batch, and then gives every file an outcome `CHUNKED`, `SKIPPED` or `QUARANTINED` with reason codes. A failed file never stops the batch; an unexpected error is `SKIPPED` with `INTERNAL_ERROR`. It also checks the origin and the optional checksum (`SOURCE_MISMATCH`, `CHECKSUM_MISMATCH`) before parsing.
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

- `rag.ingestion.max-file-size` (20MB), `rag.ingestion.max-extracted-characters` (10000000), `rag.ingestion.max-batch-files` (100).
- `rag.ingestion.connectors.<id>.origin`: the connector allowlist; `local-files` has origin `filesystem`.
- `rag.ingestion.default-tags.tenant-id`, `.sensitivity-label` and `.allowed-roles`: the RAG-04 tags used when a batch gives none.
- `rag.security.*` is read by the chunk screening (see spec 02).

## 5. Dependencies

Spring AI `TikaDocumentReader` (Apache Tika), `ValidationException` from `com.capstone.rag.error`. It does not call any model.

## 6. Errors and edge cases

- Corrupt file: `DocumentSkippedException` (`PARSE_FAILED`); the batch continues.
- Empty file or a file with no extractable text: `DocumentSkippedException` (`EMPTY`).
- Unsupported type: `DocumentSkippedException` (`UNSUPPORTED_TYPE`).
- Password-protected file: `ValidationException`; the password is never requested.
- A file whose text matches an injection pattern, or that holds hidden text, is quarantined (RAG-06, RAG-13) with `DocumentQuarantinedException` (422 `DOCUMENT_QUARANTINED`), not returned. HTML with any comment or hidden element, and DOCX with hidden or white runs, are quarantined until a person reviews them.
- Accepted deviation from RAG-08: PDF white-on-white and size-0 text is not detected as hidden text; it is still extracted and injection-scanned.

## 7. Acceptance tests

Test class to write: `DocumentLoaderServiceTest`.

- **Given** a batch containing a corrupt file, **When** it is ingested, **Then** the corrupt file is logged (name only) and skipped and the remaining files are processed.
- **Given** a PDF, DOCX, PPTX and HTML file, **When** each is loaded, **Then** a non-empty list of `Document`s with `documentId` and `documentName` metadata is returned.
- **Given** a load, **When** the logs are inspected, **Then** no document text appears.
