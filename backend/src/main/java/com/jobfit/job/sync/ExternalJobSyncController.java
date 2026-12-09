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
 * Admin endpoint to import live public IT job postings from the Remotive Public Job API.
 */
@RestController
@RequestMapping("/api/v1/admin/jobs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "External Job Sync", description = "Admin third-party public job API synchronization")
public class ExternalJobSyncController {

    private final ExternalJobSyncService externalJobSyncService;

    @Operation(
            summary = "Sync live jobs from Remotive Public API (Admin)",
            description = "Fetches real IT job postings from Remotive, deduplicates by external ID, sanitizes HTML, links matching DB skills, and records an audit entry."
    )
    @PostMapping("/sync-external")
    public ResponseEntity<ApiResponse<ExternalJobSyncResponse>> syncExternalJobs(
            @Valid @RequestBody(required = false) ExternalJobSyncRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        String category = req != null ? req.category() : null;
        Integer limit = req != null ? req.limit() : null;
        ExternalJobSyncResponse summary = externalJobSyncService.syncFromRemotive(
                category,
                limit,
                principal.getId(),
                ClientIpResolver.resolve(request)
        );
        String msg = summary.imported() > 0
                ? String.format("Imported %d real jobs from %s (%d duplicates skipped).",
                summary.imported(), summary.source(), summary.skippedDuplicates())
                : String.format("All %d fetched jobs from %s were already synced.",
                summary.fetched(), summary.source());
        return ResponseEntity.ok(ApiResponse.ok(msg, summary));
    }
}
