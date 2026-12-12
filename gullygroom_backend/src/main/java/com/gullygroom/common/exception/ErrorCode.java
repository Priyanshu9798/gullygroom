package com.gullygroom.common.exception;

/**
 * Canonical machine-readable error codes returned inside RFC 9457 ProblemDetail payloads.
 */
public enum ErrorCode {
    VALIDATION_ERROR("validation-error"),
    MALFORMED_REQUEST("malformed-request"),
    METHOD_NOT_ALLOWED("method-not-allowed"),
    UNAUTHORIZED("unauthorized"),
    FORBIDDEN("forbidden"),
    RESOURCE_NOT_FOUND("resource-not-found"),
    CONFLICT("conflict"),
    BUSINESS_RULE_VIOLATION("business-rule-violation"),
    RATE_LIMIT_EXCEEDED("rate-limit-exceeded"),
    SERVICE_UNAVAILABLE("service-unavailable"),
    INTERNAL_ERROR("internal-error");

    private final String slug;

    ErrorCode(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }
}
