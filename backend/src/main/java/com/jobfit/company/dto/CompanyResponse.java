package com.jobfit.company.dto;

import com.jobfit.company.Company;
import com.jobfit.company.CompanyVerificationStatus;
import java.time.LocalDateTime;

/**
 * Response DTO representing an employer company profile.
 */
public record CompanyResponse(
        Long id,
        Long employerId,
        String name,
        String taxCode,
        String industry,
        String companySize,
        String location,
        String website,
        String description,
        CompanyVerificationStatus verificationStatus,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    /**
     * Maps a persisted {@link Company} entity to a {@link CompanyResponse}.
     */
    public static CompanyResponse from(Company company) {
        return new CompanyResponse(
                company.getId(),
                company.getEmployerId(),
                company.getName(),
                company.getTaxCode(),
                company.getIndustry(),
                company.getCompanySize(),
                company.getLocation(),
                company.getWebsite(),
                company.getDescription(),
                company.getVerificationStatus(),
                company.getCreatedAt(),
                company.getUpdatedAt()
        );
    }
}
