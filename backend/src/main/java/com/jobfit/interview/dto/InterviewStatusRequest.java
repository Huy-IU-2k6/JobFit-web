package com.jobfit.interview.dto;

import com.jobfit.interview.InterviewStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Employer request to complete, cancel, or mark an interview as no-show, with optional score and feedback.
 */
public record InterviewStatusRequest(
        @NotNull(message = "Status is required.")
        InterviewStatus status,

        @DecimalMin(value = "0.00", message = "Score must be between 0 and 100.")
        @DecimalMax(value = "100.00", message = "Score must be between 0 and 100.")
        BigDecimal score,

        @Size(max = 5000, message = "Feedback must be at most 5000 characters.")
        String feedback
) {
}
