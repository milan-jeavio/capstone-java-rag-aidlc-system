package com.capstone.rag.error;

import java.util.List;
import org.springframework.http.HttpStatus;

/** 400 VALIDATION_ERROR. */
public class ValidationException extends AppException {

  public ValidationException(String message, List<FieldIssue> details) {
    super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message, details, null);
  }
}
