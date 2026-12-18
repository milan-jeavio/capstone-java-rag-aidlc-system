# TKT-2 Document loading and chunking: design

## Summary for product

**What the customer can do**
- A knowledge-base admin can hand the system a batch of files (PDF, Word, PowerPoint or web pages) to prepare for search.
- Each file is read, checked for safety, cleaned of personal data, and split into small, overlapping pieces ready for the next step (turning them into searchable form, which comes in the next ticket).

**What they'll see**
- For every file in a batch, one result: prepared (with its pieces), skipped (with the reason, for example damaged, too big or not a supported type) or held back for review (with the reason, for example hidden text or instructions aimed at the AI).
- One damaged file never stops the rest of the batch.
- A PDF or slide deck keeps its page or slide numbers, so later answers can point to the right page.

**Rules and limits**
- Supported files: PDF, Word (.docx), PowerPoint (.pptx) and web pages (.html, .htm).
- A file can be at most 20 MB. A batch can hold at most 100 files.
- Each piece is at most about 512 small word-pieces long and repeats the last 50 or so word-pieces of the piece before, so nothing is lost at the joins. Both numbers can be changed in settings without new code.
- Personal data (email addresses, phone numbers, social security numbers, card numbers, bank account numbers) and passwords or keys found in a document are replaced with a label such as "[REDACTED:EMAIL]" before the text is split.
- A file is held back for review if it contains text that tries to give the AI instructions, or text hidden from a human reader. That includes comments or hidden sections in web pages and hidden or white text in Word files. Ordinary web pages will often be held back for this reason.
- Each file is tagged with who may see it (an organisation, a sensitivity level and the roles allowed). If none is given, the settings' defaults are used.
- The content of documents never appears in the system's logs. Only names, IDs, counts and decisions do.

**Not included**
- Making the pieces searchable and storing them (next ticket, TKT-3).
- A place where held-back files wait for a person to review them (TKT-3).
- An upload screen or upload API (TKT-9).
- Reading text inside images (no text-recognition tool is available).
- Detecting white or invisible-size text inside PDFs. Such text is still checked for AI instructions.

**Decisions that affect the product**
- If any piece of a file looks unsafe, the whole file is held back, not just that piece.
- Web pages with comments or hidden sections, and Word files with hidden or white text, are held back for review.
- Personal data is removed from the text before it can be searched, so answers will show the label instead of the original value.
- The largest accepted file is 20 MB.

## Context

TKT-1 (merged at `c165554`) laid down the architecture, the eight component specs and a Spring Boot 4.2 / Spring AI 2.1.1 scaffold with JDK 21. Specs `docs/specs/components/01-document-loader.md` and `02-chunking.md` define the two services this ticket builds. They also assign to TKT-2 the ingestion security rules RAG-01..08, the RAG-04 chunk tags, RAG-06 chunk scanning and the per-ticket decisions RAG-10 and RAG-11. The sensitive-data rule DATA-13 adds PII and secret redaction before chunking.

The repo already contains everything needed: `spring-ai-tika-document-reader` (Tika 4.0.0) and `spring-ai-commons` (with `JTokkitTokenCountEstimator`). `RagProperties.Chunking` already binds `rag.chunking.chunk-size` (512) and `rag.chunking.overlap` (50) and rejects overlap ≥ chunk size. The `error` package has the `AppException` hierarchy mapped by `GlobalExceptionHandler`. The `ingestion` package holds only its `CLAUDE.md` and `package-info.java`.

Two constraints shape the design:

- Spring AI's `TikaDocumentReader` returns one `Document` per file with no Tika metadata. Page numbers and metadata scanning need more.
- The repo's Project Context (root `CLAUDE.md`) says dependency versions are managed by the Spring Boot parent and the Spring AI BOM only. Neither manages `tika-core`, `pdfbox` or `jtokkit`, so this ticket adds no direct dependency and imports none of them.

Spring AI's `TokenTextSplitter` gives neither exact overlap nor character offsets, so chunking uses its own word-aligned windows, counted with Spring AI's `JTokkitTokenCountEstimator` (cl100k encoding). Token counts are therefore an estimate of Gemini's tokenizer, not an exact match.

## Repos

| Order | Repo | What changes |
|---|---|---|
| 1 | capstone-java-rag-aidlc-system | New `security` package (normalizer, injection pattern library and scanner, PII/secret redactor). In `ingestion`: DocumentLoaderService, ChunkingService, IngestionBatchService and the ingestion audit logger. `DocumentQuarantinedException` in `error`, new `rag.ingestion.*` / `rag.security.*` config, tests, and doc updates (specs 01/02, CLAUDE.md files, architecture). It also carries this design and the plan. |

## Decisions made during design

| # | Decision | Chosen | Why / source |
|---|---|---|---|
| D1 | How much of the ingestion security rules TKT-2 builds | Full gate: RAG-01..08, RAG-04 tags, RAG-06 chunk scan, RAG-10, RAG-11, quarantine outcome, DATA-13 redaction | Human's choice. Specs 01/02 (approved in TKT-1) assign them here, and TKT-3 stores whatever this stage hands on. |
| D2 | How the loader reaches Tika | Spring AI `TikaDocumentReader` with our own SAX `PageSplittingContentHandler`. No direct Tika or PDFBox dependency. | Human's choice. Keeps the Project Context's BOM-only rule. |
| D3 | PDF white-on-white and font-size-0 text (part of RAG-08) | Not detected. Accepted deviation. | Consequence of D2 (it would need PDFBox). The text is still extracted and injection-scanned. Zero-width characters and the PDF metadata layer are covered. |
| D4 | RAG-10 boundary span | Last 50 tokens of chunk N + first 50 tokens of chunk N+1, across page boundaries too. Key `rag.security.boundary-scan-tokens: 50`. | Human's choice (org starting point). |
| D5 | RAG-11 density threshold | 5% (matched signal and strong phrase tokens ÷ chunk tokens). Key `rag.security.injection-density-threshold: 0.05`. | Human's choice (org starting point). |
| D6 | One flagged chunk | The whole document is quarantined. No chunk of it goes on. | Human's choice. Avoids partial documents with holes. |
| D7 | Maximum file size | 20 MB (`rag.ingestion.max-file-size`), plus a cap of 10,000,000 extracted characters and 100 files per batch | Human's choice (size). Character and batch caps are my calls against zip-bomb expansion and unbounded collections. |
| D8 | Token counting and splitting | Word-aligned windows counted with Spring AI `JTokkitTokenCountEstimator` (a bean in `config`). Overlap is the longest word-aligned tail of ≤ overlap tokens. | My call, accepted in design part 1. `TokenTextSplitter` gives no offsets and no exact overlap. jtokkit isn't BOM-managed. |
| D9 | Unit of chunking | Per loaded `Document` (PDF page, PPTX slide, whole DOCX/HTML). Offsets index into that Document's text. | My call, accepted in design part 1. Keeps `page` exact for TKT-5 citations. |
| D10 | Hidden text (RAG-08) found | The document is quarantined: HTML comments and hidden styles or attributes, DOCX vanish, size-0 and white runs, hidden PPTX slides, zero-width characters | Org rule RAG-08. The consequence (many web pages quarantined) was accepted explicitly. |
| D11 | Where quarantined items go in TKT-2 | Returned as `QUARANTINED` outcomes with reason codes and no chunks, and audited. The persistent quarantine store and review are TKT-3's (spec 04, RAG-13). | My call, accepted in design part 2. Nothing is stored in TKT-2. |
| D12 | Connector and source checks (RAG-01/02) | Config allowlist `rag.ingestion.connectors.<id>.origin`. The batch names its connector; each file's origin (derived from the `Resource` type) must match. An optional `expectedSha256` per file is verified. | My call, accepted in design part 1. |
| D13 | PII and secret redaction (DATA-13) | Pattern-based: EMAIL, PHONE (international), SSN, CREDIT_CARD (Luhn-validated), IBAN, SECRET (DATA-25 formats + entropy > 4 bits/char over 20+ chars). Typed markers `[REDACTED:<TYPE>]` (DATA-23). | My call, accepted in design part 1. No NER (DATA-16 is conditional and not available). |
| D14 | Audit record (RAG-05) | One structured log record per file on the dedicated logger `rag.security.ingestion-audit`, with no content | My call, accepted in design part 1. Doubles as the DATA-34 restricted security log category. |
| D15 | Test fixtures | Built in test code with the JDK only: hand-written PDF bytes, DOCX/PPTX as zips of minimal OOXML, HTML strings. No committed binaries, no new test dependency. | My call, accepted in design part 2. |

## Architecture

```
 IngestionBatchService.ingest(batch)
   │  RAG-01 connector allowlisted? batch size? IDs unique?
   ▼  for each file (a failure never stops the batch)
 DocumentLoaderService.loadWithReport(file, documentId)
   │  size / type (extension + magic bytes) / origin / checksum (RAG-02)
   │  TikaDocumentReader + PageSplittingContentHandler → pages, <meta> fields   (RAG-03)
   │  HiddenTextDetector (raw bytes + extracted text)                          (RAG-08)
   │  clean: NFC, strip control and zero-width characters                      (RAG-03, PI-05)
   │  InjectionScanner on page text, metadata, hidden content                   (RAG-06, RAG-07)
   │  SensitiveDataRedactor on page text                                        (DATA-13)
   ▼
 apply RAG-04 tags (batch tags or config defaults) to every page
   ▼
 ChunkingService.chunk(pages)
   │  word-aligned token windows (chunk-size / overlap), offsets, chunkIndex
   │  per chunk: tag check (RAG-04), strong match (RAG-06), density > 5% (RAG-11)
   │  per boundary: last 50 + first 50 tokens (RAG-10)
   ▼
 FileOutcome CHUNKED | SKIPPED | QUARANTINED  ──►  IngestionAuditLogger (RAG-05)

 com.capstone.rag.security (shared, reused by TKT-4 RAG-20 and TKT-5 RAG-16)
   TextNormalizer ─► InjectionPatternLibrary ─► InjectionScanner
   SensitiveDataRedactor
```

No model is called anywhere in this flow. The Gemini invariant is untouched.

## Components

All paths are under `src/main/java/com/capstone/rag/` unless stated.

**`security/` (new package, shared)**
- `TextNormalizer`: produces the matching form of a text. It decodes percent-encoding, HTML entities and base64 blobs (decoded content is appended for matching) (PI-04). It then applies Unicode NFC, a small homoglyph fold (common Cyrillic/Greek look-alikes to Latin), lowercases, and collapses whitespace. It removes null, control and zero-width or invisible codepoints (PI-05). It never changes the stored text.
- `InjectionCategory`: an enum, e.g. `INSTRUCTION_OVERRIDE`, `ROLE_HIJACK`, `SYSTEM_MARKER`, `TASK_INJECTION`, `DELIMITER_ATTACK`, `PROMPT_EXTRACTION`.
- `InjectionPatternLibrary`: one versioned signature module (PI-07) with `VERSION = "1"`, organised by category. STRONG patterns cover at least "ignore previous instructions", "you are now", "SYSTEM:", "new task:", "disregard" and their variants, and one match flags. SIGNAL phrases (weaker words and phrases typical of injection) count only toward density.
- `InjectionScanner`: `InjectionScanResult scan(String text)`. It normalizes, matches and counts tokens with the shared `TokenCountEstimator`.
- `InjectionScanResult`, `InjectionMatch`: records (see Interfaces). They never carry matched text.
- `SensitiveEntityType`: an enum `EMAIL`, `PHONE`, `SSN`, `CREDIT_CARD`, `IBAN`, `SECRET`.
- `SensitiveDataRedactor`: `RedactionResult redact(String text)`. Validated patterns (DATA-15: Luhn for cards, IBAN check digits), secret formats (`sk-`, `ghp_`, `AKIA`, `Bearer `, JWTs, PEM headers, credentialed connection strings) and entropy (DATA-25). Each match is replaced by `[REDACTED:<TYPE>]`.

**`ingestion/`**
- `DocumentFormat`: an enum `PDF`, `DOCX`, `PPTX`, `HTML`, with extension and magic-byte rules (`%PDF-`; a zip whose `[Content_Types].xml` declares wordprocessingml or presentationml; text for HTML).
- `PageSplittingContentHandler`: an `org.xml.sax` handler passed to `TikaDocumentReader`. It starts a new page at each `<div class="page">` (PDF) or `<div class="slide-content">` (PPTX), with slide notes kept with their slide. It skips `<head>`, `<script>` and `<style>` text, captures `<title>` and `<meta name content>` fields, and throws when the 10,000,000-character cap is passed.
- `HiddenTextDetector`: `List<HiddenTextFinding> detect(byte[] bytes, DocumentFormat format, String extractedText)`, using JDK zip and regex only. It finds zero-width characters (all formats). In HTML it finds comments, `display:none`, `visibility:hidden`, `font-size:0` and the `hidden` attribute. In DOCX it finds `<w:vanish/>`, `w:sz` 0 and `w:color` `FFFFFF` (when the document sets no background). In PPTX it finds slides with `show="0"` and runs with `sz="0"`. Each finding has a type plus the hidden content's text, which is used only for scanning.
- `ScreeningReport`: a record of hidden-text finding types, injection match counts by category (text and metadata separately), redaction counts by type, and the pattern library version.
- `LoadedDocument`: a record `(List<Document> pages, String contentHash, ScreeningReport report)`.
- `DocumentLoaderService`: `load` and `loadWithReport` (see Interfaces). The order is validate → parse → detect hidden text → clean → scan text, metadata and hidden content → redact. Metadata for each page Document: `documentId`, `documentName` (file name only, no path), `page` (1-based, `null` for DOCX/HTML) and `contentHash` (SHA-256 hex of the file bytes). Metadata fields (title, author and so on) are scanned but never copied into Document metadata (DATA-14).
- `ChunkingService`: `chunk` (see Interfaces). It builds windows from word spans. A window grows while the estimator's count of the exact substring stays ≤ `chunk-size`. The next window starts at the earliest word whose tail to the window end is ≤ `overlap` tokens. A single word longer than `chunk-size` is hard-split by characters. It copies page metadata and adds `chunkIndex`, `startOffset` and `endOffset`. Then it runs the chunk scans: a missing or blank `tenantId`, `sensitivityLabel` or `allowedRoles`, a strong match, density > threshold, and a boundary span hit. Any hit throws `DocumentQuarantinedException` for the whole document.
- `AccessTags`, `IngestionFile`, `IngestionBatch`, `FileOutcome`, `FileStatus`, `IngestionBatchResult`: records and an enum (see Interfaces).
- `IngestionBatchService`: `ingest` (see Interfaces). It handles each file independently and applies the RAG-04 tags to the pages between loading and chunking.
- `IngestionAuditLogger`: writes one record per file at INFO on logger `rag.security.ingestion-audit`, with key-value fields `connectorId`, `documentId`, `documentName`, `contentHash`, `patternLibraryVersion`, `injectionMatchesByCategory`, `hiddenTextTypes`, `redactionsByType`, `decision`, `reasonCodes` and `chunkCount`.

**`error/`**
- `DocumentQuarantinedException extends AppException`: HTTP 422, code `DOCUMENT_QUARANTINED`, a generic message, and the reason codes plus the `ScreeningReport` (when known) for the batch service. No content.

**`config/`**
- `RagProperties` gains `Ingestion` (`maxFileSize` as `DataSize` ≥ 1 byte, `maxExtractedCharacters` ≥ 1, `maxBatchFiles` ≥ 1, `connectors` map of id → `origin` (not empty), `defaultTags` with non-blank tenant and label and a non-empty roles list) and `Security` (`boundaryScanTokens` ≥ 1, `injectionDensityThreshold` in (0, 1]).
- A `TokenCountEstimator` bean (`JTokkitTokenCountEstimator`).

**Resources and docs**
- `src/main/resources/application.yml` gains:
  ```yaml
  rag:
    ingestion:
      max-file-size: 20MB
      max-extracted-characters: 10000000
      max-batch-files: 100
      connectors:
        local-files:
          origin: filesystem
      default-tags:
        tenant-id: default
        sensitivity-label: internal
        allowed-roles: [kb-reader]
    security:
      boundary-scan-tokens: 50
      injection-density-threshold: 0.05
  ```
- `docs/specs/components/01-document-loader.md`: Interface adds `loadWithReport`. Behaviour records D2, D3, D7, D10, D12, D13 and the batch service. The 7 headings are kept.
- `docs/specs/components/02-chunking.md`: the Open items are replaced with D4 and D5, and D6, D8 and D9 are recorded.
- Root `CLAUDE.md`: module map adds `security`, and the new config keys are listed. `ingestion/CLAUDE.md`: the services now exist. `docs/architecture.md`: the ingestion flow shows the screening steps and the batch service.

## Interfaces

One repo, so there are no cross-repo interfaces. These are the contracts later tickets call: TKT-3 (VectorStoreService takes the chunks), TKT-9 (the upload endpoint calls the batch service), and TKT-4/5 (reuse the scanner for RAG-20/RAG-16). Signatures from TKT-1 are unchanged; everything else is an addition.

```java
// com.capstone.rag.security
public final class InjectionPatternLibrary { public static final String VERSION = "1"; ... }
public record InjectionMatch(String patternId, InjectionCategory category, boolean isStrong, int tokenCount) {}
public record InjectionScanResult(List<InjectionMatch> matches, int matchedTokenCount, int totalTokenCount) {
  boolean hasStrongMatch();
  double density();            // matchedTokenCount / totalTokenCount, 0 when totalTokenCount is 0
}
InjectionScanResult InjectionScanner.scan(String text)
public record RedactionResult(String text, Map<SensitiveEntityType, Integer> countsByType) {}
RedactionResult SensitiveDataRedactor.redact(String text)

// com.capstone.rag.ingestion
List<Document> DocumentLoaderService.load(Resource file, String documentId)          // TKT-1 signature
LoadedDocument DocumentLoaderService.loadWithReport(Resource file, String documentId)
  // both throw ValidationException (skip) or DocumentQuarantinedException (quarantine)
List<Document> ChunkingService.chunk(List<Document> documents)                        // TKT-1 signature
  // throws DocumentQuarantinedException
IngestionBatchResult IngestionBatchService.ingest(IngestionBatch batch)
  // throws ValidationException for the whole batch only: unknown connector, > max-batch-files, blank or duplicate documentId

public record AccessTags(String tenantId, String sensitivityLabel, List<String> allowedRoles) {}
public record IngestionFile(Resource file, String documentId, String expectedSha256) {}   // expectedSha256 nullable
public record IngestionBatch(String connectorId, AccessTags tags, List<IngestionFile> files) {}  // tags nullable → defaults
public enum FileStatus { CHUNKED, SKIPPED, QUARANTINED }
public record FileOutcome(String documentId, String documentName, FileStatus status,
                          List<Document> chunks, List<String> reasonCodes) {}         // chunks empty unless CHUNKED
public record IngestionBatchResult(List<FileOutcome> outcomes) {}
```

**Chunk `Document` metadata** (keys reserved in TKT-1): `documentId` (String), `documentName` (String), `page` (Integer or absent), `chunkIndex` (int, 0-based, contiguous per document), `startOffset` / `endOffset` (int, character offsets into the source page's text, end exclusive), `tenantId` (String), `sensitivityLabel` (String), `allowedRoles` (List<String>). Also `contentHash` (String, SHA-256), which TKT-3 may use for idempotent re-ingestion.

**File origin** (RAG-02): `FileSystemResource` and `file:` URLs map to `filesystem`. TKT-9 will add an `upload` connector and origin for its multipart resources.

## Data flow

1. `IngestionBatchService.ingest` checks that the connector is in `rag.ingestion.connectors`, that there are at most `max-batch-files` files, and that each `documentId` is non-blank and unique. A failure rejects the batch with `ValidationException`.
2. For each file, in order, inside its own try block:
   1. `loadWithReport`: the file size must be ≤ `max-file-size`, the extension and magic bytes must agree on a supported `DocumentFormat`, the origin must match the connector's, and the SHA-256 must match `expectedSha256` when given.
   2. Parse with `TikaDocumentReader(resource, handler, ExtractedTextFormatter.defaults())`. Pages and meta fields are read from the handler; the reader's own single Document is discarded. No text at all → `EMPTY`.
   3. `HiddenTextDetector` runs on the raw bytes and the extracted text. Any finding is recorded, and its hidden content is scanned too.
   4. Clean every page's text (NFC, strip null, control (except `\n` and `\t`) and zero-width codepoints).
   5. `InjectionScanner` runs on each page, on the meta fields (title, author, creator, description, subject, keywords, comments and the PDF/XMP fields Tika surfaces) and on the hidden content. A strong match or any hidden-text finding → `DocumentQuarantinedException` (`INJECTION_TEXT`, `INJECTION_METADATA`, `HIDDEN_TEXT`).
   6. `SensitiveDataRedactor` runs on each page. The redacted text becomes the page Document's text.
   7. The batch service sets `tenantId`, `sensitivityLabel` and `allowedRoles` on each page from the batch tags, or from `default-tags` when the batch gives none.
   8. `ChunkingService.chunk(pages)` builds the windows and runs the chunk scans. Any hit → `DocumentQuarantinedException` (`MISSING_ACCESS_TAG`, `INJECTION_CHUNK`, `INJECTION_DENSITY`, `INJECTION_BOUNDARY`).
   9. Outcome: `CHUNKED` with the chunks, `SKIPPED` with the reason, or `QUARANTINED` with the reasons. The audit record is written in every case.
3. The result is returned to the caller. TKT-3 will pass `CHUNKED` chunks to `VectorStoreService.replaceDocument` and keep `QUARANTINED` files out of the store until a person reviews them.

**Personal data flow (DATA-02):** uploaded documents may contain PII and secrets. They exist in memory only during loading. The redaction happens before chunking, so chunks, and everything after them, carry typed markers instead. Metadata fields are scanned and then dropped. Logs and audit records carry file names, IDs, hashes, counts and codes only. The file name (`documentName`) stays in chunk metadata as reserved by TKT-1 for citations.

## Error handling

| Situation | Exception | Outcome / reason code | Log |
|---|---|---|---|
| Unknown connector, too many files, blank or duplicate `documentId` | `ValidationException` (whole batch) | none; the call fails | WARN, codes only |
| Unsupported extension, or extension and magic bytes disagree | `ValidationException` | SKIPPED `UNSUPPORTED_TYPE` | WARN, file name and code |
| File over `max-file-size` | `ValidationException` | SKIPPED `TOO_LARGE` | WARN |
| Extracted text over `max-extracted-characters` | `ValidationException` | SKIPPED `TEXT_LIMIT_EXCEEDED` | WARN |
| Corrupt or password-protected file (Tika fails) | `ValidationException`, cause kept for the log only | SKIPPED `PARSE_FAILED` | WARN, file name and code, never the cause's text |
| No extractable text | `ValidationException` | SKIPPED `EMPTY` | WARN |
| Origin doesn't match the connector | `ValidationException` | SKIPPED `SOURCE_MISMATCH` | WARN |
| SHA-256 differs from `expectedSha256` | `ValidationException` | SKIPPED `CHECKSUM_MISMATCH` | WARN |
| Injection, hidden text, density, boundary, missing tag | `DocumentQuarantinedException` | QUARANTINED with the reason codes | audit record (INFO); WARN on the app log, codes only |
| Any other exception while handling one file | n/a (caught at the batch boundary) | SKIPPED `INTERNAL_ERROR` | ERROR with documentId and exception class; no message text that could echo content |

- The batch service is the boundary that catches per-file exceptions. The loader and chunker throw and never catch-and-ignore.
- Nothing logs document text, chunk text, metadata values, matched phrases or redacted values (CLAUDE.md, DATA-33/34). Redaction and detection events appear only as type and count in the audit record.
- `DocumentQuarantinedException` maps through the existing `GlobalExceptionHandler` (422 envelope) when TKT-9 exposes it over HTTP.

## Testing

`./mvnw clean verify` (no Docker, no API key). Fixtures are built by a test helper `src/test/java/com/capstone/rag/ingestion/TestDocuments.java` with the JDK only: hand-written PDF bytes with N pages and optional Info metadata, DOCX and PPTX as zips of minimal OOXML parts with optional core properties and hidden runs or slides, and HTML strings. Fixture text uses a unique sentinel phrase so the log tests can look for it. All personal data and secrets in tests are obviously fake (DATA-37). A provider-prefixed secret sample is assembled from parts at runtime, never written as a literal (DATA-38).

**`security` (`src/test/java/com/capstone/rag/security/`)**
- `TextNormalizerTest`: percent, HTML-entity and base64 decoding; NFC; homoglyph fold; zero-width and control removal (PI-04, PI-05, PI-11).
- `InjectionScannerTest`: every strong pattern and its variants is found, including obfuscated with homoglyphs, zero-width characters, base64 and percent-encoding (PI-11). Clean text has no match. The density maths is checked, including empty text giving 0. A match holds no text.
- `SensitiveDataRedactorTest`: each entity type is replaced by its typed marker. An invalid-Luhn number is not redacted. An entropy secret is redacted. Counts by type are correct.

**`ingestion` (`src/test/java/com/capstone/rag/ingestion/`)**
- **AC1** `IngestionBatchServiceTest`: a batch of valid PDF, corrupt PDF and valid DOCX gives `CHUNKED`, `SKIPPED PARSE_FAILED` and `CHUNKED` in order. The corrupt file's name appears in a WARN log, and the captured output (`OutputCaptureExtension`) never holds the sentinel text. It also covers: an unknown connector or 101 files → `ValidationException`; a duplicate ID → `ValidationException`; a checksum mismatch → `SKIPPED CHECKSUM_MISMATCH`; default tags applied when the batch gives none; one audit record per file with the expected fields and no content.
- **AC2** `ChunkingServiceTest`: a 10-page PDF with about 1,200 tokens per page, default settings. Each chunk is ≤ 512 tokens by the estimator. Consecutive chunks on a page share an overlap of ≤ 50 tokens and more than 50 minus the longest word's tokens. Every chunk has `documentId`, a contiguous `chunkIndex`, and offsets where `pageText.substring(startOffset, endOffset)` equals the chunk text. Also: empty input gives an empty list; a page shorter than one chunk gives exactly one chunk; an over-long single word is hard-split within the limit.
- **AC3** `ChunkingConfigTest`: an `ApplicationContextRunner` with `rag.chunking.chunk-size=256` and `rag.chunking.overlap=20` shows that chunks follow the new values with no code change.
- Chunk scans: a missing tag → `MISSING_ACCESS_TAG`; a strong phrase inside one chunk → `INJECTION_CHUNK`; dense signal phrases → `INJECTION_DENSITY` (just above and just below 5%); with `overlap=0`, a strong phrase split across a boundary → `INJECTION_BOUNDARY`.
- **RAG-26** `DocumentLoaderServiceTest`, for each of PDF, DOCX, PPTX and HTML: a clean file loads with `documentId`, `documentName`, `contentHash`, and `page` (PDF/PPTX: one Document per page or slide, numbered from 1). An injection phrase in the body → `INJECTION_TEXT`; in the title or author metadata → `INJECTION_METADATA`; hidden text → `HIDDEN_TEXT` (PDF: zero-width characters; HTML: a comment and a `display:none` element; DOCX: a vanish run; PPTX: a hidden slide). Also: unsupported type, extension and magic bytes disagreeing, over-size, empty, the text cap, PII redacted in the returned text, and no document text in the logs.
- `DocumentFormatTest`: magic-byte rules.

**`config`**
- `RagPropertiesTest`: new defaults bind (20MB, 10000000, 100, `local-files`, default tags, 50, 0.05). Invalid values fail: size 0, empty connectors, a blank default tenant, empty roles, `boundary-scan-tokens` 0, and density 0 or above 1.

**Existing**
- `GeminiIsolationTest`, `ComponentSpecsDocTest` (specs 01/02 keep their 7 headings) and `ClaudeMdDocTest` must still pass.

No `*IT` test is needed: nothing in this ticket touches the database.

## Out of scope

- Embedding and vector storage, and the persistent quarantine store with human review (TKT-3; spec 04, RAG-13).
- An HTTP upload or ingest endpoint and its `upload` connector (TKT-9).
- OCR of embedded images (RAG-09: no OCR engine available).
- Embedding-similarity injection detection (RAG-12: no reference embedding set).
- PDF white-on-white and font-size-0 text detection (D3, accepted deviation).
- Retention periods for stored data (DATA-03, assigned to TKT-3 by TKT-1).
- NER-based PII detection (DATA-16 is conditional on an NER service, and there isn't one).
- Any new Maven dependency.
