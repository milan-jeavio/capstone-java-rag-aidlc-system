package com.capstone.rag.ingestion;

/** Input of one audit record. {@code contentHash} and {@code report} are null when unknown. */
record AuditEntry(
    String connectorId, FileOutcome outcome, String contentHash, ScreeningReport report) {}
