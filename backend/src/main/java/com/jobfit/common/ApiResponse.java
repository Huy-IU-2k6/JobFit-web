package com.jobfit.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Map;
import lombok.Builder;
import lombok.Getter;

/**
 * Standard REST API response envelope returned by all JobFit endpoints.
 *
 * @param <T> payload type for successful responses
 */
@Getter
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiResponse<T> {

    private final boolean success;
    private final String message;
    private final T data;
    private final String errorCode;
    private final Map<String, String> fieldErrors;
    @Builder.Default
    private final Instant timestamp = Instant.now();

    /**
     * Creates a successful response containing a payload and message.
     */
    public static <T> ApiResponse<T> ok(String message, T data) {
        return ApiResponse.<T>builder()
                .success(true)
                .message(message)
                .data(data)
                .build();
    }

    /**
     * Creates a successful response without a payload body.
     */
    public static <T> ApiResponse<T> ok(String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .message(message)
                .build();
    }

    /**
     * Creates a structured error response with a machine-readable error code.
     */
    public static <T> ApiResponse<T> error(String errorCode, String message) {
        return ApiResponse.<T>builder()
                .success(false)
                .errorCode(errorCode)
                .message(message)
                .build();
    }

    /**
     * Creates a structured validation error response including per-field violation messages.
     */
    public static <T> ApiResponse<T> validationError(String message, Map<String, String> fieldErrors) {
        return ApiResponse.<T>builder()
                .success(false)
                .errorCode("VALIDATION_ERROR")
                .message(message)
                .fieldErrors(fieldErrors)
                .build();
    }
}
