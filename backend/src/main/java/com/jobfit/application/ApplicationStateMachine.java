package com.jobfit.application;

import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Application workflow state machine. Only these transitions are legal:
 *
 * <pre>
 * SUBMITTED -> REVIEWING -> SHORTLISTED -> INTERVIEW_SCHEDULED -> OFFERED -> HIRED
 *   any non-terminal state -> REJECTED   (employer)
 *   any non-terminal state -> WITHDRAWN  (owning job seeker)
 *   INTERVIEW_SCHEDULED -> SHORTLISTED   (system, when the last scheduled interview is cancelled)
 * </pre>
 *
 * <p>{@code INTERVIEW_SCHEDULED} can only be entered by the interview scheduler (never set manually), and
 * {@code HIRED}, {@code REJECTED}, {@code WITHDRAWN} are terminal. Illegal jumps raise HTTP 409
 * {@code INVALID_STATUS_TRANSITION}; a legal transition requested by the wrong actor raises HTTP 403.
 */
@Component
public class ApplicationStateMachine {

    /**
     * Who requests a transition.
     */
    public enum Actor {
        SEEKER,
        EMPLOYER,
        SYSTEM
    }

    private static final Map<ApplicationStatus, Set<ApplicationStatus>> TRANSITIONS = buildTransitions();

    private static Map<ApplicationStatus, Set<ApplicationStatus>> buildTransitions() {
        Map<ApplicationStatus, Set<ApplicationStatus>> map = new EnumMap<>(ApplicationStatus.class);
        map.put(ApplicationStatus.SUBMITTED, EnumSet.of(
                ApplicationStatus.REVIEWING, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN));
        map.put(ApplicationStatus.REVIEWING, EnumSet.of(
                ApplicationStatus.SHORTLISTED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN));
        map.put(ApplicationStatus.SHORTLISTED, EnumSet.of(
                ApplicationStatus.INTERVIEW_SCHEDULED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN));
        map.put(ApplicationStatus.INTERVIEW_SCHEDULED, EnumSet.of(
                ApplicationStatus.OFFERED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN,
                ApplicationStatus.SHORTLISTED));
        map.put(ApplicationStatus.OFFERED, EnumSet.of(
                ApplicationStatus.HIRED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN));
        map.put(ApplicationStatus.HIRED, EnumSet.noneOf(ApplicationStatus.class));
        map.put(ApplicationStatus.REJECTED, EnumSet.noneOf(ApplicationStatus.class));
        map.put(ApplicationStatus.WITHDRAWN, EnumSet.noneOf(ApplicationStatus.class));
        return Collections.unmodifiableMap(map);
    }

    /**
     * Returns whether {@code from -> to} is a legal edge of the workflow graph (ignoring the actor).
     */
    public boolean canTransition(ApplicationStatus from, ApplicationStatus to) {
        return from != null && to != null && TRANSITIONS.get(from).contains(to);
    }

    /**
     * Returns the target states the given actor may move the application to from {@code from}
     * (used by the UI to render only valid action buttons).
     */
    public Set<ApplicationStatus> allowedNext(ApplicationStatus from, Actor actor) {
        Set<ApplicationStatus> result = EnumSet.noneOf(ApplicationStatus.class);
        for (ApplicationStatus target : TRANSITIONS.get(from)) {
            if (actorMayEnter(from, target, actor)) {
                result.add(target);
            }
        }
        return result;
    }

    /**
     * Validates a transition request.
     *
     * @throws ConflictException  (409 {@code INVALID_STATUS_TRANSITION}) for an illegal jump
     * @throws ForbiddenException (403) when the actor is not allowed to perform a legal transition
     */
    public void assertTransition(ApplicationStatus from, ApplicationStatus to, Actor actor) {
        if (from == to) {
            throw new ConflictException("INVALID_STATUS_TRANSITION", "The application is already " + to + ".");
        }
        if (!canTransition(from, to)) {
            String hint = from.isTerminal()
                    ? " " + from + " is a final state."
                    : " Allowed next states: " + TRANSITIONS.get(from) + ".";
            throw new ConflictException("INVALID_STATUS_TRANSITION",
                    "Cannot change application status from " + from + " to " + to + "." + hint);
        }
        if (!actorMayEnter(from, to, actor)) {
            if (to == ApplicationStatus.INTERVIEW_SCHEDULED) {
                throw new ConflictException("INVALID_STATUS_TRANSITION",
                        "Schedule an interview to move the application to INTERVIEW_SCHEDULED.");
            }
            throw new ForbiddenException("You are not allowed to move this application to " + to + ".");
        }
    }

    private static boolean actorMayEnter(ApplicationStatus from, ApplicationStatus to, Actor actor) {
        if (to == ApplicationStatus.WITHDRAWN) {
            return actor == Actor.SEEKER;
        }
        if (to == ApplicationStatus.INTERVIEW_SCHEDULED) {
            return actor == Actor.SYSTEM;
        }
        if (from == ApplicationStatus.INTERVIEW_SCHEDULED && to == ApplicationStatus.SHORTLISTED) {
            return actor == Actor.SYSTEM;
        }
        return actor == Actor.EMPLOYER || actor == Actor.SYSTEM;
    }
}
