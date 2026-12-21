package com.capstone.rag.ingestion;

import com.capstone.rag.error.FieldIssue;
import com.capstone.rag.error.ValidationException;
import java.util.List;

/** A file that cannot be ingested (400). The message and details carry the reason code only. */
public class DocumentSkippedException extends ValidationException {

  private final ReasonCode reason;

  public DocumentSkippedException(ReasonCode reason, Throwable cause) {
    super(
        "The document was skipped: " + reason,
        List.of(new FieldIssue("file", reason.name())),
        cause);
    this.reason = reason;
  }

  public ReasonCode reason() {
    return reason;
  }
}
