package com.capstone.rag.ingestion;

import java.util.List;

/** One outcome per file, in batch order. */
public record IngestionBatchResult(List<FileOutcome> outcomes) {

  public IngestionBatchResult {
    outcomes = List.copyOf(outcomes);
  }
}
