package com.jobfit.interview.dto;

import com.jobfit.interview.InterviewMode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/**
 * Employer request to move a scheduled interview. Mode and location are optional (unchanged when null).
 */
public record RescheduleInterviewRequest(
        @NotNull(message = "Start time is required.")
        LocalDateTime scheduledStart,

        @NotNull(message = "End time is required.")
        LocalDateTime scheduledEnd,

        InterviewMode mode,

        @Size(max = 500, message = "Location or link must be at most 500 characters.")
        String locationOrLink
) {
}
