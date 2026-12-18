package com.capstone.rag.ingestion;

import java.util.List;

/** Files from one allow-listed connector. {@code tags} is optional; defaults apply when null. */
public record IngestionBatch(String connectorId, AccessTags tags, List<IngestionFile> files) {

  public IngestionBatch {
    files = files == null ? List.of() : List.copyOf(files);
  }
}
