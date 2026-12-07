package com.jobfit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Baseline unit verification for the backend scaffold, BCrypt configuration,
 * and fixed demo account hashes in database/seed-data.sql.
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

    @Test
    @DisplayName("Seeded demo accounts in database/seed-data.sql have valid BCrypt strength-10 hashes")
    void seedDataDemoHashesMatchExpectedPasswords() throws IOException {
        Path seedFile = Path.of("..", "database", "seed-data.sql").normalize();
        assertThat(seedFile).exists();

        String sql = Files.readString(seedFile);
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);

        Map<String, String> demoAccounts = Map.of(
                "admin@jobfit.vn", "Admin123!",
                "staff@jobfit.vn", "Staff123!",
                "hr@techviet.vn", "Employer123!",
                "seeker@jobfit.vn", "Seeker123!"
        );

        for (Map.Entry<String, String> entry : demoAccounts.entrySet()) {
            String email = Pattern.quote(entry.getKey());
            Pattern rowPattern = Pattern.compile("'" + email + "',\\s*'(\\$2a\\$10\\$[^']+)'");
            Matcher matcher = rowPattern.matcher(sql);
            assertThat(matcher.find())
                    .as("Expected BCrypt hash row for %s", entry.getKey())
                    .isTrue();
            String hash = matcher.group(1);
            assertThat(encoder.matches(entry.getValue(), hash))
                    .as("BCrypt hash for %s must match demo password", entry.getKey())
                    .isTrue();
        }
    }
}
