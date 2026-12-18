package com.capstone.rag.ingestion;

import java.util.List;
import org.springframework.ai.document.Document;

/** The result for one file: its chunks when {@code CHUNKED}, reason codes otherwise. */
public record FileOutcome(
    String documentId,
    String documentName,
    FileStatus status,
    List<Document> chunks,
    List<String> reasonCodes) {

  public FileOutcome {
    chunks = chunks == null ? List.of() : List.copyOf(chunks);
    reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes);
  }
}
