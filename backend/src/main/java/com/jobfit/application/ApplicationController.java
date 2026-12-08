package com.jobfit.application;

import com.jobfit.application.dto.ApplicationDetailResponse;
import com.jobfit.application.dto.ApplicationResponse;
import com.jobfit.application.dto.ApplyRequest;
import com.jobfit.application.dto.StatusUpdateRequest;
import com.jobfit.application.dto.WithdrawRequest;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import com.jobfit.common.PageResponse;
import com.jobfit.job.MatchResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Candidate pipeline endpoints: apply, match preview, my applications, employer pipeline,
 * status workflow (state machine), and withdrawal.
 */
@RestController
@RequestMapping("/api/v1/applications")
@RequiredArgsConstructor
@Tag(name = "Applications", description = "Apply with match score snapshot, 8-state workflow (409 on illegal jumps)")
public class ApplicationController {

    private final ApplicationService applicationService;

    @PostMapping
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "Apply to an OPEN job with one of my resumes (JOB_SEEKER)")
    public ResponseEntity<ApiResponse<ApplicationResponse>> apply(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ApplyRequest body,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Application submitted successfully.",
                applicationService.apply(principal, body, ClientIpResolver.resolve(request))));
    }

    @GetMapping("/match-preview")
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "Preview the weighted match score for a job and one of my resumes (JOB_SEEKER)")
    public ResponseEntity<ApiResponse<MatchResult>> matchPreview(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam Long jobId,
            @RequestParam Long resumeId
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Match score calculated.",
                applicationService.previewMatch(principal, jobId, resumeId)));
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "List my applications with status filter, sorting, and pagination (JOB_SEEKER)")
    public ResponseEntity<ApiResponse<PageResponse<ApplicationResponse>>> listMine(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) ApplicationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) List<String> sort
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Applications retrieved successfully.",
                applicationService.listMine(principal, status, page, size, sort)));
    }

    @GetMapping("/pipeline")
    @PreAuthorize("hasAnyRole('EMPLOYER','STAFF','ADMIN')")
    @Operation(summary = "Applicant pipeline ranked by match score (employer: own jobs only)")
    public ResponseEntity<ApiResponse<PageResponse<ApplicationResponse>>> pipeline(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) Long jobId,
            @RequestParam(required = false) ApplicationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) List<String> sort
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Applicants retrieved successfully.",
                applicationService.pipeline(principal, jobId, status, page, size, sort)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Application detail with timeline and match breakdown (owner seeker or job employer)")
    public ResponseEntity<ApiResponse<ApplicationDetailResponse>> get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Application retrieved successfully.",
                applicationService.getDetail(principal, id)));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('EMPLOYER','STAFF','ADMIN')")
    @Operation(summary = "Move an application through the workflow (409 INVALID_STATUS_TRANSITION on illegal jumps)")
    public ResponseEntity<ApiResponse<ApplicationResponse>> changeStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody StatusUpdateRequest body,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Application status updated.",
                applicationService.changeStatus(principal, id, body, ClientIpResolver.resolve(request))));
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "Withdraw my application (JOB_SEEKER, owner only)")
    public ResponseEntity<ApiResponse<ApplicationResponse>> withdraw(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody(required = false) WithdrawRequest body,
            HttpServletRequest request
    ) {
        String reason = body == null ? null : body.reason();
        return ResponseEntity.ok(ApiResponse.ok("Application withdrawn.",
                applicationService.withdraw(principal, id, reason, ClientIpResolver.resolve(request))));
    }
}
