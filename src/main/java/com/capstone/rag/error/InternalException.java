package com.capstone.rag.error;

import java.util.List;
import org.springframework.http.HttpStatus;

/** 500 INTERNAL_ERROR. */
public class InternalException extends AppException {

  public InternalException(String message) {
    this(message, null);
  }

  public InternalException(String message, Throwable cause) {
    super(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", message, List.of(), cause);
  }
}
