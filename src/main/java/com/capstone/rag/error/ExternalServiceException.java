package com.capstone.rag.error;

import java.util.List;
import org.springframework.http.HttpStatus;

/** 502 EXTERNAL_SERVICE_ERROR: an upstream (model provider, vector store call) failed. */
public class ExternalServiceException extends AppException {

  public ExternalServiceException(String message, Throwable cause) {
    super(HttpStatus.BAD_GATEWAY, "EXTERNAL_SERVICE_ERROR", message, List.of(), cause);
  }
}
