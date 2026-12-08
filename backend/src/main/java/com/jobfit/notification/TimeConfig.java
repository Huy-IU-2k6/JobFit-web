package com.jobfit.notification;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the business {@link Clock} used by notification, application, and interview logic.
 * All interview times are wall-clock times in {@code app.timezone} (default {@code Asia/Ho_Chi_Minh}),
 * so "now" must be evaluated in the same zone regardless of the server JVM default time zone.
 * Injecting the clock also makes time-dependent rules deterministic in unit tests.
 */
@Configuration
public class TimeConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock businessClock(@Value("${app.timezone:Asia/Ho_Chi_Minh}") String timezone) {
        return Clock.system(ZoneId.of(timezone));
    }
}
