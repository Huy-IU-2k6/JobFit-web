package com.jobfit.application.dto;

import com.jobfit.application.ApplicationStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * Application summary used by the seeker's "My Applications" list and the employer applicant pipeline.
 * {@code employerNote} is only populated for the employer side.
 */
public record ApplicationResponse(
        Long id,
        Long jobId,
        String jobTitle,
        String jobSlug,
        String jobLocation,
        LocalDate jobDeadline,
        Long companyId,
        String companyName,
        Long seekerId,
        String seekerName,
        String seekerEmail,
        Long resumeId,
        String resumeTitle,
        boolean resumeHasFile,
        String coverLetter,
        BigDecimal matchScore,
        ApplicationStatus status,
        String employerNote,
        Long reviewedBy,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Set<ApplicationStatus> allowedNextStatuses
) {
}
