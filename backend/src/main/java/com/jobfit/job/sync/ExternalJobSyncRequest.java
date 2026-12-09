package com.jobfit.job.sync;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/**
 * Request body for triggering an Admin synchronization with the Remotive Public Job API.
 */
public record ExternalJobSyncRequest(
        @Pattern(
                regexp = "software-dev|data|devops-sysadmin|qa|product|design|all",
                message = "Category must be software-dev, data, devops-sysadmin, qa, product, design, or all."
        )
        String category,

        @Min(value = 1, message = "Limit must be at least 1.")
        @Max(value = 30, message = "Limit must be at most 30 per sync.")
        Integer limit
) {
}
