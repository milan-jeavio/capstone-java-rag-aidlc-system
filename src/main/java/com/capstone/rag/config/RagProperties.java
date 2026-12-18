package com.capstone.rag.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/** Typed, validated application settings bound to the {@code rag} prefix. */
@ConfigurationProperties("rag")
@Validated
public record RagProperties(
    @Valid @NotNull Embedding embedding,
    @Valid @NotNull Chunking chunking,
    @Valid @NotNull Retrieval retrieval,
    @Valid @NotNull Generation generation,
    @Valid @NotNull Devtools devtools,
    @Valid @NotNull Ingestion ingestion,
    @Valid @NotNull Security security) {

  /** Embedding model name and vector size (2000 is the HNSW index limit). */
  public record Embedding(@NotBlank String model, @Min(1) @Max(2000) int dimensions) {}

  public record Chunking(@Positive int chunkSize, @PositiveOrZero int overlap) {
    @AssertTrue(message = "overlap must be smaller than chunk-size")
    public boolean isOverlapBelowChunkSize() {
      return overlap < chunkSize;
    }
  }

  public record Retrieval(
      @Positive int topK, @DecimalMin("0.0") @DecimalMax("1.0") double similarityThreshold) {}

  public record Generation(
      @NotBlank String model, @DecimalMin("0.0") @DecimalMax("2.0") double temperature) {}

  public record Devtools(@Positive int maxQueryLength, @Positive int maxTopK) {}

  /** Ingestion limits, the connector allowlist (RAG-02) and the default access tags (RAG-04). */
  public record Ingestion(
      @NotNull DataSize maxFileSize,
      @Positive int maxExtractedCharacters,
      @Positive int maxBatchFiles,
      @NotEmpty Map<@NotBlank String, @Valid Connector> connectors,
      @Valid @NotNull DefaultTags defaultTags) {

    @AssertTrue(message = "max-file-size must be at least 1 byte")
    public boolean isMaxFileSizeAtLeastOneByte() {
      return maxFileSize == null || maxFileSize.toBytes() >= 1;
    }
  }

  public record Connector(@NotBlank String origin) {}

  public record DefaultTags(
      @NotBlank String tenantId,
      @NotBlank String sensitivityLabel,
      @NotEmpty List<@NotBlank String> allowedRoles) {}

  /** Injection screening settings: boundary span (RAG-10) and density threshold (RAG-11). */
  public record Security(
      @Positive int boundaryScanTokens,
      @DecimalMin(value = "0.0", inclusive = false) @DecimalMax("1.0")
          double injectionDensityThreshold) {}
}
