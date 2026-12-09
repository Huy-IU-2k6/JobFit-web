package com.jobfit.job;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@PreAuthorize("hasRole('JOB_SEEKER')")
class SavedJobController {

    private final SavedJobService savedJobService;

    public record SaveJobRequest(String note) {}

    @GetMapping("/saved-jobs")
    public ResponseEntity> listSavedJobs(Authentication auth) {
        Long seekerId = resolveUserId(auth);
        return ResponseEntity.ok(Map.of("success", true, "data", savedJobService.getSavedJobs(seekerId)));
    }

    @PostMapping("/jobs/{jobId}/save")
    public ResponseEntity> saveJob(
            @PathVariable Long jobId,
            @RequestBody(required = false) SaveJobRequest req,
            Authentication auth
    ) {
        Long seekerId = resolveUserId(auth);
        String note = req != null ? req.note() : null;
        return ResponseEntity.ok(Map.of("success", true, "data", savedJobService.saveOrUpdateJob(seekerId, jobId, note)));
    }

    @DeleteMapping("/jobs/{jobId}/save")
    public ResponseEntity> unsaveJob(
            @PathVariable Long jobId,
            Authentication auth
    ) {
        Long seekerId = resolveUserId(auth);
        savedJobService.unsaveJob(seekerId, jobId);
        return ResponseEntity.ok(Map.of("success", true, "message", "Removed from saved jobs"));
    }

    private Long resolveUserId(Authentication auth) {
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
}
