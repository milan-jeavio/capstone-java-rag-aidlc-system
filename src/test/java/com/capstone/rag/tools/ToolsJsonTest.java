package com.capstone.rag.tools;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class ToolsJsonTest {

  private static final Path TOOLS = Path.of(".claude/tools.json");

  private static String json() throws IOException {
    return Files.readString(TOOLS);
  }

  private static List<String> commands() throws IOException {
    return JsonPath.read(json(), "$.tools[*].command");
  }

  @Test
  void declaresExactlyTheThreeTools() throws IOException {
    List<String> names = JsonPath.read(json(), "$.tools[*].name");
    assertThat(names)
        .containsExactly("check_pgvector", "query_vectors", "get_embedding_model_info");
  }

  @Test
  void everyCommandPointsAtAnExistingScript() throws IOException {
    for (String command : commands()) {
      assertThat(command).startsWith("bash ");
      assertThat(Path.of(command.substring("bash ".length()))).exists();
    }
  }

  @Test
  void queryVectorsArgs() throws IOException {
    List<Map<String, Object>> args =
        JsonPath.read(json(), "$.tools[?(@.name=='query_vectors')].args[*]");
    Map<String, Object> query = args.get(0);
    Map<String, Object> topK = args.get(1);
    assertThat(query).containsEntry("name", "query").containsEntry("required", true);
    assertThat(topK)
        .containsEntry("name", "topK")
        .containsEntry("required", false)
        .containsEntry("default", 5);
  }

  @Test
  void everyScriptHasValidBashSyntax() throws Exception {
    Assumptions.assumeTrue(bashAvailable(), "bash is not on PATH");
    for (String command : commands()) {
      String script = command.substring("bash ".length());
      Process process = new ProcessBuilder("bash", "-n", script).redirectErrorStream(true).start();
      String output = new String(process.getInputStream().readAllBytes());
      assertThat(process.waitFor()).as("bash -n %s: %s", script, output).isZero();
    }
  }

  private static boolean bashAvailable() {
    try {
      Process p = new ProcessBuilder("bash", "--version").redirectErrorStream(true).start();
      p.getInputStream().readAllBytes();
      return p.waitFor() == 0;
    } catch (IOException | InterruptedException e) {
      return false;
    }
  }
}
