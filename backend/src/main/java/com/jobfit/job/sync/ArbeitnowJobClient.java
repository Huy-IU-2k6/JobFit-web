package com.jobfit.job.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jobfit.common.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Official Arbeitnow Public Job Board API client returning live Onsite, Hybrid, and Remote
 * openings with city locations and direct source URLs.
 */
@Slf4j
@Component
public class ArbeitnowJobClient {

    private final RestClient restClient;
    private final String arbeitnowUrl;

    public ArbeitnowJobClient(
            @Value("${app.external-jobs.arbeitnow-url:https://www.arbeitnow.com/api/job-board-api}")
            String arbeitnowUrl
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .defaultHeader("User-Agent", "JobFit-EmploymentAgency/1.0")
                .defaultHeader("Accept", "application/json")
                .build();
        this.arbeitnowUrl = arbeitnowUrl;
    }

    /**
     * Fetches the latest live job postings from the Arbeitnow Public API.
     */
    public List<NormalizedExternalJob> fetchJobs() {
        try {
            ArbeitnowApiResponse response = restClient.get()
                    .uri(arbeitnowUrl)
                    .retrieve()
                    .body(ArbeitnowApiResponse.class);
            if (response == null || response.data() == null) {
                return List.of();
            }

            return response.data().stream()
                    .filter(j -> j != null && j.slug() != null && !j.slug().isBlank()
                            && j.title() != null && !j.title().isBlank())
                    .map(this::toNormalized)
                    .toList();
        } catch (RestClientException ex) {
            log.warn("Arbeitnow API request failed: {}", ex.getMessage());
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "EXTERNAL_API_UNAVAILABLE",
                    "Could not reach Arbeitnow Public Job API right now. Please try again shortly."
            );
        }
    }

    private NormalizedExternalJob toNormalized(ArbeitnowJobRecord job) {
        String location = (job.location() != null && !job.location().isBlank())
                ? job.location().trim()
                : (Boolean.TRUE.equals(job.remote()) ? "Remote (Europe / Global)" : "Europe");
        String workMode = resolveWorkMode(job.remote(), location, job.title(), job.description());
        String jobType = resolveJobType(job.jobTypes());
        String company = (job.companyName() != null && !job.companyName().isBlank())
                ? job.companyName().trim()
                : "Arbeitnow Partner";
        String industry = (job.tags() != null && !job.tags().isEmpty())
                ? job.tags().get(0)
                : "Technology";

        return new NormalizedExternalJob(
                "an-" + shortHash(job.slug()),
                "Arbeitnow Public API",
                job.title(),
                company,
                industry,
                location,
                workMode,
                jobType,
                null,
                job.description(),
                job.url(),
                job.tags() == null ? List.of() : job.tags()
        );
    }

    private static String resolveWorkMode(Boolean remoteFlag, String location, String title, String description) {
        String combined = ((location == null ? "" : location) + " " + (title == null ? "" : title))
                .toLowerCase(Locale.ROOT);
        if (combined.contains("hybrid")) {
            return "HYBRID";
        }
        if (Boolean.TRUE.equals(remoteFlag)) {
            return "REMOTE";
        }
        return GreenhouseJobClient.inferWorkMode(location, title, description);
    }

    private static String resolveJobType(List<String> jobTypes) {
        if (jobTypes == null || jobTypes.isEmpty()) {
            return "FULL_TIME";
        }
        String joined = String.join(" ", jobTypes).toLowerCase(Locale.ROOT);
        if (joined.contains("intern") || joined.contains("working student")) {
            return "INTERNSHIP";
        }
        if (joined.contains("part")) {
            return "PART_TIME";
        }
        if (joined.contains("contract") || joined.contains("freelance")) {
            return "CONTRACT";
        }
        return "FULL_TIME";
    }

    private static String shortHash(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 16);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ArbeitnowApiResponse(List<ArbeitnowJobRecord> data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ArbeitnowJobRecord(
            String slug,
            @JsonProperty("company_name") String companyName,
            String title,
            String description,
            Boolean remote,
            String url,
            List<String> tags,
            @JsonProperty("job_types") List<String> jobTypes,
            String location
    ) {
    }
}
