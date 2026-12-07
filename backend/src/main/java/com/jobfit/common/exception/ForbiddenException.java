package com.jobfit.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Exception representing insufficient permissions or resource ownership violation (HTTP 403).
 */
public class ForbiddenException extends ApiException {

    public ForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
