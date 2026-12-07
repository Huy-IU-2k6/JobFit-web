package com.jobfit.admin.user.dto;

import com.jobfit.auth.Role;
import jakarta.validation.constraints.NotNull;

/**
 * Payload for changing a user's RBAC role ({@code PATCH /api/v1/admin/users/{id}/role}).
 */
public record UpdateUserRoleRequest(
        @NotNull(message = "Role is required")
        Role role
) {
}
