package com.capstone.rag.error;

import java.util.List;
import org.springframework.http.HttpStatus;

/** 404 NOT_FOUND. */
public class NotFoundException extends AppException {

  public NotFoundException(String message) {
    super(HttpStatus.NOT_FOUND, "NOT_FOUND", message, List.of(), null);
  }
}
