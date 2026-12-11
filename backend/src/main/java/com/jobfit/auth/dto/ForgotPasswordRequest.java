package com.jobfit.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for initiating a self-service password reset email.
 */
public record ForgotPasswordRequest(
        @NotBlank(message = "Email address is required.")
        @Email(message = "Please enter a valid email address.")
        @Size(max = 255, message = "Email address must not exceed 255 characters.")
        String email
) {
}
