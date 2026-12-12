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
import com.jobfit.resume.PdfParserService;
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
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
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
 * Multi-source job synchronization engine prioritizing real companies actively hiring in Vietnam
 * (Grab, Bosch Vietnam, KMS Technology, SmartOSC, Axon Vietnam, Sky Mavis, Endava, NielsenIQ,
 * BJAK, what3words) alongside international career boards (Greenhouse, Arbeitnow, Remotive).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalJobSyncService {

    private static final String DEFAULT_SOURCE = "VIETNAM_COMPANIES";
    private static final String DEFAULT_CATEGORY = "software-dev";
    private static final int DEFAULT_LIMIT = 15;
    private static final int MAX_LIMIT = 30;
    private static final int MAX_SKILLS_PER_JOB = 6;
    private static final Set<String> ALLOWED_SOURCES = Set.of(
            "VIETNAM_COMPANIES", "SMARTRECRUITERS", "ASHBY", "GREENHOUSE", "ARBEITNOW", "REMOTIVE", "ALL"
    );
    private static final Set<String> ALLOWED_CATEGORIES = Set.of(
            "software-dev", "data", "devops-sysadmin", "qa", "product", "design", "all"
    );
    private static final Set<String> ALLOWED_WORK_MODES = Set.of("ONSITE", "HYBRID", "REMOTE");

    private static final Map<String, String> VIETNAM_SMARTRECRUITERS_COMPANIES = new LinkedHashMap<>();
    private static final Map<String, String> VIETNAM_ASHBY_COMPANIES = new LinkedHashMap<>();
    private static final Map<String, String> VIETNAM_GREENHOUSE_COMPANIES = new LinkedHashMap<>();
    private static final Map<String, String> GLOBAL_GREENHOUSE_COMPANIES = new LinkedHashMap<>();

    static {
        VIETNAM_SMARTRECRUITERS_COMPANIES.put("Grab", "Grab Vietnam");
        VIETNAM_SMARTRECRUITERS_COMPANIES.put("BoschGroup", "Bosch Global Software Technologies Vietnam");
        VIETNAM_SMARTRECRUITERS_COMPANIES.put("KMSTechnology", "KMS Technology Vietnam");
        VIETNAM_SMARTRECRUITERS_COMPANIES.put("SmartOSC", "SmartOSC Vietnam");
        VIETNAM_SMARTRECRUITERS_COMPANIES.put("Endava", "Endava Vietnam");
        VIETNAM_SMARTRECRUITERS_COMPANIES.put("NielsenIQ", "NielsenIQ Vietnam");

        VIETNAM_ASHBY_COMPANIES.put("skymavis", "Sky Mavis");
        VIETNAM_ASHBY_COMPANIES.put("what3words", "what3words Vietnam");

        VIETNAM_GREENHOUSE_COMPANIES.put("axon", "Axon Vietnam");

        GLOBAL_GREENHOUSE_COMPANIES.put("axon", "Axon");
        GLOBAL_GREENHOUSE_COMPANIES.put("cloudflare", "Cloudflare");
        GLOBAL_GREENHOUSE_COMPANIES.put("stripe", "Stripe");
        GLOBAL_GREENHOUSE_COMPANIES.put("datadog", "Datadog");
        GLOBAL_GREENHOUSE_COMPANIES.put("figma", "Figma");
    }

    private static final Pattern SALARY_TOKEN =
            Pattern.compile("(?i)\\$?\\s*(\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?)\\s*(k)?");

    private final RemotiveJobClient remotiveJobClient;
    private final GreenhouseJobClient greenhouseJobClient;
    private final SmartRecruitersJobClient smartRecruitersJobClient;
    private final AshbyJobClient ashbyJobClient;
    private final ArbeitnowJobClient arbeitnowJobClient;
    private final CompanyRepository companyRepository;
    private final JobRepository jobRepository;
    private final SkillRepository skillRepository;
    private final PdfParserService pdfParserService;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Fetches live jobs from the selected Vietnam or global career sources, filters by Country/City
     * and Work Mode, persists up to {@code limit} new OPEN jobs with clickable official career links,
     * and writes an immutable audit log entry.
     */
    @Transactional
    public ExternalJobSyncResponse syncExternalJobs(
            ExternalJobSyncRequest request,
            Long adminId,
            String ipAddress
    ) {
        String source = normalizeSource(request != null ? request.source() : null);
        String companyBoard = normalizeNullableTrim(request != null ? request.companyBoard() : null);
        String category = normalizeCategory(request != null ? request.category() : null);
        String locationFilter = normalizeNullableTrim(request != null ? request.location() : null);
        String workModeFilter = normalizeWorkMode(request != null ? request.workMode() : null);
        int limit = normalizeLimit(request != null ? request.limit() : null);

        List<NormalizedExternalJob> candidates = fetchFromSelectedSources(
                source, companyBoard, category, locationFilter, limit
        );

        String effectiveLocationFilter = locationFilter;
        List<NormalizedExternalJob> filtered = candidates.stream()
                .filter(job -> matchesLocation(job, effectiveLocationFilter))
                .filter(job -> workModeFilter == null || workModeFilter.equalsIgnoreCase(job.workMode()))
                .toList();

        List<Skill> catalogSkills = skillRepository.findAllByOrderByNameAsc();
        int skippedDuplicates = 0;
        int companiesCreated = 0;
        int skillsLinked = 0;
        List<JobResponse> importedJobs = new ArrayList<>();
        Map<String, Company> companyCache = new LinkedHashMap<>();
        Set<String> seenBatchKeys = new HashSet<>();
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
                    ext.companyName() != null && !ext.companyName().isBlank() ? ext.companyName() : "Tech Partner",
                    200
            );
            String cleanTitle = sanitizeAndTruncate(ext.title(), 200);
            String cleanLocation = sanitizeAndTruncate(
                    ext.location() != null && !ext.location().isBlank() ? ext.location() : "Ho Chi Minh City, Vietnam",
                    150
            );

            // Prevent duplicate postings published under different ATS posting IDs for the same role/location.
            String dedupeKey = buildDedupeKey(cleanCompanyName, cleanTitle, cleanLocation);
            if (!seenBatchKeys.add(dedupeKey)
                    || jobRepository.existsActiveByTitleCompanyAndLocation(cleanTitle, cleanCompanyName, cleanLocation)) {
                skippedDuplicates++;
                continue;
            }

            // Lazily enrich full SmartRecruiters descriptions only for verified non-duplicate jobs.
            if (slug.startsWith("sr-")) {
                NormalizedExternalJob enriched = smartRecruitersJobClient.enrichPostingDetails(ext);
                if (enriched != null) {
                    ext = enriched;
                }
            }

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
                            ext.location() != null && !ext.location().isBlank() ? ext.location() : "Vietnam",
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

            String cleanDescription = buildCleanDescription(ext.descriptionHtml(), ext.sourceLabel(), ext.originalUrl());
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
                    .minExperienceYears(extractMinExperienceYears(cleanTitle, cleanDescription))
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
        auditSummary.put("locationFilter", effectiveLocationFilter == null ? "ALL" : effectiveLocationFilter);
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
                sourceSummary, effectiveLocationFilter, workModeFilter, candidates.size(), filtered.size(),
                importedJobs.size(), skippedDuplicates
        );

        return new ExternalJobSyncResponse(
                sourceSummary,
                category,
                effectiveLocationFilter,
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
            String locationFilter,
            int limit
    ) {
        record ProviderTask(String label, Supplier<List<NormalizedExternalJob>> loader) {}
        record ProviderOutcome(List<NormalizedExternalJob> jobs, ApiException error) {}

        List<ProviderTask> tasks = new ArrayList<>();

        boolean includeVietnamBundle = "VIETNAM_COMPANIES".equals(source) || "ALL".equals(source);
        boolean includeSmartRecruiters = "SMARTRECRUITERS".equals(source) || includeVietnamBundle;
        boolean includeAshby = "ASHBY".equals(source) || includeVietnamBundle;
        boolean includeGreenhouse = "GREENHOUSE".equals(source) || includeVietnamBundle;
        boolean includeArbeitnow = "ARBEITNOW".equals(source) || "ALL".equals(source);
        boolean includeRemotive = "REMOTIVE".equals(source) || "ALL".equals(source);

        if (includeSmartRecruiters) {
            Map<String, String> srCompanies = new LinkedHashMap<>();
            if ("SMARTRECRUITERS".equals(source) && companyBoard != null) {
                srCompanies.put(companyBoard, VIETNAM_SMARTRECRUITERS_COMPANIES.getOrDefault(companyBoard, companyBoard));
            } else {
                srCompanies.putAll(VIETNAM_SMARTRECRUITERS_COMPANIES);
            }
            String countryCode = resolveSmartRecruitersCountryCode(source, locationFilter);
            int perCompany = "SMARTRECRUITERS".equals(source) && companyBoard != null
                    ? Math.min(30, limit * 2)
                    : Math.max(4, Math.min(8, limit));
            for (Map.Entry<String, String> entry : srCompanies.entrySet()) {
                String id = entry.getKey();
                String name = entry.getValue();
                tasks.add(new ProviderTask(
                        "SmartRecruiters '" + id + "'",
                        () -> smartRecruitersJobClient.fetchCompanyJobs(id, name, countryCode, perCompany)
                ));
            }
        }

        if (includeAshby) {
            Map<String, String> ashbyBoards = new LinkedHashMap<>();
            if ("ASHBY".equals(source) && companyBoard != null) {
                ashbyBoards.put(companyBoard, VIETNAM_ASHBY_COMPANIES.getOrDefault(companyBoard, companyBoard));
            } else {
                ashbyBoards.putAll(VIETNAM_ASHBY_COMPANIES);
            }
            for (Map.Entry<String, String> entry : ashbyBoards.entrySet()) {
                String slug = entry.getKey();
                String name = entry.getValue();
                tasks.add(new ProviderTask("Ashby '" + slug + "'", () -> {
                    List<NormalizedExternalJob> jobs = ashbyJobClient.fetchBoardJobs(slug, name);
                    return "VIETNAM_COMPANIES".equals(source)
                            ? jobs.stream().filter(j -> matchesLocation(j, "Vietnam")).toList()
                            : jobs;
                }));
            }
        }

        if (includeGreenhouse) {
            Map<String, String> ghBoards = new LinkedHashMap<>();
            if ("GREENHOUSE".equals(source) && companyBoard != null) {
                String token = companyBoard.toLowerCase(Locale.ROOT);
                ghBoards.put(token, GLOBAL_GREENHOUSE_COMPANIES.getOrDefault(token, ""));
            } else if ("VIETNAM_COMPANIES".equals(source)) {
                ghBoards.putAll(VIETNAM_GREENHOUSE_COMPANIES);
            } else {
                ghBoards.putAll(GLOBAL_GREENHOUSE_COMPANIES);
            }
            int perBoardCap = Math.max(limit * 2, 25);
            for (Map.Entry<String, String> entry : ghBoards.entrySet()) {
                String token = entry.getKey();
                String name = entry.getValue();
                tasks.add(new ProviderTask("Greenhouse '" + token + "'", () -> {
                    List<NormalizedExternalJob> jobs = greenhouseJobClient.fetchBoardJobs(token, name);
                    if ("VIETNAM_COMPANIES".equals(source)) {
                        jobs = jobs.stream().filter(j -> matchesLocation(j, "Vietnam")).toList();
                    }
                    return jobs.stream().limit(perBoardCap).toList();
                }));
            }
        }

        if (includeArbeitnow) {
            tasks.add(new ProviderTask("Arbeitnow", arbeitnowJobClient::fetchJobs));
        }

        if (includeRemotive) {
            String apiCategory = "all".equals(category) ? null : category;
            int fetchCount = Math.min(50, Math.max(limit * 2, 20));
            tasks.add(new ProviderTask("Remotive", () -> {
                List<RemotiveJobRecord> remotiveJobs = remotiveJobClient.fetchJobs(apiCategory, fetchCount);
                List<NormalizedExternalJob> normalized = new ArrayList<>();
                for (RemotiveJobRecord r : remotiveJobs) {
                    if (r != null && r.id() != null && r.title() != null && !r.title().isBlank()) {
                        normalized.add(new NormalizedExternalJob(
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
                return normalized;
            }));
        }

        if (tasks.isEmpty()) {
            return List.of();
        }

        // Execute all provider calls in parallel so multi-company sync completes in a few seconds.
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(8, tasks.size()));
        List<List<NormalizedExternalJob>> buckets = new ArrayList<>();
        int providerFailures = 0;
        ApiException lastError = null;
        try {
            List<CompletableFuture<ProviderOutcome>> futures = tasks.stream()
                    .map(task -> CompletableFuture.supplyAsync(() -> {
                        try {
                            return new ProviderOutcome(task.loader().get(), null);
                        } catch (ApiException ex) {
                            log.warn("Skipped {} during sync: {}", task.label(), ex.getMessage());
                            return new ProviderOutcome(List.of(), ex);
                        }
                    }, pool))
                    .toList();

            for (CompletableFuture<ProviderOutcome> future : futures) {
                ProviderOutcome outcome = future.join();
                if (outcome.error() != null) {
                    providerFailures++;
                    lastError = outcome.error();
                } else if (outcome.jobs() != null && !outcome.jobs().isEmpty()) {
                    buckets.add(outcome.jobs());
                }
            }
        } finally {
            pool.shutdown();
        }

        if (providerFailures == tasks.size()) {
            throw lastError != null
                    ? lastError
                    : new ApiException(
                            HttpStatus.BAD_GATEWAY,
                            "EXTERNAL_API_UNAVAILABLE",
                            "All selected external career feeds are temporarily unreachable. Please retry shortly."
                    );
        }

        return interleaveRoundRobin(buckets);
    }

    private List<NormalizedExternalJob> interleaveRoundRobin(List<List<NormalizedExternalJob>> buckets) {
        List<NormalizedExternalJob> interleaved = new ArrayList<>();
        int maxSize = buckets.stream().mapToInt(List::size).max().orElse(0);
        for (int idx = 0; idx < maxSize; idx++) {
            for (List<NormalizedExternalJob> bucket : buckets) {
                if (idx < bucket.size()) {
                    interleaved.add(bucket.get(idx));
                }
            }
        }
        return interleaved;
    }

    private String resolveSmartRecruitersCountryCode(String source, String locationFilter) {
        if ("VIETNAM_COMPANIES".equals(source)) {
            return "vn";
        }
        if (locationFilter == null || locationFilter.isBlank()) {
            return "ALL".equals(source) ? "vn" : "vn";
        }
        String lower = locationFilter.toLowerCase(Locale.ROOT);
        if (isVietnamLocationTerm(lower)) {
            return "vn";
        }
        if (lower.contains("singapore")) {
            return "sg";
        }
        if (lower.contains("united states") || lower.equals("us") || lower.equals("usa")) {
            return "us";
        }
        if (lower.contains("germany") || lower.contains("berlin") || lower.contains("munich")) {
            return "de";
        }
        if (lower.contains("japan") || lower.contains("tokyo")) {
            return "jp";
        }
        // Omit country filter for unrecognized global cities so SmartRecruiters returns all postings for client-side filtering.
        return null;
    }

    /**
     * Matches job location against a Country/City filter with Vietnamese city/country alias support
     * (e.g. {@code "Ho Chi Minh"} matches {@code "HCMC"}, {@code "TP.HCM"}, {@code "Saigon"}).
     */
    static boolean matchesLocation(NormalizedExternalJob job, String locationFilter) {
        if (locationFilter == null || locationFilter.isBlank()) {
            return true;
        }
        String needle = locationFilter.trim().toLowerCase(Locale.ROOT);
        String loc = job.location() == null ? "" : job.location().toLowerCase(Locale.ROOT);
        String title = job.title() == null ? "" : job.title().toLowerCase(Locale.ROOT);
        String haystack = loc + " " + title;

        if (haystack.contains(needle)) {
            return true;
        }
        if (needle.equals("vietnam") || needle.equals("viet nam") || needle.equals("vn")) {
            return isVietnamLocationTerm(haystack);
        }
        if (needle.contains("ho chi minh") || needle.equals("hcm") || needle.equals("hcmc") || needle.contains("saigon")) {
            return haystack.contains("ho chi minh") || haystack.contains("hcmc")
                    || haystack.contains("tp.hcm") || haystack.contains("saigon");
        }
        if (needle.contains("hanoi") || needle.contains("ha noi") || needle.contains("hà nội")) {
            return haystack.contains("hanoi") || haystack.contains("ha noi") || haystack.contains("hà nội");
        }
        if (needle.contains("da nang") || needle.contains("danang") || needle.contains("đà nẵng")) {
            return haystack.contains("da nang") || haystack.contains("danang") || haystack.contains("đà nẵng");
        }
        return false;
    }

    private static boolean isVietnamLocationTerm(String textLower) {
        return textLower.contains("vietnam")
                || textLower.contains("viet nam")
                || textLower.contains("ho chi minh")
                || textLower.contains("hcmc")
                || textLower.contains("tp.hcm")
                || textLower.contains("saigon")
                || textLower.contains("hanoi")
                || textLower.contains("ha noi")
                || textLower.contains("hà nội")
                || textLower.contains("da nang")
                || textLower.contains("danang")
                || textLower.contains("đà nẵng");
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
        String primaryText = title + " " + joinedTags;

        // Reuse the synonym- and boundary-aware PdfParserService matcher for consistent skill tagging.
        List<Skill> primaryMatches = pdfParserService.detectSkills(primaryText, catalogSkills);
        List<Skill> secondaryMatches = pdfParserService.detectSkillsInJobDescription(description, catalogSkills);

        Map<Long, JobSkill> matched = new LinkedHashMap<>();
        for (Skill skill : primaryMatches) {
            if (matched.size() >= MAX_SKILLS_PER_JOB) {
                break;
            }
            matched.put(skill.getId(), JobSkill.builder()
                    .id(new JobSkillId(job.getId(), skill.getId()))
                    .job(job)
                    .skill(skill)
                    .requirementType(RequirementType.REQUIRED)
                    .weight(4)
                    .build());
        }
        for (Skill skill : secondaryMatches) {
            if (matched.size() >= MAX_SKILLS_PER_JOB) {
                break;
            }
            matched.putIfAbsent(skill.getId(), JobSkill.builder()
                    .id(new JobSkillId(job.getId(), skill.getId()))
                    .job(job)
                    .skill(skill)
                    .requirementType(RequirementType.PREFERRED)
                    .weight(2)
                    .build());
        }
        job.getSkills().addAll(matched.values());
        return matched.size();
    }

    private String buildCleanDescription(String rawHtml, String sourceLabel, String sourceUrl) {
        String plain = "";
        if (rawHtml != null && !rawHtml.isBlank()) {
            Document doc = Jsoup.parse(rawHtml);
            doc.select("br").append("\\n");
            doc.select("p, li, h1, h2, h3, h4, div").prepend("\\n");
            String textWithBreaks = doc.text().replace("\\n", "\n");
            plain = HtmlSanitizer.sanitizePlainText(textWithBreaks)
                    .replace("&amp;", "&")
                    .replace("&nbsp;", " ")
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

    private static final Pattern EXPLICIT_EXP_PATTERN = Pattern.compile(
            "(?i)(?:(up\\s+to|less\\s+than)\\s+)?(?:(?:minimum|at\\s+least|min\\.?|over|more\\s+than|with|having|require[ds]?)\\s+)?"
                    + "(\\d{1,2})\\s*(?:\\+|(?:\\s*(?:-|–|to)\\s*\\d{1,2}))?\\s*(?:years?|yrs?)\\s+(?:of\\s+)?(?:[a-z0-9+/&-]+\\s+){0,4}experience"
    );

    private static final Pattern EXP_COLON_PATTERN = Pattern.compile(
            "(?i)experience\\s*(?::|of)\\s*(?:(up\\s+to|less\\s+than)\\s+)?(?:at\\s+least\\s+)?"
                    + "(\\d{1,2})\\s*(?:\\+|(?:\\s*(?:-|–|to)\\s*\\d{1,2}))?\\s*(?:years?|yrs?)"
    );

    private static final Pattern ENTRY_LEVEL_SIGNAL = Pattern.compile(
            "(?i)\\b(?:intern|internship|fresher|fresh\\s+grad(?:uate)?|just\\s+graduated|recent\\s+grad(?:uate)?|"
                    + "new\\s+grad|currently\\s+studying|are\\s+studying|final[- ]year|undergraduate|"
                    + "no\\s+(?:prior\\s+)?experience|entry[- ]level|trainee)\\b"
    );

    private static final Pattern LEADING_COMPANY_SECTION = Pattern.compile(
            "(?is)^\\s*(?:company\\s+description|about\\s+(?:us|the\\s+company|[a-z0-9 &.,'-]{2,40}group))\\b"
    );

    private static final Pattern ROLE_BODY_START = Pattern.compile(
            "(?i)\\b(?:job\\s+description|qualifications|requirements|your\\s+responsibilities)\\b"
    );

    /**
     * Extracts minimum required experience years directly from the job description's qualifications
     * before falling back to explicit seniority titles. Never fabricates experience requirements
     * for student, fresh-graduate, or Junior roles that do not state a year threshold.
     */
    public static int extractMinExperienceYears(String title, String description) {
        String safeTitle = title == null ? "" : title;
        String roleText = stripCompanyBoilerplate(description);

        Integer extracted = extractExplicitYears(roleText);
        if (extracted != null) {
            return extracted;
        }

        if (ENTRY_LEVEL_SIGNAL.matcher(safeTitle).find() || ENTRY_LEVEL_SIGNAL.matcher(roleText).find()) {
            return 0;
        }

        String lowerTitle = safeTitle.toLowerCase(Locale.ROOT);
        if (lowerTitle.contains("staff") || lowerTitle.contains("principal")
                || lowerTitle.contains("architect") || lowerTitle.contains("director")) {
            return 5;
        }
        if (lowerTitle.contains("lead") || lowerTitle.contains("manager")) {
            return 4;
        }
        if (lowerTitle.contains("senior") || lowerTitle.contains("sr.") || lowerTitle.startsWith("sr ")) {
            return 3;
        }
        return 0;
    }

    private static Integer extractExplicitYears(String roleText) {
        if (roleText.isBlank()) {
            return null;
        }
        Integer minYears = null;
        for (Pattern pattern : List.of(EXPLICIT_EXP_PATTERN, EXP_COLON_PATTERN)) {
            Matcher matcher = pattern.matcher(roleText);
            while (matcher.find()) {
                String ceilingPhrase = matcher.group(1);
                int years = Integer.parseInt(matcher.group(2));
                if (years > 15) {
                    continue;
                }
                int candidate = (ceilingPhrase != null && !ceilingPhrase.isBlank()) ? 0 : years;
                if (minYears == null || candidate < minYears) {
                    minYears = candidate;
                }
            }
        }
        return minYears;
    }

    private static String stripCompanyBoilerplate(String description) {
        if (description == null || description.isBlank()) {
            return "";
        }
        String text = description;
        if (LEADING_COMPANY_SECTION.matcher(text).find()) {
            Matcher roleStart = ROLE_BODY_START.matcher(text);
            if (roleStart.find()) {
                text = text.substring(roleStart.start());
            }
        }
        int trailingCompanyIdx = text.toLowerCase(Locale.ROOT).indexOf("company description");
        if (trailingCompanyIdx > 40) {
            text = text.substring(0, trailingCompanyIdx);
        }
        return text;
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
            case "VIETNAM_COMPANIES" -> "Vietnam Tech Companies (Grab, Bosch, KMS, SmartOSC, Axon, Sky Mavis, Endava, NielsenIQ)";
            case "SMARTRECRUITERS" -> companyBoard != null
                    ? "SmartRecruiters (" + companyBoard + ")"
                    : "Vietnam SmartRecruiters Careers";
            case "ASHBY" -> companyBoard != null
                    ? "Ashby (" + companyBoard + ")"
                    : "Vietnam Ashby Careers (Sky Mavis, BJAK, what3words)";
            case "GREENHOUSE" -> companyBoard != null
                    ? "Greenhouse (" + companyBoard + ")"
                    : "Company Career Boards (Greenhouse)";
            case "ARBEITNOW" -> "Arbeitnow Public API";
            case "REMOTIVE" -> "Remotive Public API";
            default -> "All Sources (Vietnam Companies + Global APIs)";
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
        return valid != null ? valid : "ONSITE";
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

    /**
     * Builds a canonical lowercase deduplication key from company name, job title, and location.
     */
    public static String buildDedupeKey(String companyName, String title, String location) {
        String c = normalizeKeyPart(companyName);
        String t = normalizeKeyPart(title);
        String l = normalizeKeyPart(location);
        return c + "|" + t + "|" + l;
    }

    private static String normalizeKeyPart(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private String sanitizeAndTruncate(String value, int maxLen) {
        String clean = HtmlSanitizer.sanitizePlainText(value);
        if (clean.length() <= maxLen) {
            return clean;
        }
        return clean.substring(0, maxLen).trim();
    }
}
