package com.capstone.rag.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class RagPropertiesTest {

  @Configuration
  @EnableConfigurationProperties(RagProperties.class)
  static class TestConfig {}

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withUserConfiguration(TestConfig.class);

  @Test
  void defaultsBindFromApplicationYml() {
    runner.run(context -> {
      assertThat(context).hasNotFailed();
      RagProperties p = context.getBean(RagProperties.class);
      assertThat(p.embedding().model()).isEqualTo("gemini-embedding-001");
      assertThat(p.embedding().dimensions()).isEqualTo(768);
      assertThat(p.chunking().chunkSize()).isEqualTo(512);
      assertThat(p.chunking().overlap()).isEqualTo(50);
      assertThat(p.retrieval().topK()).isEqualTo(5);
      assertThat(p.retrieval().similarityThreshold()).isEqualTo(0.75);
      assertThat(p.generation().model()).isEqualTo("gemini-2.5-flash");
      assertThat(p.generation().temperature()).isEqualTo(0.1);
      assertThat(p.devtools().maxQueryLength()).isEqualTo(1000);
      assertThat(p.devtools().maxTopK()).isEqualTo(20);
    });
  }

  @Test
  void rejectsZeroDimensions() {
    assertFailsWith("rag.embedding.dimensions=0", "rag.embedding.dimensions");
  }

  @Test
  void rejectsDimensionsAbove2000() {
    assertFailsWith("rag.embedding.dimensions=2001", "rag.embedding.dimensions");
  }

  @Test
  void rejectsOverlapNotBelowChunkSize() {
    assertFailsWith("rag.chunking.overlap=512", "overlap");
  }

  @Test
  void rejectsBlankEmbeddingModel() {
    assertFailsWith("rag.embedding.model=", "rag.embedding.model");
  }

  private void assertFailsWith(String property, String expectedInMessage) {
    runner
        .withPropertyValues(property)
        .run(context -> {
          assertThat(context).hasFailed();
          assertThat(context.getStartupFailure()).hasStackTraceContaining(expectedInMessage);
        });
  }
}
