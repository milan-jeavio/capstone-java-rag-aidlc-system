package com.capstone.rag.ingestion;

import static com.capstone.rag.ingestion.TestDocuments.SENTINEL;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.core.io.Resource;

class TestDocumentsTest {

  @TempDir Path dir;

  private String read(Resource resource) {
    return new TikaDocumentReader(resource).get().get(0).getText();
  }

  @Test
  void pdfHasOneParsedPagePerPageText() {
    Resource pdf =
        TestDocuments.file(
            dir,
            "a.pdf",
            TestDocuments.pdf(
                List.of("first " + SENTINEL, "second page"), Map.of("Title", "My title")));
    assertThat(read(pdf)).contains(SENTINEL, "second page");
  }

  @Test
  void pdfEscapesParenthesesAndBackslashesAndWrapsLongLines() {
    Resource pdf =
        TestDocuments.file(
            dir,
            "b.pdf",
            TestDocuments.pdf(List.of("a (b) \\ c " + TestDocuments.words(300)), Map.of()));
    String text = read(pdf);
    assertThat(text).contains("a (b)").contains("c ");
    assertThat(text).contains(TestDocuments.words(300).split(" ")[299]);
  }

  @Test
  void docxPptxAndHtmlParse() {
    Resource docx =
        TestDocuments.file(
            dir,
            "a.docx",
            TestDocuments.docx(
                List.of(new TestDocuments.Run("body " + SENTINEL, "")), Map.of("title", "T")));
    Resource pptx =
        TestDocuments.file(
            dir,
            "a.pptx",
            TestDocuments.pptx(
                List.of("slide one " + SENTINEL, "slide two"), Set.of(), Map.of("title", "T")));
    Resource html =
        TestDocuments.file(
            dir, "a.html", TestDocuments.html("<p>body " + SENTINEL + "</p>", Map.of()).getBytes());
    assertThat(read(docx)).contains(SENTINEL);
    assertThat(read(pptx)).contains("slide one", "slide two");
    assertThat(read(html)).contains(SENTINEL);
  }

  @Test
  void withTagsAddsTheThreeTagKeysAndKeepsOthers() {
    Document page = new Document("text", Map.of("documentId", "d1", "page", 1));
    Document tagged = TestDocuments.withTags(List.of(page)).get(0);
    assertThat(tagged.getText()).isEqualTo("text");
    assertThat(tagged.getMetadata())
        .containsEntry("documentId", "d1")
        .containsEntry("page", 1)
        .containsEntry("tenantId", "t1")
        .containsEntry("sensitivityLabel", "internal")
        .containsEntry("allowedRoles", List.of("kb-reader"));
  }
}
