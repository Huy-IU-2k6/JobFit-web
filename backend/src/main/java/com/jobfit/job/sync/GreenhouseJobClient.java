package com.jobfit.job.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jobfit.common.exception.ApiException;
import com.jobfit.common.exception.BadRequestException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.parser.Parser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Official Greenhouse Job Board API client fetching live Onsite, Hybrid, and Remote openings
 * directly from real companies' public career portals ({@code boards-api.greenhouse.io}).
 */
@Slf4j
@Component
public class GreenhouseJobClient {

    private static final Pattern SAFE_BOARD_TOKEN = Pattern.compile("^[a-z0-9][a-z0-9-]{0,49}$");

    private final RestClient restClient;
    private final String greenhouseBaseUrl;

    public GreenhouseJobClient(
            @Value("${app.external-jobs.greenhouse-base-url:https://boards-api.greenhouse.io/v1/boards}")
            String greenhouseBaseUrl
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .defaultHeader("User-Agent", "JobFit-EmploymentAgency/1.0")
                .defaultHeader("Accept", "application/json")
                .build();
        this.greenhouseBaseUrl = greenhouseBaseUrl.replaceAll("/+$", "");
    }

    /**
     * Fetches live jobs directly from a company's official Greenhouse career board.
     *
     * @param rawBoardToken Greenhouse board slug (e.g. {@code stripe}, {@code cloudflare}, {@code datadog})
     * @param displayName   human-friendly company name (optional; derived from token if blank)
     * @return normalized external jobs with direct official career URLs
     */
    public List<NormalizedExternalJob> fetchBoardJobs(String rawBoardToken, String displayName) {
        if (rawBoardToken == null || rawBoardToken.isBlank()) {
            throw new BadRequestException("INVALID_COMPANY_BOARD", "Company board token must not be blank.");
        }
        String token = rawBoardToken.trim().toLowerCase(Locale.ROOT);
        if (!SAFE_BOARD_TOKEN.matcher(token).matches()) {
            throw new BadRequestException(
                    "INVALID_COMPANY_BOARD",
                    "Company board token must contain only lowercase letters, numbers, and hyphens."
            );
        }

        String companyName = (displayName != null && !displayName.isBlank())
                ? displayName.trim()
                : capitalizeBoard(token);
        String targetUri = greenhouseBaseUrl + "/" + token + "/jobs?content=true";

        try {
            GreenhouseBoardResponse response = restClient.get()
                    .uri(targetUri)
                    .retrieve()
                    .body(GreenhouseBoardResponse.class);
            if (response == null || response.jobs() == null) {
                return List.of();
            }

            return response.jobs().stream()
                    .filter(j -> j != null && j.id() != null && j.title() != null && !j.title().isBlank())
                    .map(j -> toNormalized(token, companyName, j))
                    .toList();
        } catch (RestClientException ex) {
            log.warn("Greenhouse API request failed for board={}: {}", token, ex.getMessage());
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "EXTERNAL_API_UNAVAILABLE",
                    "Could not fetch live jobs from Greenhouse board '" + token + "'."
            );
        }
    }

    private NormalizedExternalJob toNormalized(String token, String companyName, GreenhouseJobRecord job) {
        String location = (job.location() != null && job.location().name() != null && !job.location().name().isBlank())
                ? job.location().name().trim()
                : "Global / Flexible";
        String department = (job.departments() != null && !job.departments().isEmpty()
                && job.departments().get(0).name() != null && !job.departments().get(0).name().isBlank())
                ? job.departments().get(0).name().trim()
                : "Software Engineering";
        // Greenhouse encodes HTML tags as entities (&lt;p&gt;...), so unescape before Jsoup parsing.
        String decodedHtml = job.content() != null ? Parser.unescapeEntities(job.content(), false) : "";
        String workMode = inferWorkMode(location, job.title(), decodedHtml);

        return new NormalizedExternalJob(
                "gh-" + token + "-" + job.id(),
                companyName + " Official Careers (Greenhouse)",
                job.title(),
                companyName,
                department,
                location,
                workMode,
                inferJobType(job.title()),
                null,
                decodedHtml,
                job.absoluteUrl(),
                List.of(department)
        );
    }

    static String inferWorkMode(String location, String title, String content) {
        String primary = ((location == null ? "" : location) + " " + (title == null ? "" : title))
                .toLowerCase(Locale.ROOT);
        if (primary.contains("hybrid")) {
            return "HYBRID";
        }
        if (primary.contains("remote") || primary.contains("anywhere") || primary.contains("worldwide")) {
            return "REMOTE";
        }
        String body = content == null ? "" : content.toLowerCase(Locale.ROOT);
        if (body.contains("hybrid work") || body.contains("hybrid role") || body.contains("hybrid model")
                || body.contains("days in office") || body.contains("days per week in office")) {
            return "HYBRID";
        }
        if (body.contains("fully remote") || body.contains("100% remote") || body.contains("work from anywhere")) {
            return "REMOTE";
        }
        return "ONSITE";
    }

    private static String inferJobType(String title) {
        String lower = title == null ? "" : title.toLowerCase(Locale.ROOT);
        if (lower.contains("intern")) {
            return "INTERNSHIP";
        }
        if (lower.contains("contract") || lower.contains("freelance")) {
            return "CONTRACT";
        }
        if (lower.contains("part-time") || lower.contains("part time")) {
            return "PART_TIME";
        }
        return "FULL_TIME";
    }

    private static String capitalizeBoard(String token) {
        String[] parts = token.split("-");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GreenhouseBoardResponse(List<GreenhouseJobRecord> jobs) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GreenhouseJobRecord(
            Long id,
            String title,
            @JsonProperty("absolute_url") String absoluteUrl,
            GreenhouseLocation location,
            List<GreenhouseDepartment> departments,
            String content
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GreenhouseLocation(String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GreenhouseDepartment(String name) {
    }
}
