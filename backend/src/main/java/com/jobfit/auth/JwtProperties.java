package com.jobfit.auth;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Externalized JWT configuration properties loaded from environment variables ({@code app.jwt.*}).
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

    /**
     * HS256 signing secret (must be at least 32 bytes; loaded from {@code JWT_SECRET}).
     */
    private String secret;

    /**
     * Access token time-to-live in milliseconds (default: 15 minutes = 900,000 ms).
     */
    private long accessExpirationMs = 900_000L;

    /**
     * Refresh token time-to-live in milliseconds (default: 7 days = 604,800,000 ms).
     */
    private long refreshExpirationMs = 604_800_000L;
}
