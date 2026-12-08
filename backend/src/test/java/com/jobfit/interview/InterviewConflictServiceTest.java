package com.jobfit.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.jobfit.application.ApplicationStatus;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for interview time validation and interval-overlap conflict detection.
 */
@ExtendWith(MockitoExtension.class)
class InterviewConflictServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 10, 0);
    private static final LocalDateTime TOMORROW_14 = LocalDateTime.of(2026, 12, 9, 14, 0);

    @Mock
    private InterviewRepository interviewRepository;

    @InjectMocks
    private InterviewConflictService service;

    @Test
    @DisplayName("Half-open intervals: overlapping slots conflict, back-to-back slots do not")
    void overlapPredicate() {
        LocalDateTime s = TOMORROW_14;
        LocalDateTime e = TOMORROW_14.plusHours(1);
        assertThat(InterviewConflictService.overlaps(s, e, s.plusMinutes(30), e.plusMinutes(30))).isTrue();
        assertThat(InterviewConflictService.overlaps(s, e, s.minusMinutes(30), s.plusMinutes(1))).isTrue();
        assertThat(InterviewConflictService.overlaps(s, e, s.plusMinutes(10), e.minusMinutes(10))).isTrue();
        assertThat(InterviewConflictService.overlaps(s, e, e, e.plusHours(1))).isFalse();
        assertThat(InterviewConflictService.overlaps(s, e, s.minusHours(1), s)).isFalse();
    }

    @Test
    @DisplayName("Past start, end <= start, and invalid durations are rejected with 400")
    void invalidTimeWindows() {
        assertThatThrownBy(() -> service.validateTimeWindow(NOW.minusHours(1), NOW.plusHours(1), NOW))
                .isInstanceOf(BadRequestException.class).hasFieldOrPropertyWithValue("errorCode", "INTERVIEW_IN_PAST");
        assertThatThrownBy(() -> service.validateTimeWindow(TOMORROW_14, TOMORROW_14, NOW))
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_INTERVIEW_TIME");
        assertThatThrownBy(() -> service.validateTimeWindow(TOMORROW_14, TOMORROW_14.minusMinutes(5), NOW))
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_INTERVIEW_TIME");
        assertThatThrownBy(() -> service.validateTimeWindow(TOMORROW_14, TOMORROW_14.plusMinutes(10), NOW))
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_INTERVIEW_DURATION");
        assertThatThrownBy(() -> service.validateTimeWindow(TOMORROW_14, TOMORROW_14.plusHours(9), NOW))
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_INTERVIEW_DURATION");
        assertThatThrownBy(() -> service.validateTimeWindow(NOW.plusDays(200), NOW.plusDays(200).plusHours(1), NOW))
                .hasFieldOrPropertyWithValue("errorCode", "INTERVIEW_TOO_FAR");
        assertThatCode(() -> service.validateTimeWindow(TOMORROW_14, TOMORROW_14.plusHours(1), NOW))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Only SHORTLISTED or INTERVIEW_SCHEDULED applications can be scheduled")
    void applicationMustBeShortlisted() {
        assertThatThrownBy(() -> service.validateApplicationStatus(ApplicationStatus.SUBMITTED))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", "APPLICATION_NOT_SHORTLISTED");
        assertThatCode(() -> service.validateApplicationStatus(ApplicationStatus.SHORTLISTED)).doesNotThrowAnyException();
        assertThatCode(() -> service.validateApplicationStatus(ApplicationStatus.INTERVIEW_SCHEDULED))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Interviewer double-booking at 14:00-15:00 raises 409 INTERVIEW_CONFLICT")
    void interviewerConflict() {
        Interview existing = Interview.builder().id(1L).interviewerId(3L)
                .scheduledStart(TOMORROW_14).scheduledEnd(TOMORROW_14.plusHours(1)).build();
        when(interviewRepository.findInterviewerConflicts(eq(3L), any(), any(), any())).thenReturn(List.of(existing));
        when(interviewRepository.findSeekerConflicts(eq(21L), any(), any(), any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.assertNoConflict(3L, 21L,
                TOMORROW_14.plusMinutes(30), TOMORROW_14.plusMinutes(90), null))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INTERVIEW_CONFLICT")
                .hasMessageContaining("The interviewer")
                .hasMessageContaining("09/12/2026 14:00");
    }

    @Test
    @DisplayName("Candidate double-booking is also detected and reported once")
    void candidateConflict() {
        Interview other = Interview.builder().id(7L).interviewerId(99L)
                .scheduledStart(TOMORROW_14).scheduledEnd(TOMORROW_14.plusHours(1)).build();
        when(interviewRepository.findInterviewerConflicts(eq(3L), any(), any(), any())).thenReturn(List.of());
        when(interviewRepository.findSeekerConflicts(eq(4L), any(), any(), any())).thenReturn(List.of(other));

        var conflicts = service.findConflicts(3L, 4L, TOMORROW_14, TOMORROW_14.plusHours(1), null);

        assertThat(conflicts).singleElement().satisfies(c -> {
            assertThat(c.party()).isEqualTo("CANDIDATE");
            assertThat(c.interviewId()).isEqualTo(7L);
        });
    }
}
