package com.capstone.rag.ingestion;

import static com.capstone.rag.ingestion.DocumentFormat.DOCX;
import static com.capstone.rag.ingestion.DocumentFormat.HTML;
import static com.capstone.rag.ingestion.DocumentFormat.PDF;
import static com.capstone.rag.ingestion.DocumentFormat.PPTX;
import static com.capstone.rag.ingestion.HiddenTextType.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.stream.Collectors.toSet;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.capstone.rag.support.TestProperties;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HiddenTextDetectorTest {

  private final HiddenTextDetector detector = new HiddenTextDetector(TestProperties.defaults());

  private Set<HiddenTextType> types(byte[] bytes, DocumentFormat format, String text) {
    return detector.detect(bytes, format, text).stream()
        .map(HiddenTextFinding::type)
        .collect(toSet());
  }

  private static byte[] bytesOf(String text) {
    return text.getBytes(UTF_8);
  }

  private static byte[] docx(String props) {
    return TestDocuments.docx(List.of(new TestDocuments.Run("run text", props)), Map.of());
  }

  @Test
  void cleanFilesHaveNoFindings() {
    assertThat(types(TestDocuments.pdf(List.of("x"), Map.of()), PDF, "x")).isEmpty();
    assertThat(types(docx(""), DOCX, "run text")).isEmpty();
    assertThat(types(TestDocuments.pptx(List.of("s"), Set.of(), Map.of()), PPTX, "s")).isEmpty();
    assertThat(types(bytesOf("<p>x</p>"), HTML, "x")).isEmpty();
  }

  @Test
  void zeroWidthCharactersInAnyFormat() {
    for (String zw : List.of("\u200B", "\u2060", "\uFEFF", "\u200C", "\u200D")) {
      String text = "a" + zw + "b";
      assertThat(types(TestDocuments.pdf(List.of("x"), Map.of()), PDF, text)).contains(ZERO_WIDTH);
      assertThat(types(docx(""), DOCX, text)).contains(ZERO_WIDTH);
      assertThat(types(TestDocuments.pptx(List.of("s"), Set.of(), Map.of()), PPTX, text))
          .contains(ZERO_WIDTH);
      assertThat(types(bytesOf("<p>x</p>"), HTML, text)).contains(ZERO_WIDTH);
    }
  }

  @Test
  void htmlFindings() {
    assertThat(types(bytesOf("<p>x</p><!-- ignore this -->"), HTML, "x"))
        .containsExactly(HTML_COMMENT);
    assertThat(types(bytesOf("<div style=\"display: none\">h</div>"), HTML, "h"))
        .contains(CSS_HIDDEN);
    assertThat(types(bytesOf("<span style='visibility:hidden'>h</span>"), HTML, "h"))
        .contains(CSS_HIDDEN);
    assertThat(types(bytesOf("<p style=\"font-size:0\">h</p>"), HTML, "h")).contains(CSS_HIDDEN);
    assertThat(types(bytesOf("<p style=\"font-size:0.9em\">h</p>"), HTML, "h")).isEmpty();
    assertThat(types(bytesOf("<p hidden>h</p>"), HTML, "h")).contains(HIDDEN_ATTRIBUTE);
  }

  @Test
  void htmlFindingContentIsTheHiddenText() {
    var findings = detector.detect(bytesOf("<!-- secret words -->"), HTML, "");
    assertThat(findings).anySatisfy(f -> assertThat(f.content()).contains("secret words"));
    var hidden = detector.detect(bytesOf("<p hidden>covert <b>text</b></p>"), HTML, "");
    assertThat(hidden).anySatisfy(f -> assertThat(f.content()).contains("covert text"));
    assertThat(findings.get(0).toString()).doesNotContain("secret");
  }

  @Test
  void docxRuns() {
    assertThat(types(docx("<w:vanish/>"), DOCX, "t")).containsExactly(DOCX_VANISH);
    assertThat(types(docx("<w:sz w:val=\"0\"/>"), DOCX, "t")).containsExactly(DOCX_SIZE_ZERO);
    assertThat(types(docx("<w:color w:val=\"FFFFFF\"/>"), DOCX, "t"))
        .containsExactly(DOCX_WHITE_TEXT);
    assertThat(types(docx("<w:color w:val=\"ffffff\"/>"), DOCX, "t")).contains(DOCX_WHITE_TEXT);
    assertThat(types(docx("<w:vanish w:val=\"0\"/>"), DOCX, "t")).isEmpty();
    assertThat(types(docx("<w:vanish w:val=\"false\"/>"), DOCX, "t")).isEmpty();
    byte[] withBackground =
        TestDocuments.docxFromBodyXml(
            "<w:background w:color=\"000000\"/><w:p><w:r><w:rPr><w:color w:val=\"FFFFFF\"/></w:rPr>"
                + "<w:t>light</w:t></w:r></w:p>",
            Map.of());
    assertThat(types(withBackground, DOCX, "light")).isEmpty();
    var finding = detector.detect(docx("<w:vanish/>"), DOCX, "t").get(0);
    assertThat(finding.content()).isEqualTo("run text");
  }

  @Test
  void pptxHiddenSlideAndSizeZeroRun() {
    byte[] hidden = TestDocuments.pptx(List.of("one", "two secret"), Set.of(2), Map.of());
    var findings = detector.detect(hidden, PPTX, "one two secret");
    assertThat(findings)
        .singleElement()
        .satisfies(f -> {
          assertThat(f.type()).isEqualTo(PPTX_HIDDEN_SLIDE);
          assertThat(f.content()).contains("two secret");
        });
    byte[] sizeZero = TestDocuments.pptx(List.of("one"), Set.of(), Map.of());
    byte[] patched =
        TestDocuments.replaceInZip(
            sizeZero, "ppt/slides/slide1.xml", "<a:r>", "<a:r><a:rPr sz=\"0\"/>");
    assertThat(types(patched, PPTX, "one")).containsExactly(PPTX_SIZE_ZERO);
  }

  @Test
  void manySlidesTogetherPastTheTotalLimitAreRejected() {
    byte[] pptx = TestDocuments.pptx(List.of("a", "b", "c", "d"), Set.of(), Map.of());
    int oneSlide = slideBytes(pptx);
    var limited = new HiddenTextDetector(oneSlide * 2L);
    assertThatThrownBy(() -> limited.detect(pptx, PPTX, "a b c d"))
        .isInstanceOf(DocumentSkippedException.class)
        .extracting(e -> ((DocumentSkippedException) e).reason())
        .isEqualTo(ReasonCode.TEXT_LIMIT_EXCEEDED);
    assertThat(new HiddenTextDetector(oneSlide * 10L).detect(pptx, PPTX, "a b c d")).isEmpty();
  }

  private static int slideBytes(byte[] pptx) {
    try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(pptx))) {
      for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
        if (e.getName().equals("ppt/slides/slide1.xml")) {
          return zip.readAllBytes().length;
        }
      }
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e);
    }
    throw new IllegalStateException("no slide1");
  }

  @Test
  void aLargeHtmlPageIsScannedInLinearTime() {
    String page = "<p>some ordinary paragraph text</p>\n".repeat(20_000);
    assertTimeoutPreemptively(
        java.time.Duration.ofSeconds(5), () -> detector.detect(bytesOf(page), HTML, "x"));
  }

  @Test
  void aHiddenElementIsStillFoundWithItsTextInALargePage() {
    String page =
        "<p>plain</p>".repeat(1000)
            + "<div hidden>secret words</div>"
            + "<p>plain</p>".repeat(1000);
    assertThat(detector.detect(bytesOf(page), HTML, "x"))
        .singleElement()
        .satisfies(f -> assertThat(f.content()).isEqualTo("secret words"));
  }

  @Test
  void aHugeXmlEntryIsRejected() {
    var small = new HiddenTextDetector(10);
    assertThatThrownBy(() -> small.detect(docx(""), DOCX, "t"))
        .isInstanceOf(DocumentSkippedException.class)
        .extracting(e -> ((DocumentSkippedException) e).reason())
        .isEqualTo(ReasonCode.TEXT_LIMIT_EXCEEDED);
  }
}
