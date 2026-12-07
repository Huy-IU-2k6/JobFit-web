package com.jobfit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Baseline unit verification for the backend scaffold and BCrypt configuration.
 */
class JobFitApplicationTests {

    @Test
    @DisplayName("BCryptPasswordEncoder (strength 10) hashes and verifies passwords cleanly")
    void bcryptStrengthTenWorks() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);
        String raw = "Admin123!";
        String encoded = encoder.encode(raw);

        assertThat(encoded).startsWith("$2a$10$");
        assertThat(encoder.matches(raw, encoded)).isTrue();
        assertThat(encoder.matches("WrongPassword1!", encoded)).isFalse();
    }
}
