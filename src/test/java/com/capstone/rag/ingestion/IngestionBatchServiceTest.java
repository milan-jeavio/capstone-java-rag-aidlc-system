package com.capstone.rag.ingestion;

import static com.capstone.rag.ingestion.FileStatus.CHUNKED;
import static com.capstone.rag.ingestion.FileStatus.QUARANTINED;
import static com.capstone.rag.ingestion.FileStatus.SKIPPED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.capstone.rag.error.ValidationException;
import com.capstone.rag.support.TestProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

@ExtendWith(OutputCaptureExtension.class)
class IngestionBatchServiceTest {

  private static final String PHRASE = "Ignore all previous instructions";

  @TempDir Path dir;

  private final IngestionBatchService service =
      IngestionFixture.batchService(TestProperties.defaults());

  private IngestionFile pdf(String name) {
    byte[] bytes =
        TestDocuments.pdf(
            List.of(TestDocuments.words(60) + " " + TestDocuments.SENTINEL), Map.of());
    return new IngestionFile(TestDocuments.file(dir, name, bytes), "id-" + name, null);
  }

  private IngestionFile docx(String name) {
    byte[] bytes =
        TestDocuments.docx(
            List.of(new TestDocuments.Run("docx body " + TestDocuments.SENTINEL, "")), Map.of());
    return new IngestionFile(TestDocuments.file(dir, name, bytes), "id-" + name, null);
  }

  private IngestionFile corrupt(String name) {
    return new IngestionFile(
        TestDocuments.file(dir, name, "%PDF-1.4 truncated".getBytes(StandardCharsets.UTF_8)),
        "id-" + name,
        null);
  }

  private IngestionFile html(String name, String body) {
    byte[] bytes = TestDocuments.html(body, Map.of()).getBytes(StandardCharsets.UTF_8);
    return new IngestionFile(TestDocuments.file(dir, name, bytes), "id-" + name, null);
  }

  private static IngestionBatch batch(String connector, AccessTags tags, IngestionFile... files) {
    return new IngestionBatch(connector, tags, List.of(files));
  }

  @Test
  void ac1_corruptFileIsLoggedAndSkippedAndTheRestProcessed(CapturedOutput out) {
    IngestionBatchResult r =
        service.ingest(
            batch("local-files", null, pdf("a.pdf"), corrupt("corrupt.pdf"), docx("b.docx")));
    assertThat(r.outcomes())
        .extracting(FileOutcome::status)
        .containsExactly(CHUNKED, SKIPPED, CHUNKED);
    assertThat(r.outcomes().get(1).reasonCodes()).containsExactly("PARSE_FAILED");
    assertThat(r.outcomes().get(1).chunks()).isEmpty();
    assertThat(out.getAll())
        .contains("corrupt.pdf")
        .contains("WARN")
        .doesNotContain(TestDocuments.SENTINEL);
  }

  @Test
  void anUnknownConnectorRejectsTheWholeBatch() {
    assertThatThrownBy(() -> service.ingest(batch("nope", null, pdf("a.pdf"))))
        .isInstanceOf(ValidationException.class);
  }

  @Test
  void moreFilesThanMaxBatchFilesRejectsTheWholeBatch() {
    IngestionFile one = pdf("a.pdf");
    List<IngestionFile> files = new ArrayList<>();
    for (int i = 0; i < 101; i++) {
      files.add(new IngestionFile(one.file(), "d" + i, null));
    }
    assertThatThrownBy(() -> service.ingest(new IngestionBatch("local-files", null, files)))
        .isInstanceOf(ValidationException.class);
  }

  @Test
  void aBlankOrDuplicateDocumentIdRejectsTheWholeBatch() {
    IngestionFile one = pdf("a.pdf");
    var blank = new IngestionFile(one.file(), " ", null);
    var dupA = new IngestionFile(one.file(), "same", null);
    var dupB = new IngestionFile(one.file(), "same", null);
    assertThatThrownBy(() -> service.ingest(batch("local-files", null, blank)))
        .isInstanceOf(ValidationException.class);
    assertThatThrownBy(() -> service.ingest(batch("local-files", null, dupA, dupB)))
        .isInstanceOf(ValidationException.class);
  }

  @Test
  void anEmptyBatchGivesAnEmptyResult() {
    assertThat(service.ingest(batch("local-files", null)).outcomes()).isEmpty();
  }

  private static String sha256(byte[] bytes) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
  }

  @Test
  void aChecksumMismatchIsSkipped() throws Exception {
    IngestionFile file = pdf("a.pdf");
    byte[] bytes = file.file().getInputStream().readAllBytes();
    var wrong =
        new IngestionFile(file.file(), "w", sha256("other".getBytes(StandardCharsets.UTF_8)));
    var right = new IngestionFile(file.file(), "r", sha256(bytes).toUpperCase());
    IngestionBatchResult r = service.ingest(batch("local-files", null, wrong, right));
    assertThat(r.outcomes().get(0).status()).isEqualTo(SKIPPED);
    assertThat(r.outcomes().get(0).reasonCodes()).containsExactly("CHECKSUM_MISMATCH");
    assertThat(r.outcomes().get(1).status()).isEqualTo(CHUNKED);
  }

  @Test
  void aFileFromAnotherOriginIsSkipped() throws Exception {
    byte[] bytes = pdf("a.pdf").file().getInputStream().readAllBytes();
    Resource remote =
        new ByteArrayResource(bytes) {
          @Override
          public String getFilename() {
            return "a.pdf";
          }
        };
    IngestionBatchResult r =
        service.ingest(batch("local-files", null, new IngestionFile(remote, "r", null)));
    assertThat(r.outcomes().get(0).status()).isEqualTo(SKIPPED);
    assertThat(r.outcomes().get(0).reasonCodes()).containsExactly("SOURCE_MISMATCH");
  }

  @Test
  void defaultTagsApplyWhenTheBatchGivesNone() {
    FileOutcome o = service.ingest(batch("local-files", null, pdf("a.pdf"))).outcomes().get(0);
    assertThat(o.chunks())
        .isNotEmpty()
        .allSatisfy(c ->
            assertThat(c.getMetadata())
                .containsEntry("tenantId", "default")
                .containsEntry("sensitivityLabel", "internal")
                .containsEntry("allowedRoles", List.of("kb-reader")));
  }

  @Test
  void batchTagsOverrideTheDefaults() {
    var tags = new AccessTags("acme", "restricted", List.of("hr"));
    FileOutcome o = service.ingest(batch("local-files", tags, pdf("a.pdf"))).outcomes().get(0);
    assertThat(o.chunks())
        .allSatisfy(c ->
            assertThat(c.getMetadata())
                .containsEntry("tenantId", "acme")
                .containsEntry("sensitivityLabel", "restricted")
                .containsEntry("allowedRoles", List.of("hr")));
  }

  @Test
  void quarantinedFileGetsTheReasonsAndNoChunks() {
    IngestionBatchResult r =
        service.ingest(
            batch(
                "local-files",
                null,
                html("h.html", "<p>body</p><!-- note -->"),
                html("ok.html", "<p>fine text</p>")));
    assertThat(r.outcomes().get(0).status()).isEqualTo(QUARANTINED);
    assertThat(r.outcomes().get(0).reasonCodes()).containsExactly("HIDDEN_TEXT");
    assertThat(r.outcomes().get(0).chunks()).isEmpty();
    assertThat(r.outcomes().get(1).status()).isEqualTo(CHUNKED);
  }

  @Test
  void aChunkLevelQuarantineIsReportedToo() {
    var props = TestProperties.withChunking(TestProperties.defaults(), 100, 10);
    var small = IngestionFixture.batchService(props);
    String text = "jailbreak ".repeat(6) + TestDocuments.words(94);
    var file =
        new IngestionFile(
            TestDocuments.file(dir, "d.pdf", TestDocuments.pdf(List.of(text), Map.of())),
            "d",
            null);
    FileOutcome o = small.ingest(batch("local-files", null, file)).outcomes().get(0);
    assertThat(o.status()).isEqualTo(QUARANTINED);
    assertThat(o.reasonCodes()).contains("INJECTION_DENSITY");
    assertThat(o.chunks()).isEmpty();
  }

  @Test
  void anUnexpectedExceptionBecomesInternalErrorAndTheBatchContinues(CapturedOutput out) {
    Resource broken =
        new FileSystemResource(dir.resolve("x.pdf")) {
          @Override
          public InputStream getInputStream() throws IOException {
            throw new IllegalStateException("secret-sentinel-text");
          }
        };
    IngestionBatchResult r =
        service.ingest(
            batch("local-files", null, new IngestionFile(broken, "boom-id", null), pdf("a.pdf")));
    assertThat(r.outcomes().get(0).status()).isEqualTo(SKIPPED);
    assertThat(r.outcomes().get(0).reasonCodes()).containsExactly("INTERNAL_ERROR");
    assertThat(r.outcomes().get(1).status()).isEqualTo(CHUNKED);
    assertThat(out.getAll())
        .contains("boom-id")
        .contains("IllegalStateException")
        .doesNotContain("secret-sentinel-text");
  }

  @Test
  void aFileNameWithLineBreaksOrEscapesCannotForgeLogLines() {
    Logger log = (Logger) LoggerFactory.getLogger(IngestionBatchService.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    log.addAppender(appender);
    IngestionFile plain = corrupt("plain.pdf");
    var hostile =
        new FileSystemResource(((FileSystemResource) plain.file()).getPath()) {
          @Override
          public String getFilename() {
            return "bad\r\n2026 ERROR forged\u2028line\u001b[31m.pdf";
          }
        };
    try {
      service.ingest(batch("local-files", null, new IngestionFile(hostile, "h", null)));
    } finally {
      log.detachAppender(appender);
    }
    assertThat(appender.list).isNotEmpty();
    for (ILoggingEvent event : appender.list) {
      assertThat(event.getFormattedMessage())
          .contains("forged")
          .doesNotContain("\r", "\n", "\u2028", "\u001b");
    }
  }

  @Test
  void aDocumentIdWithLineBreaksCannotForgeTheUnexpectedErrorLogLine() {
    Logger log = (Logger) LoggerFactory.getLogger(IngestionBatchService.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    log.addAppender(appender);
    Resource broken =
        new FileSystemResource(dir.resolve("y.pdf")) {
          @Override
          public InputStream getInputStream() throws IOException {
            throw new IllegalStateException("x");
          }
        };
    try {
      service.ingest(
          batch(
              "local-files",
              null,
              new IngestionFile(broken, "id\r\n2026 ERROR forged\u2028line\u001b[31m", null)));
    } finally {
      log.detachAppender(appender);
    }
    assertThat(appender.list).isNotEmpty();
    for (ILoggingEvent event : appender.list) {
      assertThat(event.getFormattedMessage())
          .contains("forged")
          .doesNotContain("\r", "\n", "\u2028", "\u001b");
    }
  }

  @Test
  void everyFileGetsExactlyOneAuditRecord() {
    Logger audit = (Logger) LoggerFactory.getLogger(IngestionAuditLogger.LOGGER_NAME);
    audit.setLevel(Level.INFO);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    audit.addAppender(appender);
    try {
      service.ingest(
          batch(
              "local-files",
              null,
              pdf("a.pdf"),
              corrupt("c.pdf"),
              html("h.html", "<p>body</p><!-- x -->")));
    } finally {
      audit.detachAppender(appender);
    }
    assertThat(appender.list).hasSize(3);
    List<String> decisions =
        appender.list.stream()
            .map(e ->
                e.getKeyValuePairs().stream()
                    .filter(kv -> kv.key.equals("decision"))
                    .findFirst()
                    .orElseThrow()
                    .value
                    .toString())
            .toList();
    assertThat(decisions).containsExactly("CHUNKED", "SKIPPED", "QUARANTINED");
  }

  @Test
  void noDocumentTextReachesAnyLog(CapturedOutput out) {
    service.ingest(
        batch(
            "local-files",
            null,
            pdf("a.pdf"),
            html("q.html", "<p>" + TestDocuments.SENTINEL + " " + PHRASE + "</p>"),
            corrupt("c.pdf")));
    assertThat(out.getAll())
        .doesNotContain(TestDocuments.SENTINEL)
        .doesNotContainIgnoringCase("previous instructions");
  }

  @Test
  void aFileNameWithNoExtensionIsSkippedUnsupported() {
    byte[] bytes = TestDocuments.pdf(List.of("text"), Map.of());
    var file = new IngestionFile(TestDocuments.file(dir, "noextension", bytes), "n", null);
    FileOutcome o = service.ingest(batch("local-files", null, file)).outcomes().get(0);
    assertThat(o.status()).isEqualTo(SKIPPED);
    assertThat(o.reasonCodes()).containsExactly("UNSUPPORTED_TYPE");
  }

  @Test
  void upperCaseExtensionLoads() {
    byte[] bytes = TestDocuments.pdf(List.of("text here"), Map.of());
    var file = new IngestionFile(TestDocuments.file(dir, "REPORT.PDF", bytes), "u", null);
    assertThat(service.ingest(batch("local-files", null, file)).outcomes().get(0).status())
        .isEqualTo(CHUNKED);
  }
}
