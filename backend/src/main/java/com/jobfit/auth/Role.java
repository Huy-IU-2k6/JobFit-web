package com.jobfit.auth;

/**
 * RBAC roles enforced across JobFit endpoints via {@code @PreAuthorize} and service-layer checks.
 */
public enum Role {
    ADMIN,
    STAFF,
    EMPLOYER,
    JOB_SEEKER
}
