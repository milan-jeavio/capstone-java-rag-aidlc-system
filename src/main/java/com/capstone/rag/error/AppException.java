package com.capstone.rag.error;

import java.util.List;
import org.springframework.http.HttpStatus;

/** Base of the application's error hierarchy: carries the HTTP status, code and field details. */
public class AppException extends RuntimeException {

  private final HttpStatus status;
  private final String code;
  private final List<FieldIssue> details;

  public AppException(
      HttpStatus status, String code, String message, List<FieldIssue> details, Throwable cause) {
    super(message, cause);
    this.status = status;
    this.code = code;
    this.details = details == null ? List.of() : List.copyOf(details);
  }

  public HttpStatus status() {
    return status;
  }

  public String code() {
    return code;
  }

  public List<FieldIssue> details() {
    return details;
  }
}
