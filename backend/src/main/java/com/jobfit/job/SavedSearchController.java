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
@RequestMapping("/api/v1/saved-searches")
@RequiredArgsConstructor
@PreAuthorize("hasRole('JOB_SEEKER')")
class SavedSearchController {

    private final SavedSearchService savedSearchService;

    public record CreateSavedSearchRequest(String name, String criteriaJson) {}
    public record RenameSavedSearchRequest(String name) {}

    @GetMapping
    public ResponseEntity> list(Authentication auth) {
        Long userId = resolveUserId(auth);
        return ResponseEntity.ok(Map.of("success", true, "data", savedSearchService.getSavedSearches(userId)));
    }

    @PostMapping
    public ResponseEntity> create(
            @RequestBody CreateSavedSearchRequest req,
            Authentication auth
    ) {
        Long userId = resolveUserId(auth);
        SavedSearch created = savedSearchService.createSavedSearch(
                userId,
                req != null ? req.name() : null,
                req != null ? req.criteriaJson() : null
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("success", true, "data", created));
    }

    @PatchMapping("/{id}")
    public ResponseEntity> rename(
            @PathVariable Long id,
            @RequestBody RenameSavedSearchRequest req,
            Authentication auth
    ) {
        Long userId = resolveUserId(auth);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", savedSearchService.renameSavedSearch(userId, id, req != null ? req.name() : null)
        ));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity> delete(
            @PathVariable Long id,
            Authentication auth
    ) {
        Long userId = resolveUserId(auth);
        savedSearchService.deleteSavedSearch(userId, id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Saved search deleted"));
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
