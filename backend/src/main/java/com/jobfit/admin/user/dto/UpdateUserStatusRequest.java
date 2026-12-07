package com.jobfit.admin.user.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Payload for soft-deactivating or reactivating a user ({@code PATCH /api/v1/admin/users/{id}/status}).
 */
public record UpdateUserStatusRequest(
        @NotNull(message = "Active status is required")
        Boolean active
) {
}
