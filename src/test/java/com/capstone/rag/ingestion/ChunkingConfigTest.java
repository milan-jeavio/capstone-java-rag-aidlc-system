package com.capstone.rag.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.capstone.rag.config.RagProperties;
import com.capstone.rag.config.TokenizerConfig;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.tokenizer.TokenCountEstimator;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class ChunkingConfigTest {

  @Configuration
  @EnableConfigurationProperties(RagProperties.class)
  @ComponentScan({"com.capstone.rag.security", "com.capstone.rag.ingestion"})
  @Import(TokenizerConfig.class)
  static class TestConfig {}

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withUserConfiguration(TestConfig.class);

  private static List<Document> pageOf(String text) {
    return TestDocuments.withTags(
        List.of(new Document(text, Map.of("documentId", "d", "page", 1, "contentHash", "h"))));
  }

  private int maxTokens(ApplicationContext ctx, List<Document> chunks) {
    TokenCountEstimator estimator = ctx.getBean(TokenCountEstimator.class);
    return chunks.stream().mapToInt(c -> estimator.estimate(c.getText())).max().orElse(0);
  }

  @Test
  void newChunkSettingsApplyWithNoCodeChange() {
    String text = TestDocuments.words(3000);
    runner.run(ctx -> {
      assertThat(ctx).hasNotFailed();
      int max = maxTokens(ctx, ctx.getBean(ChunkingService.class).chunk(pageOf(text)));
      assertThat(max).isGreaterThan(256).isLessThanOrEqualTo(512);
    });
    runner
        .withPropertyValues("rag.chunking.chunk-size=256", "rag.chunking.overlap=20")
        .run(ctx -> {
          assertThat(ctx).hasNotFailed();
          List<Document> chunks = ctx.getBean(ChunkingService.class).chunk(pageOf(text));
          int max = maxTokens(ctx, chunks);
          assertThat(max).isGreaterThan(200).isLessThanOrEqualTo(256);
          TokenCountEstimator estimator = ctx.getBean(TokenCountEstimator.class);
          for (int i = 1; i < chunks.size(); i++) {
            int from = (int) chunks.get(i).getMetadata().get("startOffset");
            int to = (int) chunks.get(i - 1).getMetadata().get("endOffset");
            String overlap = text.substring(from, Math.max(from, to));
            assertThat(estimator.estimate(overlap)).isLessThanOrEqualTo(20);
          }
        });
  }
}
