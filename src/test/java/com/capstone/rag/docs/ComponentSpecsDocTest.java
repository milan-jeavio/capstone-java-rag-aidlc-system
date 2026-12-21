package com.capstone.rag.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ComponentSpecsDocTest {

  private static final Path DIR = Path.of("docs/specs/components");
  private static final String INVARIANT =
      "Never call the Gemini API directly - always go through Spring AI abstraction.";

  private static final List<String> FILES =
      List.of(
          "01-document-loader.md",
          "02-chunking.md",
          "03-embedding.md",
          "04-vector-store.md",
          "05-query-embedding.md",
          "06-retrieval.md",
          "07-context-builder.md",
          "08-generation.md");

  private static final List<String> HEADINGS =
      List.of(
          "## 1. Purpose and responsibilities",
          "## 2. Interface",
          "## 3. Behaviour and rules",
          "## 4. Configuration",
          "## 5. Dependencies",
          "## 6. Errors and edge cases",
          "## 7. Acceptance tests");

  private static final Map<String, String> SIGNATURES =
      Map.of(
          "01-document-loader.md", "List<Document> load(Resource file, String documentId)",
          "02-chunking.md", "List<Document> chunk(List<Document> documents)",
          "03-embedding.md", "List<float[]> embed(List<String> texts)",
          "04-vector-store.md", "int replaceDocument(String documentId, List<Document> chunks)",
          "05-query-embedding.md", "float[] embedQuery(String query)",
          "06-retrieval.md", "List<RetrievedChunk> retrieve(String query)",
          "07-context-builder.md",
              "GroundedPrompt build(String question, List<RetrievedChunk> chunks)",
          "08-generation.md", "RAGResponse generate(GroundedPrompt prompt)");

  private static final Map<String, List<String>> TOKENS =
      Map.of(
          "01-document-loader.md",
              List.of("RAG-01", "RAG-02", "RAG-03", "RAG-05", "RAG-06", "RAG-07", "RAG-08"),
          "02-chunking.md", List.of("RAG-04", "RAG-06", "Decided in TKT-2", "RAG-10", "RAG-11"),
          "03-embedding.md", List.of(INVARIANT),
          "04-vector-store.md", List.of("RAG-04", "RAG-13", "DATA-03", "Open (decided in TKT-3)"),
          "06-retrieval.md",
              List.of(
                  "RAG-14",
                  "RAG-15",
                  "RAG-20",
                  "RAG-23",
                  "RAG-21",
                  "RAG-22",
                  "Open (decided in TKT-4)"),
          "07-context-builder.md",
              List.of("RAG-16", "RAG-17", "PI-02", "PI-17", "Open (decided in TKT-5)"),
          "08-generation.md", List.of("PI-17", "Open (decided in TKT-5)", INVARIANT));

  private static String read(String name) throws IOException {
    return Files.readString(DIR.resolve(name));
  }

  @Test
  void holdsExactlyTheEightSpecFiles() throws IOException {
    try (Stream<Path> files = Files.list(DIR)) {
      List<String> names = files.map(p -> p.getFileName().toString()).sorted().toList();
      assertThat(names).isEqualTo(FILES);
    }
  }

  @Test
  void everySpecHasTheSevenPartsInOrder() throws IOException {
    for (String name : FILES) {
      String text = read(name);
      int previous = -1;
      for (String heading : HEADINGS) {
        int position = text.indexOf("\n" + heading + "\n");
        assertThat(position).as("%s: %s", name, heading).isGreaterThan(previous);
        previous = position;
      }
    }
  }

  @Test
  void interfacePartCarriesTheDesignSignature() throws IOException {
    for (String name : FILES) {
      assertThat(read(name)).as(name).contains(SIGNATURES.get(name));
    }
  }

  @Test
  void behaviourCitesTheAssignedRulesAndOpenDecisions() throws IOException {
    for (Map.Entry<String, List<String>> entry : TOKENS.entrySet()) {
      String text = read(entry.getKey());
      for (String token : entry.getValue()) {
        assertThat(text).as("%s contains %s", entry.getKey(), token).contains(token);
      }
    }
  }

  @Test
  void spec01DocumentsTheLoadWithReportInterfaceAndTheLimits() throws IOException {
    assertThat(read("01-document-loader.md"))
        .contains(
            "LoadedDocument loadWithReport(Resource file, String documentId)",
            "rag.ingestion.max-file-size",
            "DOCUMENT_QUARANTINED");
    assertThat(read("02-chunking.md"))
        .contains("rag.security.boundary-scan-tokens", "rag.security.injection-density-threshold");
  }

  @Test
  void embeddingAndGenerationStateTheInvariant() throws IOException {
    assertThat(read("03-embedding.md")).contains(INVARIANT);
    assertThat(read("08-generation.md")).contains(INVARIANT);
  }

  @Test
  void noSecretsOrKeys() throws IOException {
    Pattern key = Pattern.compile("AIza[0-9A-Za-z_-]{35}");
    for (String name : FILES) {
      assertThat(key.matcher(read(name)).find()).as(name).isFalse();
    }
  }
}
