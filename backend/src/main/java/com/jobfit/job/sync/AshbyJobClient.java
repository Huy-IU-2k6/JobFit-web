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

/**
 * Official Ashby Public Job Board API client used by high-growth tech companies hiring in Vietnam
 * (such as Sky Mavis in Ho Chi Minh City, BJAK, and what3words).
 */
@Slf4j
@Component
public class AshbyJobClient {

    private static final Pattern SAFE_BOARD_SLUG = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,59}$");

    private final RestClient restClient;
    private final String baseUrl;

    public AshbyJobClient(
            @Value("${app.external-jobs.ashby-base-url:https://api.ashbyhq.com/posting-api/job-board}")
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
     * Fetches live job openings directly from a company's public Ashby career board.
     */
    public List<NormalizedExternalJob> fetchBoardJobs(String rawBoardSlug, String displayName) {
        if (rawBoardSlug == null || rawBoardSlug.isBlank()) {
            throw new BadRequestException("INVALID_ASHBY_BOARD", "Ashby board slug is required.");
        }
        String slug = rawBoardSlug.trim();
        if (!SAFE_BOARD_SLUG.matcher(slug).matches()) {
            throw new BadRequestException("INVALID_ASHBY_BOARD", "Ashby board slug contains invalid characters.");
        }

        String companyName = (displayName != null && !displayName.isBlank()) ? displayName.trim() : slug;
        String targetUri = baseUrl + "/" + slug + "?includeCompensation=true";

        try {
            AshbyBoardResponse response = restClient.get()
                    .uri(targetUri)
                    .retrieve()
                    .body(AshbyBoardResponse.class);
            if (response == null || response.jobs() == null) {
                return List.of();
            }

            return response.jobs().stream()
                    .filter(j -> j != null && j.id() != null && j.title() != null && !j.title().isBlank())
                    .map(j -> toNormalized(slug, companyName, j))
                    .toList();
        } catch (RestClientException ex) {
            log.warn("Ashby API request failed for board={}: {}", slug, ex.getMessage());
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "EXTERNAL_API_UNAVAILABLE",
                    "Could not fetch live jobs from Ashby board '" + slug + "'."
            );
        }
    }

    private NormalizedExternalJob toNormalized(String boardSlug, String companyName, AshbyJobRecord job) {
        String location = (job.location() != null && !job.location().isBlank())
                ? job.location().trim()
                : "Ho Chi Minh City, Vietnam";
        String department = (job.department() != null && !job.department().isBlank())
                ? job.department().trim()
                : "Software Engineering";
        String description = (job.descriptionHtml() != null && !job.descriptionHtml().isBlank())
                ? job.descriptionHtml()
                : (job.descriptionPlain() != null ? job.descriptionPlain() : "");
        String workMode = resolveWorkMode(job.workplaceType(), job.isRemote(), location, job.title(), description);
        String officialUrl = (job.jobUrl() != null && !job.jobUrl().isBlank())
                ? job.jobUrl().trim()
                : "https://jobs.ashbyhq.com/" + boardSlug + "/" + job.id();

        return new NormalizedExternalJob(
                "ashby-" + boardSlug.toLowerCase(Locale.ROOT) + "-" + job.id().toLowerCase(Locale.ROOT),
                companyName + " Official Careers (Ashby)",
                job.title(),
                companyName,
                department,
                location,
                workMode,
                mapEmploymentType(job.employmentType()),
                null,
                description,
                officialUrl,
                List.of(department)
        );
    }

    private String resolveWorkMode(
            String workplaceType,
            Boolean isRemote,
            String location,
            String title,
            String description
    ) {
        if (workplaceType != null && !workplaceType.isBlank()) {
            String upper = workplaceType.trim().toUpperCase(Locale.ROOT);
            if (upper.contains("HYBRID")) {
                return "HYBRID";
            }
            if (upper.contains("REMOTE")) {
                return "REMOTE";
            }
            if (upper.contains("ONSITE") || upper.contains("ON_SITE")) {
                return "ONSITE";
            }
        }
        if (Boolean.TRUE.equals(isRemote)) {
            return "REMOTE";
        }
        return GreenhouseJobClient.inferWorkMode(location, title, description);
    }

    private String mapEmploymentType(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            return "FULL_TIME";
        }
        String lower = rawType.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("intern")) {
            return "INTERNSHIP";
        }
        if (lower.contains("part")) {
            return "PART_TIME";
        }
        if (lower.contains("contract") || lower.contains("temp")) {
            return "CONTRACT";
        }
        return "FULL_TIME";
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AshbyBoardResponse(List<AshbyJobRecord> jobs) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AshbyJobRecord(
            String id,
            String title,
            String department,
            String location,
            Boolean isRemote,
            String workplaceType,
            String employmentType,
            String jobUrl,
            String descriptionHtml,
            String descriptionPlain
    ) {
    }
}
