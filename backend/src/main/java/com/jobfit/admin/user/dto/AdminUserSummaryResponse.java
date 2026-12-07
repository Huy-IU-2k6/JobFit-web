package com.jobfit.admin.user.dto;

import lombok.Builder;
import lombok.Getter;

/**
 * Simple numeric role and status KPI counters for the Admin Users summary cards.
 */
@Getter
@Builder
public class AdminUserSummaryResponse {

    private final long totalUsers;
    private final long activeUsers;
    private final long inactiveUsers;
    private final long verifiedUsers;
    private final long adminCount;
    private final long staffCount;
    private final long employerCount;
    private final long jobSeekerCount;
}
