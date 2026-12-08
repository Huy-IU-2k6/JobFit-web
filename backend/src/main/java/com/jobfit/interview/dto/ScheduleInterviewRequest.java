package com.jobfit.interview.dto;

import com.jobfit.interview.InterviewMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/**
 * Employer request to book an interview for a shortlisted application. Times are local wall-clock times
 * in the business time zone (ISO-8601 without offset, e.g. {@code 2026-12-09T14:00:00}).
 */
public record ScheduleInterviewRequest(
        @NotNull(message = "Application is required.")
        Long applicationId,

        @NotNull(message = "Start time is required.")
        LocalDateTime scheduledStart,

        @NotNull(message = "End time is required.")
        LocalDateTime scheduledEnd,

        @NotNull(message = "Interview mode is required.")
        InterviewMode mode,

        @NotBlank(message = "Location, meeting link, or phone number is required.")
        @Size(max = 500, message = "Location or link must be at most 500 characters.")
        String locationOrLink
) {
}
