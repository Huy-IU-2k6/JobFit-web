package com.jobfit.interview;

import com.jobfit.application.ApplicationStatus;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.interview.dto.ConflictSlot;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Interview scheduling rules and interval-overlap conflict detection.
 *
 * <ol>
 *   <li>Start must be in the future and at most {@value #MAX_DAYS_AHEAD} days ahead.</li>
 *   <li>End must be after start; duration between 15 minutes and 8 hours.</li>
 *   <li>The application must be {@code SHORTLISTED} (first round) or {@code INTERVIEW_SCHEDULED} (next round).</li>
 *   <li>Neither the interviewer nor the candidate may have another {@code SCHEDULED} interview where
 *       {@code existing_start < new_end AND existing_end > new_start} (HTTP 409 {@code INTERVIEW_CONFLICT}).</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
public class InterviewConflictService {

    static final Duration MIN_DURATION = Duration.ofMinutes(15);
    static final Duration MAX_DURATION = Duration.ofHours(8);
    static final int MAX_DAYS_AHEAD = 180;
    static final Set<ApplicationStatus> SCHEDULABLE = EnumSet.of(
            ApplicationStatus.SHORTLISTED, ApplicationStatus.INTERVIEW_SCHEDULED);
    private static final DateTimeFormatter SLOT_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final InterviewRepository interviewRepository;

    /**
     * Validates the time window (HTTP 400 on invalid input).
     */
    public void validateTimeWindow(LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        if (start == null || end == null) {
            throw new BadRequestException("INVALID_INTERVIEW_TIME", "Start and end times are required.");
        }
        if (!start.isAfter(now)) {
            throw new BadRequestException("INTERVIEW_IN_PAST", "Interviews must be scheduled in the future.");
        }
        if (!end.isAfter(start)) {
            throw new BadRequestException("INVALID_INTERVIEW_TIME", "End time must be after start time.");
        }
        Duration duration = Duration.between(start, end);
        if (duration.compareTo(MIN_DURATION) < 0 || duration.compareTo(MAX_DURATION) > 0) {
            throw new BadRequestException("INVALID_INTERVIEW_DURATION",
                    "Interview duration must be between 15 minutes and 8 hours.");
        }
        if (start.isAfter(now.plusDays(MAX_DAYS_AHEAD))) {
            throw new BadRequestException("INTERVIEW_TOO_FAR",
                    "Interviews can be scheduled at most " + MAX_DAYS_AHEAD + " days ahead.");
        }
    }

    /**
     * Ensures the application can receive an interview (HTTP 409 otherwise).
     */
    public void validateApplicationStatus(ApplicationStatus status) {
        if (!SCHEDULABLE.contains(status)) {
            throw new ConflictException("APPLICATION_NOT_SHORTLISTED",
                    "Only SHORTLISTED applications can be scheduled for an interview (current status: " + status + ").");
        }
    }

    /**
     * Returns every scheduled interview overlapping the slot for the interviewer or the candidate.
     *
     * @param excludeInterviewId interview being rescheduled (ignored in the check), nullable
     */
    public List<ConflictSlot> findConflicts(
            Long interviewerId, Long seekerId, LocalDateTime start, LocalDateTime end, Long excludeInterviewId) {
        List<ConflictSlot> conflicts = new ArrayList<>();
        for (Interview existing : interviewRepository.findInterviewerConflicts(interviewerId, start, end, excludeInterviewId)) {
            conflicts.add(new ConflictSlot(existing.getId(), "INTERVIEWER",
                    existing.getScheduledStart(), existing.getScheduledEnd()));
        }
        for (Interview existing : interviewRepository.findSeekerConflicts(seekerId, start, end, excludeInterviewId)) {
            boolean alreadyListed = conflicts.stream().anyMatch(c -> c.interviewId().equals(existing.getId()));
            if (!alreadyListed) {
                conflicts.add(new ConflictSlot(existing.getId(), "CANDIDATE",
                        existing.getScheduledStart(), existing.getScheduledEnd()));
            }
        }
        return conflicts;
    }

    /**
     * Throws HTTP 409 {@code INTERVIEW_CONFLICT} describing the first overlapping slot, if any.
     */
    public void assertNoConflict(
            Long interviewerId, Long seekerId, LocalDateTime start, LocalDateTime end, Long excludeInterviewId) {
        List<ConflictSlot> conflicts = findConflicts(interviewerId, seekerId, start, end, excludeInterviewId);
        if (!conflicts.isEmpty()) {
            ConflictSlot first = conflicts.get(0);
            String who = "INTERVIEWER".equals(first.party()) ? "The interviewer" : "The candidate";
            throw new ConflictException("INTERVIEW_CONFLICT",
                    who + " already has an interview from " + first.scheduledStart().format(SLOT_FORMAT)
                            + " to " + first.scheduledEnd().format(TIME_FORMAT) + ". Please choose another time.");
        }
    }

    /**
     * Pure overlap predicate (half-open intervals), shared with unit tests and documentation.
     */
    public static boolean overlaps(LocalDateTime existingStart, LocalDateTime existingEnd,
                                   LocalDateTime newStart, LocalDateTime newEnd) {
        return existingStart.isBefore(newEnd) && existingEnd.isAfter(newStart);
    }
}
