package com.capstone.rag.ingestion;

import com.capstone.rag.config.RagProperties;
import com.capstone.rag.error.DocumentQuarantinedException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.ai.document.Document;
import org.springframework.ai.tokenizer.TokenCountEstimator;
import org.springframework.stereotype.Service;

/**
 * Splits pages into word-aligned windows of at most {@code chunk-size} tokens that overlap by at
 * most {@code overlap} tokens. Chunks never span pages and carry exact character offsets into their
 * page text. Finished chunks are screened; one flagged chunk quarantines the document.
 */
@Service
public class ChunkingService {

  private static final Pattern WORD = Pattern.compile("\\S+");

  /** A window, as character offsets into the page text. */
  private record Span(int start, int end) {}

  private final TokenCountEstimator estimator;
  private final ChunkScreener screener;
  private final int chunkSize;
  private final int overlap;

  public ChunkingService(
      RagProperties properties, TokenCountEstimator estimator, ChunkScreener screener) {
    this.estimator = estimator;
    this.screener = screener;
    this.chunkSize = properties.chunking().chunkSize();
    this.overlap = properties.chunking().overlap();
  }

  public List<Document> chunk(List<Document> documents) {
    List<Document> chunks = new ArrayList<>();
    for (Document page : documents) {
      String text = page.getText();
      if (text == null || text.isBlank()) {
        continue;
      }
      for (Span span : windows(text)) {
        chunks.add(chunkOf(page, text, span, chunks.size()));
      }
    }
    List<ReasonCode> reasons = screener.screen(chunks);
    if (!reasons.isEmpty()) {
      throw new DocumentQuarantinedException(reasons, null, contentHashOf(documents));
    }
    return chunks;
  }

  private String contentHashOf(List<Document> documents) {
    Object hash = documents.isEmpty() ? null : documents.get(0).getMetadata().get("contentHash");
    return hash == null ? null : hash.toString();
  }

  private Document chunkOf(Document page, String text, Span span, int index) {
    Map<String, Object> metadata = new LinkedHashMap<>(page.getMetadata());
    metadata.put("chunkIndex", index);
    metadata.put("startOffset", span.start());
    metadata.put("endOffset", span.end());
    return Document.builder()
        .text(text.substring(span.start(), span.end()))
        .metadata(metadata)
        .build();
  }

  private List<Span> windows(String text) {
    List<Span> words = new ArrayList<>();
    Matcher matcher = WORD.matcher(text);
    while (matcher.find()) {
      words.add(new Span(matcher.start(), matcher.end()));
    }
    List<Span> windows = new ArrayList<>();
    int i = 0;
    while (i < words.size()) {
      int j = lastFittingWord(text, words, i);
      if (j < i) {
        windows.addAll(hardSplit(text, words.get(i)));
        i++;
        continue;
      }
      windows.add(new Span(words.get(i).start(), words.get(j).end()));
      if (j == words.size() - 1) {
        break;
      }
      i = nextStart(text, words, i, j);
    }
    return windows;
  }

  /**
   * Largest word index whose window from word {@code from} fits the chunk size, or -1. Every word
   * costs at least one token, so a window never holds more than {@code chunkSize} words and the
   * search never measures more than one window.
   */
  private int lastFittingWord(String text, List<Span> words, int from) {
    int low = from - 1;
    int high = Math.min(words.size() - 1, from + chunkSize - 1);
    while (low < high) {
      int mid = (low + high + 1) / 2;
      if (tokens(text, words.get(from).start(), words.get(mid).end()) <= chunkSize) {
        low = mid;
      } else {
        high = mid - 1;
      }
    }
    return low;
  }

  /**
   * The first word of the next window: the longest word-aligned tail of at most {@code overlap}.
   */
  private int nextStart(String text, List<Span> words, int i, int j) {
    int low = i + 1;
    int high = j + 1;
    while (low < high) {
      int mid = (low + high) / 2;
      if (tokens(text, words.get(mid).start(), words.get(j).end()) <= overlap) {
        high = mid;
      } else {
        low = mid + 1;
      }
    }
    boolean noProgress = low <= j && lastFittingWord(text, words, low) <= j;
    return noProgress ? j + 1 : low;
  }

  /** Cuts one over-long word into pieces that fit, never inside a surrogate pair. */
  private List<Span> hardSplit(String text, Span word) {
    List<Span> pieces = new ArrayList<>();
    int pos = word.start();
    while (pos < word.end()) {
      int end = longestFit(text, pos, word.end());
      pieces.add(new Span(pos, end));
      pos = end;
    }
    return pieces;
  }

  /** Grows the probe by doubling, so the cost follows the piece that fits, not the whole word. */
  private int longestFit(String text, int pos, int limit) {
    int low = pos;
    int high = Math.min(limit, pos + chunkSize);
    while (high < limit && tokens(text, pos, safeEnd(text, pos, high)) <= chunkSize) {
      low = high;
      high = (int) Math.min(limit, pos + 2L * (high - pos));
    }
    while (low < high) {
      int mid = (low + high + 1) / 2;
      if (tokens(text, pos, safeEnd(text, pos, mid)) <= chunkSize) {
        low = mid;
      } else {
        high = mid - 1;
      }
    }
    int end = safeEnd(text, pos, low);
    return end > pos ? end : pos + Character.charCount(text.codePointAt(pos));
  }

  private int safeEnd(String text, int pos, int end) {
    boolean splitsPair =
        end > pos
            && end < text.length()
            && Character.isHighSurrogate(text.charAt(end - 1))
            && Character.isLowSurrogate(text.charAt(end));
    return splitsPair ? end - 1 : end;
  }

  private int tokens(String text, int from, int to) {
    return estimator.estimate(text.substring(from, to));
  }
}
