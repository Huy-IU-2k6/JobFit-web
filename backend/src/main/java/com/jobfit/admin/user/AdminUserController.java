package com.jobfit.admin.user;

import com.jobfit.admin.user.dto.AdminCreateUserRequest;
import com.jobfit.admin.user.dto.AdminUpdateUserRequest;
import com.jobfit.admin.user.dto.AdminUserResponse;
import com.jobfit.admin.user.dto.AdminUserSummaryResponse;
import com.jobfit.admin.user.dto.UpdateUserRoleRequest;
import com.jobfit.admin.user.dto.UpdateUserStatusRequest;
import com.jobfit.auth.Role;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import com.jobfit.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
 * Administrative REST controller managing user accounts, multi-criteria search/filtering,
 * role assignments, and soft deactivation under {@code /api/v1/admin/users}.
 */
@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(
        name = "Admin User Management",
        description = "User CRUD, multi-criteria search/filtering, RBAC role updates, and soft status toggles (ADMIN only)"
)
public class AdminUserController {

    private final AdminUserService adminUserService;

    /**
     * Lists users with keyword search (email, fullName, phone), 6 filter dimensions,
     * multi-column sorting, and configurable pagination ({@code 10, 20, 50, 100}).
     */
    @GetMapping
    @Operation(summary = "Search, filter, sort, and paginate users (ADMIN only)")
    public ResponseEntity<ApiResponse<PageResponse<AdminUserResponse>>> searchUsers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(required = false) Boolean emailVerified,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo,
            @RequestParam(required = false) Boolean hasPhone,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) List<String> sort
    ) {
        PageResponse<AdminUserResponse> result = adminUserService.searchUsers(
                keyword, role, isActive, emailVerified, createdFrom, createdTo, hasPhone, page, size, sort
        );
        return ResponseEntity.ok(ApiResponse.ok("Users retrieved successfully.", result));
    }

    /**
     * Returns numeric KPI counters grouped by role, active state, and email verification status.
     */
    @GetMapping("/summary")
    @Operation(summary = "Get numeric role and status KPI counters (ADMIN only)")
    public ResponseEntity<ApiResponse<AdminUserSummaryResponse>> getSummary() {
        AdminUserSummaryResponse summary = adminUserService.getSummary();
        return ResponseEntity.ok(ApiResponse.ok("User summary retrieved successfully.", summary));
    }

    /**
     * Retrieves detailed information for a single user by primary key.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get user details by ID (ADMIN only)")
    public ResponseEntity<ApiResponse<AdminUserResponse>> getUserById(@PathVariable Long id) {
        AdminUserResponse user = adminUserService.getUserById(id);
        return ResponseEntity.ok(ApiResponse.ok("User retrieved successfully.", user));
    }

    /**
     * Creates a new user account with any RBAC role and records an immutable audit trail entry.
     */
    @PostMapping
    @Operation(summary = "Create a new user account with any role (ADMIN only)")
    public ResponseEntity<ApiResponse<AdminUserResponse>> createUser(
            @Valid @RequestBody AdminCreateUserRequest request,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest servletRequest
    ) {
        AdminUserResponse created = adminUserService.createUser(
                request, principal.getId(), ClientIpResolver.resolve(servletRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("User created successfully.", created));
    }

    /**
     * Updates a user's profile, role, active state, and verification status while enforcing
     * self-lockout and last-active-admin guardrails.
     */
    @PutMapping("/{id}")
    @Operation(summary = "Update user profile, role, and status (ADMIN only)")
    public ResponseEntity<ApiResponse<AdminUserResponse>> updateUser(
            @PathVariable Long id,
            @Valid @RequestBody AdminUpdateUserRequest request,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest servletRequest
    ) {
        AdminUserResponse updated = adminUserService.updateUser(
                id, request, principal.getId(), ClientIpResolver.resolve(servletRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok("User updated successfully.", updated));
    }

    /**
     * Changes a user's RBAC role while blocking self-demotion and removing the last active ADMIN.
     */
    @PatchMapping("/{id}/role")
    @Operation(summary = "Change user RBAC role (ADMIN only)")
    public ResponseEntity<ApiResponse<AdminUserResponse>> updateUserRole(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRoleRequest request,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest servletRequest
    ) {
        AdminUserResponse updated = adminUserService.updateUserRole(
                id, request.role(), principal.getId(), ClientIpResolver.resolve(servletRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok("User role updated successfully.", updated));
    }

    /**
     * Soft-deactivates or reactivates a user account while blocking self-deactivation and
     * removing the last active ADMIN.
     */
    @PatchMapping("/{id}/status")
    @Operation(summary = "Soft-deactivate or reactivate a user account (ADMIN only)")
    public ResponseEntity<ApiResponse<AdminUserResponse>> updateUserStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest servletRequest
    ) {
        AdminUserResponse updated = adminUserService.updateUserStatus(
                id, request.active(), principal.getId(), ClientIpResolver.resolve(servletRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok("User status updated successfully.", updated));
    }
}
