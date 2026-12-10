package com.hungrycoders.bookkaro.common.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One place that converts exceptions to HTTP responses using RFC 9457 "Problem Details".
 *
 * <pre>
 * { "type":"https://bookkaro.dev/errors/seats_unavailable", "title":"Conflict", "status":409,
 *   "detail":"Seat B4 was just taken", "code":"SEATS_UNAVAILABLE", "traceId":"3f9c..." }
 * </pre>
 *
 * <p>Pattern: <b>Centralised exception handling</b> (a cross-cutting concern handled once, AOP-style).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BookKaroException.class)
    ResponseEntity<ProblemDetail> business(BookKaroException ex, HttpServletRequest request) {
        if (ex.code().status().is5xxServerError()) {
            log.warn("Dependency failure on {}: {}", request.getRequestURI(), ex.getMessage());
        }
        return problem(ex.code(), ex.getMessage(), request, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> invalidBody(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return problem(ErrorCode.VALIDATION_FAILED, "Some fields are invalid", request, fields);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> invalidParams(ConstraintViolationException ex, HttpServletRequest request) {
        return problem(ErrorCode.VALIDATION_FAILED, ex.getMessage(), request, null);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingRequestHeaderException.class, MissingServletRequestParameterException.class})
    ResponseEntity<ProblemDetail> unreadable(Exception ex, HttpServletRequest request) {
        String detail = ex instanceof MissingRequestHeaderException missing
                ? "Missing required header " + missing.getHeaderName()
                : ex instanceof MissingServletRequestParameterException param
                ? "Missing required parameter '" + param.getParameterName() + "'"
                : "Malformed request: check parameter types and JSON body";
        return problem(ErrorCode.BAD_REQUEST, detail, request, null);
    }

    /** Two users updated the same row at the same time and @Version caught it. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> optimisticLock(ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        return problem(ErrorCode.CONFLICT, "Someone else changed this record. Reload and try again.", request, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ProblemDetail> integrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.info("Integrity violation on {}: {}", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return problem(ErrorCode.CONFLICT, "The request conflicts with existing data", request, null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> denied(AccessDeniedException ex, HttpServletRequest request) {
        return problem(ErrorCode.FORBIDDEN, "You are not allowed to do this", request, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ProblemDetail> noRoute(NoResourceFoundException ex, HttpServletRequest request) {
        return problem(ErrorCode.NOT_FOUND, "No endpoint " + request.getRequestURI(), request, null);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception ex, HttpServletRequest request) {
        // Log the stack trace for us, but never leak internals to the client.
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(ErrorCode.INTERNAL_ERROR, "Something went wrong. Please try again.", request, null);
    }

    static ResponseEntity<ProblemDetail> problem(ErrorCode code, String detail, HttpServletRequest request,
                                                 Map<String, String> fieldErrors) {
        HttpStatus status = code.status();
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        body.setType(URI.create("https://bookkaro.dev/errors/" + code.name().toLowerCase()));
        body.setTitle(status.getReasonPhrase());
        body.setInstance(URI.create(request.getRequestURI()));
        body.setProperty("code", code.name());
        body.setProperty("traceId", MDC.get("requestId"));
        if (fieldErrors != null) body.setProperty("errors", fieldErrors);
        return ResponseEntity.status(status).body(body);
    }
}
