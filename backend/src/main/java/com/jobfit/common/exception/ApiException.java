package com.jobfit.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base domain runtime exception mapped by {@link com.jobfit.common.GlobalExceptionHandler}
 * to a deterministic HTTP status code and machine-readable error code.
 */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    public ApiException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }
}
