package com.jobfit.job.sync;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request body for Admin multi-source synchronization across official company career pages
 * (Greenhouse) and public job board APIs (Arbeitnow, Remotive), with Country/City and Work Mode filters.
 */
public record ExternalJobSyncRequest(
        @Pattern(
                regexp = "ALL|GREENHOUSE|ARBEITNOW|REMOTIVE",
                message = "Source must be ALL, GREENHOUSE, ARBEITNOW, or REMOTIVE."
        )
        String source,

        @Pattern(
                regexp = "^$|^[a-z0-9][a-z0-9-]{0,49}$",
                message = "Company board token must contain only lowercase letters, numbers, and hyphens."
        )
        String companyBoard,

        @Pattern(
                regexp = "software-dev|data|devops-sysadmin|qa|product|design|all",
                message = "Category must be software-dev, data, devops-sysadmin, qa, product, design, or all."
        )
        String category,

        @Size(max = 100, message = "Location filter must be at most 100 characters.")
        String location,

        @Pattern(
                regexp = "^$|ONSITE|HYBRID|REMOTE",
                message = "Work mode filter must be ONSITE, HYBRID, or REMOTE."
        )
        String workMode,

        @Min(value = 1, message = "Limit must be at least 1.")
        @Max(value = 30, message = "Limit must be at most 30 per sync.")
        Integer limit
) {
}
