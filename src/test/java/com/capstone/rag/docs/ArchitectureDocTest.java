package com.capstone.rag.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ArchitectureDocTest {

  private static final Path DOC = Path.of("docs/architecture.md");

  private static String text() throws IOException {
    return Files.readString(DOC);
  }

  @Test
  void hasThreeMermaidDiagrams() throws IOException {
    Matcher m = Pattern.compile("```mermaid\\s+(\\w+)").matcher(text());
    List<String> kinds = new java.util.ArrayList<>();
    while (m.find()) {
      kinds.add(m.group(1));
    }
    assertThat(kinds).hasSizeGreaterThanOrEqualTo(3);
    assertThat(kinds.stream().filter("sequenceDiagram"::equals).count()).isGreaterThanOrEqualTo(2);
    assertThat(kinds).contains("flowchart");
  }

  @Test
  void namesEveryComponent() throws IOException {
    for (String name :
        List.of(
            "DocumentLoaderService",
            "ChunkingService",
            "EmbeddingService",
            "VectorStoreService",
            "QueryEmbeddingService",
            "RetrievalService",
            "ContextBuilderService",
            "GenerationService")) {
      assertThat(text()).contains(name);
    }
  }

  @Test
  void linksEveryComponentSpec() throws IOException {
    for (String file :
        List.of(
            "01-document-loader.md",
            "02-chunking.md",
            "03-embedding.md",
            "04-vector-store.md",
            "05-query-embedding.md",
            "06-retrieval.md",
            "07-context-builder.md",
            "08-generation.md")) {
      assertThat(text()).contains("docs/specs/components/" + file);
    }
  }

  @Test
  void statesTheInvariantAndDefaults() throws IOException {
    assertThat(text())
        .contains("Never call the Gemini API directly - always go through Spring AI abstraction.")
        .contains("gemini-embedding-001")
        .contains("768")
        .contains("512")
        .contains("50");
  }
}
