package com.gullygroom.common.exception;

/**
 * Structured validation error entry attached to RFC 9457 ProblemDetail responses.
 */
public record FieldValidationError(
        String field,
        String message,
        String code
) {
}
