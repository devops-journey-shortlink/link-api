package com.shortlink.linkapi.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * The single exit through which every failure leaves this service, so the envelope in
 * IRD-003 section 1 cannot be forgotten in one controller and honoured in another.
 *
 * <p>The log level of each handler below is a deliberate decision, not a default. IRD-003
 * section 8 makes it the precondition for Week 7 alerting: an expected business failure is
 * INFO or WARN, and only an unexpected fault is ERROR. If a routine 404 on a probed code
 * logged as ERROR, the error rate would measure traffic instead of health, and no alert
 * built on it could mean anything.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Every deliberate failure: status and code were decided where the rule was broken. */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApi(ApiException ex) {
        return ResponseEntity.status(ex.errorCode().status())
                .body(ErrorResponse.of(ex.errorCode(), ex.getMessage()));
    }

    /** Bean-validation failure on a request body - IRD-001 section 8. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleBodyValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(e -> e.getField() + " " + e.getDefaultMessage())
                .orElse(ErrorCode.VALIDATION_FAILED.defaultMessage());
        return badRequest(message);
    }

    /** Validation failure on a query parameter or a path variable. */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleParamValidation(HandlerMethodValidationException ex) {
        return badRequest(ErrorCode.VALIDATION_FAILED.defaultMessage());
    }

    /**
     * Unparseable JSON, a missing parameter, or a parameter of the wrong type. All three are
     * the caller sending the wrong shape, which is what 400 VALIDATION_FAILED means.
     *
     * <p>Input is never echoed back in the message. A reflected value is both an injection
     * vector for whatever renders the message and a way to confirm what was probed.
     */
    @ExceptionHandler({HttpMessageNotReadableException.class,
                       MissingServletRequestParameterException.class,
                       MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> handleMalformedRequest(Exception ex) {
        return badRequest(ErrorCode.VALIDATION_FAILED.defaultMessage());
    }

    /**
     * The database is unreachable. 503 DEPENDENCY_UNAVAILABLE rather than 500, because the two
     * call for different responses: 503 says "retry, this instance cannot serve", which is what
     * a client library and a readiness probe both need to hear.
     */
    @ExceptionHandler({DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    public ResponseEntity<ErrorResponse> handleDatabaseDown(Exception ex, HttpServletRequest request) {
        log.warn("Database unreachable while serving {} {}", request.getMethod(), request.getRequestURI(), ex);
        return ResponseEntity.status(ErrorCode.DEPENDENCY_UNAVAILABLE.status())
                .body(ErrorResponse.of(ErrorCode.DEPENDENCY_UNAVAILABLE));
    }

    /**
     * The only handler that logs at ERROR, because it is the only one that means something is
     * actually wrong with this service. The response carries a fixed sentence: a stack trace or
     * an exception message in the body would leak internals to a caller and is useless to them
     * anyway. The detail goes to the log, where an operator can read it.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled fault while serving {} {}", request.getMethod(), request.getRequestURI(), ex);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.status())
                .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR));
    }

    private ResponseEntity<ErrorResponse> badRequest(String message) {
        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.status())
                .body(ErrorResponse.of(ErrorCode.VALIDATION_FAILED, message));
    }
}
