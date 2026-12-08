package com.jobfit.application;

import java.util.EnumSet;
import java.util.Set;

/**
 * The 8 states of the application workflow ({@code chk_applications_status}).
 */
public enum ApplicationStatus {
    SUBMITTED,
    REVIEWING,
    SHORTLISTED,
    INTERVIEW_SCHEDULED,
    OFFERED,
    HIRED,
    REJECTED,
    WITHDRAWN;

    /** States after which no further transition is possible. */
    public static final Set<ApplicationStatus> TERMINAL = EnumSet.of(HIRED, REJECTED, WITHDRAWN);

    /** States in which the application is still in progress. */
    public static final Set<ApplicationStatus> ACTIVE = EnumSet.complementOf(EnumSet.of(HIRED, REJECTED, WITHDRAWN));

    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }
}
