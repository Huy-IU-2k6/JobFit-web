package com.jobfit.notification;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Fault-tolerant asynchronous SMTP email sender.
 *
 * <p>Emails are sent on a background thread ({@code @Async}) so a slow or unavailable SMTP server never
 * delays or fails the business request. Delivery failures are logged and swallowed. When
 * {@code app.mail.enabled=false} (default for local development) messages are only logged by recipient
 * and subject; bodies and attachments are never written to logs.
 */
@Slf4j
@Service
public class EmailService {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final boolean mailEnabled;
    private final String fromAddress;

    public EmailService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.mail.enabled:false}") boolean mailEnabled,
            @Value("${app.mail.from:no-reply@jobfit.vn}") String fromAddress
    ) {
        this.mailSenderProvider = mailSenderProvider;
        this.mailEnabled = mailEnabled;
        this.fromAddress = fromAddress;
    }

    /**
     * Sends a plain-text email asynchronously.
     *
     * @param to      recipient address
     * @param subject subject line
     * @param body    plain-text body
     */
    @Async
    public void sendText(String to, String subject, String body) {
        send(to, subject, body, null, null);
    }

    /**
     * Sends a plain-text email with an RFC 5545 calendar invite attached as {@code text/calendar}.
     *
     * @param to          recipient address
     * @param subject     subject line
     * @param body        plain-text body
     * @param icsFileName attachment file name (e.g. {@code interview-12.ics})
     * @param icsContent  iCalendar content
     */
    @Async
    public void sendWithCalendar(String to, String subject, String body, String icsFileName, String icsContent) {
        send(to, subject, body, icsFileName, icsContent);
    }

    /**
     * Sends synchronously; package-visible for unit tests. Never throws.
     *
     * @return {@code true} when the message was handed to the SMTP server
     */
    boolean send(String to, String subject, String body, String icsFileName, String icsContent) {
        if (to == null || to.isBlank()) {
            return false;
        }
        if (!mailEnabled) {
            log.info("Email delivery disabled (MAIL_ENABLED=false); skipped email to {} with subject '{}'", to, subject);
            return false;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("No JavaMailSender configured; skipped email to {}", to);
            return false;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            boolean multipart = icsContent != null;
            MimeMessageHelper helper = new MimeMessageHelper(message, multipart, StandardCharsets.UTF_8.name());
            helper.setFrom(fromAddress);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(body, false);
            if (multipart) {
                helper.addAttachment(
                        icsFileName == null ? "invite.ics" : icsFileName,
                        new ByteArrayResource(icsContent.getBytes(StandardCharsets.UTF_8)),
                        "text/calendar; charset=UTF-8; method=" + calendarMethod(icsContent)
                );
            }
            mailSender.send(message);
            log.info("Email sent to {} with subject '{}'", to, subject);
            return true;
        } catch (MessagingException | MailException ex) {
            log.warn("Email delivery to {} failed: {}", to, ex.getMessage());
            return false;
        }
    }

    /**
     * Returns the iTIP method of the calendar (REQUEST for invites/updates, CANCEL for cancellations) so the
     * MIME part matches the METHOD property and mail clients remove cancelled events.
     */
    static String calendarMethod(String icsContent) {
        return icsContent != null && icsContent.contains("\r\nMETHOD:CANCEL\r\n") ? "CANCEL" : "REQUEST";
    }
}
