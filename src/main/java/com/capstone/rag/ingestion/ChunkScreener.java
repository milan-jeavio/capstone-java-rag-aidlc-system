package com.capstone.rag.ingestion;

import com.capstone.rag.config.RagProperties;
import com.capstone.rag.security.InjectionScanResult;
import com.capstone.rag.security.InjectionScanner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.ai.document.Document;
import org.springframework.ai.tokenizer.TokenCountEstimator;
import org.springframework.stereotype.Component;

/**
 * Screens finished chunks (RAG-04, RAG-06, RAG-10, RAG-11): access tags, a strong injection phrase
 * inside a chunk, injection density, and a phrase split across a chunk boundary.
 */
@Component
final class ChunkScreener {

  private final RagProperties properties;
  private final InjectionScanner scanner;
  private final TokenCountEstimator estimator;

  ChunkScreener(RagProperties properties, InjectionScanner scanner, TokenCountEstimator estimator) {
    this.properties = properties;
    this.scanner = scanner;
    this.estimator = estimator;
  }

  /** The distinct reason codes found, in a fixed order; empty means the chunks are clean. */
  List<ReasonCode> screen(List<Document> chunks) {
    Set<ReasonCode> found = EnumSet.noneOf(ReasonCode.class);
    for (Document chunk : chunks) {
      screenChunk(chunk, found);
    }
    if (screenBoundaries(chunks)) {
      found.add(ReasonCode.INJECTION_BOUNDARY);
    }
    List<ReasonCode> ordered = new ArrayList<>();
    for (ReasonCode code :
        List.of(
            ReasonCode.MISSING_ACCESS_TAG,
            ReasonCode.INJECTION_CHUNK,
            ReasonCode.INJECTION_DENSITY,
            ReasonCode.INJECTION_BOUNDARY)) {
      if (found.contains(code)) {
        ordered.add(code);
      }
    }
    return ordered;
  }

  private void screenChunk(Document chunk, Set<ReasonCode> found) {
    if (!hasAccessTags(chunk.getMetadata())) {
      found.add(ReasonCode.MISSING_ACCESS_TAG);
    }
    InjectionScanResult result = scanner.scan(chunk.getText());
    if (result.hasStrongMatch()) {
      found.add(ReasonCode.INJECTION_CHUNK);
    }
    if (result.density() > properties.security().injectionDensityThreshold()) {
      found.add(ReasonCode.INJECTION_DENSITY);
    }
  }

  private boolean hasAccessTags(Map<String, Object> metadata) {
    return isNonBlank(metadata.get("tenantId"))
        && isNonBlank(metadata.get("sensitivityLabel"))
        && metadata.get("allowedRoles") instanceof List<?> roles
        && !roles.isEmpty();
  }

  private boolean isNonBlank(Object value) {
    return value instanceof String text && !text.isBlank();
  }

  private boolean screenBoundaries(List<Document> chunks) {
    int span = properties.security().boundaryScanTokens();
    for (int i = 0; i + 1 < chunks.size(); i++) {
      String joined =
          tail(chunks.get(i).getText(), span) + " " + head(chunks.get(i + 1).getText(), span);
      if (scanner.scan(joined).hasStrongMatch()) {
        return true;
      }
    }
    return false;
  }

  /** The longest run of whole trailing words that fits the token limit. */
  private String tail(String text, int limit) {
    String[] words = words(text);
    int low = 0;
    int high = words.length;
    while (low < high) {
      int mid = (low + high + 1) / 2;
      if (fits(Arrays.copyOfRange(words, words.length - mid, words.length), limit)) {
        low = mid;
      } else {
        high = mid - 1;
      }
    }
    return String.join(" ", Arrays.copyOfRange(words, words.length - low, words.length));
  }

  /** The longest run of whole leading words that fits the token limit. */
  private String head(String text, int limit) {
    String[] words = words(text);
    int low = 0;
    int high = words.length;
    while (low < high) {
      int mid = (low + high + 1) / 2;
      if (fits(Arrays.copyOfRange(words, 0, mid), limit)) {
        low = mid;
      } else {
        high = mid - 1;
      }
    }
    return String.join(" ", Arrays.copyOfRange(words, 0, low));
  }

  private boolean fits(String[] words, int limit) {
    return estimator.estimate(String.join(" ", words)) <= limit;
  }

  private String[] words(String text) {
    String trimmed = text == null ? "" : text.trim();
    return trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
  }
}
