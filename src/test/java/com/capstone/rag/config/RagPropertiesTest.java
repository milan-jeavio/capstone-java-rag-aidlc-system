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
      assertThat(p.ingestion().maxFileSize().toBytes()).isEqualTo(20L * 1024 * 1024);
      assertThat(p.ingestion().maxExtractedCharacters()).isEqualTo(10_000_000);
      assertThat(p.ingestion().maxBatchFiles()).isEqualTo(100);
      assertThat(p.ingestion().connectors()).containsOnlyKeys("local-files");
      assertThat(p.ingestion().connectors().get("local-files").origin()).isEqualTo("filesystem");
      assertThat(p.ingestion().defaultTags().tenantId()).isEqualTo("default");
      assertThat(p.ingestion().defaultTags().sensitivityLabel()).isEqualTo("internal");
      assertThat(p.ingestion().defaultTags().allowedRoles()).containsExactly("kb-reader");
      assertThat(p.security().boundaryScanTokens()).isEqualTo(50);
      assertThat(p.security().injectionDensityThreshold()).isEqualTo(0.05);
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

  @Test
  void rejectsZeroMaxFileSize() {
    assertFailsWith("rag.ingestion.max-file-size=0", "max-file-size");
  }

  @Test
  void rejectsZeroMaxExtractedCharacters() {
    assertFailsWith("rag.ingestion.max-extracted-characters=0", "maxExtractedCharacters");
  }

  @Test
  void rejectsZeroMaxBatchFiles() {
    assertFailsWith("rag.ingestion.max-batch-files=0", "maxBatchFiles");
  }

  @Test
  void rejectsBlankConnectorOrigin() {
    assertFailsWith("rag.ingestion.connectors.local-files.origin=", "origin");
  }

  @Test
  void rejectsBlankDefaultTenant() {
    assertFailsWith("rag.ingestion.default-tags.tenant-id=", "tenantId");
  }

  @Test
  void rejectsEmptyDefaultRoles() {
    assertFailsWith("rag.ingestion.default-tags.allowed-roles=", "allowedRoles");
  }

  @Test
  void rejectsZeroBoundaryScanTokens() {
    assertFailsWith("rag.security.boundary-scan-tokens=0", "boundaryScanTokens");
  }

  @Test
  void rejectsZeroDensityThreshold() {
    assertFailsWith("rag.security.injection-density-threshold=0", "injectionDensityThreshold");
  }

  @Test
  void rejectsDensityThresholdAboveOne() {
    assertFailsWith("rag.security.injection-density-threshold=1.5", "injectionDensityThreshold");
  }

  @Test
  void rejectsAnEmptyConnectorMap() {
    var tags = new RagProperties.DefaultTags("t", "internal", java.util.List.of("r"));
    var ingestion =
        new RagProperties.Ingestion(
            org.springframework.util.unit.DataSize.ofBytes(1), 1, 1, java.util.Map.of(), tags);
    try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
      var violations = factory.getValidator().validate(ingestion);
      assertThat(violations).hasSize(1);
      assertThat(violations.iterator().next().getPropertyPath().toString()).isEqualTo("connectors");
    }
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
