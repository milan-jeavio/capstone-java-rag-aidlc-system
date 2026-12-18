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

  private static final java.time.Duration BOUND = java.time.Duration.ofSeconds(5);

  @Test
  void manyUnclosedHtmlCommentsAreScannedInLinearTime() {
    String page = "<!-- ".repeat(40_000);
    var findings =
        assertTimeoutPreemptively(BOUND, () -> detector.detect(bytesOf(page), HTML, "x"));
    assertThat(findings).extracting(HiddenTextFinding::type).containsOnly(HTML_COMMENT);
  }

  @Test
  void anUnclosedCommentHidesTheRestOfThePageAndStopsTheScan() {
    var findings = detector.detect(bytesOf("<p>a</p><!-- one --><!-- tail <b>x</b>"), HTML, "x");
    assertThat(findings)
        .extracting(HiddenTextFinding::content)
        .containsExactly("one", "tail <b>x</b>");
  }

  @Test
  void unclosedHiddenElementsAreBoundedByTheTextBudget() {
    String page = "<p hidden>word word word ".repeat(40_000);
    var bounded = new HiddenTextDetector(200_000);
    assertTimeoutPreemptively(
        BOUND,
        () ->
            assertThatThrownBy(() -> bounded.detect(bytesOf(page), HTML, "x"))
                .isInstanceOf(DocumentSkippedException.class)
                .extracting(e -> ((DocumentSkippedException) e).reason())
                .isEqualTo(ReasonCode.TEXT_LIMIT_EXCEEDED));
  }

  @Test
  void deeplyNestedHiddenElementsAreBoundedByTheTextBudget() {
    String page = "<div hidden>".repeat(32_000) + "</div>".repeat(32_000);
    var bounded = new HiddenTextDetector(2_000_000);
    assertTimeoutPreemptively(
        BOUND,
        () ->
            assertThatThrownBy(() -> bounded.detect(bytesOf(page), HTML, "x"))
                .isInstanceOf(DocumentSkippedException.class)
                .extracting(e -> ((DocumentSkippedException) e).reason())
                .isEqualTo(ReasonCode.TEXT_LIMIT_EXCEEDED));
  }

  @Test
  void aHiddenElementWithinTheBudgetIsStillReported() {
    var bounded = new HiddenTextDetector(1_000);
    assertThat(bounded.detect(bytesOf("<p>a</p><span hidden>x <b>y</b></span>"), HTML, "x"))
        .singleElement()
        .satisfies(f -> assertThat(f.content()).isEqualTo("x y"));
  }

  @Test
  void manyUnterminatedHtmlTagsAreScannedInLinearTime() {
    String page = "<a href=x ".repeat(100_000);
    assertTimeoutPreemptively(BOUND, () -> detector.detect(bytesOf(page), HTML, "x"));
    String hiddenThenOpenTags = "<p hidden>" + "<b ".repeat(100_000);
    assertTimeoutPreemptively(BOUND, () -> detector.detect(bytesOf(hiddenThenOpenTags), HTML, "x"));
  }

  @Test
  void manyUnclosedDocxRunsAndTagsAreScannedInLinearTime() {
    var big = new HiddenTextDetector(50_000_000);
    byte[] unclosedRuns =
        zipOf("word/document.xml", "<w:document><w:body>" + "<w:r><w:t>x".repeat(60_000));
    assertTimeoutPreemptively(BOUND, () -> big.detect(unclosedRuns, DOCX, "x"));
    byte[] unclosedTags =
        zipOf("word/document.xml", "<w:r>" + "<w:vanish ".repeat(100_000) + "</w:r>");
    assertTimeoutPreemptively(BOUND, () -> big.detect(unclosedTags, DOCX, "x"));
    byte[] unclosedTexts = zipOf("word/document.xml", "<w:r>" + "<w:t>".repeat(100_000) + "</w:r>");
    assertTimeoutPreemptively(BOUND, () -> big.detect(unclosedTexts, DOCX, "x"));
  }

  @Test
  void manyUnclosedPptxTagsAreScannedInLinearTime() {
    var big = new HiddenTextDetector(50_000_000);
    byte[] sld = zipOf("ppt/slides/slide1.xml", "<p:sld ".repeat(100_000));
    assertTimeoutPreemptively(BOUND, () -> big.detect(sld, PPTX, "x"));
    byte[] rpr = zipOf("ppt/slides/slide1.xml", "<a:rPr ".repeat(100_000));
    assertTimeoutPreemptively(BOUND, () -> big.detect(rpr, PPTX, "x"));
    byte[] text = zipOf("ppt/slides/slide1.xml", "<a:t>".repeat(100_000));
    assertTimeoutPreemptively(BOUND, () -> big.detect(text, PPTX, "x"));
  }

  @Test
  void hiddenRunsAreStillFoundByTheTagWalk() {
    byte[] xml =
        zipOf(
            "word/document.xml",
            "<w:document><w:body><w:p>"
                + "<w:r><w:rPr><w:vanish/></w:rPr><w:t>gone</w:t></w:r>"
                + "<w:r><w:rPr><w:vanish w:val=\"0\"/></w:rPr><w:t>shown</w:t></w:r>"
                + "<w:r><w:rPr><w:sz w:val=\"0\"/></w:rPr><w:t xml:space=\"preserve\">tiny</w:t></w:r>"
                + "<w:r><w:rPr><w:color w:val=\"FFFFFF\"/></w:rPr><w:tab/><w:t>pale</w:t></w:r>"
                + "</w:p></w:body></w:document>");
    assertThat(detector.detect(xml, DOCX, "x"))
        .extracting(f -> f.type() + ":" + f.content())
        .containsExactly("DOCX_VANISH:gone", "DOCX_SIZE_ZERO:tiny", "DOCX_WHITE_TEXT:pale");
    byte[] slide =
        zipOf(
            "ppt/slides/slide1.xml",
            "<p:sld show=\"0\"><a:r><a:rPr lang=\"en\" sz=\"0\"/><a:t>a</a:t></a:r>"
                + "<a:t>b</a:t></p:sld>");
    assertThat(detector.detect(slide, PPTX, "x"))
        .extracting(f -> f.type() + ":" + f.content())
        .containsExactly("PPTX_HIDDEN_SLIDE:ab", "PPTX_SIZE_ZERO:ab");
  }

  private static byte[] zipOf(String entryName, String content) {
    var out = new java.io.ByteArrayOutputStream();
    try (var zip = new java.util.zip.ZipOutputStream(out)) {
      zip.putNextEntry(new java.util.zip.ZipEntry(entryName));
      zip.write(content.getBytes(UTF_8));
      zip.closeEntry();
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e);
    }
    return out.toByteArray();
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
