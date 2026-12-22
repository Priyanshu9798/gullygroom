package com.gullygroom.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Raised when a required backing service (such as Redis rate limiting or email delivery) is unavailable.
 */
public class ServiceUnavailableException extends GullyGroomException {

    public ServiceUnavailableException(ErrorCode code, String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, code, message);
    }

    public ServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.SERVICE_UNAVAILABLE, message);
    }
}
