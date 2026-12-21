package com.capstone.rag.ingestion;

import com.capstone.rag.config.RagProperties;
import com.capstone.rag.security.InjectionScanner;
import com.capstone.rag.security.SensitiveDataRedactor;
import com.capstone.rag.security.TextNormalizer;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;
import org.springframework.ai.tokenizer.TokenCountEstimator;

/** Builds the whole ingestion object graph by hand, with the real token estimator. */
final class IngestionFixture {

  private IngestionFixture() {}

  static IngestionBatchService batchService(RagProperties properties) {
    TokenCountEstimator estimator = new JTokkitTokenCountEstimator();
    var scanner = new InjectionScanner(new TextNormalizer(), estimator);
    var screener =
        new DocumentScreener(
            scanner, new SensitiveDataRedactor(), new HiddenTextDetector(properties));
    var loader = new DocumentLoaderService(properties, screener);
    var chunker =
        new ChunkingService(
            properties, estimator, new ChunkScreener(properties, scanner, estimator));
    return new IngestionBatchService(properties, loader, chunker, new IngestionAuditLogger());
  }
}
