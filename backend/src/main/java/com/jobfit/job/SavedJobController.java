package com.jobfit.job;

import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.job.dto.SaveJobRequest;
import com.jobfit.job.dto.SavedJobResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints allowing job seekers to bookmark and manage saved jobs.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@PreAuthorize("hasRole('JOB_SEEKER')")
@Tag(name = "Saved Jobs", description = "Candidate job bookmarks")
public class SavedJobController {

    private final SavedJobService savedJobService;

    @Operation(summary = "List my saved jobs")
    @GetMapping("/saved-jobs")
    public ResponseEntity<ApiResponse<List<SavedJobResponse>>> listSavedJobs(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Saved jobs retrieved successfully.", savedJobService.getSavedJobs(principal.getId())));
    }

    @Operation(summary = "Save (bookmark) a job")
    @PostMapping("/jobs/{jobId}/save")
    public ResponseEntity<ApiResponse<SavedJobResponse>> saveJob(
            @PathVariable Long jobId,
            @Valid @RequestBody(required = false) SaveJobRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        String note = req != null ? req.note() : null;
        SavedJobResponse saved = savedJobService.saveOrUpdateJob(principal.getId(), jobId, note);
        return ResponseEntity.ok(ApiResponse.ok("Job saved successfully.", saved));
    }

    @Operation(summary = "Remove a job from saved bookmarks")
    @DeleteMapping("/jobs/{jobId}/save")
    public ResponseEntity<ApiResponse<Void>> unsaveJob(
            @PathVariable Long jobId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        savedJobService.unsaveJob(principal.getId(), jobId);
        return ResponseEntity.ok(ApiResponse.ok("Removed from saved jobs."));
    }
}
