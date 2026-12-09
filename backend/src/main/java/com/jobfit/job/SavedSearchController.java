package com.jobfit.job;

import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.job.dto.RenameSavedSearchRequest;
import com.jobfit.job.dto.SavedSearchRequest;
import com.jobfit.job.dto.SavedSearchResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for managing candidate saved multi-criteria job search presets.
 */
@RestController
@RequestMapping("/api/v1/saved-searches")
@RequiredArgsConstructor
@PreAuthorize("hasRole('JOB_SEEKER')")
@Tag(name = "Saved Searches", description = "Candidate saved filter presets")
public class SavedSearchController {

    private final SavedSearchService savedSearchService;

    @Operation(summary = "List my saved searches")
    @GetMapping
    public ResponseEntity<ApiResponse<List<SavedSearchResponse>>> list(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Saved searches retrieved successfully.", savedSearchService.getSavedSearches(principal.getId())));
    }

    @Operation(summary = "Create a saved search preset")
    @PostMapping
    public ResponseEntity<ApiResponse<SavedSearchResponse>> create(
            @Valid @RequestBody SavedSearchRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        SavedSearchResponse created = savedSearchService.createSavedSearch(
                principal.getId(),
                req.name(),
                req.criteriaJson()
        );
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Saved search created successfully.", created));
    }

    @Operation(summary = "Rename a saved search preset")
    @PatchMapping("/{id}")
    public ResponseEntity<ApiResponse<SavedSearchResponse>> rename(
            @PathVariable Long id,
            @Valid @RequestBody RenameSavedSearchRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        SavedSearchResponse updated = savedSearchService.renameSavedSearch(principal.getId(), id, req.name());
        return ResponseEntity.ok(ApiResponse.ok("Saved search renamed successfully.", updated));
    }

    @Operation(summary = "Delete a saved search preset")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        savedSearchService.deleteSavedSearch(principal.getId(), id);
        return ResponseEntity.ok(ApiResponse.ok("Saved search deleted successfully."));
    }
}
