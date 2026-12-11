package com.jobfit.auth.dto;

/**
 * Public runtime authentication configuration returned to the frontend (e.g. Google OAuth Client ID).
 */
public record AuthConfigResponse(
        boolean googleEnabled,
        String googleClientId
) {
}
