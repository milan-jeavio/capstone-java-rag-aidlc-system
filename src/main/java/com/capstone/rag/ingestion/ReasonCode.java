package com.capstone.rag.ingestion;

/** Why a file was skipped or quarantined. Codes only; they never carry document content. */
public enum ReasonCode {
  UNSUPPORTED_TYPE,
  TOO_LARGE,
  TEXT_LIMIT_EXCEEDED,
  PARSE_FAILED,
  EMPTY,
  SOURCE_MISMATCH,
  CHECKSUM_MISMATCH,
  INTERNAL_ERROR,
  INJECTION_TEXT,
  INJECTION_METADATA,
  HIDDEN_TEXT,
  MISSING_ACCESS_TAG,
  INJECTION_CHUNK,
  INJECTION_DENSITY,
  INJECTION_BOUNDARY
}
