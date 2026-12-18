package com.capstone.rag.error;

import java.util.List;
import org.springframework.http.HttpStatus;

/** 409 CONFLICT. */
public class ConflictException extends AppException {

  public ConflictException(String message) {
    super(HttpStatus.CONFLICT, "CONFLICT", message, List.of(), null);
  }
}
