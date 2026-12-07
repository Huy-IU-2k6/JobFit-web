package com.jobfit.admin.user.dto;

import com.jobfit.auth.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Payload for updating a user account from the Admin panel ({@code PUT /api/v1/admin/users/{id}}).
 */
public record AdminUpdateUserRequest(
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
        String fullName,

        @Pattern(
                regexp = "^(\\+?[0-9\\s\\-()]{8,20})?$",
                message = "Phone number must be 8-20 characters containing digits, spaces, +, -, or parentheses"
        )
        String phone,

        @NotNull(message = "Role is required")
        Role role,

        @NotNull(message = "Active status is required")
        Boolean active,

        @NotNull(message = "Email verification status is required")
        Boolean emailVerified
) {
}
