package com.jobfit.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for Bucket4j per-IP failed login rate limiting (5 failed attempts / minute / IP).
 */
class LoginRateLimitServiceTest {

    private LoginRateLimitService rateLimitService;

    @BeforeEach
    void setUp() {
        rateLimitService = new LoginRateLimitService(5, 1);
    }

    @Test
    @DisplayName("Blocks IP after 5 failed attempts while isolating other client IPs")
    void blocksAfterFiveFailuresAndIsolatesIps() {
        String attackerIp = "203.0.113.10";
        String otherIp = "203.0.113.20";

        for (int i = 0; i < 4; i++) {
            rateLimitService.recordFailedAttempt(attackerIp);
            assertThat(rateLimitService.getRetryAfterSecondsIfBlocked(attackerIp)).isZero();
        }

        // 5th failed attempt consumes the last token
        rateLimitService.recordFailedAttempt(attackerIp);
        assertThat(rateLimitService.getRetryAfterSecondsIfBlocked(attackerIp)).isGreaterThan(0L);
        assertThat(rateLimitService.getRetryAfterSecondsIfBlocked(otherIp)).isZero();

        // Successful login clears the bucket
        rateLimitService.reset(attackerIp);
        assertThat(rateLimitService.getRetryAfterSecondsIfBlocked(attackerIp)).isZero();
    }
}
