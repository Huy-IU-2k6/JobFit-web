package com.jobfit.notification;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Fault-tolerant asynchronous SMTP email sender with JobFit corporate HTML branding and
 * plain-text fallback.
 *
 * <p>Emails are sent on a background thread ({@code @Async}) so a slow or unavailable SMTP server never
 * delays or fails the business request. Delivery failures are logged and swallowed. When
 * {@code app.mail.enabled=false} (default for local development) messages are only logged by recipient
 * and subject; bodies and attachments are never written to logs.
 */
@Slf4j
@Service
public class EmailService {

    private static final String SENDER_DISPLAY_NAME = "JobFit Recruitment";

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final boolean mailEnabled;
    private final String fromAddress;
    private final String appBaseUrl;

    public EmailService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            boolean mailEnabled,
            String fromAddress
    ) {
        this(mailSenderProvider, mailEnabled, fromAddress, "http://localhost");
    }

    @Autowired
    public EmailService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.mail.enabled:false}") boolean mailEnabled,
            @Value("${app.mail.from:no-reply@jobfit.vn}") String fromAddress,
            @Value("${app.base-url:http://localhost}") String appBaseUrl
    ) {
        this.mailSenderProvider = mailSenderProvider;
        this.mailEnabled = mailEnabled;
        this.fromAddress = fromAddress;
        this.appBaseUrl = normalizeBaseUrl(appBaseUrl);
    }

    public String getAppBaseUrl() {
        return appBaseUrl;
    }

    /**
     * Sends a branded notification email asynchronously.
     *
     * @param to      recipient address
     * @param subject subject line
     * @param body    plain-text body (also rendered inside the HTML template)
     */
    @Async
    public void sendText(String to, String subject, String body) {
        send(to, subject, body, null, null);
    }

    /**
     * Sends a branded notification email with an RFC 5545 calendar invite attached as {@code text/calendar}.
     *
     * @param to          recipient address
     * @param subject     subject line
     * @param body        plain-text body (also rendered inside the HTML template)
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
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            try {
                helper.setFrom(new InternetAddress(fromAddress, SENDER_DISPLAY_NAME, StandardCharsets.UTF_8.name()));
            } catch (UnsupportedEncodingException ex) {
                helper.setFrom(fromAddress);
            }
            helper.setTo(to);
            helper.setSubject(subject);
            String plainText = body == null ? "" : body;
            String htmlBody = buildHtmlBody(subject, plainText, icsContent, appBaseUrl);
            helper.setText(plainText, htmlBody);

            if (icsContent != null) {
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

    /**
     * Builds a responsive, email-client-safe HTML email matching JobFit's corporate palette
     * (Deep Indigo {@code #1E3A8A} + Emerald {@code #059669}), automatically extracting structured
     * interview metadata from the attached {@code .ics} payload when present.
     */
    static String buildHtmlBody(String subject, String plainBody, String icsContent, String baseUrl) {
        String cleanTitle = stripSubjectPrefix(subject);
        String lowerTitle = cleanTitle.toLowerCase(Locale.ROOT);
        boolean isCancel = "CANCEL".equals(calendarMethod(icsContent))
                || lowerTitle.contains("cancel");
        boolean isRejected = lowerTitle.contains("rejected");
        boolean isCompany = lowerTitle.contains("company");
        boolean isJobModeration = lowerTitle.contains("job approved") || lowerTitle.contains("job rejected");
        boolean isVerifyEmail = lowerTitle.contains("verify your email");
        boolean isPasswordReset = lowerTitle.contains("reset your password");
        boolean isPasswordChanged = lowerTitle.contains("password was reset");
        boolean isNewApplication = lowerTitle.contains("new application");
        boolean isInterview = icsContent != null || lowerTitle.contains("interview");

        String badgeText;
        String badgeBg;
        String badgeColor;
        String ctaUrl;
        String ctaLabel;

        if (isVerifyEmail) {
            badgeText = "EMAIL VERIFICATION";
            badgeBg = "#DBEAFE";
            badgeColor = "#1E40AF";
            ctaUrl = extractFirstUrl(plainBody, baseUrl + "/profile");
            ctaLabel = "Verify Email Address";
        } else if (isPasswordReset) {
            badgeText = "PASSWORD RESET";
            badgeBg = "#FEF3C7";
            badgeColor = "#92400E";
            ctaUrl = extractFirstUrl(plainBody, baseUrl + "/forgot-password");
            ctaLabel = "Reset Password";
        } else if (isPasswordChanged) {
            badgeText = "SECURITY ALERT";
            badgeBg = "#D1FAE5";
            badgeColor = "#065F46";
            ctaUrl = baseUrl + "/login";
            ctaLabel = "Sign In to JobFit";
        } else if (isCancel) {
            badgeText = "INTERVIEW CANCELLED";
            badgeBg = "#FEE2E2";
            badgeColor = "#991B1B";
            ctaUrl = baseUrl + "/candidate/interviews";
            ctaLabel = "View My Interviews";
        } else if (isInterview) {
            badgeText = "INTERVIEW INVITATION";
            badgeBg = "#D1FAE5";
            badgeColor = "#065F46";
            ctaUrl = baseUrl + "/candidate/interviews";
            ctaLabel = "View My Interviews";
        } else if (isCompany) {
            badgeText = isRejected ? "VERIFICATION REJECTED" : "COMPANY VERIFIED";
            badgeBg = isRejected ? "#FEE2E2" : "#D1FAE5";
            badgeColor = isRejected ? "#991B1B" : "#065F46";
            ctaUrl = baseUrl + "/employer/company";
            ctaLabel = isRejected ? "Review Company Profile" : "Manage My Company";
        } else if (isJobModeration) {
            badgeText = isRejected ? "JOB REJECTED" : "JOB APPROVED";
            badgeBg = isRejected ? "#FEE2E2" : "#D1FAE5";
            badgeColor = isRejected ? "#991B1B" : "#065F46";
            ctaUrl = baseUrl + "/employer/jobs";
            ctaLabel = isRejected ? "Review Job Posting" : "Manage My Jobs";
        } else if (isNewApplication) {
            badgeText = "NEW APPLICATION";
            badgeBg = "#DBEAFE";
            badgeColor = "#1E40AF";
            ctaUrl = baseUrl + "/employer/pipeline";
            ctaLabel = "Review Applicants";
        } else {
            badgeText = isRejected ? "APPLICATION UPDATE" : "APPLICATION UPDATE";
            badgeBg = isRejected ? "#FEE2E2" : "#DBEAFE";
            badgeColor = isRejected ? "#991B1B" : "#1E40AF";
            ctaUrl = baseUrl + "/candidate/applications";
            ctaLabel = "View My Applications";
        }

        Map<String, String> details = extractIcsDetails(icsContent);

        StringBuilder paragraphs = new StringBuilder();
        String trimmedBody = plainBody == null ? "" : plainBody.trim();
        for (String line : trimmedBody.split("\\r?\\n+")) {
            String trimmedLine = line.trim();
            if (trimmedLine.isEmpty() || trimmedLine.equalsIgnoreCase("The calendar invite is attached.")) {
                continue;
            }
            if ((isVerifyEmail || isPasswordReset)
                    && (trimmedLine.startsWith("http://") || trimmedLine.startsWith("https://"))) {
                paragraphs.append("<p style=\"margin:0 0 12px 0;font-size:13px;line-height:1.6;color:#64748B;word-break:break-all;\">")
                        .append("Or copy this link: <a href=\"")
                        .append(escapeHtml(trimmedLine))
                        .append("\" style=\"color:#1D4ED8;text-decoration:underline;\">")
                        .append(escapeHtml(trimmedLine))
                        .append("</a></p>");
                continue;
            }
            paragraphs.append("<p style=\"margin:0 0 12px 0;font-size:15px;line-height:1.6;color:#334155;\">")
                    .append(escapeHtml(trimmedLine))
                    .append("</p>");
        }

        StringBuilder detailsHtml = new StringBuilder();
        if (!details.isEmpty()) {
            detailsHtml.append("<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" ")
                    .append("style=\"margin:20px 0;border:1px solid #E2E8F0;border-radius:10px;background-color:#F8FAFC;\">")
                    .append("<tr><td style=\"padding:16px 20px;\">")
                    .append("<div style=\"font-size:12px;font-weight:700;letter-spacing:0.06em;text-transform:uppercase;color:#1E3A8A;margin-bottom:10px;\">")
                    .append("Interview Details</div>")
                    .append("<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\">");
            for (Map.Entry<String, String> entry : details.entrySet()) {
                String valueHtml = formatDetailValue(entry.getValue());
                detailsHtml.append("<tr>")
                        .append("<td style=\"padding:5px 12px 5px 0;font-size:13px;font-weight:600;color:#64748B;white-space:nowrap;vertical-align:top;width:110px;\">")
                        .append(escapeHtml(entry.getKey()))
                        .append("</td>")
                        .append("<td style=\"padding:5px 0;font-size:14px;font-weight:500;color:#0F172A;vertical-align:top;\">")
                        .append(valueHtml)
                        .append("</td>")
                        .append("</tr>");
            }
            detailsHtml.append("</table></td></tr></table>");
        }

        String calendarNoteHtml = "";
        if (icsContent != null) {
            String noteTitle = isCancel ? "Calendar cancellation attached" : "Calendar invite (.ics) attached";
            String noteText = isCancel
                    ? "Open the attached .ics file if your calendar does not automatically remove this event."
                    : "Click \"Add to calendar\" above or open the attached .ics file to save this slot to Google Calendar, Outlook, or Apple Calendar.";
            String noteBg = isCancel ? "#FEF2F2" : "#ECFDF5";
            String noteBorder = isCancel ? "#FECACA" : "#A7F3D0";
            String noteColor = isCancel ? "#991B1B" : "#065F46";
            calendarNoteHtml = "<div style=\"margin:18px 0;padding:12px 16px;border-radius:8px;background-color:" + noteBg
                    + ";border:1px solid " + noteBorder + ";color:" + noteColor + ";font-size:13px;line-height:1.5;\">"
                    + "<strong>" + escapeHtml(noteTitle) + ":</strong> " + escapeHtml(noteText) + "</div>";
        }

        return "<!DOCTYPE html>"
                + "<html lang=\"en\"><head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1.0\"></head>"
                + "<body style=\"margin:0;padding:0;background-color:#F1F5F9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;\">"
                + "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"background-color:#F1F5F9;padding:32px 16px;\">"
                + "<tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"600\" cellspacing=\"0\" cellpadding=\"0\" style=\"max-width:600px;width:100%;background-color:#FFFFFF;border-radius:14px;overflow:hidden;border:1px solid #E2E8F0;\">"
                // Brand Header
                + "<tr><td style=\"background:linear-gradient(135deg,#1E3A8A 0%,#1D4ED8 100%);padding:24px 28px;\">"
                + "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\"><tr>"
                + "<td style=\"color:#FFFFFF;\">"
                + "<div style=\"font-size:22px;font-weight:800;letter-spacing:-0.02em;\">JobFit</div>"
                + "<div style=\"font-size:12px;color:#BFDBFE;margin-top:2px;\">Employment Agency &amp; Smart Recruitment Platform</div>"
                + "</td>"
                + "<td align=\"right\" style=\"vertical-align:middle;\">"
                + "<span style=\"display:inline-block;padding:5px 11px;border-radius:999px;background-color:" + badgeBg
                + ";color:" + badgeColor + ";font-size:11px;font-weight:700;letter-spacing:0.04em;\">"
                + escapeHtml(badgeText) + "</span>"
                + "</td></tr></table>"
                + "</td></tr>"
                // Content Body
                + "<tr><td style=\"padding:28px;\">"
                + "<h1 style=\"margin:0 0 16px 0;font-size:20px;line-height:1.35;font-weight:700;color:#0F172A;\">"
                + escapeHtml(cleanTitle) + "</h1>"
                + paragraphs
                + detailsHtml
                + calendarNoteHtml
                + "<div style=\"margin-top:24px;\">"
                + "<a href=\"" + escapeHtml(ctaUrl) + "\" style=\"display:inline-block;background-color:#059669;color:#FFFFFF;text-decoration:none;font-size:14px;font-weight:600;padding:12px 22px;border-radius:8px;\">"
                + escapeHtml(ctaLabel) + " &rarr;</a>"
                + "</div>"
                + "</td></tr>"
                // Footer
                + "<tr><td style=\"padding:18px 28px;background-color:#F8FAFC;border-top:1px solid #E2E8F0;font-size:12px;line-height:1.5;color:#64748B;\">"
                + "This is an automated notification from <strong>JobFit Recruitment</strong>. "
                + "Please log in to the JobFit platform to view full details or manage your schedule."
                + "</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    private static Map<String, String> extractIcsDetails(String icsContent) {
        Map<String, String> details = new LinkedHashMap<>();
        if (icsContent == null || icsContent.isBlank()) {
            return details;
        }
        // Unfold RFC 5545 folded lines (CRLF followed by single space/tab).
        String unfolded = icsContent.replaceAll("\\r?\\n[ \\t]", "");
        String description = null;
        String location = null;
        for (String line : unfolded.split("\\r?\\n")) {
            if (line.startsWith("DESCRIPTION:")) {
                description = line.substring("DESCRIPTION:".length())
                        .replace("\\n", "\n")
                        .replace("\\,", ",")
                        .replace("\\;", ";")
                        .replace("\\\\", "\\");
            } else if (line.startsWith("LOCATION:")) {
                location = line.substring("LOCATION:".length())
                        .replace("\\,", ",")
                        .replace("\\;", ";")
                        .replace("\\\\", "\\");
            }
        }
        if (description != null) {
            for (String descLine : description.split("\\n")) {
                int idx = descLine.indexOf(':');
                if (idx > 0 && idx < descLine.length() - 1) {
                    String key = descLine.substring(0, idx).trim();
                    String val = descLine.substring(idx + 1).trim();
                    if (!key.isBlank() && !val.isBlank()) {
                        details.put(key, val);
                    }
                }
            }
        }
        if (!details.containsKey("Where") && location != null && !location.isBlank()) {
            details.put("Location / Link", location);
        }
        return details;
    }

    private static String formatDetailValue(String value) {
        String escaped = escapeHtml(value);
        if (value.startsWith("https://") || value.startsWith("http://")) {
            return "<a href=\"" + escaped + "\" style=\"color:#1D4ED8;text-decoration:underline;word-break:break-all;\">"
                    + escaped + "</a>";
        }
        return escaped;
    }

    private static String stripSubjectPrefix(String subject) {
        if (subject == null || subject.isBlank()) {
            return "JobFit Notification";
        }
        return subject.replaceFirst("(?i)^\\[JobFit\\]\\s*", "").trim();
    }

    private static String extractFirstUrl(String text, String fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        for (String line : text.split("\\s+")) {
            if (line.startsWith("http://") || line.startsWith("https://")) {
                return line.trim();
            }
        }
        return fallback;
    }

    private static String normalizeBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return "http://localhost";
        }
        String trimmed = raw.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private static String escapeHtml(String input) {
        if (input == null) {
            return "";
        }
        return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
