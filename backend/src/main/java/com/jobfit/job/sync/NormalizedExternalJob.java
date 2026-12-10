package com.jobfit.job.sync;

import java.util.List;

/**
 * Provider-agnostic job listing normalized from official company career boards (Greenhouse)
 * or public job APIs (Arbeitnow, Remotive) prior to deduplication and persistence.
 */
public record NormalizedExternalJob(
        String slug,
        String sourceLabel,
        String title,
        String companyName,
        String industry,
        String location,
        String workMode,
        String jobType,
        String salaryRaw,
        String descriptionHtml,
        String originalUrl,
        List<String> tags
) {
}
