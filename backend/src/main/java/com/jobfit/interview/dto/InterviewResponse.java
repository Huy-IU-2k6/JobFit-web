package com.jobfit.interview.dto;

import com.jobfit.application.ApplicationStatus;
import com.jobfit.interview.InterviewMode;
import com.jobfit.interview.InterviewStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Interview details for the seeker's "My Interviews" page and the employer scheduler.
 * {@code score} and {@code feedback} are only populated for the employer side.
 */
public record InterviewResponse(
        Long id,
        Long applicationId,
        ApplicationStatus applicationStatus,
        Long jobId,
        String jobTitle,
        String companyName,
        Long seekerId,
        String seekerName,
        Long interviewerId,
        LocalDateTime scheduledStart,
        LocalDateTime scheduledEnd,
        InterviewMode mode,
        String locationOrLink,
        InterviewStatus status,
        boolean reminderSent,
        BigDecimal score,
        String feedback,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
