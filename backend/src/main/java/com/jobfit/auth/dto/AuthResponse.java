package com.jobfit.auth.dto;

import lombok.Builder;
import lombok.Getter;

/**
 * Authentication response containing the short-lived JWT Access Token, revocable Refresh Token,
 * and authenticated user profile snapshot.
 */
@Getter
@Builder
public class AuthResponse {

    private final String accessToken;
    private final String refreshToken;
    @Builder.Default
    private final String tokenType = "Bearer";
    private final long expiresIn;
    private final UserProfileResponse user;
    private final boolean verificationRequired;
}
