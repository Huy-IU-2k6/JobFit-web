package com.jobfit.job.sync;

import com.jobfit.job.dto.JobResponse;
import java.util.List;

/**
 * Summary returned after synchronizing live job postings from an external public API.
 */
public record ExternalJobSyncResponse(
        String source,
        String category,
        int fetched,
        int imported,
        int skippedDuplicates,
        int companiesCreated,
        int skillsLinked,
        List<JobResponse> importedJobs
) {
}
