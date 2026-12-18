package com.capstone.rag.security;

import java.util.Map;

/** The redacted text and how many values of each type were replaced. */
public record RedactionResult(String text, Map<SensitiveEntityType, Integer> countsByType) {

  public RedactionResult {
    countsByType = Map.copyOf(countsByType);
  }
}
