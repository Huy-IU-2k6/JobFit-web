package com.jobfit.auth.dto;

import com.jobfit.auth.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Payload for public user self-registration ({@code POST /api/v1/auth/register}).
 */
public record RegisterRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid email address")
        @Size(max = 255, message = "Email must not exceed 255 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).{8,72}$",
                message = "Password must be 8-72 characters and include uppercase, lowercase, number, and special character"
        )
        String password,

        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
        String fullName,

        @Pattern(
                regexp = "^(\\+?[0-9\\s\\-()]{8,20})?$",
                message = "Phone number must be 8-20 characters containing digits, spaces, +, -, or parentheses"
        )
        String phone,

        Role role
) {
}
