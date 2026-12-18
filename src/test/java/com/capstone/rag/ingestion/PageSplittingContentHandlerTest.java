package com.capstone.rag.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.reader.ExtractedTextFormatter;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.core.io.Resource;

class PageSplittingContentHandlerTest {

  private static final int NO_LIMIT = 1_000_000;

  @TempDir Path dir;

  private PageSplittingContentHandler parse(String name, byte[] bytes, int limit) {
    Resource resource = TestDocuments.file(dir, name, bytes);
    PageSplittingContentHandler handler = new PageSplittingContentHandler(limit);
    new TikaDocumentReader(resource, handler, ExtractedTextFormatter.defaults()).get();
    return handler;
  }

  @Test
  void pdfGivesOnePagePerPageInOrder() {
    var handler =
        parse("a.pdf", TestDocuments.pdf(List.of("alpha", "beta", "gamma"), Map.of()), NO_LIMIT);
    assertThat(handler.pages()).hasSize(3);
    assertThat(handler.pages().get(1)).contains("beta").doesNotContain("alpha");
  }

  @Test
  void pptxGivesOnePagePerSlide() {
    var handler =
        parse("a.pptx", TestDocuments.pptx(List.of("one", "two"), Set.of(), Map.of()), NO_LIMIT);
    assertThat(handler.pages()).hasSize(2);
    assertThat(handler.pages().get(1)).contains("two");
  }

  @Test
  void docxAndHtmlGiveASinglePage() {
    var docx =
        parse(
            "a.docx",
            TestDocuments.docx(List.of(new TestDocuments.Run("body", "")), Map.of()),
            NO_LIMIT);
    var html = parse("a.html", TestDocuments.html("<p>body</p>", Map.of()).getBytes(), NO_LIMIT);
    assertThat(docx.pages()).hasSize(1);
    assertThat(html.pages()).hasSize(1);
  }

  @Test
  void headScriptAndStyleTextIsNotPageText() {
    String body = "<p>visible</p><script>var x=1</script><style>p{}</style>";
    var handler = parse("a.html", TestDocuments.html(body, Map.of()).getBytes(), NO_LIMIT);
    assertThat(handler.pages().get(0)).contains("visible").doesNotContain("var x", "p{}");
  }

  @Test
  void metaFieldsAreCaptured() {
    var pdf =
        parse("a.pdf", TestDocuments.pdf(List.of("text"), Map.of("Title", "My title")), NO_LIMIT);
    var html =
        parse(
            "a.html",
            TestDocuments.html("<p>x</p>", Map.of("title", "Page title", "author", "Jane"))
                .getBytes(),
            NO_LIMIT);
    assertThat(pdf.metaValues()).contains("My title");
    assertThat(html.metaValues()).contains("Page title", "Jane");
  }

  @Test
  void throwsWhenTheCapIsPassed() {
    Resource resource =
        TestDocuments.file(
            dir, "big.pdf", TestDocuments.pdf(List.of(TestDocuments.words(100)), Map.of()));
    var handler = new PageSplittingContentHandler(50);
    assertThatThrownBy(() ->
            new TikaDocumentReader(resource, handler, ExtractedTextFormatter.defaults()).get())
        .hasRootCauseInstanceOf(PageSplittingContentHandler.TextLimitExceededException.class);
  }
}
