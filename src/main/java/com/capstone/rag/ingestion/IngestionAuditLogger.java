package com.capstone.rag.ingestion;

import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes one structured audit record per file (RAG-05). Records hold IDs, names, hashes, counts and
 * codes only, never document, chunk or metadata text.
 */
@Component
class IngestionAuditLogger {

  static final String LOGGER_NAME = "rag.security.ingestion-audit";

  private final Logger logger = LoggerFactory.getLogger(LOGGER_NAME);

  void write(AuditEntry entry) {
    FileOutcome outcome = entry.outcome();
    var event =
        logger
            .atInfo()
            .addKeyValue("connectorId", entry.connectorId())
            .addKeyValue("documentId", outcome.documentId())
            .addKeyValue("documentName", outcome.documentName())
            .addKeyValue("decision", outcome.status().name())
            .addKeyValue("reasonCodes", outcome.reasonCodes())
            .addKeyValue("chunkCount", outcome.chunks().size());
    if (entry.contentHash() != null) {
      event = event.addKeyValue("contentHash", entry.contentHash());
    }
    ScreeningReport report = entry.report();
    if (report != null) {
      event =
          event
              .addKeyValue("patternLibraryVersion", report.patternLibraryVersion())
              .addKeyValue("injectionMatchesByCategory", totalMatches(report))
              .addKeyValue("hiddenTextTypes", report.hiddenTextTypes())
              .addKeyValue("redactionsByType", report.redactionsByType());
    }
    event.log("ingestion audit");
  }

  private Map<String, Integer> totalMatches(ScreeningReport report) {
    Map<String, Integer> totals = new TreeMap<>();
    report.textMatchesByCategory().forEach((k, v) -> totals.merge(k.name(), v, Integer::sum));
    report.metadataMatchesByCategory().forEach((k, v) -> totals.merge(k.name(), v, Integer::sum));
    return totals;
  }
}
