package com.jobfit.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled job that transitions overdue OPEN jobs past their application deadline to EXPIRED.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobExpireScheduler {

    private final JobService jobService;

    @Scheduled(cron = "0 0 0 * * *", zone = "${app.timezone:Asia/Ho_Chi_Minh}")
    public void expireJobsAtMidnight() {
        int count = jobService.expireOverdueJobs();
        if (count > 0) {
            log.info("JobExpireScheduler marked {} overdue jobs as EXPIRED", count);
        }
    }
}
