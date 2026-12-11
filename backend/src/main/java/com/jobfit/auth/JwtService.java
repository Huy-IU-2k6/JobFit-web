package com.jobfit.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import javax.crypto.SecretKey;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Generates and verifies stateless HS256 JWT Access Tokens (15-minute TTL)
 * and issues cryptographically random Refresh Tokens (7-day TTL).
 */
@Service
@RequiredArgsConstructor
public class JwtService {

    private static final String CLAIM_USER_ID = "uid";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TOKEN_TYPE = "type";
    private static final String CLAIM_PASSWORD_HASH_FP = "pwh";
    private static final String CLAIM_FULL_NAME = "name";
    private static final String TYPE_ACCESS = "ACCESS";
    private static final String TYPE_PASSWORD_RESET = "PASSWORD_RESET";
    private static final String TYPE_GOOGLE_SIGNUP = "GOOGLE_SIGNUP";
    private static final long PASSWORD_RESET_TTL_MS = 30L * 60L * 1000L;
    private static final long GOOGLE_SIGNUP_TTL_MS = 15L * 60L * 1000L;
    private static final int MIN_SECRET_BYTES = 32;

    private final JwtProperties jwtProperties;

    /**
     * Generates a signed stateless JWT Access Token for the given user.
     *
     * @param user authenticated user entity
     * @return compact JWS string
     */
    public String generateAccessToken(User user) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(jwtProperties.getAccessExpirationMs());

        return Jwts.builder()
                .subject(user.getEmail())
                .claim(CLAIM_USER_ID, user.getId())
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_TOKEN_TYPE, TYPE_ACCESS)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(getSigningKey(), Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Generates a high-entropy opaque refresh token (stored hashed in MySQL {@code refresh_tokens}).
     */
    public String generateOpaqueRefreshToken() {
        return TokenHashUtil.generateOpaqueToken(48);
    }

    /**
     * Computes the expiration timestamp for a newly issued refresh token.
     */
    public LocalDateTime calculateRefreshTokenExpiry() {
        return LocalDateTime.ofInstant(
                Instant.now().plusMillis(jwtProperties.getRefreshExpirationMs()),
                ZoneOffset.UTC
        );
    }

    /**
     * Returns configured access token TTL in seconds for client metadata.
     */
    public long getAccessExpirationSeconds() {
        return jwtProperties.getAccessExpirationMs() / 1000L;
    }

    /**
     * Parses and verifies a JWT Access Token, returning its claims if valid.
     *
     * @throws JwtException if the token signature, expiration, or structure is invalid
     */
    public Claims parseAndValidateAccessToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String tokenType = claims.get(CLAIM_TOKEN_TYPE, String.class);
        if (!TYPE_ACCESS.equals(tokenType)) {
            throw new JwtException("Invalid JWT token type");
        }
        return claims;
    }

    /**
     * Generates a single-use, 30-minute signed JWT for password reset bound to a fingerprint of the
     * user's current password hash (automatically invalidated as soon as the password changes).
     */
    public String generatePasswordResetToken(User user) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(PASSWORD_RESET_TTL_MS);

        return Jwts.builder()
                .subject(user.getEmail())
                .claim(CLAIM_USER_ID, user.getId())
                .claim(CLAIM_TOKEN_TYPE, TYPE_PASSWORD_RESET)
                .claim(CLAIM_PASSWORD_HASH_FP, passwordHashFingerprint(user.getPasswordHash()))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(getSigningKey(), Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Parses and verifies a password-reset JWT, rejecting access tokens or expired/tampered tokens.
     */
    public Claims parseAndValidatePasswordResetToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String tokenType = claims.get(CLAIM_TOKEN_TYPE, String.class);
        if (!TYPE_PASSWORD_RESET.equals(tokenType)) {
            throw new JwtException("Invalid password reset token type");
        }
        return claims;
    }

    /**
     * Extracts the password-hash fingerprint embedded in a password-reset token.
     */
    public String extractPasswordHashFingerprint(Claims claims) {
        return claims.get(CLAIM_PASSWORD_HASH_FP, String.class);
    }

    /**
     * Computes a non-reversible 16-hex-character fingerprint of a BCrypt password hash so reset tokens
     * become invalid immediately after the password is changed.
     */
    public String passwordHashFingerprint(String passwordHash) {
        if (passwordHash == null || passwordHash.isBlank()) {
            return "";
        }
        return TokenHashUtil.sha256Hex(passwordHash).substring(0, 16);
    }

    /**
     * Generates a 15-minute signed onboarding token carrying a verified Google email so a first-time
     * Google user can select their role and complete profile details before account creation.
     */
    public String generateGoogleSignupToken(String email, String fullName) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(GOOGLE_SIGNUP_TTL_MS);

        return Jwts.builder()
                .subject(email)
                .claim(CLAIM_FULL_NAME, fullName == null ? "" : fullName)
                .claim(CLAIM_TOKEN_TYPE, TYPE_GOOGLE_SIGNUP)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(getSigningKey(), Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Parses and verifies a Google onboarding signup token.
     */
    public Claims parseAndValidateGoogleSignupToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String tokenType = claims.get(CLAIM_TOKEN_TYPE, String.class);
        if (!TYPE_GOOGLE_SIGNUP.equals(tokenType)) {
            throw new JwtException("Invalid Google signup token type");
        }
        return claims;
    }

    /**
     * Extracts the subject email from validated JWT claims.
     */
    public String extractEmail(Claims claims) {
        return claims.getSubject();
    }

    /**
     * Extracts the numeric user ID from validated JWT claims.
     */
    public Long extractUserId(Claims claims) {
        Number uid = claims.get(CLAIM_USER_ID, Number.class);
        return uid == null ? null : uid.longValue();
    }

    private SecretKey getSigningKey() {
        String secret = jwtProperties.getSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET environment variable must be configured with at least 32 bytes.");
        }
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }
}
