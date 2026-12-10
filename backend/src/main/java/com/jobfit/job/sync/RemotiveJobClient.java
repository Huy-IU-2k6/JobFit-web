package com.jobfit.job.sync;

import com.jobfit.common.exception.ApiException;
import com.jobfit.job.sync.RemotiveApiPayload.RemotiveApiResponse;
import com.jobfit.job.sync.RemotiveApiPayload.RemotiveJobRecord;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * HTTP client for fetching live public IT job postings from the Remotive Public API
 * with strict connect/read timeouts and fault-tolerant error translation.
 */
@Slf4j
@Component
public class RemotiveJobClient {

    private final RestClient restClient;
    private final String remotiveBaseUrl;

    public RemotiveJobClient(
            @Value("${app.external-jobs.remotive-url:https://remotive.com/api/remote-jobs}") String remotiveBaseUrl
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .defaultHeader("User-Agent", "JobFit-EmploymentAgency/1.0")
                .defaultHeader("Accept", "application/json")
                .build();
        this.remotiveBaseUrl = remotiveBaseUrl;
    }

    /**
     * Fetches up to {@code limit} live jobs from Remotive for an optional whitelisted category.
     *
     * @param category Remotive category slug (nullable for all categories)
     * @param limit    maximum number of records requested from Remotive
     * @return non-null list of external job records
     */
    public List<RemotiveJobRecord> fetchJobs(String category, int limit) {
        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromHttpUrl(remotiveBaseUrl)
                .queryParam("limit", limit);
        if (category != null && !category.isBlank()) {
            uriBuilder.queryParam("category", category);
        }

        String targetUri = uriBuilder.toUriString();
        try {
            RemotiveApiResponse response = restClient.get()
                    .uri(targetUri)
                    .retrieve()
                    .body(RemotiveApiResponse.class);
            if (response == null || response.jobs() == null) {
                return List.of();
            }
            return response.jobs();
        } catch (RestClientException ex) {
            log.warn("Remotive API request failed for {}: {}", targetUri, ex.getMessage());
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "EXTERNAL_API_UNAVAILABLE",
                    "Could not reach Remotive Public Job API right now. Please try again shortly."
            );
        }
    }
}
