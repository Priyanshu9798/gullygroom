package com.gullygroom.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Raised when a client exceeds a Redis-enforced rate limit.
 */
@Getter
public class RateLimitExceededException extends GullyGroomException {

    private final long retryAfterSeconds;

    public RateLimitExceededException(long retryAfterSeconds, String message) {
        super(HttpStatus.TOO_MANY_REQUESTS, ErrorCode.RATE_LIMIT_EXCEEDED, message);
        this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
    }
}
