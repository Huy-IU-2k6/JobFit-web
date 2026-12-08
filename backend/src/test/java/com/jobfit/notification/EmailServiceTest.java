package com.jobfit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Unit tests for the fault-tolerant email sender.
 */
class EmailServiceTest {

    @SuppressWarnings("unchecked")
    private final ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
    private final JavaMailSender sender = mock(JavaMailSender.class);

    @Test
    @DisplayName("With MAIL_ENABLED=false nothing is sent")
    void disabledSkipsSending() {
        EmailService service = new EmailService(provider, false, "no-reply@jobfit.vn");

        assertThat(service.send("a@b.vn", "s", "b", null, null)).isFalse();
        verify(provider, never()).getIfAvailable();
    }

    @Test
    @DisplayName("SMTP failures are swallowed so business requests never fail")
    void smtpFailureIsSwallowed() {
        when(provider.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenReturn(mock(MimeMessage.class));
        doThrow(new MailException("SMTP down") { }).when(sender).send(any(MimeMessage.class));
        EmailService service = new EmailService(provider, true, "no-reply@jobfit.vn");

        assertThat(service.send("a@b.vn", "s", "b", "x.ics", "BEGIN:VCALENDAR")).isFalse();
    }

    @Test
    @DisplayName("Calendar attachments use method=CANCEL for cancellations and REQUEST otherwise")
    void calendarMethodMatchesContent() {
        assertThat(EmailService.calendarMethod("BEGIN:VCALENDAR\r\nMETHOD:CANCEL\r\nEND:VCALENDAR\r\n")).isEqualTo("CANCEL");
        assertThat(EmailService.calendarMethod("BEGIN:VCALENDAR\r\nMETHOD:REQUEST\r\nEND:VCALENDAR\r\n")).isEqualTo("REQUEST");
        assertThat(EmailService.calendarMethod(null)).isEqualTo("REQUEST");
    }

    @Test
    @DisplayName("Enabled mail with a configured sender delivers the message")
    void sendsWhenEnabled() {
        when(provider.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenReturn(mock(MimeMessage.class));
        EmailService service = new EmailService(provider, true, "no-reply@jobfit.vn");

        assertThat(service.send("a@b.vn", "s", "b", null, null)).isTrue();
        verify(sender).send(any(MimeMessage.class));
        assertThat(service.send(" ", "s", "b", null, null)).isFalse();
    }
}
