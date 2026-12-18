package com.capstone.rag.security;

import java.util.List;

/** The hits found in one text, with the token counts needed for the density check. */
public record InjectionScanResult(
    List<InjectionMatch> matches, int matchedTokenCount, int totalTokenCount) {

  public InjectionScanResult {
    matches = List.copyOf(matches);
  }

  public boolean hasStrongMatch() {
    return matches.stream().anyMatch(InjectionMatch::isStrong);
  }

  /** Matched tokens over all tokens; 0 when the text has no tokens. */
  public double density() {
    return totalTokenCount == 0 ? 0.0 : (double) matchedTokenCount / totalTokenCount;
  }
}
