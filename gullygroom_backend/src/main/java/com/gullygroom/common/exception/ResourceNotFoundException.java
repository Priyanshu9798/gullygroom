package com.gullygroom.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Raised when a requested domain resource cannot be found or is inaccessible.
 */
public class ResourceNotFoundException extends GullyGroomException {

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND, message);
    }
}
