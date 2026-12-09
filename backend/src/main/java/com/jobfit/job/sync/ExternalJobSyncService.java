package com.jobfit.job.sync;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.company.Company;
import com.jobfit.company.CompanyRepository;
import com.jobfit.company.CompanyVerificationStatus;
import com.jobfit.job.Job;
import com.jobfit.job.JobRepository;
import com.jobfit.job.JobSkill;
import com.jobfit.job.JobSkillId;
import com.jobfit.job.JobStatus;
import com.jobfit.job.RequirementType;
import com.jobfit.job.dto.JobResponse;
import com.jobfit.job.sync.RemotiveApiPayload.RemotiveJobRecord;
import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Synchronizes live remote IT jobs from the official Remotive Public Job API into JobFit's
 * MySQL database with idempotent deduplication, HTML sanitization, automatic skill tagging,
 * and audit logging.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalJobSyncService {

    private static final String SOURCE_NAME = "Remotive Public API";
    private static final String DEFAULT_CATEGORY = "software-dev";
    private static final int DEFAULT_LIMIT = 15;
    private static final int MAX_LIMIT = 30;
    private static final int MAX_SKILLS_PER_JOB = 6;
    private static final Set<String> ALLOWED_CATEGORIES = Set.of(
            "software-dev", "data", "devops-sysadmin", "qa", "product", "design", "all"
    );
    private static final Pattern SALARY_TOKEN = Pattern.compile("(?i)\\$?\\s*(\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?)\\s*(k)?");

    private final RemotiveJobClient remotiveJobClient;
    private final CompanyRepository companyRepository;
    private final JobRepository jobRepository;
    private final SkillRepository skillRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Fetches real jobs from Remotive, upserts external companies, inserts new OPEN jobs,
     * auto-links matching taxonomy skills, and records an immutable audit trail entry.
     */
    @Transactional
    public ExternalJobSyncResponse syncFromRemotive(
            String rawCategory,
            Integer rawLimit,
            Long adminId,
            String ipAddress
    ) {
        String category = normalizeCategory(rawCategory);
        int limit = normalizeLimit(rawLimit);
        String apiCategory = "all".equals(category) ? null : category;

        List<RemotiveJobRecord> fetchedJobs = remotiveJobClient.fetchJobs(apiCategory, limit);
        List<Skill> catalogSkills = skillRepository.findAllByOrderByNameAsc();

        int skippedDuplicates = 0;
        int companiesCreated = 0;
        int skillsLinked = 0;
        List<JobResponse> importedJobs = new ArrayList<>();
        Map<String, Company> companyCache = new LinkedHashMap<>();

        LocalDate deadline = LocalDate.now(clock).plusDays(30);

        for (RemotiveJobRecord ext : fetchedJobs) {
            if (ext == null || ext.id() == null || ext.title() == null || ext.title().isBlank()) {
                continue;
            }

            String slug = "remotive-" + ext.id();
            if (jobRepository.existsBySlug(slug)) {
                skippedDuplicates++;
                continue;
            }

            String cleanCompanyName = sanitizeAndTruncate(
                    ext.companyName() != null && !ext.companyName().isBlank() ? ext.companyName() : "Remote Tech Partner",
                    200
            );
            String taxCode = buildExternalTaxCode(cleanCompanyName);
            Company company = companyCache.get(taxCode);
            if (company == null) {
                var existing = companyRepository.findByTaxCodeIgnoreCase(taxCode);
                if (existing.isPresent()) {
                    company = existing.get();
                } else {
                    String industry = sanitizeAndTruncate(
                            ext.category() != null && !ext.category().isBlank() ? ext.category() : "Software Engineering",
                            120
                    );
                    String location = sanitizeAndTruncate(
                            ext.candidateRequiredLocation() != null && !ext.candidateRequiredLocation().isBlank()
                                    ? ext.candidateRequiredLocation()
                                    : "Remote (Global)",
                            150
                    );
                    company = companyRepository.save(Company.builder()
                            .employerId(adminId)
                            .name(cleanCompanyName)
                            .taxCode(taxCode)
                            .industry(industry)
                            .companySize("MID_201_1000")
                            .location(location)
                            .website(sanitizeWebsite(ext.url()))
                            .description("Verified partner imported from " + SOURCE_NAME + ".")
                            .verificationStatus(CompanyVerificationStatus.VERIFIED)
                            .deleted(false)
                            .build());
                    companiesCreated++;
                }
                companyCache.put(taxCode, company);
            }

            String cleanTitle = sanitizeAndTruncate(ext.title(), 200);
            String cleanDescription = buildCleanDescription(ext.description(), ext.url());
            String cleanLocation = sanitizeAndTruncate(
                    ext.candidateRequiredLocation() != null && !ext.candidateRequiredLocation().isBlank()
                            ? ext.candidateRequiredLocation()
                            : "Remote (Worldwide)",
                    150
            );
            BigDecimal[] salaryBounds = parseSalaryRange(ext.salary());

            Job job = Job.builder()
                    .company(company)
                    .title(cleanTitle)
                    .slug(slug)
                    .description(cleanDescription)
                    .jobType(mapJobType(ext.jobType()))
                    .workMode("REMOTE")
                    .salaryMin(salaryBounds[0])
                    .salaryMax(salaryBounds[1])
                    .minExperienceYears(estimateExperienceYears(cleanTitle))
                    .location(cleanLocation)
                    .status(JobStatus.OPEN)
                    .deadline(deadline)
                    .deleted(false)
                    .build();

            Job savedJob = jobRepository.save(job);
            int linkedCount = attachMatchedSkills(savedJob, ext.tags(), cleanTitle, cleanDescription, catalogSkills);
            if (linkedCount > 0) {
                savedJob = jobRepository.save(savedJob);
                skillsLinked += linkedCount;
            }

            importedJobs.add(JobResponse.from(savedJob));
        }

        Map<String, Object> auditSummary = new LinkedHashMap<>();
        auditSummary.put("source", SOURCE_NAME);
        auditSummary.put("category", category);
        auditSummary.put("fetched", fetchedJobs.size());
        auditSummary.put("imported", importedJobs.size());
        auditSummary.put("skippedDuplicates", skippedDuplicates);
        auditSummary.put("companiesCreated", companiesCreated);
        auditSummary.put("skillsLinked", skillsLinked);

        auditLogService.record(adminId, "EXTERNAL_JOB_SYNC", null, "SYNC_REMOTIVE", null, auditSummary, ipAddress);
        log.info(
                "External job sync completed: source={} category={} fetched={} imported={} skipped={} skillsLinked={}",
                SOURCE_NAME, category, fetchedJobs.size(), importedJobs.size(), skippedDuplicates, skillsLinked
        );

        return new ExternalJobSyncResponse(
                SOURCE_NAME,
                category,
                fetchedJobs.size(),
                importedJobs.size(),
                skippedDuplicates,
                companiesCreated,
                skillsLinked,
                importedJobs
        );
    }

    /**
     * Parses common salary expressions (e.g. {@code "$90k - $130k"}, {@code "$80,000 - $120,000"})
     * into validated {@code [salaryMin, salaryMax]} bounds where {@code salaryMax >= salaryMin >= 0}.
     */
    static BigDecimal[] parseSalaryRange(String rawSalary) {
        if (rawSalary == null || rawSalary.isBlank()) {
            return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO};
        }
        List<BigDecimal> parsed = new ArrayList<>();
        Matcher matcher = SALARY_TOKEN.matcher(rawSalary);
        while (matcher.find()) {
            String digits = matcher.group(1).replace(",", "");
            boolean isThousands = matcher.group(2) != null;
            try {
                BigDecimal value = new BigDecimal(digits);
                if (isThousands) {
                    value = value.multiply(BigDecimal.valueOf(1000));
                }
                // Ignore tiny non-salary numbers like "40 hours" or "2 weeks" unless >= 200.
                if (value.compareTo(BigDecimal.valueOf(200)) >= 0
                        && value.compareTo(BigDecimal.valueOf(1_000_000)) <= 0) {
                    parsed.add(value.setScale(2, java.math.RoundingMode.HALF_UP));
                }
            } catch (NumberFormatException ignored) {
                // Skip unparseable numeric fragments.
            }
        }
        if (parsed.isEmpty()) {
            return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO};
        }
        if (parsed.size() == 1) {
            return new BigDecimal[]{parsed.get(0), parsed.get(0)};
        }
        BigDecimal min = parsed.get(0).min(parsed.get(1));
        BigDecimal max = parsed.get(0).max(parsed.get(1));
        return new BigDecimal[]{min, max};
    }

    private int attachMatchedSkills(
            Job job,
            List<String> tags,
            String title,
            String description,
            List<Skill> catalogSkills
    ) {
        String joinedTags = tags == null ? "" : String.join(" ", tags);
        String primaryText = (title + " " + joinedTags).toLowerCase(Locale.ROOT);
        String secondaryText = description.toLowerCase(Locale.ROOT);

        List<JobSkill> matched = new ArrayList<>();
        for (Skill skill : catalogSkills) {
            if (matched.size() >= MAX_SKILLS_PER_JOB) {
                break;
            }
            String skillName = skill.getName();
            if (skillName == null || skillName.isBlank()) {
                continue;
            }
            if (containsWholeSkill(primaryText, skillName)) {
                matched.add(JobSkill.builder()
                        .id(new JobSkillId(job.getId(), skill.getId()))
                        .job(job)
                        .skill(skill)
                        .requirementType(RequirementType.REQUIRED)
                        .weight(4)
                        .build());
            } else if (containsWholeSkill(secondaryText, skillName)) {
                matched.add(JobSkill.builder()
                        .id(new JobSkillId(job.getId(), skill.getId()))
                        .job(job)
                        .skill(skill)
                        .requirementType(RequirementType.PREFERRED)
                        .weight(2)
                        .build());
            }
        }
        job.getSkills().addAll(matched);
        return matched.size();
    }

    private boolean containsWholeSkill(String haystackLower, String skillName) {
        String pattern = "(?<![a-z0-9])" + Pattern.quote(skillName.toLowerCase(Locale.ROOT)) + "(?![a-z0-9])";
        return Pattern.compile(pattern).matcher(haystackLower).find();
    }

    private String buildCleanDescription(String rawHtml, String sourceUrl) {
        String plain = "";
        if (rawHtml != null && !rawHtml.isBlank()) {
            Document doc = Jsoup.parse(rawHtml);
            doc.select("br").append("\\n");
            doc.select("p, li, h1, h2, h3, h4, div").prepend("\\n");
            String textWithBreaks = doc.text().replace("\\n", "\n");
            plain = HtmlSanitizer.sanitizePlainText(textWithBreaks)
                    .replaceAll("\\n{3,}", "\n\n")
                    .trim();
        }
        if (plain.isBlank()) {
            plain = "Live remote IT opportunity imported from " + SOURCE_NAME + ".";
        }
        String footer = (sourceUrl != null && !sourceUrl.isBlank())
                ? "\n\nSource: " + SOURCE_NAME + " (" + HtmlSanitizer.sanitizePlainText(sourceUrl) + ")"
                : "\n\nSource: " + SOURCE_NAME;
        int maxBody = 15000 - footer.length();
        if (plain.length() > maxBody) {
            plain = plain.substring(0, maxBody).trim() + "...";
        }
        return plain + footer;
    }

    private String mapJobType(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            return "FULL_TIME";
        }
        return switch (rawType.trim().toLowerCase(Locale.ROOT)) {
            case "part_time", "part-time" -> "PART_TIME";
            case "contract", "freelance" -> "CONTRACT";
            case "internship" -> "INTERNSHIP";
            default -> "FULL_TIME";
        };
    }

    private int estimateExperienceYears(String title) {
        String lower = title.toLowerCase(Locale.ROOT);
        if (lower.contains("intern") || lower.contains("fresher") || lower.contains("graduate")) {
            return 0;
        }
        if (lower.contains("junior")) {
            return 1;
        }
        if (lower.contains("staff") || lower.contains("principal") || lower.contains("lead") || lower.contains("architect")) {
            return 5;
        }
        if (lower.contains("senior") || lower.contains("sr.")) {
            return 3;
        }
        return 2;
    }

    private String buildExternalTaxCode(String companyName) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(companyName.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(hash).substring(0, 12).toUpperCase(Locale.ROOT);
            return "EXT-REM-" + hex;
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private String normalizeCategory(String rawCategory) {
        if (rawCategory == null || rawCategory.isBlank()) {
            return DEFAULT_CATEGORY;
        }
        String normalized = rawCategory.trim().toLowerCase(Locale.ROOT);
        return ALLOWED_CATEGORIES.contains(normalized) ? normalized : DEFAULT_CATEGORY;
    }

    private int normalizeLimit(Integer rawLimit) {
        if (rawLimit == null) {
            return DEFAULT_LIMIT;
        }
        return Math.max(1, Math.min(MAX_LIMIT, rawLimit));
    }

    private String sanitizeWebsite(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String clean = HtmlSanitizer.sanitizePlainText(rawUrl);
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            return null;
        }
        return clean.length() > 255 ? clean.substring(0, 255) : clean;
    }

    private String sanitizeAndTruncate(String value, int maxLen) {
        String clean = HtmlSanitizer.sanitizePlainText(value);
        if (clean.length() <= maxLen) {
            return clean;
        }
        return clean.substring(0, maxLen).trim();
    }
}
