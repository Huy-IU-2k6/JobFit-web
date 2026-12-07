package com.jobfit.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Exception representing a uniqueness collision or business-state conflict (HTTP 409).
 */
public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, "CONFLICT", message);
    }

    public ConflictException(String errorCode, String message) {
        super(HttpStatus.CONFLICT, errorCode, message);
    }
}
