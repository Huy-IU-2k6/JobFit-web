package com.jobfit.interview;

import com.jobfit.auth.User;
import com.jobfit.auth.UserRepository;
import com.jobfit.notification.AfterCommit;
import com.jobfit.notification.EmailService;
import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hourly cron job sending 24-hour interview reminders to both the candidate and the interviewer
 * (in-app SSE notification + email with the .ics invite). {@code reminder_sent} makes the job idempotent,
 * so each interview is reminded exactly once even if the scheduler runs again or the server restarts.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InterviewReminderScheduler {

    static final long REMINDER_WINDOW_HOURS = 24;

    private final InterviewRepository interviewRepository;
    private final InterviewService interviewService;
    private final IcsGeneratorService icsGeneratorService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final UserRepository userRepository;
    private final Clock clock;

    /**
     * Runs at minute 0 of every hour (override with {@code app.interview.reminder-cron}).
     *
     * @return number of interviews reminded in this run
     */
    @Scheduled(cron = "${app.interview.reminder-cron:0 0 * * * *}", zone = "${app.timezone:Asia/Ho_Chi_Minh}")
    @Transactional
    public int sendDueReminders() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Interview> due = interviewRepository.findDueForReminder(now, now.plusHours(REMINDER_WINDOW_HOURS));
        for (Interview interview : due) {
            remind(interview);
            interview.setReminderSent(true);
        }
        if (!due.isEmpty()) {
            log.info("Sent 24h reminders for {} interview(s)", due.size());
        }
        return due.size();
    }

    private void remind(Interview interview) {
        String jobTitle = interview.getApplication().getJob().getTitle();
        String slot = interviewService.describeSlot(interview);
        String title = "Interview reminder: " + jobTitle;
        String ics = icsGeneratorService.generate(interviewService.toIcsEvent(interview));
        String fileName = "interview-" + interview.getId() + ".ics";

        User seeker = interview.getApplication().getSeeker();
        String seekerMessage = "Reminder: your interview for " + jobTitle + " is on " + slot
                + ". Where: " + interview.getLocationOrLink();
        notificationService.notify(seeker.getId(), NotificationType.INTERVIEW_REMINDER, title, seekerMessage,
                InterviewService.ENTITY, interview.getId());
        String seekerEmail = seeker.getEmail();
        AfterCommit.run(() -> emailService.sendWithCalendar(seekerEmail, "[JobFit] " + title, seekerMessage, fileName, ics));

        String interviewerMessage = "Reminder: interview with " + seeker.getFullName() + " for " + jobTitle
                + " on " + slot + ".";
        notificationService.notify(interview.getInterviewerId(), NotificationType.INTERVIEW_REMINDER, title,
                interviewerMessage, InterviewService.ENTITY, interview.getId());
        userRepository.findById(interview.getInterviewerId()).map(User::getEmail).ifPresent(email ->
                AfterCommit.run(() -> emailService.sendWithCalendar(email, "[JobFit] " + title,
                        interviewerMessage, fileName, ics)));
    }
}
