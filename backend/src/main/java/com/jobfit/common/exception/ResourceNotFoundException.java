package com.jobfit.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a requested entity does not exist or has been soft-deleted (HTTP 404).
 */
public class ResourceNotFoundException extends ApiException {

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", message);
    }

    public ResourceNotFoundException(String resourceName, Object id) {
        super(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", resourceName + " not found with id: " + id);
    }
}
