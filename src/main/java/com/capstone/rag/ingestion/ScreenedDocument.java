package com.capstone.rag.ingestion;

import java.util.List;

/** Cleaned and redacted page texts (same size and order as the parsed pages) and the report. */
record ScreenedDocument(List<String> pageTexts, ScreeningReport report) {}
