package com.jobfit.job.dto;

import com.jobfit.company.Company;
import com.jobfit.company.CompanyVerificationStatus;
import com.jobfit.job.Job;
import com.jobfit.job.JobStatus;
import com.jobfit.job.MatchResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Response DTO representing a job posting with its company summary, weighted skill requirements,
 * optional candidate match breakdown, and bookmark indicator.
 */
public record JobResponse(
        Long id,
        Long companyId,
        String companyName,
        String companyLocation,
        String companyWebsite,
        CompanyVerificationStatus companyVerificationStatus,
        Long employerId,
        String title,
        String slug,
        String description,
        String externalUrl,
        String jobType,
        String workMode,
        BigDecimal salaryMin,
        BigDecimal salaryMax,
        int minExperienceYears,
        String location,
        JobStatus status,
        LocalDate deadline,
        List<JobSkillResponse> skills,
        BigDecimal matchScore,
        MatchResult matchDetails,
        boolean saved,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    private static final Pattern EXTERNAL_SOURCE_URL_PATTERN =
            Pattern.compile("Source:\\s*[^\\n(]+\\((https?://[^\\s)]+)\\)");

    /**
     * Maps a {@link Job} entity without candidate-specific match score or saved flag.
     */
    public static JobResponse from(Job job) {
        return from(job, null, false);
    }

    /**
     * Maps a {@link Job} entity with optional match calculation result and bookmark flag.
     */
    public static JobResponse from(Job job, MatchResult matchDetails, boolean saved) {
        Company company = job.getCompany();
        List<JobSkillResponse> skillDtos = job.getSkills() == null
                ? List.of()
                : job.getSkills().stream()
                        .filter(js -> js.getSkill() != null)
                        .map(JobSkillResponse::from)
                        .sorted(Comparator.comparing(JobSkillResponse::requirementType)
                                .thenComparing(Comparator.comparingInt(JobSkillResponse::weight).reversed())
                                .thenComparing(JobSkillResponse::skillName, String.CASE_INSENSITIVE_ORDER))
                        .toList();

        return new JobResponse(
                job.getId(),
                company != null ? company.getId() : null,
                company != null ? company.getName() : null,
                company != null ? company.getLocation() : null,
                company != null ? safeHttpUrl(company.getWebsite()) : null,
                company != null ? company.getVerificationStatus() : null,
                company != null ? company.getEmployerId() : null,
                job.getTitle(),
                job.getSlug(),
                job.getDescription(),
                extractExternalUrl(job.getDescription()),
                job.getJobType(),
                job.getWorkMode(),
                job.getSalaryMin(),
                job.getSalaryMax(),
                job.getMinExperienceYears(),
                job.getLocation(),
                job.getStatus(),
                job.getDeadline(),
                skillDtos,
                matchDetails != null ? matchDetails.score() : null,
                matchDetails,
                saved,
                job.getCreatedAt(),
                job.getUpdatedAt()
        );
    }

    private static String extractExternalUrl(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        Matcher matcher = EXTERNAL_SOURCE_URL_PATTERN.matcher(description);
        if (matcher.find()) {
            return safeHttpUrl(matcher.group(1));
        }
        return null;
    }

    private static String safeHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String trimmed = rawUrl.trim();
        return (trimmed.startsWith("https://") || trimmed.startsWith("http://")) ? trimmed : null;
    }
}
