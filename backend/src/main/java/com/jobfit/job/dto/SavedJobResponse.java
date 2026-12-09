package com.jobfit.job.dto;

import com.jobfit.job.SavedJob;
import java.time.LocalDateTime;

/**
 * Response DTO for a candidate's saved (bookmarked) job entry.
 */
public record SavedJobResponse(
        Long jobId,
        LocalDateTime savedAt,
        String note,
        JobResponse job
) {
    public static SavedJobResponse from(SavedJob savedJob, JobResponse job) {
        return new SavedJobResponse(savedJob.getJobId(), savedJob.getSavedAt(), savedJob.getNote(), job);
    }
}
