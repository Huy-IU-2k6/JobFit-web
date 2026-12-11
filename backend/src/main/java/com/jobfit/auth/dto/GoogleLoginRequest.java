package com.jobfit.auth.dto;

import com.jobfit.auth.Role;
import jakarta.validation.constraints.NotBlank;

/**
 * Request payload for authenticating via a Google Identity Services ID token.
 */
public record GoogleLoginRequest(
        @NotBlank(message = "Google ID token is required.")
        String idToken,

        Role role
) {
}
