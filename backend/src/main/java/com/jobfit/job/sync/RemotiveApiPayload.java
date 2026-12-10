package com.jobfit.job.sync;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Deserialization models for the official Remotive Public Job API ({@code /api/remote-jobs}).
 */
public final class RemotiveApiPayload {

    private RemotiveApiPayload() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RemotiveApiResponse(
            @JsonProperty("job-count") Integer jobCount,
            List<RemotiveJobRecord> jobs
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RemotiveJobRecord(
            Long id,
            String url,
            String title,
            @JsonProperty("company_name") String companyName,
            String category,
            List<String> tags,
            @JsonProperty("job_type") String jobType,
            @JsonProperty("publication_date") String publicationDate,
            @JsonProperty("candidate_required_location") String candidateRequiredLocation,
            String salary,
            String description
    ) {
    }
}
