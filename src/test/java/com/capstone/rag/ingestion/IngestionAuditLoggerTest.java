package com.capstone.rag.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.capstone.rag.security.InjectionCategory;
import com.capstone.rag.security.SensitiveEntityType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;

class IngestionAuditLoggerTest {

  private final IngestionAuditLogger logger = new IngestionAuditLogger();
  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
  private Logger audit;

  @BeforeEach
  void attach() {
    audit = (Logger) LoggerFactory.getLogger(IngestionAuditLogger.LOGGER_NAME);
    audit.setLevel(Level.INFO);
    appender.start();
    audit.addAppender(appender);
  }

  @AfterEach
  void detach() {
    audit.detachAppender(appender);
  }

  private static Map<String, Object> keyValues(ILoggingEvent event) {
    Map<String, Object> map = new HashMap<>();
    event.getKeyValuePairs().forEach(kv -> map.put(kv.key, kv.value));
    return map;
  }

  private static FileOutcome chunked(String id, String name, int chunks) {
    List<Document> docs =
        java.util.stream.IntStream.range(0, chunks)
            .mapToObj(
                i -> new Document("secret chunk text " + i, Map.of("note", "secret metadata")))
            .toList();
    return new FileOutcome(id, name, FileStatus.CHUNKED, docs, List.of());
  }

  private static ScreeningReport report() {
    return new ScreeningReport(
        Set.of(),
        Map.of(InjectionCategory.ROLE_HIJACK, 1),
        Map.of(),
        Map.of(SensitiveEntityType.EMAIL, 1),
        "1");
  }

  @Test
  void writesOneInfoRecordPerFileWithTheDesignedFields() {
    logger.write(new AuditEntry("local-files", chunked("doc-1", "a.pdf", 3), "hash1", report()));
    assertThat(appender.list).hasSize(1);
    ILoggingEvent e = appender.list.get(0);
    assertThat(e.getLevel()).isEqualTo(Level.INFO);
    assertThat(keyValues(e))
        .containsKeys(
            "connectorId",
            "documentId",
            "documentName",
            "contentHash",
            "patternLibraryVersion",
            "injectionMatchesByCategory",
            "hiddenTextTypes",
            "redactionsByType",
            "decision",
            "reasonCodes",
            "chunkCount")
        .containsEntry("decision", "CHUNKED")
        .containsEntry("chunkCount", 3);
  }

  @Test
  void aSkippedFileWithNoReportOrHashStillWritesARecord() {
    var outcome =
        new FileOutcome("d", "bad.pdf", FileStatus.SKIPPED, List.of(), List.of("PARSE_FAILED"));
    logger.write(new AuditEntry("local-files", outcome, null, null));
    assertThat(appender.list).hasSize(1);
    Map<String, Object> kv = keyValues(appender.list.get(0));
    assertThat(kv)
        .containsEntry("decision", "SKIPPED")
        .doesNotContainKeys("contentHash", "patternLibraryVersion");
    assertThat(kv.get("reasonCodes").toString()).contains("PARSE_FAILED");
  }

  @Test
  void theRecordNeverHoldsChunkText() {
    logger.write(new AuditEntry("local-files", chunked("doc-1", "a.pdf", 2), "h", report()));
    ILoggingEvent e = appender.list.get(0);
    assertThat(e.getFormattedMessage()).doesNotContain("secret");
    assertThat(keyValues(e).values().toString()).doesNotContain("secret");
  }
}
