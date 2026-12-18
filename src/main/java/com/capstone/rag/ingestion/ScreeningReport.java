package com.capstone.rag.ingestion;

import com.capstone.rag.security.InjectionCategory;
import com.capstone.rag.security.InjectionPatternLibrary;
import com.capstone.rag.security.SensitiveEntityType;
import java.util.Map;
import java.util.Set;

/** What screening found in one file: counts and types only, never text. */
public record ScreeningReport(
    Set<HiddenTextType> hiddenTextTypes,
    Map<InjectionCategory, Integer> textMatchesByCategory,
    Map<InjectionCategory, Integer> metadataMatchesByCategory,
    Map<SensitiveEntityType, Integer> redactionsByType,
    String patternLibraryVersion) {

  public ScreeningReport {
    hiddenTextTypes = Set.copyOf(hiddenTextTypes);
    textMatchesByCategory = Map.copyOf(textMatchesByCategory);
    metadataMatchesByCategory = Map.copyOf(metadataMatchesByCategory);
    redactionsByType = Map.copyOf(redactionsByType);
  }

  public static ScreeningReport empty() {
    return new ScreeningReport(
        Set.of(), Map.of(), Map.of(), Map.of(), InjectionPatternLibrary.VERSION);
  }
}
