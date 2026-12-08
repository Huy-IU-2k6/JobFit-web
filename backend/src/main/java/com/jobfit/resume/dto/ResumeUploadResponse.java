package com.jobfit.resume.dto;

import java.util.List;

/**
 * Result of a PDF upload or re-parse: the saved resume plus the skills the parser detected
 * (and newly attached) from the PDF text.
 */
public record ResumeUploadResponse(
        ResumeResponse resume,
        List<String> detectedSkills,
        List<String> newlyAddedSkills
) {
}
