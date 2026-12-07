package com.jobfit.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Payload for exchanging a valid refresh token ({@code POST /api/v1/auth/refresh}).
 */
public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token is required")
        String refreshToken
) {
}
