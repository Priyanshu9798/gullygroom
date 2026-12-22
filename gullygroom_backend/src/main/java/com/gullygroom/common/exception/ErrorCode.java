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
    PHOTO_MALFORMED("photo-malformed"),
    PHOTO_CONTAINER("photo-container"),
    PHOTO_ANIMATED("photo-animated"),
    PHOTO_DIMENSIONS("photo-dimensions"),
    PHOTO_INPUT_LIMIT("photo-input-limit"),
    PHOTO_OUTPUT_LIMIT("photo-output-limit"),
    PHOTO_BODY_INVALID("photo-body-invalid"),
    PHOTO_DECODER_TIMEOUT("photo-decoder-timeout"),
    PHOTO_DECODER_UNAVAILABLE("photo-decoder-unavailable"),
    PHOTO_PROCESSOR_BUSY("photo-processor-busy"),
    PHOTO_PROVIDER_UNAVAILABLE("photo-provider-unavailable"),
    PHOTO_PROVIDER_INVALID("photo-provider-invalid"),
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
