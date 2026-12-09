package com.jobfit.company.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload for creating or updating an employer company profile.
 */
public record CompanyRequest(
        @NotBlank(message = "Company name is required.")
        @Size(max = 200, message = "Company name must be at most 200 characters.")
        String name,

        @NotBlank(message = "Tax code is required.")
        @Size(max = 50, message = "Tax code must be at most 50 characters.")
        String taxCode,

        @NotBlank(message = "Industry is required.")
        @Size(max = 120, message = "Industry must be at most 120 characters.")
        String industry,

        @Pattern(
                regexp = "STARTUP_1_50|SME_51_200|MID_201_1000|ENTERPRISE_1000_PLUS",
                message = "Company size must be STARTUP_1_50, SME_51_200, MID_201_1000, or ENTERPRISE_1000_PLUS."
        )
        String companySize,

        @NotBlank(message = "Location is required.")
        @Size(max = 150, message = "Location must be at most 150 characters.")
        String location,

        @Size(max = 255, message = "Website URL must be at most 255 characters.")
        String website,

        @Size(max = 5000, message = "Description must be at most 5000 characters.")
        String description
) {
}
