package com.jobfit.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Payload for updating the authenticated user's profile ({@code PUT /api/v1/users/me}).
 */
public record UpdateProfileRequest(
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
        String fullName,

        @Pattern(
                regexp = "^(\\+?[0-9\\s\\-()]{8,20})?$",
                message = "Phone number must be 8-20 characters containing digits, spaces, +, -, or parentheses"
        )
        String phone
) {
}
