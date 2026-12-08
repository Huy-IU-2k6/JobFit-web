package com.jobfit.job;

import java.math.BigDecimal;
import java.util.List;

/**
 * Outcome of the weighted job-candidate match: overall score (0.00..100.00), the three component
 * ratios, and explainable lists of matched and missing required skills.
 *
 * @param score                 weighted overall score rounded to 2 decimals
 * @param skillMatch            weighted skill coverage ratio (0..1)
 * @param experienceMatch       experience fit ratio (0..1)
 * @param salaryFit             salary expectation fit ratio (0..1)
 * @param matchedSkills         names of job skills present on the resume
 * @param missingRequiredSkills names of REQUIRED job skills absent from the resume
 */
public record MatchResult(
        BigDecimal score,
        double skillMatch,
        double experienceMatch,
        double salaryFit,
        List<String> matchedSkills,
        List<String> missingRequiredSkills
) {
}
