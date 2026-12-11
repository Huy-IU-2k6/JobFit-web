package com.jobfit.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Getter;

/**
 * Authentication response containing the short-lived JWT Access Token, revocable Refresh Token,
 * and authenticated user profile snapshot — or pending onboarding metadata for first-time Google sign-ins.
 */
@Getter
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuthResponse {

    private final String accessToken;
    private final String refreshToken;
    @Builder.Default
    private final String tokenType = "Bearer";
    private final long expiresIn;
    private final UserProfileResponse user;
    private final boolean verificationRequired;
    private final boolean needsRegistration;
    private final String googleSignupToken;
    private final String pendingEmail;
    private final String pendingFullName;
}
