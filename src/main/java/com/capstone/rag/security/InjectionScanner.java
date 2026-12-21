package com.capstone.rag.security;

import java.util.ArrayList;
import java.util.BitSet;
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
    BitSet strongCovered = new BitSet(normalized.length());
    collect(normalized, InjectionPatternLibrary.STRONG, true, strongCovered, matches);
    collect(normalized, InjectionPatternLibrary.SIGNALS, false, strongCovered, matches);
    int matchedTokens = matches.stream().mapToInt(InjectionMatch::tokenCount).sum();
    return new InjectionScanResult(matches, matchedTokens, estimator.estimate(normalized));
  }

  private void collect(
      String normalized,
      List<InjectionPatternLibrary.Signature> signatures,
      boolean strong,
      BitSet strongCovered,
      List<InjectionMatch> matches) {
    for (InjectionPatternLibrary.Signature signature : signatures) {
      Matcher matcher = signature.pattern().matcher(normalized);
      while (matcher.find()) {
        if (strong) {
          strongCovered.set(matcher.start(), matcher.end());
        } else if (!strongCovered.get(matcher.start(), matcher.end()).isEmpty()) {
          continue;
        }
        int tokens = estimator.estimate(matcher.group());
        matches.add(new InjectionMatch(signature.id(), signature.category(), strong, tokens));
      }
    }
  }
}
