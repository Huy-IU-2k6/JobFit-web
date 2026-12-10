package com.jobfit.job;

import com.jobfit.resume.Resume;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Weighted job-candidate matching engine.
 *
 * <pre>
 * MatchScore = 100 x (0.60 x SkillMatch + 0.25 x ExpMatch + 0.15 x SalaryFit)
 * </pre>
 *
 * <ul>
 *   <li><b>SkillMatch</b>: sum of effective weights of matched job skills divided by the total effective weight,
 *       where effective weight = {@code job_skills.weight} x 2 for REQUIRED and x 1 for PREFERRED. When a job
 *       declares no structured skills and candidate resume text is available, falls back to pairwise TF-IDF
 *       cosine similarity so unrelated roles never receive an inflated 100% skill fit.</li>
 *   <li><b>ExpMatch</b>: {@code min(1, resumeYears / minExperienceYears)}; 1 when the job needs no experience.</li>
 *   <li><b>SalaryFit</b>: 1 when the expectation is unknown or within {@code salary_max};
 *       otherwise decreases linearly with the overshoot ratio, floored at 0.</li>
 * </ul>
 */
@Service
public class JobMatchService {

    static final double SKILL_WEIGHT = 0.60;
    static final double EXPERIENCE_WEIGHT = 0.25;
    static final double SALARY_WEIGHT = 0.15;
    private static final int REQUIRED_MULTIPLIER = 2;
    private static final int PREFERRED_MULTIPLIER = 1;

    private final TfIdfSimilarityService tfIdfSimilarityService;

    public JobMatchService() {
        this(new TfIdfSimilarityService());
    }

    @Autowired
    public JobMatchService(TfIdfSimilarityService tfIdfSimilarityService) {
        this.tfIdfSimilarityService = tfIdfSimilarityService;
    }

    /**
     * Calculates the weighted match between a job and a loaded {@link Resume}, using identical
     * structured + TF-IDF fallback semantics across Job Detail, Recommended Jobs, Apply preview,
     * and stored Application scores.
     */
    public MatchResult calculate(Job job, Resume resume) {
        if (resume == null) {
            return calculate(job, Set.of(), 0, null, null);
        }
        return calculate(
                job,
                resume.skillIds(),
                resume.getYearsOfExperience(),
                resume.getExpectedSalary(),
                buildResumeDocument(resume)
        );
    }

    /**
     * Calculates the weighted match between a job (with its skills loaded) and a candidate profile.
     *
     * @param job               job with {@code skills} and {@code skills.skill} initialized
     * @param resumeSkillIds    IDs of skills declared on the candidate's resume
     * @param yearsOfExperience candidate's total years of experience
     * @param expectedSalary    candidate's expected salary (nullable)
     * @return explainable {@link MatchResult}
     */
    public MatchResult calculate(
            Job job,
            Collection<Long> resumeSkillIds,
            int yearsOfExperience,
            BigDecimal expectedSalary
    ) {
        return calculate(job, resumeSkillIds, yearsOfExperience, expectedSalary, null);
    }

    /**
     * Calculates the weighted match with an optional candidate resume text document used as a
     * pairwise TF-IDF fallback whenever the job declares no structured skill requirements.
     */
    public MatchResult calculate(
            Job job,
            Collection<Long> resumeSkillIds,
            int yearsOfExperience,
            BigDecimal expectedSalary,
            String candidateDocument
    ) {
        Set<Long> owned = resumeSkillIds == null ? Set.of() : Set.copyOf(resumeSkillIds);
        List<String> matched = new ArrayList<>();
        List<String> missingRequired = new ArrayList<>();
        int totalWeight = 0;
        int matchedWeight = 0;

        for (JobSkill jobSkill : job.getSkills()) {
            int multiplier = jobSkill.getRequirementType() == RequirementType.REQUIRED
                    ? REQUIRED_MULTIPLIER
                    : PREFERRED_MULTIPLIER;
            int effectiveWeight = Math.max(1, jobSkill.getWeight()) * multiplier;
            totalWeight += effectiveWeight;
            Long skillId = jobSkill.getSkill().getId();
            String skillName = jobSkill.getSkill().getName();
            if (owned.contains(skillId)) {
                matchedWeight += effectiveWeight;
                matched.add(skillName);
            } else if (jobSkill.getRequirementType() == RequirementType.REQUIRED) {
                missingRequired.add(skillName);
            }
        }

        double skillMatch;
        if (totalWeight == 0) {
            boolean hasJobText = job.getDescription() != null && !job.getDescription().isBlank();
            if (hasJobText && candidateDocument != null && !candidateDocument.isBlank()) {
                Map<Long, Double> sims = tfIdfSimilarityService.computeSimilarities(candidateDocument, List.of(job));
                double textSimilarity = sims.getOrDefault(job.getId(), 0.0);
                skillMatch = Math.min(1.0, Math.max(0.0, textSimilarity * 2.0));
            } else {
                skillMatch = 1.0;
            }
        } else {
            skillMatch = (double) matchedWeight / totalWeight;
        }

        double experienceMatch = experienceFit(job.getMinExperienceYears(), yearsOfExperience);
        double salaryFit = salaryFit(job.getSalaryMax(), expectedSalary);

        double raw = 100.0 * (SKILL_WEIGHT * skillMatch + EXPERIENCE_WEIGHT * experienceMatch + SALARY_WEIGHT * salaryFit);
        BigDecimal score = BigDecimal.valueOf(Math.min(100.0, Math.max(0.0, raw))).setScale(2, RoundingMode.HALF_UP);

        matched.sort(String.CASE_INSENSITIVE_ORDER);
        missingRequired.sort(String.CASE_INSENSITIVE_ORDER);
        return new MatchResult(score, round4(skillMatch), round4(experienceMatch), round4(salaryFit),
                List.copyOf(matched), List.copyOf(missingRequired));
    }

    /**
     * Builds the canonical text representation of a resume for TF-IDF semantic comparison.
     * Returns an empty string when the resume has no extracted PDF text, summary, or linked skills.
     */
    public static String buildResumeDocument(Resume resume) {
        if (resume == null) {
            return "";
        }
        boolean hasParsedText = resume.getParsedText() != null && !resume.getParsedText().isBlank();
        boolean hasSummary = resume.getSummary() != null && !resume.getSummary().isBlank();
        boolean hasSkills = resume.getSkills() != null && !resume.getSkills().isEmpty();
        if (!hasParsedText && !hasSummary && !hasSkills) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (resume.getTitle() != null) {
            sb.append(resume.getTitle()).append(' ');
        }
        if (hasSummary) {
            sb.append(resume.getSummary()).append(' ');
        }
        if (hasSkills) {
            resume.getSkills().forEach(rs -> {
                if (rs.getSkill() != null && rs.getSkill().getName() != null) {
                    sb.append(rs.getSkill().getName()).append(' ').append(rs.getSkill().getName()).append(' ');
                }
            });
        }
        if (hasParsedText) {
            sb.append(resume.getParsedText());
        }
        return sb.toString().trim();
    }

    static double experienceFit(int requiredYears, int candidateYears) {
        if (requiredYears <= 0) {
            return 1.0;
        }
        return Math.min(1.0, Math.max(0, candidateYears) / (double) requiredYears);
    }

    static double salaryFit(BigDecimal salaryMax, BigDecimal expectedSalary) {
        if (expectedSalary == null || salaryMax == null || salaryMax.signum() <= 0) {
            return 1.0;
        }
        if (expectedSalary.compareTo(salaryMax) <= 0) {
            return 1.0;
        }
        double overshoot = expectedSalary.subtract(salaryMax).doubleValue() / salaryMax.doubleValue();
        return Math.max(0.0, 1.0 - overshoot);
    }

    private static double round4(double value) {
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).doubleValue();
    }
}
