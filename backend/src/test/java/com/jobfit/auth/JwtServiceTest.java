package com.jobfit.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for stateless HS256 JWT issuance, validation, and refresh token SHA-256 hashing.
 */
class JwtServiceTest {

    private JwtProperties properties;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        properties = new JwtProperties();
        properties.setSecret("jobfit-test-signing-key-with-more-than-32-bytes-length");
        properties.setAccessExpirationMs(900_000L);
        properties.setRefreshExpirationMs(604_800_000L);
        jwtService = new JwtService(properties);
    }

    @Test
    @DisplayName("Generates valid HS256 access token and extracts email, userId, and role")
    void generatesAndParsesAccessToken() {
        User user = User.builder()
                .id(42L)
                .email("admin@jobfit.vn")
                .role(Role.ADMIN)
                .build();

        String token = jwtService.generateAccessToken(user);
        Claims claims = jwtService.parseAndValidateAccessToken(token);

        assertThat(jwtService.extractEmail(claims)).isEqualTo("admin@jobfit.vn");
        assertThat(jwtService.extractUserId(claims)).isEqualTo(42L);
        assertThat(claims.get("role", String.class)).isEqualTo("ADMIN");
    }

    @Test
    @DisplayName("Rejects tampered JWT signature")
    void rejectsTamperedToken() {
        User user = User.builder().id(1L).email("seeker@jobfit.vn").role(Role.JOB_SEEKER).build();
        String token = jwtService.generateAccessToken(user);
        String tampered = token.substring(0, token.length() - 4) + "AAAA";

        assertThatThrownBy(() -> jwtService.parseAndValidateAccessToken(tampered))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("Rejects short JWT secrets (< 32 bytes)")
    void rejectsWeakSecret() {
        properties.setSecret("too-short");
        User user = User.builder().id(1L).email("a@b.com").role(Role.JOB_SEEKER).build();

        assertThatThrownBy(() -> jwtService.generateAccessToken(user))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("Opaque refresh tokens are unique and hash deterministically with SHA-256")
    void hashesRefreshTokensDeterministically() {
        String token1 = jwtService.generateOpaqueRefreshToken();
        String token2 = jwtService.generateOpaqueRefreshToken();

        assertThat(token1).isNotEqualTo(token2);
        assertThat(TokenHashUtil.sha256Hex(token1)).hasSize(64);
        assertThat(TokenHashUtil.sha256Hex(token1)).isEqualTo(TokenHashUtil.sha256Hex(token1));
    }
}
