package com.capstone.rag.support;

import com.capstone.rag.config.RagProperties;
import java.util.List;
import java.util.Map;
import org.springframework.util.unit.DataSize;

/** RagProperties with the application.yml values, for tests that build services by hand. */
public final class TestProperties {

  private static final int CHUNK_SIZE = 512;
  private static final int OVERLAP = 50;
  private static final int BOUNDARY_TOKENS = 50;
  private static final double DENSITY = 0.05;

  private TestProperties() {}

  public static RagProperties defaults() {
    return new RagProperties(
        new RagProperties.Embedding("gemini-embedding-001", 768),
        new RagProperties.Chunking(CHUNK_SIZE, OVERLAP),
        new RagProperties.Retrieval(5, 0.75),
        new RagProperties.Generation("gemini-2.5-flash", 0.1),
        new RagProperties.Devtools(1000, 20),
        new RagProperties.Ingestion(
            DataSize.ofMegabytes(20),
            10_000_000,
            100,
            Map.of("local-files", new RagProperties.Connector("filesystem")),
            new RagProperties.DefaultTags("default", "internal", List.of("kb-reader"))),
        new RagProperties.Security(BOUNDARY_TOKENS, DENSITY));
  }

  public static RagProperties withChunking(RagProperties p, int size, int overlap) {
    return new RagProperties(
        p.embedding(),
        new RagProperties.Chunking(size, overlap),
        p.retrieval(),
        p.generation(),
        p.devtools(),
        p.ingestion(),
        p.security());
  }

  public static RagProperties withIngestion(RagProperties p, RagProperties.Ingestion ingestion) {
    return new RagProperties(
        p.embedding(),
        p.chunking(),
        p.retrieval(),
        p.generation(),
        p.devtools(),
        ingestion,
        p.security());
  }

  public static RagProperties withSecurity(RagProperties p, int boundaryTokens, double density) {
    return new RagProperties(
        p.embedding(),
        p.chunking(),
        p.retrieval(),
        p.generation(),
        p.devtools(),
        p.ingestion(),
        new RagProperties.Security(boundaryTokens, density));
  }
}
