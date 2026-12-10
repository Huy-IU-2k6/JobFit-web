package com.jobfit.job.sync;

import com.jobfit.job.dto.JobResponse;
import java.util.List;

/**
 * Summary returned after synchronizing live job postings from one or more official public job sources.
 */
public record ExternalJobSyncResponse(
        String source,
        String category,
        String locationFilter,
        String workModeFilter,
        int fetched,
        int matchedFilters,
        int imported,
        int skippedDuplicates,
        int companiesCreated,
        int skillsLinked,
        List<JobResponse> importedJobs
) {
}
