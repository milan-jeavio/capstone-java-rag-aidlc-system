package com.capstone.rag.error;

import com.capstone.rag.ingestion.ReasonCode;
import com.capstone.rag.ingestion.ScreeningReport;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * A document held for human review (422). The message is generic on purpose: the reason codes are
 * for the audit record, not for the caller.
 */
public class DocumentQuarantinedException extends AppException {

  private final List<ReasonCode> reasons;
  private final ScreeningReport report;
  private final String contentHash;

  public DocumentQuarantinedException(
      List<ReasonCode> reasons, ScreeningReport report, String contentHash) {
    super(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "DOCUMENT_QUARANTINED",
        "The document was held for review.",
        List.of(),
        null);
    this.reasons = List.copyOf(reasons);
    this.report = report;
    this.contentHash = contentHash;
  }

  public List<ReasonCode> reasons() {
    return reasons;
  }

  public ScreeningReport report() {
    return report;
  }

  public String contentHash() {
    return contentHash;
  }

  public DocumentQuarantinedException withContentHash(String hash) {
    return new DocumentQuarantinedException(reasons, report, hash);
  }
}
