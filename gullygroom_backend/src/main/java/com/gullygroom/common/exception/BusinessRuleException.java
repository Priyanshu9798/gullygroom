package com.gullygroom.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Raised when a domain invariant or state-transition rule is violated.
 */
public class BusinessRuleException extends GullyGroomException {

    public BusinessRuleException(ErrorCode code, String message) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, code, message);
    }

    public BusinessRuleException(String message) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCode.BUSINESS_RULE_VIOLATION, message);
    }
}
