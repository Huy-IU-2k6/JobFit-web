package com.jobfit.auth.dto;

import com.jobfit.auth.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload to complete profile & role selection for a first-time Google Sign-In user.
 */
public record GoogleCompleteRegistrationRequest(
        @NotBlank(message = "Google signup token is required.")
        String signupToken,

        @NotNull(message = "Please select an account role (JOB_SEEKER or EMPLOYER).")
        Role role,

        @NotBlank(message = "Full name is required.")
        @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters.")
        String fullName,

        @Pattern(
                regexp = "^(\\+?[0-9\\s\\-()]{8,20})?$",
                message = "Phone number must be 8–20 characters containing digits, +, spaces, -, or parentheses."
        )
        String phone
) {
}
