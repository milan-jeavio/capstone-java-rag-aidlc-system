package com.capstone.rag.security;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import org.springframework.ai.tokenizer.TokenCountEstimator;
import org.springframework.stereotype.Component;

/** Scans a text for injection signatures after normalizing it. Matches never hold text. */
@Component
public final class InjectionScanner {

  private final TextNormalizer normalizer;
  private final TokenCountEstimator estimator;

  public InjectionScanner(TextNormalizer normalizer, TokenCountEstimator estimator) {
    this.normalizer = normalizer;
    this.estimator = estimator;
  }

  public InjectionScanResult scan(String text) {
    String normalized = normalizer.normalize(text);
    List<InjectionMatch> matches = new ArrayList<>();
    List<int[]> strongRanges = new ArrayList<>();
    collect(normalized, InjectionPatternLibrary.STRONG, true, strongRanges, matches);
    collect(normalized, InjectionPatternLibrary.SIGNALS, false, strongRanges, matches);
    int matchedTokens = matches.stream().mapToInt(InjectionMatch::tokenCount).sum();
    return new InjectionScanResult(matches, matchedTokens, estimator.estimate(normalized));
  }

  private void collect(
      String normalized,
      List<InjectionPatternLibrary.Signature> signatures,
      boolean strong,
      List<int[]> strongRanges,
      List<InjectionMatch> matches) {
    for (InjectionPatternLibrary.Signature signature : signatures) {
      Matcher matcher = signature.pattern().matcher(normalized);
      while (matcher.find()) {
        if (!strong && overlaps(strongRanges, matcher.start(), matcher.end())) {
          continue;
        }
        if (strong) {
          strongRanges.add(new int[] {matcher.start(), matcher.end()});
        }
        int tokens = estimator.estimate(matcher.group());
        matches.add(new InjectionMatch(signature.id(), signature.category(), strong, tokens));
      }
    }
  }

  private boolean overlaps(List<int[]> ranges, int start, int end) {
    return ranges.stream().anyMatch(r -> start < r[1] && r[0] < end);
  }
}
