package com.shortlink.linkapi.error;

import org.springframework.http.HttpStatus;

/**
 * The complete error-code registry from IRD-003 section 2. Nothing outside this enum may be
 * returned to a caller.
 *
 * <p>Pairing each code with its status here is what stops the two drifting apart. The status is
 * read by proxies, probes, caches and retry logic; the code is read by application code on the
 * calling side. Both are contract, and neither may change without a change to IRD-003. Only the
 * {@code message} is free to be reworded (IRD-003 section 1).
 */
public enum ErrorCode {

    /** Malformed input — wrong shape, wrong type, too long. */
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Request is not valid"),

    /**
     * No such link or code. Also returned for a malformed code and for a management call with a
     * missing or wrong token, so that probing reveals nothing (IRD-001 section 4).
     */
    LINK_NOT_FOUND(HttpStatus.NOT_FOUND, "Short link does not exist"),

    /** The link existed and has passed its expiry. */
    LINK_EXPIRED(HttpStatus.GONE, "This link has expired"),

    /** The link existed and its owner disabled it. */
    LINK_DISABLED(HttpStatus.GONE, "This link has been disabled"),

    /** Well-formed input that violates a business rule. */
    EXPIRES_IN_PAST(HttpStatus.UNPROCESSABLE_ENTITY, "expiresAt must be in the future"),

    /** Unexpected fault. The message never leaks a stack trace (IRD-003 section 2). */
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error"),

    /** A required dependency is unreachable. */
    DEPENDENCY_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "A required dependency is unavailable");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
