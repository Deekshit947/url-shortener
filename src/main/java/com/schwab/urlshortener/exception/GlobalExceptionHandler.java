package com.schwab.urlshortener.exception;

import com.schwab.urlshortener.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import lombok.extern.slf4j.Slf4j;

/**
 * Centralizes exception-to-HTTP-status mapping so controllers stay free of try/catch
 * boilerplate. Every error response follows the same {@link ErrorResponse} shape.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

  @ExceptionHandler(UrlNotFoundException.class)
  public ResponseEntity<ErrorResponse> handleNotFound(
      UrlNotFoundException ex, HttpServletRequest req) {
    return build(HttpStatus.NOT_FOUND, ex.getMessage(), req);
  }

  @ExceptionHandler(UrlExpiredException.class)
  public ResponseEntity<ErrorResponse> handleExpired(
      UrlExpiredException ex, HttpServletRequest req) {
    return build(HttpStatus.GONE, ex.getMessage(), req);
  }

  @ExceptionHandler(CustomCodeTakenException.class)
  public ResponseEntity<ErrorResponse> handleTaken(
      CustomCodeTakenException ex, HttpServletRequest req) {
    return build(HttpStatus.CONFLICT, ex.getMessage(), req);
  }

  @ExceptionHandler(RateLimitExceededException.class)
  public ResponseEntity<ErrorResponse> handleRateLimit(
      RateLimitExceededException ex, HttpServletRequest req) {
    return build(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), req);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ErrorResponse> handleValidation(
      MethodArgumentNotValidException ex, HttpServletRequest req) {
    String message =
        ex.getBindingResult().getFieldErrors().stream()
            .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
            .reduce((a, b) -> a + "; " + b)
            .orElse("Validation failed");
    return build(HttpStatus.BAD_REQUEST, message, req);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<ErrorResponse> handleIllegalArgument(
      IllegalArgumentException ex, HttpServletRequest req) {
    return build(HttpStatus.BAD_REQUEST, ex.getMessage(), req);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorResponse> handleGeneric(Exception ex, HttpServletRequest req) {
    // Intentionally do not leak ex.getMessage() for unexpected exceptions - avoids exposing
    // internal details (stack traces, SQL, etc). Full exception is logged server-side.
    log.error("Unhandled exception on {} {}", req.getMethod(), req.getRequestURI(), ex);
    return build(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", req);
  }

  private ResponseEntity<ErrorResponse> build(
      HttpStatus status, String message, HttpServletRequest req) {
    ErrorResponse body =
        new ErrorResponse(
            Instant.now(), status.value(), status.getReasonPhrase(), message, req.getRequestURI());
    return ResponseEntity.status(status).body(body);
  }
}
