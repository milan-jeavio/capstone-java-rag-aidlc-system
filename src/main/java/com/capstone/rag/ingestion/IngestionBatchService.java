package com.capstone.rag.ingestion;

import com.capstone.rag.config.RagProperties;
import com.capstone.rag.error.DocumentQuarantinedException;
import com.capstone.rag.error.FieldIssue;
import com.capstone.rag.error.ValidationException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

/**
 * Ingests a batch file by file. A file that fails is skipped or quarantined and the batch carries
 * on. Every file gets one audit record; nothing from a document is ever logged.
 */
@Service
public class IngestionBatchService {

  private static final Logger LOG = LoggerFactory.getLogger(IngestionBatchService.class);

  /** The outcome of one file with what the audit record needs. */
  private record Attempt(FileOutcome outcome, String contentHash, ScreeningReport report) {}

  private final RagProperties properties;
  private final DocumentLoaderService loader;
  private final ChunkingService chunker;
  private final IngestionAuditLogger audit;

  public IngestionBatchService(
      RagProperties properties,
      DocumentLoaderService loader,
      ChunkingService chunker,
      IngestionAuditLogger audit) {
    this.properties = properties;
    this.loader = loader;
    this.chunker = chunker;
    this.audit = audit;
  }

  public IngestionBatchResult ingest(IngestionBatch batch) {
    validate(batch);
    AccessTags tags = batch.tags() != null ? batch.tags() : defaultTags();
    List<FileOutcome> outcomes = new ArrayList<>();
    for (IngestionFile file : batch.files()) {
      outcomes.add(processFile(batch.connectorId(), tags, file));
    }
    return new IngestionBatchResult(outcomes);
  }

  private AccessTags defaultTags() {
    RagProperties.DefaultTags defaults = properties.ingestion().defaultTags();
    return new AccessTags(
        defaults.tenantId(), defaults.sensitivityLabel(), defaults.allowedRoles());
  }

  private void validate(IngestionBatch batch) {
    if (!properties.ingestion().connectors().containsKey(batch.connectorId())) {
      reject("connectorId", "UNKNOWN_CONNECTOR");
    }
    if (batch.files().size() > properties.ingestion().maxBatchFiles()) {
      reject("files", "TOO_MANY_FILES");
    }
    Set<String> seen = new HashSet<>();
    for (IngestionFile file : batch.files()) {
      if (file.documentId() == null
          || file.documentId().isBlank()
          || !seen.add(file.documentId())) {
        reject("documentId", "BLANK_OR_DUPLICATE");
      }
    }
  }

  private void reject(String field, String code) {
    LOG.warn("Batch rejected: {} {}", field, code);
    throw new ValidationException(
        "The batch was rejected: " + code, List.of(new FieldIssue(field, code)));
  }

  private FileOutcome processFile(String connectorId, AccessTags tags, IngestionFile file) {
    Attempt attempt = attempt(connectorId, tags, file);
    audit.write(
        new AuditEntry(connectorId, attempt.outcome(), attempt.contentHash(), attempt.report()));
    return attempt.outcome();
  }

  private Attempt attempt(String connectorId, AccessTags tags, IngestionFile file) {
    String name = file.file().getFilename() == null ? "unknown" : file.file().getFilename();
    LoadedDocument loaded = null;
    try {
      String origin = properties.ingestion().connectors().get(connectorId).origin();
      SourceVerifier.verify(
          file.file(),
          origin,
          file.expectedSha256(),
          properties.ingestion().maxFileSize().toBytes());
      loaded = loader.loadWithReport(file.file(), file.documentId());
      List<Document> chunks = chunker.chunk(tagPages(loaded.pages(), tags));
      FileOutcome outcome =
          new FileOutcome(file.documentId(), name, FileStatus.CHUNKED, chunks, List.of());
      return new Attempt(outcome, loaded.contentHash(), loaded.report());
    } catch (DocumentSkippedException e) {
      LOG.warn("Skipped file {} ({}): {}", logSafe(name), logSafe(file.documentId()), e.reason());
      return skipped(file, name, e.reason());
    } catch (DocumentQuarantinedException e) {
      return quarantined(file, name, e, loaded);
    } catch (Exception e) {
      LOG.error(
          "Unexpected error ingesting documentId={} type={}",
          logSafe(file.documentId()),
          e.getClass().getSimpleName());
      return skipped(file, name, ReasonCode.INTERNAL_ERROR);
    }
  }

  /** File names come from the source: control and line-separator characters cannot reach a log. */
  private static String logSafe(String name) {
    return name.replaceAll("[\\p{Cntrl}\\u0085\\u2028\\u2029]", "_");
  }

  private Attempt skipped(IngestionFile file, String name, ReasonCode reason) {
    FileOutcome outcome =
        new FileOutcome(
            file.documentId(), name, FileStatus.SKIPPED, List.of(), List.of(reason.name()));
    return new Attempt(outcome, null, null);
  }

  private Attempt quarantined(
      IngestionFile file, String name, DocumentQuarantinedException e, LoadedDocument loaded) {
    List<String> codes = e.reasons().stream().map(ReasonCode::name).toList();
    LOG.warn("Quarantined file {} ({}): {}", logSafe(name), logSafe(file.documentId()), codes);
    FileOutcome outcome =
        new FileOutcome(file.documentId(), name, FileStatus.QUARANTINED, List.of(), codes);
    String hash =
        e.contentHash() != null ? e.contentHash() : loaded == null ? null : loaded.contentHash();
    ScreeningReport report =
        e.report() != null ? e.report() : loaded == null ? null : loaded.report();
    return new Attempt(outcome, hash, report);
  }

  private List<Document> tagPages(List<Document> pages, AccessTags tags) {
    List<Document> tagged = new ArrayList<>();
    for (Document page : pages) {
      Map<String, Object> metadata = new LinkedHashMap<>(page.getMetadata());
      metadata.put("tenantId", tags.tenantId());
      metadata.put("sensitivityLabel", tags.sensitivityLabel());
      metadata.put("allowedRoles", tags.allowedRoles());
      tagged.add(Document.builder().text(page.getText()).metadata(metadata).build());
    }
    return tagged;
  }
}
