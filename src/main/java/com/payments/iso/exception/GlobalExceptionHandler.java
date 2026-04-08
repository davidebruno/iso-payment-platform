package com.payments.iso.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Centralised exception handler returning RFC 7807 Problem Details JSON.
 *
 * <p>All HTTP error responses follow the structure:
 * <pre>
 * {
 *   "type":    "https://payments.iso/errors/not-found",
 *   "title":   "Payment Not Found",
 *   "status":  404,
 *   "detail":  "Payment not found: 3f2a...",
 *   "timestamp": "2024-01-01T12:00:00Z"
 * }
 * </pre>
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final String ERROR_BASE_URI = "https://payments.iso/errors/";

    // ── Domain Exceptions ─────────────────────────────────────────────────────

    @ExceptionHandler(PaymentNotFoundException.class)
    public ProblemDetail handleNotFound(PaymentNotFoundException ex) {
        log.warn("Payment not found: {}", ex.getMessage());
        return buildProblemDetail(HttpStatus.NOT_FOUND, "not-found",
                "Payment Not Found", ex.getMessage());
    }

    @ExceptionHandler(DuplicatePaymentException.class)
    public ProblemDetail handleDuplicate(DuplicatePaymentException ex) {
        log.warn("Duplicate payment: {}", ex.getMessage());
        return buildProblemDetail(HttpStatus.CONFLICT, "duplicate-payment",
                "Duplicate Payment Detected", ex.getMessage());
    }

    @ExceptionHandler(PaymentValidationException.class)
    public ProblemDetail handleValidation(PaymentValidationException ex) {
        log.warn("Payment validation failed: {}", ex.getMessage());
        return buildProblemDetail(HttpStatus.BAD_REQUEST, "validation-error",
                "Payment Validation Failed", ex.getMessage());
    }

    @ExceptionHandler(PaymentProcessingException.class)
    public ProblemDetail handleProcessing(PaymentProcessingException ex) {
        log.error("Payment processing error: {}", ex.getMessage(), ex);
        return buildProblemDetail(HttpStatus.SERVICE_UNAVAILABLE, "processing-error",
                "Payment Processing Failed", ex.getMessage());
    }

    // ── Security ──────────────────────────────────────────────────────────────

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        return buildProblemDetail(HttpStatus.FORBIDDEN, "forbidden",
                "Access Denied", "Insufficient permissions for this operation");
    }

    // ── Bean Validation ───────────────────────────────────────────────────────

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        Map<String, String> fieldErrors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            String field = error instanceof FieldError fe ? fe.getField() : error.getObjectName();
            fieldErrors.put(field, error.getDefaultMessage());
        });

        ProblemDetail pd = buildProblemDetail(HttpStatus.BAD_REQUEST, "constraint-violation",
                "Request Validation Failed", "One or more fields failed validation");
        pd.setProperty("fieldErrors", fieldErrors);

        return ResponseEntity.badRequest().body(pd);
    }

    // ── Catch-all ─────────────────────────────────────────────────────────────

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneric(Exception ex) {
        log.error("Unexpected error: {}", ex.getMessage(), ex);
        return buildProblemDetail(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error",
                "Internal Server Error", "An unexpected error occurred. Please contact support.");
    }

    // ── Builder ───────────────────────────────────────────────────────────────

    private ProblemDetail buildProblemDetail(HttpStatus status, String errorCode,
                                              String title, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setType(URI.create(ERROR_BASE_URI + errorCode));
        pd.setTitle(title);
        pd.setProperty("timestamp", Instant.now());
        pd.setProperty("errorCode", errorCode);
        return pd;
    }
}
