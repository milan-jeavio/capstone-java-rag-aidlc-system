package com.capstone.rag.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed, validated application settings bound to the {@code rag} prefix. */
@ConfigurationProperties("rag")
@Validated
public record RagProperties(
    @Valid @NotNull Embedding embedding,
    @Valid @NotNull Chunking chunking,
    @Valid @NotNull Retrieval retrieval,
    @Valid @NotNull Generation generation,
    @Valid @NotNull Devtools devtools) {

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
}
