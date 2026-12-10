package com.jobfit.job.sync;

import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin endpoint to synchronize live Onsite, Hybrid, and Remote job postings from official
 * company career pages (Greenhouse) and public job board APIs (Arbeitnow, Remotive).
 */
@RestController
@RequestMapping("/api/v1/admin/jobs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "External Job Sync", description = "Admin multi-source public job API synchronization")
public class ExternalJobSyncController {

    private final ExternalJobSyncService externalJobSyncService;

    @Operation(
            summary = "Sync live jobs from official company career boards & public job APIs (Admin)",
            description = "Fetches real Onsite, Hybrid, and Remote openings from Greenhouse company career pages, Arbeitnow, and Remotive with Country/City and Work Mode filtering."
    )
    @PostMapping("/sync-external")
    public ResponseEntity<ApiResponse<ExternalJobSyncResponse>> syncExternalJobs(
            @Valid @RequestBody(required = false) ExternalJobSyncRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        ExternalJobSyncResponse summary = externalJobSyncService.syncExternalJobs(
                req,
                principal.getId(),
                ClientIpResolver.resolve(request)
        );
        String msg;
        if (summary.imported() > 0) {
            msg = String.format(
                    "Imported %d live jobs from %s (%d duplicates skipped).",
                    summary.imported(), summary.source(), summary.skippedDuplicates()
            );
        } else if (summary.matchedFilters() == 0) {
            msg = String.format(
                    "No jobs from %s matched the selected location/work mode filter. Try broadening your filter.",
                    summary.source()
            );
        } else {
            msg = String.format(
                    "All %d matching jobs from %s were already synced.",
                    summary.matchedFilters(), summary.source()
            );
        }
        return ResponseEntity.ok(ApiResponse.ok(msg, summary));
    }
}
