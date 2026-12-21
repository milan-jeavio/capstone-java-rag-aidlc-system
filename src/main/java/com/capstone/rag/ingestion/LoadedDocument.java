package com.capstone.rag.ingestion;

import java.util.List;
import org.springframework.ai.document.Document;

/** The screened, redacted pages of one file, with its content hash and screening report. */
public record LoadedDocument(List<Document> pages, String contentHash, ScreeningReport report) {

  public LoadedDocument {
    pages = List.copyOf(pages);
  }
}
