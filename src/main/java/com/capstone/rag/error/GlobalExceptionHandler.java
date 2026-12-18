package com.capstone.rag.error;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Maps every error, Spring MVC's own included, to the org error envelope. Never leaks internals.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception ex,
      Object body,
      HttpHeaders headers,
      HttpStatusCode statusCode,
      WebRequest request) {
    return respond(
        statusCode, headers, standardCode(statusCode), standardMessage(statusCode), List.of(), ex);
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<FieldIssue> details =
        ex.getBindingResult().getFieldErrors().stream()
            .map(e -> new FieldIssue(e.getField(), safe(e.getDefaultMessage())))
            .toList();
    return respond(status, headers, "VALIDATION_ERROR", standardMessage(status), details, ex);
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  protected ResponseEntity<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
    List<FieldIssue> details = List.of(new FieldIssue(ex.getName(), "has an invalid value"));
    return respond(
        HttpStatus.BAD_REQUEST,
        null,
        "VALIDATION_ERROR",
        standardMessage(HttpStatus.BAD_REQUEST),
        details,
        ex);
  }

  @ExceptionHandler(AppException.class)
  protected ResponseEntity<Object> handleApp(AppException ex) {
    return respond(ex.status(), null, ex.code(), ex.getMessage(), ex.details(), ex);
  }

  @ExceptionHandler(Exception.class)
  protected ResponseEntity<Object> handleUnexpected(Exception ex) {
    return respond(
        HttpStatus.INTERNAL_SERVER_ERROR,
        null,
        "INTERNAL_ERROR",
        "An internal error occurred.",
        List.of(),
        ex);
  }

  private ResponseEntity<Object> respond(
      HttpStatusCode status,
      HttpHeaders headers,
      String code,
      String message,
      List<FieldIssue> details,
      Exception ex) {
    if (status.is5xxServerError()) {
      // The exception (with its cause) goes to the log only, never into the response.
      log.error("Request failed with {} {}", status.value(), code, ex);
    } else {
      log.warn(
          "Request rejected with {} {}: {}", status.value(), code, ex.getClass().getSimpleName());
    }
    return ResponseEntity.status(status)
        .headers(headers == null ? new HttpHeaders() : headers)
        .body(ErrorEnvelope.of(code, message, details));
  }

  private static String safe(String text) {
    return text == null ? "is invalid" : text;
  }

  private static String standardCode(HttpStatusCode status) {
    return switch (status.value()) {
      case 400 -> "VALIDATION_ERROR";
      case 404 -> "NOT_FOUND";
      case 405 -> "METHOD_NOT_ALLOWED";
      case 406 -> "NOT_ACCEPTABLE";
      case 415 -> "UNSUPPORTED_MEDIA_TYPE";
      default -> status.is4xxClientError() ? "BAD_REQUEST" : "INTERNAL_ERROR";
    };
  }

  private static String standardMessage(HttpStatusCode status) {
    return switch (status.value()) {
      case 400 -> "The request is invalid.";
      case 404 -> "The requested resource was not found.";
      case 405 -> "The HTTP method is not supported for this resource.";
      case 406 -> "The requested response format is not acceptable.";
      case 415 -> "The request content type is not supported.";
      default ->
          status.is4xxClientError()
              ? "The request could not be processed."
              : "An internal error occurred.";
    };
  }
}
