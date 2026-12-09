package com.jobfit.job;

import com.jobfit.job.dto.JobUpsertRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;
    private final JobCrudService jobCrudService;

    @GetMapping
    public ResponseEntity> searchJobs(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) String jobType,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) BigDecimal minSalary,
            @RequestParam(required = false) Integer minExp,
            @RequestParam(required = false) Long skillId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "created_at") String sortBy,
            @RequestParam(defaultValue = "desc") String direction
    ) {
        Pageable pageable = jobService.normalizePageable(page, size, sortBy, direction);
        Page<Job> result = jobService.searchJobs(
                q, workMode, jobType, location, minSalary, minExp, skillId, pageable
        );
        return ResponseEntity.ok(Map.of("success", true, "data", result));
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity> myJobs(Authentication auth) {
        Long userId = extractUserId(auth);
        List<Job> jobs = jobCrudService.listJobsByEmployer(userId);
        return ResponseEntity.ok(Map.of("success", true, "data", jobs));
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity> pendingJobs() {
        return ResponseEntity.ok(Map.of("success", true, "data", jobCrudService.listPendingJobsForModeration()));
    }

    @GetMapping("/{id}")
    public ResponseEntity> getJob(@PathVariable Long id) {
        return ResponseEntity.ok(Map.of("success", true, "data", jobCrudService.getJobDetail(id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity> createJob(
            @Valid @RequestBody JobUpsertRequest req,
            Authentication auth
    ) {
        Long userId = extractUserId(auth);
        boolean isPrivileged = hasAnyRole(auth, "ROLE_ADMIN");
        Job created = jobCrudService.createJob(req, userId, isPrivileged);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("success", true, "data", created));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'STAFF', 'ADMIN')")
    public ResponseEntity> updateJob(
            @PathVariable Long id,
            @Valid @RequestBody JobUpsertRequest req,
            Authentication auth
    ) {
        Long userId = extractUserId(auth);
        boolean isPrivileged = hasAnyRole(auth, "ROLE_STAFF", "ROLE_ADMIN");
        return ResponseEntity.ok(Map.of("success", true, "data", jobCrudService.updateJob(id, req, userId, isPrivileged)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'STAFF', 'ADMIN')")
    public ResponseEntity> deleteJob(
            @PathVariable Long id,
            Authentication auth
    ) {
        Long userId = extractUserId(auth);
        boolean isPrivileged = hasAnyRole(auth, "ROLE_STAFF", "ROLE_ADMIN");
        jobCrudService.softDeleteJob(id, userId, isPrivileged);
        return ResponseEntity.ok(Map.of("success", true, "message", "Job deleted successfully"));
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity> submitJob(
            @PathVariable Long id,
            Authentication auth
    ) {
        Long userId = extractUserId(auth);
        return ResponseEntity.ok(Map.of("success", true, "data", jobService.submitForApproval(id, userId)));
    }

    @PatchMapping("/{id}/moderate")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity> moderateJob(
            @PathVariable Long id,
            @RequestBody Map<String, String> body
    ) {
        String action = body != null ? body.get("action") : null;
        String reason = body != null ? body.get("reason") : null;
        return ResponseEntity.ok(Map.of("success", true, "data", jobService.moderateJob(id, action, reason)));
    }

    private Long extractUserId(Authentication auth) {
        if (auth == null || auth.getPrincipal() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unauthorized");
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof Long id) return id;
        try {
            var method = principal.getClass().getMethod("getId");
            Object val = method.invoke(principal);
            if (val instanceof Long l) return l;
            if (val != null) return Long.parseLong(val.toString());
        } catch (Exception ignored) {
        }
        try {
            return Long.parseLong(auth.getName());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Cannot resolve user ID");
        }
    }

    private boolean hasAnyRole(Authentication auth, String... roles) {
        if (auth == null || auth.getAuthorities() == null) return false;
        List<String> allowed = Arrays.asList(roles);
        return auth.getAuthorities().stream().anyMatch(a -> allowed.contains(a.getAuthority()));
    }
}
