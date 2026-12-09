package com.jobfit.company;

import com.jobfit.company.dto.CompanyRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/companies")
@RequiredArgsConstructor
public class CompanyController {

    private static final Set<Integer> ALLOWED_PAGE_SIZES = Set.of(10, 20, 50, 100);

    private final CompanyService companyService;

    @GetMapping
    public ResponseEntity> listCompanies(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String verificationStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String direction
    ) {
        int safePage = Math.max(0, page);
        int safeSize = ALLOWED_PAGE_SIZES.contains(size) ? size : 10;
        String safeSort = switch (sortBy) {
            case "name" -> "name";
            case "verificationStatus" -> "verificationStatus";
            default -> "id";
        };
        Sort.Direction dir = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;

        Page<Company> result = companyService.listCompanies(
                q,
                verificationStatus,
                PageRequest.of(safePage, safeSize, Sort.by(dir, safeSort))
        );

        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", result
        ));
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity> listMyCompanies(Authentication auth) {
        Long userId = extractUserId(auth);
        List<Company> mine = companyService.listMyCompanies(userId);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", mine
        ));
    }

    @GetMapping("/{id}")
    public ResponseEntity> getCompany(@PathVariable Long id) {
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", companyService.getById(id)
        ));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity> createCompany(
            @Valid @RequestBody CompanyRequest req,
            Authentication auth
    ) {
        Long userId = extractUserId(auth);
        Company created = companyService.createCompany(req, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "success", true,
                "data", created
        ));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'STAFF', 'ADMIN')")
    public ResponseEntity> updateCompany(
            @PathVariable Long id,
            @Valid @RequestBody CompanyRequest req,
            Authentication auth
    ) {
        Long userId = extractUserId(auth);
        boolean isPrivileged = hasAnyRole(auth, "ROLE_STAFF", "ROLE_ADMIN");
        Company updated = companyService.updateCompany(id, req, userId, isPrivileged);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", updated
        ));
    }

    @PatchMapping("/{id}/verify")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity> moderateCompany(
            @PathVariable Long id,
            @RequestBody Map<String, String> body
    ) {
        String status = body != null ? body.get("status") : null;
        Company updated = companyService.moderateVerification(id, status);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", updated
        ));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'STAFF', 'ADMIN')")
    public ResponseEntity> deleteCompany(
            @PathVariable Long id,
            Authentication auth
    ) {
        Long userId = extractUserId(auth);
        boolean isPrivileged = hasAnyRole(auth, "ROLE_STAFF", "ROLE_ADMIN");
        companyService.softDeleteCompany(id, userId, isPrivileged);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Company deleted successfully"
        ));
    }

    private Long extractUserId(Authentication auth) {
        if (auth == null || auth.getPrincipal() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unauthorized");
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof Long id) {
            return id;
        }
        try {
            var getIdMethod = principal.getClass().getMethod("getId");
            Object val = getIdMethod.invoke(principal);
            if (val instanceof Long l) return l;
            if (val != null) return Long.parseLong(val.toString());
        } catch (Exception ignored) {
        }
        try {
            return Long.parseLong(auth.getName());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Cannot resolve user ID from token");
        }
    }

    private boolean hasAnyRole(Authentication auth, String... roles) {
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        List<String> targetRoles = Arrays.asList(roles);
        return auth.getAuthorities().stream()
                .anyMatch(a -> targetRoles.contains(a.getAuthority()));
    }
}
