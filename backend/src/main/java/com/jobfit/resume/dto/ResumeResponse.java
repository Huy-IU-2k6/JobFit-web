package com.jobfit.resume.dto;

import com.jobfit.resume.Resume;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * Resume details returned to the owner (and to authorized employers reviewing an application).
 * {@code parsedTextPreview} is limited to the first 1,000 characters of the PDFBox-extracted text.
 */
public record ResumeResponse(
        Long id,
        Long seekerId,
        String title,
        String summary,
        int yearsOfExperience,
        BigDecimal expectedSalary,
        String fileName,
        boolean hasFile,
        boolean isDefault,
        int parsedTextLength,
        String parsedTextPreview,
        List<ResumeSkillResponse> skills,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    private static final int PREVIEW_LENGTH = 1_000;

    public static ResumeResponse from(Resume resume) {
        String parsed = resume.getParsedText();
        return new ResumeResponse(
                resume.getId(),
                resume.getSeekerId(),
                resume.getTitle(),
                resume.getSummary(),
                resume.getYearsOfExperience(),
                resume.getExpectedSalary(),
                resume.getFileName(),
                resume.getFileUrl() != null && !resume.getFileUrl().isBlank(),
                resume.isDefaultResume(),
                parsed == null ? 0 : parsed.length(),
                parsed == null ? null : parsed.substring(0, Math.min(PREVIEW_LENGTH, parsed.length())),
                resume.getSkills().stream()
                        .map(ResumeSkillResponse::from)
                        .sorted(Comparator.comparing(ResumeSkillResponse::name, String.CASE_INSENSITIVE_ORDER))
                        .toList(),
                resume.getCreatedAt(),
                resume.getUpdatedAt()
        );
    }
}
