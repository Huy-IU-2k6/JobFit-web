package com.jobfit.job;

import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import com.jobfit.common.PageResponse;
import com.jobfit.job.dto.JobModerateRequest;
import com.jobfit.job.dto.JobResponse;
import com.jobfit.job.dto.JobUpsertRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for the Public Job Board, Personalized Recommendations,
 * Employer Job Management, and Staff Moderation Queue.
 */
@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
@Tag(name = "Jobs", description = "Public job search, recommendations, employer CRUD, and Staff moderation")
public class JobController {

    private final JobService jobService;
    private final JobCrudService jobCrudService;

    @Operation(summary = "Search public OPEN jobs", description = "Supports MySQL FULLTEXT keyword search, 6 filters, sorting, and 10/20/50/100 pagination.")
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<JobResponse>>> searchJobs(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) String jobType,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) BigDecimal minSalary,
            @RequestParam(required = false) Integer minExp,
            @RequestParam(required = false) Integer maxExp,
            @RequestParam(required = false) Long skillId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(defaultValue = "desc") String direction,
            @AuthenticationPrincipal UserPrincipal viewer
    ) {
        Integer effectiveMaxExp = maxExp != null ? maxExp : minExp;
        String effectiveSortBy = (sortBy != null && !sortBy.isBlank())
                ? sortBy
                : (q != null && !q.isBlank() ? "relevance" : "created_at");
        Pageable pageable = jobService.normalizePageable(page, size, effectiveSortBy, direction);
        PageResponse<JobResponse> result = jobService.searchJobs(
                q, workMode, jobType, location, minSalary, effectiveMaxExp, skillId, pageable, viewer
        );
        return ResponseEntity.ok(ApiResponse.ok("Jobs retrieved successfully.", result));
    }

    @Operation(summary = "Top 10 recommended jobs for candidate")
    @GetMapping("/recommended")
    @PreAuthorize("hasRole('JOB_SEEKER')")
    public ResponseEntity<ApiResponse<List<JobResponse>>> recommendedJobs(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Recommended jobs retrieved successfully.", jobService.recommendJobs(principal.getId())));
    }

    @Operation(summary = "List my posted jobs (Employer/Admin)")
    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<JobResponse>>> myJobs(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Employer jobs retrieved successfully.", jobCrudService.listJobsByEmployer(principal.getId())));
    }

    @Operation(summary = "List pending jobs for moderation (Staff/Admin)")
    @GetMapping("/pending")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<JobResponse>>> pendingJobs() {
        return ResponseEntity.ok(ApiResponse.ok("Pending jobs retrieved successfully.", jobCrudService.listPendingJobsForModeration()));
    }

    @Operation(summary = "Get job detail by ID")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<JobResponse>> getJob(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal viewer
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Job retrieved successfully.", jobService.getJobDetail(id, viewer)));
    }

    @Operation(summary = "Create DRAFT job posting (Employer/Admin)")
    @PostMapping
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity<ApiResponse<JobResponse>> createJob(
            @Valid @RequestBody JobUpsertRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        JobResponse created = jobCrudService.createJob(req, principal, ClientIpResolver.resolve(request));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Job draft created successfully.", created));
    }

    @Operation(summary = "Update job posting")
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<JobResponse>> updateJob(
            @PathVariable Long id,
            @Valid @RequestBody JobUpsertRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        JobResponse updated = jobCrudService.updateJob(id, req, principal, ClientIpResolver.resolve(request));
        return ResponseEntity.ok(ApiResponse.ok("Job updated successfully.", updated));
    }

    @Operation(summary = "Soft-delete job posting")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteJob(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        jobCrudService.softDeleteJob(id, principal, ClientIpResolver.resolve(request));
        return ResponseEntity.ok(ApiResponse.ok("Job deleted successfully."));
    }

    @Operation(summary = "Submit DRAFT/REJECTED job for Staff approval")
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity<ApiResponse<JobResponse>> submitJob(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        JobResponse updated = jobService.submitForApproval(id, principal, ClientIpResolver.resolve(request));
        return ResponseEntity.ok(ApiResponse.ok("Job submitted for Staff review.", updated));
    }

    @Operation(summary = "Close an OPEN job posting")
    @PatchMapping("/{id}/close")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<JobResponse>> closeJob(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        JobResponse updated = jobService.closeJob(id, principal, ClientIpResolver.resolve(request));
        return ResponseEntity.ok(ApiResponse.ok("Job closed successfully.", updated));
    }

    @Operation(summary = "Approve or reject PENDING job (Staff/Admin)")
    @PatchMapping("/{id}/moderate")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<JobResponse>> moderateJob(
            @PathVariable Long id,
            @Valid @RequestBody JobModerateRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        JobResponse updated = jobService.moderateJob(
                id,
                req.action(),
                req.reason(),
                principal.getId(),
                ClientIpResolver.resolve(request)
        );
        return ResponseEntity.ok(ApiResponse.ok("Job moderation recorded.", updated));
    }
}
