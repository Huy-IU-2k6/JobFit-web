package com.jobfit.job.sync;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.exception.ApiException;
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
import java.math.RoundingMode;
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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Multi-source job synchronization engine pulling live Onsite, Hybrid, and Remote openings
 * from official company career pages (Greenhouse) and public job board APIs (Arbeitnow, Remotive),
 * applying Country/City and Work Mode filters, HTML sanitization, automatic skill tagging,
 * idempotent deduplication, and audit logging.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalJobSyncService {

    private static final String DEFAULT_SOURCE = "ALL";
    private static final String DEFAULT_CATEGORY = "software-dev";
    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 30;
    private static final int MAX_SKILLS_PER_JOB = 6;
    private static final Set<String> ALLOWED_SOURCES = Set.of("ALL", "GREENHOUSE", "ARBEITNOW", "REMOTIVE");
    private static final Set<String> ALLOWED_CATEGORIES = Set.of(
            "software-dev", "data", "devops-sysadmin", "qa", "product", "design", "all"
    );
    private static final Set<String> ALLOWED_WORK_MODES = Set.of("ONSITE", "HYBRID", "REMOTE");
    private static final Map<String, String> DEFAULT_GREENHOUSE_BOARDS = new LinkedHashMap<>();

    static {
        DEFAULT_GREENHOUSE_BOARDS.put("cloudflare", "Cloudflare");
        DEFAULT_GREENHOUSE_BOARDS.put("stripe", "Stripe");
        DEFAULT_GREENHOUSE_BOARDS.put("datadog", "Datadog");
        DEFAULT_GREENHOUSE_BOARDS.put("figma", "Figma");
    }

    private static final Pattern SALARY_TOKEN =
            Pattern.compile("(?i)\\$?\\s*(\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?)\\s*(k)?");

    private final RemotiveJobClient remotiveJobClient;
    private final GreenhouseJobClient greenhouseJobClient;
    private final ArbeitnowJobClient arbeitnowJobClient;
    private final CompanyRepository companyRepository;
    private final JobRepository jobRepository;
    private final SkillRepository skillRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Fetches live jobs from the selected external sources, filters by optional Country/City and
     * Work Mode, persists up to {@code limit} new OPEN jobs with clickable original URLs, and
     * records an immutable audit trail entry.
     */
    @Transactional
    public ExternalJobSyncResponse syncExternalJobs(
            ExternalJobSyncRequest request,
            Long adminId,
            String ipAddress
    ) {
        String source = normalizeSource(request != null ? request.source() : null);
        String companyBoard = normalizeNullableLower(request != null ? request.companyBoard() : null);
        String category = normalizeCategory(request != null ? request.category() : null);
        String locationFilter = normalizeNullableTrim(request != null ? request.location() : null);
        String workModeFilter = normalizeWorkMode(request != null ? request.workMode() : null);
        int limit = normalizeLimit(request != null ? request.limit() : null);

        List<NormalizedExternalJob> candidates = fetchFromSelectedSources(source, companyBoard, category, limit);
        List<NormalizedExternalJob> filtered = candidates.stream()
                .filter(job -> matchesLocation(job, locationFilter))
                .filter(job -> workModeFilter == null || workModeFilter.equalsIgnoreCase(job.workMode()))
                .toList();

        List<Skill> catalogSkills = skillRepository.findAllByOrderByNameAsc();
        int skippedDuplicates = 0;
        int companiesCreated = 0;
        int skillsLinked = 0;
        List<JobResponse> importedJobs = new ArrayList<>();
        Map<String, Company> companyCache = new LinkedHashMap<>();
        LocalDate deadline = LocalDate.now(clock).plusDays(30);

        for (NormalizedExternalJob ext : filtered) {
            if (importedJobs.size() >= limit) {
                break;
            }
            if (ext == null || ext.slug() == null || ext.slug().isBlank()
                    || ext.title() == null || ext.title().isBlank()) {
                continue;
            }

            String slug = truncateSlug(ext.slug());
            if (jobRepository.existsBySlug(slug)) {
                skippedDuplicates++;
                continue;
            }

            String cleanCompanyName = sanitizeAndTruncate(
                    ext.companyName() != null && !ext.companyName().isBlank() ? ext.companyName() : "Global Tech Partner",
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
                            ext.industry() != null && !ext.industry().isBlank() ? ext.industry() : "Software Engineering",
                            120
                    );
                    String companyLocation = sanitizeAndTruncate(
                            ext.location() != null && !ext.location().isBlank() ? ext.location() : "Global",
                            150
                    );
                    company = companyRepository.save(Company.builder()
                            .employerId(adminId)
                            .name(cleanCompanyName)
                            .taxCode(taxCode)
                            .industry(industry)
                            .companySize("ENTERPRISE_1000_PLUS")
                            .location(companyLocation)
                            .website(sanitizeWebsite(ext.originalUrl()))
                            .description("Verified official career partner synced via " + ext.sourceLabel() + ".")
                            .verificationStatus(CompanyVerificationStatus.VERIFIED)
                            .deleted(false)
                            .build());
                    companiesCreated++;
                }
                companyCache.put(taxCode, company);
            }

            String cleanTitle = sanitizeAndTruncate(ext.title(), 200);
            String cleanDescription = buildCleanDescription(ext.descriptionHtml(), ext.sourceLabel(), ext.originalUrl());
            String cleanLocation = sanitizeAndTruncate(
                    ext.location() != null && !ext.location().isBlank() ? ext.location() : "Global / Remote",
                    150
            );
            BigDecimal[] salaryBounds = parseSalaryRange(ext.salaryRaw());

            Job job = Job.builder()
                    .company(company)
                    .title(cleanTitle)
                    .slug(slug)
                    .description(cleanDescription)
                    .jobType(mapJobType(ext.jobType()))
                    .workMode(normalizeJobWorkMode(ext.workMode()))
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

        String sourceSummary = formatSourceSummary(source, companyBoard);
        Map<String, Object> auditSummary = new LinkedHashMap<>();
        auditSummary.put("source", sourceSummary);
        auditSummary.put("category", category);
        auditSummary.put("locationFilter", locationFilter == null ? "ALL" : locationFilter);
        auditSummary.put("workModeFilter", workModeFilter == null ? "ALL" : workModeFilter);
        auditSummary.put("fetched", candidates.size());
        auditSummary.put("matchedFilters", filtered.size());
        auditSummary.put("imported", importedJobs.size());
        auditSummary.put("skippedDuplicates", skippedDuplicates);
        auditSummary.put("companiesCreated", companiesCreated);
        auditSummary.put("skillsLinked", skillsLinked);

        auditLogService.record(adminId, "EXTERNAL_JOB_SYNC", null, "SYNC_" + source, null, auditSummary, ipAddress);
        log.info(
                "External job sync completed: source={} location={} workMode={} fetched={} matched={} imported={} skipped={}",
                sourceSummary, locationFilter, workModeFilter, candidates.size(), filtered.size(),
                importedJobs.size(), skippedDuplicates
        );

        return new ExternalJobSyncResponse(
                sourceSummary,
                category,
                locationFilter,
                workModeFilter,
                candidates.size(),
                filtered.size(),
                importedJobs.size(),
                skippedDuplicates,
                companiesCreated,
                skillsLinked,
                importedJobs
        );
    }

    /**
     * Backwards-compatible helper for syncing strictly from Remotive.
     */
    @Transactional
    public ExternalJobSyncResponse syncFromRemotive(
            String rawCategory,
            Integer rawLimit,
            Long adminId,
            String ipAddress
    ) {
        return syncExternalJobs(
                new ExternalJobSyncRequest("REMOTIVE", null, rawCategory, null, null, rawLimit),
                adminId,
                ipAddress
        );
    }

    private List<NormalizedExternalJob> fetchFromSelectedSources(
            String source,
            String companyBoard,
            String category,
            int limit
    ) {
        List<NormalizedExternalJob> combined = new ArrayList<>();
        int providerAttempts = 0;
        int providerFailures = 0;
        ApiException lastError = null;

        if ("GREENHOUSE".equals(source) || "ALL".equals(source)) {
            Map<String, String> boardsToFetch = new LinkedHashMap<>();
            if (companyBoard != null) {
                boardsToFetch.put(companyBoard, DEFAULT_GREENHOUSE_BOARDS.getOrDefault(companyBoard, ""));
            } else {
                boardsToFetch.putAll(DEFAULT_GREENHOUSE_BOARDS);
            }
            // Collect balanced samples per board so ALL mode yields diverse companies.
            int perBoardCap = "ALL".equals(source) ? Math.max(limit * 2, 20) : Math.max(limit * 4, 40);
            for (Map.Entry<String, String> entry : boardsToFetch.entrySet()) {
                providerAttempts++;
                try {
                    List<NormalizedExternalJob> boardJobs =
                            greenhouseJobClient.fetchBoardJobs(entry.getKey(), entry.getValue());
                    combined.addAll(boardJobs.stream().limit(perBoardCap).toList());
                } catch (ApiException ex) {
                    providerFailures++;
                    lastError = ex;
                    log.warn("Skipped Greenhouse board '{}' during sync: {}", entry.getKey(), ex.getMessage());
                }
            }
        }

        if ("ARBEITNOW".equals(source) || "ALL".equals(source)) {
            providerAttempts++;
            try {
                combined.addAll(arbeitnowJobClient.fetchJobs());
            } catch (ApiException ex) {
                providerFailures++;
                lastError = ex;
                log.warn("Skipped Arbeitnow feed during sync: {}", ex.getMessage());
            }
        }

        if ("REMOTIVE".equals(source) || "ALL".equals(source)) {
            providerAttempts++;
            try {
                String apiCategory = "all".equals(category) ? null : category;
                int fetchCount = Math.min(50, Math.max(limit * 2, 20));
                List<RemotiveJobRecord> remotiveJobs = remotiveJobClient.fetchJobs(apiCategory, fetchCount);
                for (RemotiveJobRecord r : remotiveJobs) {
                    if (r != null && r.id() != null && r.title() != null && !r.title().isBlank()) {
                        combined.add(new NormalizedExternalJob(
                                "remotive-" + r.id(),
                                "Remotive Public API",
                                r.title(),
                                r.companyName(),
                                r.category(),
                                r.candidateRequiredLocation() != null && !r.candidateRequiredLocation().isBlank()
                                        ? r.candidateRequiredLocation()
                                        : "Remote (Worldwide)",
                                "REMOTE",
                                r.jobType(),
                                r.salary(),
                                r.description(),
                                r.url(),
                                r.tags() == null ? List.of() : r.tags()
                        ));
                    }
                }
            } catch (ApiException ex) {
                providerFailures++;
                lastError = ex;
                log.warn("Skipped Remotive feed during sync: {}", ex.getMessage());
            }
        }

        if (providerAttempts > 0 && providerFailures == providerAttempts) {
            throw lastError != null
                    ? lastError
                    : new ApiException(
                            HttpStatus.BAD_GATEWAY,
                            "EXTERNAL_API_UNAVAILABLE",
                            "All selected external job APIs are temporarily unreachable. Please retry shortly."
                    );
        }
        return combined;
    }

    private boolean matchesLocation(NormalizedExternalJob job, String locationFilter) {
        if (locationFilter == null) {
            return true;
        }
        String needle = locationFilter.toLowerCase(Locale.ROOT);
        String loc = job.location() == null ? "" : job.location().toLowerCase(Locale.ROOT);
        String title = job.title() == null ? "" : job.title().toLowerCase(Locale.ROOT);
        return loc.contains(needle) || title.contains(needle);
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
                if (value.compareTo(BigDecimal.valueOf(200)) >= 0
                        && value.compareTo(BigDecimal.valueOf(1_000_000)) <= 0) {
                    parsed.add(value.setScale(2, RoundingMode.HALF_UP));
                }
            } catch (NumberFormatException ignored) {
                // Skip non-numeric fragments.
            }
        }
        if (parsed.isEmpty()) {
            return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO};
        }
        if (parsed.size() == 1) {
            return new BigDecimal[]{parsed.get(0), parsed.get(0)};
        }
        return new BigDecimal[]{parsed.get(0).min(parsed.get(1)), parsed.get(0).max(parsed.get(1))};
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

    private String buildCleanDescription(String rawHtml, String sourceLabel, String sourceUrl) {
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
            plain = "Live opening imported directly from " + sourceLabel + ".";
        }
        String safeSource = HtmlSanitizer.sanitizePlainText(sourceLabel);
        String footer = (sourceUrl != null && !sourceUrl.isBlank())
                ? "\n\nSource: " + safeSource + " (" + HtmlSanitizer.sanitizePlainText(sourceUrl) + ")"
                : "\n\nSource: " + safeSource;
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
            return "EXT-JOB-" + hex;
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private String formatSourceSummary(String source, String companyBoard) {
        return switch (source) {
            case "GREENHOUSE" -> companyBoard != null
                    ? "Greenhouse (" + companyBoard + ")"
                    : "Company Career Boards (Greenhouse)";
            case "ARBEITNOW" -> "Arbeitnow Public API";
            case "REMOTIVE" -> "Remotive Public API";
            default -> "Multi-Source (Greenhouse + Arbeitnow + Remotive)";
        };
    }

    private String normalizeSource(String rawSource) {
        if (rawSource == null || rawSource.isBlank()) {
            return DEFAULT_SOURCE;
        }
        String upper = rawSource.trim().toUpperCase(Locale.ROOT);
        return ALLOWED_SOURCES.contains(upper) ? upper : DEFAULT_SOURCE;
    }

    private String normalizeCategory(String rawCategory) {
        if (rawCategory == null || rawCategory.isBlank()) {
            return DEFAULT_CATEGORY;
        }
        String normalized = rawCategory.trim().toLowerCase(Locale.ROOT);
        return ALLOWED_CATEGORIES.contains(normalized) ? normalized : DEFAULT_CATEGORY;
    }

    private String normalizeWorkMode(String rawWorkMode) {
        if (rawWorkMode == null || rawWorkMode.isBlank()) {
            return null;
        }
        String upper = rawWorkMode.trim().toUpperCase(Locale.ROOT);
        return ALLOWED_WORK_MODES.contains(upper) ? upper : null;
    }

    private String normalizeJobWorkMode(String rawWorkMode) {
        String valid = normalizeWorkMode(rawWorkMode);
        return valid != null ? valid : "REMOTE";
    }

    private String normalizeNullableLower(String value) {
        return (value == null || value.isBlank()) ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeNullableTrim(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private int normalizeLimit(Integer rawLimit) {
        if (rawLimit == null) {
            return DEFAULT_LIMIT;
        }
        return Math.max(1, Math.min(MAX_LIMIT, rawLimit));
    }

    private String truncateSlug(String slug) {
        String clean = slug.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]+", "-");
        return clean.length() > 250 ? clean.substring(0, 250) : clean;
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
