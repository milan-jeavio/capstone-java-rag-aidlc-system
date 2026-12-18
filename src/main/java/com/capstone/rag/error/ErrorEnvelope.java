package com.capstone.rag.error;

import com.capstone.rag.web.Meta;
import com.capstone.rag.web.RequestIdFilter;
import java.util.List;

/** Error envelope: {@code { "error": {...}, "meta": { "requestId": "..." } }}. */
public record ErrorEnvelope(ErrorBody error, Meta meta) {

  public static ErrorEnvelope of(String code, String message, List<FieldIssue> details) {
    return new ErrorEnvelope(
        new ErrorBody(code, message, details), new Meta(RequestIdFilter.currentRequestId()));
  }
}
