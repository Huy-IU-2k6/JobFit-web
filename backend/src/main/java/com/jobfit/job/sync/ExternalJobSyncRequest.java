package com.jobfit.job.sync;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request body for Admin multi-source synchronization across Vietnam-hiring official company
 * career portals (SmartRecruiters, Ashby, Greenhouse) and global public job APIs (Arbeitnow, Remotive).
 */
public record ExternalJobSyncRequest(
        @Pattern(
                regexp = "VIETNAM_COMPANIES|SMARTRECRUITERS|ASHBY|GREENHOUSE|ARBEITNOW|REMOTIVE|ALL",
                message = "Source must be VIETNAM_COMPANIES, SMARTRECRUITERS, ASHBY, GREENHOUSE, ARBEITNOW, REMOTIVE, or ALL."
        )
        String source,

        @Pattern(
                regexp = "^$|^[A-Za-z0-9][A-Za-z0-9_-]{0,59}$",
                message = "Company board token must contain only letters, numbers, underscores, and hyphens."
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
