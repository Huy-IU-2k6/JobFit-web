package com.jobfit.config;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.EstimationProbe;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Tracks failed login attempts per client IP using Bucket4j token buckets.
 * Allows up to {@code app.rate-limit.login-max-failed-attempts} (default 5) failed attempts
 * per {@code app.rate-limit.login-window-minutes} (default 1 minute) window per IP.
 */
@Service
public class LoginRateLimitService {

    private final int maxFailedAttempts;
    private final int windowMinutes;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public LoginRateLimitService(
            @Value("${app.rate-limit.login-max-failed-attempts:5}") int maxFailedAttempts,
            @Value("${app.rate-limit.login-window-minutes:1}") int windowMinutes
    ) {
        this.maxFailedAttempts = maxFailedAttempts;
        this.windowMinutes = windowMinutes;
    }

    /**
     * Checks whether the given IP is currently rate-limited without consuming a token.
     *
     * @param clientIp resolved client IP address
     * @return seconds to wait before retrying ({@code > 0} when blocked, {@code 0} when allowed)
     */
    public long getRetryAfterSecondsIfBlocked(String clientIp) {
        Bucket bucket = buckets.get(normalizeIp(clientIp));
        if (bucket == null) {
            return 0L;
        }
        EstimationProbe probe = bucket.estimateAbilityToConsume(1);
        if (probe.canBeConsumed()) {
            return 0L;
        }
        long waitSeconds = TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill());
        return Math.max(1L, waitSeconds + 1L);
    }

    /**
     * Consumes one failure token after an invalid login attempt from the given IP.
     *
     * @param clientIp resolved client IP address
     */
    public void recordFailedAttempt(String clientIp) {
        Bucket bucket = buckets.computeIfAbsent(normalizeIp(clientIp), ignored -> createNewBucket());
        bucket.tryConsume(1);
    }

    /**
     * Resets the failure bucket for an IP after a successful authentication.
     *
     * @param clientIp resolved client IP address
     */
    public void reset(String clientIp) {
        buckets.remove(normalizeIp(clientIp));
    }

    /**
     * Clears all tracked buckets (intended for isolated test cleanup).
     */
    public void clearAll() {
        buckets.clear();
    }

    private Bucket createNewBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(maxFailedAttempts)
                .refillIntervally(maxFailedAttempts, Duration.ofMinutes(windowMinutes))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private String normalizeIp(String clientIp) {
        return clientIp == null || clientIp.isBlank() ? "unknown" : clientIp.trim();
    }
}
