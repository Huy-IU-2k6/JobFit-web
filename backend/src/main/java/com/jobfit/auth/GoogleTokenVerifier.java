package com.jobfit.auth;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jobfit.common.exception.ApiException;
import com.jobfit.common.exception.UnauthorizedException;
import java.time.Instant;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Verifies Google Identity Services (OAuth 2.0 / OIDC) ID tokens against Google's official
 * {@code tokeninfo} endpoint and enforces audience ({@code aud}), issuer ({@code iss}),
 * expiration ({@code exp}), and verified email checks.
 */
@Slf4j
@Service
public class GoogleTokenVerifier {

    private static final String DEFAULT_TOKEN_INFO_URL = "https://oauth2.googleapis.com/tokeninfo";
    private static final Set<String> VALID_ISSUERS = Set.of(
            "https://accounts.google.com",
            "accounts.google.com"
    );

    private final RestClient restClient;
    private final String clientId;
    private final String tokenInfoUrl;

    @Autowired
    public GoogleTokenVerifier(
            @Value("${app.google.client-id:}") String clientId,
            @Value("${app.google.token-info-url:" + DEFAULT_TOKEN_INFO_URL + "}") String tokenInfoUrl
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(8000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
        this.clientId = clientId == null ? "" : clientId.trim();
        this.tokenInfoUrl = tokenInfoUrl == null || tokenInfoUrl.isBlank()
                ? DEFAULT_TOKEN_INFO_URL
                : tokenInfoUrl.trim();
    }

    /**
     * Returns whether Google Sign-In is configured with a non-empty OAuth Client ID.
     */
    public boolean isEnabled() {
        return !clientId.isBlank();
    }

    /**
     * Returns the configured Google OAuth Client ID (blank when disabled).
     */
    public String getClientId() {
        return clientId;
    }

    /**
     * Validates a Google ID token and extracts the verified Google user identity.
     *
     * @param idToken compact OIDC ID token issued by Google Identity Services
     * @return verified {@link GoogleUserInfo}
     */
    public GoogleUserInfo verify(String idToken) {
        if (!isEnabled()) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "GOOGLE_AUTH_NOT_CONFIGURED",
                    "Google Sign-In is not configured on this server. Set GOOGLE_CLIENT_ID in environment settings."
            );
        }
        if (idToken == null || idToken.isBlank()) {
            throw new UnauthorizedException("INVALID_GOOGLE_TOKEN", "Google ID token is missing.");
        }

        GoogleTokenInfoPayload payload;
        try {
            payload = restClient.get()
                    .uri(tokenInfoUrl + "?id_token={idToken}", idToken.trim())
                    .retrieve()
                    .body(GoogleTokenInfoPayload.class);
        } catch (RestClientException ex) {
            log.warn("Google ID token verification failed: {}", ex.getMessage());
            throw new UnauthorizedException("INVALID_GOOGLE_TOKEN", "Invalid or expired Google sign-in token.");
        }

        if (payload == null || payload.email() == null || payload.email().isBlank()) {
            throw new UnauthorizedException("INVALID_GOOGLE_TOKEN", "Google token did not return an email address.");
        }
        if (!clientId.equals(payload.aud())) {
            log.warn("Rejected Google token with mismatched audience");
            throw new UnauthorizedException("INVALID_GOOGLE_TOKEN", "Google sign-in token audience mismatch.");
        }
        if (payload.iss() != null && !VALID_ISSUERS.contains(payload.iss())) {
            throw new UnauthorizedException("INVALID_GOOGLE_TOKEN", "Invalid Google token issuer.");
        }
        if (!"true".equalsIgnoreCase(payload.emailVerified())) {
            throw new UnauthorizedException("GOOGLE_EMAIL_UNVERIFIED", "Your Google email address is not verified.");
        }
        if (payload.exp() != null && !payload.exp().isBlank()) {
            try {
                long expEpoch = Long.parseLong(payload.exp());
                if (Instant.now().getEpochSecond() >= expEpoch) {
                    throw new UnauthorizedException("GOOGLE_TOKEN_EXPIRED", "Google sign-in token has expired.");
                }
            } catch (NumberFormatException ignored) {
                // Ignore malformed exp if Google already accepted token freshness.
            }
        }

        String displayName = (payload.name() != null && !payload.name().isBlank())
                ? payload.name().trim()
                : payload.email().substring(0, payload.email().indexOf('@'));
        return new GoogleUserInfo(payload.email().trim().toLowerCase(), displayName, payload.sub());
    }

    /**
     * Verified Google account identity extracted from a validated ID token.
     */
    public record GoogleUserInfo(String email, String fullName, String subject) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record GoogleTokenInfoPayload(
            String aud,
            String iss,
            String sub,
            String email,
            @JsonProperty("email_verified") String emailVerified,
            String name,
            String exp
    ) {
    }
}
