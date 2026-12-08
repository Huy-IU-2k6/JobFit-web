package com.jobfit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobfit.application.ApplicationStateMachine.Actor;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Unit tests for the 8-state application workflow.
 */
class ApplicationStateMachineTest {

    private final ApplicationStateMachine machine = new ApplicationStateMachine();

    @ParameterizedTest(name = "{0} -> {1} is legal for the employer")
    @CsvSource({
        "SUBMITTED, REVIEWING",
        "REVIEWING, SHORTLISTED",
        "INTERVIEW_SCHEDULED, OFFERED",
        "OFFERED, HIRED",
        "SUBMITTED, REJECTED",
        "OFFERED, REJECTED"
    })
    void employerHappyPath(ApplicationStatus from, ApplicationStatus to) {
        assertThatCode(() -> machine.assertTransition(from, to, Actor.EMPLOYER)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0} -> {1} is rejected with 409")
    @CsvSource({
        "SUBMITTED, HIRED",
        "SUBMITTED, OFFERED",
        "REVIEWING, OFFERED",
        "SHORTLISTED, HIRED",
        "SUBMITTED, SHORTLISTED"
    })
    void illegalJumpsReturnConflict(ApplicationStatus from, ApplicationStatus to) {
        assertThatThrownBy(() -> machine.assertTransition(from, to, Actor.EMPLOYER))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_STATUS_TRANSITION");
    }

    @ParameterizedTest(name = "terminal state {0} cannot move")
    @EnumSource(value = ApplicationStatus.class, names = {"HIRED", "REJECTED", "WITHDRAWN"})
    void terminalStatesAreFinal(ApplicationStatus terminal) {
        assertThat(machine.allowedNext(terminal, Actor.EMPLOYER)).isEmpty();
        assertThat(machine.allowedNext(terminal, Actor.SEEKER)).isEmpty();
        assertThatThrownBy(() -> machine.assertTransition(terminal, ApplicationStatus.REVIEWING, Actor.EMPLOYER))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("final state");
    }

    @Test
    @DisplayName("Only the seeker may withdraw; the employer gets 403")
    void onlySeekerCanWithdraw() {
        assertThatCode(() -> machine.assertTransition(
                ApplicationStatus.SHORTLISTED, ApplicationStatus.WITHDRAWN, Actor.SEEKER)).doesNotThrowAnyException();
        assertThatThrownBy(() -> machine.assertTransition(
                ApplicationStatus.SHORTLISTED, ApplicationStatus.WITHDRAWN, Actor.EMPLOYER))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("Seekers cannot advance their own application")
    void seekerCannotAdvance() {
        assertThatThrownBy(() -> machine.assertTransition(
                ApplicationStatus.SUBMITTED, ApplicationStatus.REVIEWING, Actor.SEEKER))
                .isInstanceOf(ForbiddenException.class);
        assertThat(machine.allowedNext(ApplicationStatus.SUBMITTED, Actor.SEEKER))
                .containsExactly(ApplicationStatus.WITHDRAWN);
    }

    @Test
    @DisplayName("INTERVIEW_SCHEDULED can only be entered by the interview scheduler")
    void interviewScheduledIsSystemOnly() {
        assertThatThrownBy(() -> machine.assertTransition(
                ApplicationStatus.SHORTLISTED, ApplicationStatus.INTERVIEW_SCHEDULED, Actor.EMPLOYER))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Schedule an interview");
        assertThatCode(() -> machine.assertTransition(
                ApplicationStatus.SHORTLISTED, ApplicationStatus.INTERVIEW_SCHEDULED, Actor.SYSTEM))
                .doesNotThrowAnyException();
        assertThat(machine.allowedNext(ApplicationStatus.SHORTLISTED, Actor.EMPLOYER))
                .containsExactlyInAnyOrder(ApplicationStatus.REJECTED);
    }

    @Test
    @DisplayName("Re-applying the current status is rejected")
    void sameStatusRejected() {
        assertThatThrownBy(() -> machine.assertTransition(
                ApplicationStatus.REVIEWING, ApplicationStatus.REVIEWING, Actor.EMPLOYER))
                .isInstanceOf(ConflictException.class);
    }
}
