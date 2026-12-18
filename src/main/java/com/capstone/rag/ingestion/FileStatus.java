package com.capstone.rag.ingestion;

/** What happened to one file of a batch. */
public enum FileStatus {
  CHUNKED,
  SKIPPED,
  QUARANTINED
}
