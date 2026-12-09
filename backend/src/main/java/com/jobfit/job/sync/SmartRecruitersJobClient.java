package com.jobfit.job.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jobfit.common.exception.ApiException;
import com.jobfit.common.exception.BadRequestException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Official SmartRecruiters Public Posting API client used by major tech employers in Vietnam
 * (Bosch Global Software Technologies, Grab, KMS Technology, SmartOSC, Endava, NielsenIQ).
 */
@Slf4j
@Component
public class SmartRecruitersJobClient {

    private static final Pattern SAFE_COMPANY_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,59}$");

    private final RestClient restClient;
    private final String baseUrl;

    public SmartRecruitersJobClient(
            @Value("${app.external-jobs.smartrecruiters-base-url:https://api.smartrecruiters.com/v1/companies}")
            String baseUrl
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .defaultHeader("User-Agent", "JobFit-EmploymentAgency/1.0")
                .defaultHeader("Accept", "application/json")
                .build();
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    /**
     * Fetches active job postings for a SmartRecruiters company identifier, optionally scoped
     * to a 2-letter ISO country code (e.g. {@code "vn"} for Vietnam).
     */
    public List<NormalizedExternalJob> fetchCompanyJobs(
            String rawCompanyId,
            String displayName,
            String countryCode,
            int limit
    ) {
        if (rawCompanyId == null || rawCompanyId.isBlank()) {
            throw new BadRequestException("INVALID_COMPANY_ID", "SmartRecruiters company identifier is required.");
        }
        String companyId = rawCompanyId.trim();
        if (!SAFE_COMPANY_ID.matcher(companyId).matches()) {
            throw new BadRequestException(
                    "INVALID_COMPANY_ID",
                    "SmartRecruiters company identifier contains invalid characters."
            );
        }

        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromHttpUrl(baseUrl + "/" + companyId + "/postings")
                .queryParam("limit", Math.max(1, Math.min(50, limit)));
        if (countryCode != null && !countryCode.isBlank()) {
            uriBuilder.queryParam("country", countryCode.trim().toLowerCase(Locale.ROOT));
        }

        String targetUri = uriBuilder.toUriString();
        try {
            PostingListResponse response = restClient.get()
                    .uri(targetUri)
                    .retrieve()
                    .body(PostingListResponse.class);
            if (response == null || response.content() == null) {
                return List.of();
            }

            String fallbackCompany = (displayName != null && !displayName.isBlank()) ? displayName.trim() : companyId;
            return response.content().stream()
                    .filter(p -> p != null && p.id() != null && p.name() != null && !p.name().isBlank())
                    .map(p -> toNormalized(companyId, fallbackCompany, p))
                    .toList();
        } catch (RestClientException ex) {
            log.warn("SmartRecruiters list request failed for company={}: {}", companyId, ex.getMessage());
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "EXTERNAL_API_UNAVAILABLE",
                    "Could not fetch live jobs from SmartRecruiters company '" + companyId + "'."
            );
        }
    }

    /**
     * Fetches full HTML description sections and official posting URL for a single posting.
     * Degrades gracefully to summary metadata if the detail call fails.
     */
    private NormalizedExternalJob toNormalized(String companyId, String fallbackCompany, PostingSummary summary) {
        String companyName = (summary.company() != null && summary.company().name() != null
                && !summary.company().name().isBlank())
                ? summary.company().name().trim()
                : fallbackCompany;

        String location = formatLocation(summary.location());
        String department = (summary.department() != null && summary.department().label() != null
                && !summary.department().label().isBlank())
                ? summary.department().label().trim()
                : "Software Engineering";
        String jobType = mapEmploymentType(summary.typeOfEmployment());
        String officialUrl = "https://jobs.smartrecruiters.com/" + companyId + "/" + summary.id();
        String descriptionHtml = "<p>" + companyName + " is hiring for " + summary.name()
                + " (" + department + ") in " + location + ".</p>";
        String workMode = resolveWorkMode(summary.location(), summary.name(), descriptionHtml);

        return new NormalizedExternalJob(
                "sr-" + companyId.toLowerCase(Locale.ROOT) + "-" + summary.id(),
                companyName + " Official Careers (SmartRecruiters)",
                summary.name(),
                companyName,
                department,
                location,
                workMode,
                jobType,
                null,
                descriptionHtml,
                officialUrl,
                List.of(department)
        );
    }

    /**
     * Enriches a selected SmartRecruiters job with its full official HTML description sections
     * and canonical posting URL right before persistence (avoids fetching details for skipped/filtered jobs).
     */
    public NormalizedExternalJob enrichPostingDetails(NormalizedExternalJob job) {
        if (job == null || job.originalUrl() == null) {
            return job;
        }
        String prefix = "https://jobs.smartrecruiters.com/";
        if (!job.originalUrl().startsWith(prefix)) {
            return job;
        }
        String rest = job.originalUrl().substring(prefix.length());
        String[] parts = rest.split("/", 2);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            return job;
        }
        PostingDetail detail = fetchPostingDetail(parts[0], parts[1]);
        if (detail == null) {
            return job;
        }
        String updatedUrl = (detail.postingUrl() != null && !detail.postingUrl().isBlank())
                ? detail.postingUrl().trim()
                : job.originalUrl();
        String richHtml = assembleDescriptionHtml(detail.jobAd());
        String updatedHtml = richHtml.isBlank() ? job.descriptionHtml() : richHtml;
        return new NormalizedExternalJob(
                job.slug(),
                job.sourceLabel(),
                job.title(),
                job.companyName(),
                job.industry(),
                job.location(),
                job.workMode(),
                job.jobType(),
                job.salaryRaw(),
                updatedHtml,
                updatedUrl,
                job.tags()
        );
    }

    private PostingDetail fetchPostingDetail(String companyId, String postingId) {
        try {
            return restClient.get()
                    .uri(baseUrl + "/" + companyId + "/postings/" + postingId)
                    .retrieve()
                    .body(PostingDetail.class);
        } catch (RestClientException ex) {
            log.debug("SmartRecruiters detail fetch skipped for {}/{}: {}", companyId, postingId, ex.getMessage());
            return null;
        }
    }

    private String assembleDescriptionHtml(JobAd jobAd) {
        if (jobAd == null || jobAd.sections() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        // Put role-specific responsibilities and qualifications before generic company boilerplate
        // so job cards display meaningful snippets and search indexing stays focused on the role.
        appendSection(sb, jobAd.sections().jobDescription());
        appendSection(sb, jobAd.sections().qualifications());
        appendSection(sb, jobAd.sections().additionalInformation());
        appendSection(sb, jobAd.sections().companyDescription());
        return sb.toString();
    }

    private void appendSection(StringBuilder sb, JobAdSection section) {
        if (section == null || section.text() == null || section.text().isBlank()) {
            return;
        }
        if (section.title() != null && !section.title().isBlank()) {
            sb.append("<h3>").append(section.title()).append("</h3>");
        }
        sb.append(section.text()).append("\n");
    }

    private String formatLocation(PostingLocation loc) {
        if (loc == null) {
            return "Vietnam";
        }
        String city = loc.city() != null ? loc.city().trim() : "";
        String region = loc.region() != null ? loc.region().trim() : "";
        String country = mapCountryName(loc.country());

        StringBuilder sb = new StringBuilder();
        if (!city.isBlank()) {
            sb.append(city);
        } else if (!region.isBlank()) {
            sb.append(region);
        }
        if (!country.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(country);
        }
        return sb.isEmpty() ? "Vietnam" : sb.toString();
    }

    private String mapCountryName(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        return switch (code.trim().toLowerCase(Locale.ROOT)) {
            case "vn" -> "Vietnam";
            case "sg" -> "Singapore";
            case "us" -> "United States";
            case "gb", "uk" -> "United Kingdom";
            case "de" -> "Germany";
            case "jp" -> "Japan";
            case "au" -> "Australia";
            case "my" -> "Malaysia";
            case "th" -> "Thailand";
            case "id" -> "Indonesia";
            case "ph" -> "Philippines";
            default -> code.trim().toUpperCase(Locale.ROOT);
        };
    }

    private String resolveWorkMode(PostingLocation loc, String title, String html) {
        if (loc != null && Boolean.TRUE.equals(loc.hybrid())) {
            return "HYBRID";
        }
        if (loc != null && Boolean.TRUE.equals(loc.remote())) {
            return "REMOTE";
        }
        String locText = loc != null && loc.city() != null ? loc.city() : "";
        return GreenhouseJobClient.inferWorkMode(locText, title, html);
    }

    private String mapEmploymentType(LabeledValue employment) {
        if (employment == null) {
            return "FULL_TIME";
        }
        String combined = ((employment.id() == null ? "" : employment.id()) + " "
                + (employment.label() == null ? "" : employment.label())).toLowerCase(Locale.ROOT);
        if (combined.contains("intern")) {
            return "INTERNSHIP";
        }
        if (combined.contains("part")) {
            return "PART_TIME";
        }
        if (combined.contains("contract") || combined.contains("temp")) {
            return "CONTRACT";
        }
        return "FULL_TIME";
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PostingListResponse(Integer totalFound, List<PostingSummary> content) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PostingSummary(
            String id,
            String name,
            PostingCompany company,
            PostingLocation location,
            LabeledValue department,
            LabeledValue typeOfEmployment
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PostingCompany(String identifier, String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PostingLocation(String city, String region, String country, Boolean remote, Boolean hybrid) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LabeledValue(String id, String label) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PostingDetail(String id, String postingUrl, JobAd jobAd) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record JobAd(JobAdSections sections) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record JobAdSections(
            JobAdSection companyDescription,
            JobAdSection jobDescription,
            JobAdSection qualifications,
            JobAdSection additionalInformation
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record JobAdSection(String title, String text) {
    }
}
