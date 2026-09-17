package com.shortlink.linkapi.error;

/**
 * Every deliberate failure in this service is thrown as one of these, so the status code and
 * the error code are decided together at the point the rule is broken rather than guessed at
 * the edge.
 *
 * <p>Extends {@code RuntimeException} without a stack trace: these are expected business
 * outcomes, not faults. A 404 on a probed code happens thousands of times a day, and capturing
 * a stack trace for each one costs real CPU on the hot path while telling nobody anything.
 */
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;

    public ApiException(ErrorCode errorCode) {
        this(errorCode, errorCode.defaultMessage());
    }

    public ApiException(ErrorCode errorCode, String message) {
        super(message, null, false, false); // no suppression, no writable stack trace
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    /** Shorthand for the single most-thrown failure in the service. */
    public static ApiException notFound() {
        return new ApiException(ErrorCode.LINK_NOT_FOUND);
    }

    public static ApiException validation(String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, message);
    }
}
