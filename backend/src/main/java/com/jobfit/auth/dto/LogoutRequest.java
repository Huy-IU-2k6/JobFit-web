package com.jobfit.auth.dto;

/**
 * Optional payload for {@code POST /api/v1/auth/logout}.
 * When {@code refreshToken} is omitted, all active refresh tokens for the authenticated user are revoked.
 */
public record LogoutRequest(
        String refreshToken
) {
}
