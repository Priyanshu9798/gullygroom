package com.gullygroom.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Raised when an operation violates concurrency, uniqueness, or slot reservation constraints.
 */
public class ConflictException extends GullyGroomException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, ErrorCode.CONFLICT, message);
    }
}
