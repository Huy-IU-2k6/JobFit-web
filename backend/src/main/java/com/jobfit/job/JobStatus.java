package com.jobfit.job;

/**
 * Moderation and lifecycle states of a job posting ({@code chk_jobs_status}).
 */
public enum JobStatus {
    DRAFT,
    PENDING,
    OPEN,
    CLOSED,
    EXPIRED,
    REJECTED
}
