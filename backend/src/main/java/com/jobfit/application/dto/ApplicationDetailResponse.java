package com.jobfit.application.dto;

import com.jobfit.job.MatchResult;
import java.util.List;

/**
 * Application detail: summary, status timeline, and a live match breakdown
 * (matched / missing required skills) against the job's current requirements.
 */
public record ApplicationDetailResponse(
        ApplicationResponse application,
        List<TimelineEntry> timeline,
        MatchResult match
) {
}
