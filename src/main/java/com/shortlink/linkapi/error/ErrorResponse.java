package com.shortlink.linkapi.error;

/**
 * The one error envelope every non-2xx response in the system carries (IRD-003 section 1):
 * {@code { "code": "SCREAMING_SNAKE_CASE", "message": "human readable sentence" }}.
 *
 * <p>Two fields, two audiences. {@code code} is for the calling program and is contract;
 * {@code message} is for a person reading a screen or a log and may be reworded at any time.
 * Callers branch on {@code code}, never on {@code message}.
 */
public record ErrorResponse(String code, String message) {

    public static ErrorResponse of(ErrorCode code) {
        return new ErrorResponse(code.name(), code.defaultMessage());
    }

    public static ErrorResponse of(ErrorCode code, String message) {
        return new ErrorResponse(code.name(), message);
    }
}
