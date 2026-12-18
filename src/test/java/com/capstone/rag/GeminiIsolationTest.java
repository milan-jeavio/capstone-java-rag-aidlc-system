package com.capstone.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Enforces the invariant: only config/ may import Gemini client classes. */
class GeminiIsolationTest {

  private static final Pattern GEMINI_IMPORT =
      Pattern.compile(
          "import\\s+(static\\s+)?(com\\.google\\.genai|org\\.springframework\\.ai\\.google\\.genai)");

  static List<Path> violations(Path sourceRoot) {
    try (Stream<Path> files = Files.walk(sourceRoot)) {
      return files
          .filter(f -> f.toString().endsWith(".java"))
          .filter(f -> !isInConfigDirectory(sourceRoot, f))
          .filter(GeminiIsolationTest::importsGemini)
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static boolean isInConfigDirectory(Path root, Path file) {
    for (Path part : root.relativize(file)) {
      if (part.toString().equals("config")) {
        return true;
      }
    }
    return false;
  }

  private static boolean importsGemini(Path file) {
    try {
      return GEMINI_IMPORT.matcher(Files.readString(file)).find();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Test
  void noClassOutsideConfigImportsGeminiClients() {
    assertThat(violations(Path.of("src/main/java"))).isEmpty();
  }

  @Test
  void detectsAViolation(@TempDir Path tmp) throws IOException {
    String bad = "package foo;\nimport com.google.genai.Client;\nclass Bad {}\n";
    Path outside = tmp.resolve("foo/Bad.java");
    Path inside = tmp.resolve("config/Ok.java");
    Files.createDirectories(outside.getParent());
    Files.createDirectories(inside.getParent());
    Files.writeString(outside, bad);
    Files.writeString(inside, bad);

    assertThat(violations(tmp)).containsExactly(outside);
  }
}
