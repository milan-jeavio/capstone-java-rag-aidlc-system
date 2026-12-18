package com.capstone.rag.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ClaudeMdDocTest {

  private static final String INVARIANT =
      "Never call the Gemini API directly - always go through Spring AI abstraction.";

  private static final List<Pattern> SECRET_PATTERNS =
      List.of(
          Pattern.compile("AIza[0-9A-Za-z_-]{35}"),
          Pattern.compile("(?i)password\\s*[:=]\\s*(?!\\$\\{)\\S+"),
          Pattern.compile(
              "(?i)(api[_-]?key|token|secret)\\s*[:=]\\s*(?!\\$\\{|<)[A-Za-z0-9_\\-]{16,}"));

  static boolean containsSecret(String text) {
    return SECRET_PATTERNS.stream().anyMatch(p -> p.matcher(text).find());
  }

  private static List<Path> guidanceFiles() throws IOException {
    try (Stream<Path> walk = Files.walk(Path.of("."))) {
      return walk.filter(Files::isRegularFile)
          .filter(p -> {
            String s = p.toString().replace('\\', '/');
            return !s.contains("/target/") && !s.contains("/.git/");
          })
          .filter(p -> {
            String s = p.toString().replace('\\', '/');
            return p.getFileName().toString().equals("CLAUDE.md")
                || s.endsWith(".claude/tools.json");
          })
          .toList();
    }
  }

  @Test
  void rootClaudeMdHasEveryRequiredTopic() throws IOException {
    String root = Files.readString(Path.of("CLAUDE.md"));
    for (String heading :
        List.of(
            "## Stack and versions",
            "## Maven commands",
            "## PGVector on Rancher Desktop",
            "## Spring AI configuration keys",
            "## Module map",
            "## Chunking defaults",
            "## Invariant",
            "## SimpleVectorStore fallback",
            "## Debugging tools",
            "## Security")) {
      assertThat(root).contains(heading);
    }
  }

  @Test
  void rootContainsTheInvariantVerbatim() throws IOException {
    assertThat(Files.readString(Path.of("CLAUDE.md")))
        .contains(INVARIANT)
        .contains("rag.chunking.chunk-size")
        .contains("512")
        .contains("50");
  }

  @Test
  void everyModuleClaudeMdExistsAndRepeatsTheInvariant() throws IOException {
    for (String module : List.of("ingestion", "retrieval", "generation", "devtools")) {
      Path file = Path.of("src/main/java/com/capstone/rag/" + module + "/CLAUDE.md");
      assertThat(file).exists();
      assertThat(Files.readString(file)).contains(INVARIANT);
    }
  }

  @Test
  void noSecretsInClaudeMdFilesOrToolsJson() throws IOException {
    for (Path file : guidanceFiles()) {
      assertThat(containsSecret(Files.readString(file))).as(file.toString()).isFalse();
    }
  }

  @Test
  void rejectsSeededSecret() {
    assertThat(containsSecret("password: hunter2")).isTrue();
    assertThat(containsSecret("password: ${POSTGRES_PASSWORD}")).isFalse();
    assertThat(containsSecret("api_key = abcdefghijklmnop1234")).isTrue();
  }
}
