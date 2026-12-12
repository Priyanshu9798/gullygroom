package com.gullygroom.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base exception for controlled, client-safe GullyGroom domain and application errors.
 */
@Getter
public class GullyGroomException extends RuntimeException {

    private final HttpStatus status;
    private final ErrorCode errorCode;

    public GullyGroomException(HttpStatus status, ErrorCode errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }
}
