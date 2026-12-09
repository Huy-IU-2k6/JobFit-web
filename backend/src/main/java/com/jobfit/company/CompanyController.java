package com.jobfit.company;

import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import com.jobfit.common.PageResponse;
import com.jobfit.company.dto.CompanyRequest;
import com.jobfit.company.dto.CompanyResponse;
import com.jobfit.company.dto.CompanyVerifyRequest;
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
 * REST endpoints for employer company profile management and Staff/Admin verification.
 */
@RestController
@RequestMapping("/api/v1/companies")
@RequiredArgsConstructor
@Tag(name = "Companies", description = "Employer company profiles and verification workflow")
public class CompanyController {

    private final CompanyService companyService;

    @Operation(summary = "Search companies", description = "Lists active companies with keyword, verification status, sorting, and pagination.")
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<CompanyResponse>>> listCompanies(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String verificationStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) List<String> sort
    ) {
        PageResponse<CompanyResponse> result = companyService.listCompanies(q, verificationStatus, page, size, sort);
        return ResponseEntity.ok(ApiResponse.ok("Companies retrieved successfully.", result));
    }

    @Operation(summary = "List my companies (Employer/Admin)")
    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<CompanyResponse>>> listMyCompanies(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Employer companies retrieved successfully.", companyService.listMyCompanies(principal.getId())));
    }

    @Operation(summary = "Get company by ID")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<CompanyResponse>> getCompany(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Company retrieved successfully.", companyService.getById(id)));
    }

    @Operation(summary = "Create company profile (Employer/Admin)")
    @PostMapping
    @PreAuthorize("hasAnyRole('EMPLOYER', 'ADMIN')")
    public ResponseEntity<ApiResponse<CompanyResponse>> createCompany(
            @Valid @RequestBody CompanyRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        CompanyResponse created = companyService.createCompany(req, principal.getId(), ClientIpResolver.resolve(request));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Company created successfully.", created));
    }

    @Operation(summary = "Update company profile")
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<CompanyResponse>> updateCompany(
            @PathVariable Long id,
            @Valid @RequestBody CompanyRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        CompanyResponse updated = companyService.updateCompany(id, req, principal, ClientIpResolver.resolve(request));
        return ResponseEntity.ok(ApiResponse.ok("Company updated successfully.", updated));
    }

    @Operation(summary = "Verify or reject company (Staff/Admin)")
    @PatchMapping("/{id}/verify")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<CompanyResponse>> moderateCompany(
            @PathVariable Long id,
            @Valid @RequestBody CompanyVerifyRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        CompanyResponse updated = companyService.moderateVerification(
                id,
                req.status(),
                principal.getId(),
                ClientIpResolver.resolve(request)
        );
        return ResponseEntity.ok(ApiResponse.ok("Company verification status updated.", updated));
    }

    @Operation(summary = "Soft-delete company")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('EMPLOYER', 'STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteCompany(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        companyService.softDeleteCompany(id, principal, ClientIpResolver.resolve(request));
        return ResponseEntity.ok(ApiResponse.ok("Company deleted successfully."));
    }
}
