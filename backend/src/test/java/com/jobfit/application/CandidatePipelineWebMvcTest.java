package com.jobfit.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.auth.CustomUserDetailsService;
import com.jobfit.auth.JwtAuthenticationFilter;
import com.jobfit.auth.JwtProperties;
import com.jobfit.auth.JwtService;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.GlobalExceptionHandler;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.config.CorsConfig;
import com.jobfit.config.LoginRateLimitService;
import com.jobfit.config.RateLimitFilter;
import com.jobfit.config.SecurityConfig;
import com.jobfit.interview.InterviewController;
import com.jobfit.interview.InterviewService;
import com.jobfit.notification.NotificationController;
import com.jobfit.notification.NotificationService;
import com.jobfit.resume.ResumeController;
import com.jobfit.resume.ResumeService;
import com.jobfit.resume.UploadExceptionHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * MockMvc security and contract tests for the candidate pipeline endpoints: RBAC (401/403),
 * Bean Validation (400 fieldErrors), 409 mapping, and the .ics content type.
 */
@WebMvcTest(controllers = {
    ApplicationController.class, InterviewController.class, ResumeController.class, NotificationController.class
})
@Import({
    SecurityConfig.class, CorsConfig.class, RateLimitFilter.class, LoginRateLimitService.class,
    JwtAuthenticationFilter.class, JwtService.class, JwtProperties.class, GlobalExceptionHandler.class,
    UploadExceptionHandler.class
})
@TestPropertySource(properties = {
    "app.jwt.secret=jobfit-pipeline-webmvc-test-secret-key-at-least-32-bytes",
    "app.jwt.access-expiration-ms=900000",
    "app.rate-limit.login-max-failed-attempts=5",
    "app.rate-limit.login-window-minutes=1"
})
class CandidatePipelineWebMvcTest {

    private static final String VALID_INTERVIEW = "{\"applicationId\":1,\"scheduledStart\":\"2026-12-09T14:30:00\","
            + "\"scheduledEnd\":\"2026-12-09T15:30:00\",\"mode\":\"ONLINE\","
            + "\"locationOrLink\":\"https://meet.google.com/x\"}";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;

    @MockBean private ApplicationService applicationService;
    @MockBean private InterviewService interviewService;
    @MockBean private ResumeService resumeService;
    @MockBean private NotificationService notificationService;
    @MockBean private AuditLogService auditLogService;
    @MockBean private CustomUserDetailsService customUserDetailsService;

    private String bearer(Long id, String email, Role role) {
        User user = User.builder().id(id).email(email).passwordHash("$2a$10$dummy").fullName("Test " + role)
                .role(role).active(true).emailVerified(true).build();
        when(customUserDetailsService.loadUserByUsername(email)).thenReturn(UserPrincipal.from(user));
        return "Bearer " + jwtService.generateAccessToken(user);
    }

    @Test
    @DisplayName("Anonymous access to pipeline endpoints returns 401")
    void anonymousIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/applications/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/resumes")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/interviews/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/notifications/unread-count")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("A job seeker cannot change application status or schedule interviews (403)")
    void seekerCannotUseEmployerEndpoints() throws Exception {
        String seeker = bearer(4L, "seeker@jobfit.vn", Role.JOB_SEEKER);

        mockMvc.perform(patch("/api/v1/applications/1/status").header(HttpHeaders.AUTHORIZATION, seeker)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"HIRED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
        mockMvc.perform(post("/api/v1/interviews").header(HttpHeaders.AUTHORIZATION, seeker)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_INTERVIEW))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("An employer cannot apply to jobs or upload resumes (403)")
    void employerCannotUseSeekerEndpoints() throws Exception {
        String employer = bearer(3L, "hr@techviet.vn", Role.EMPLOYER);

        mockMvc.perform(post("/api/v1/applications").header(HttpHeaders.AUTHORIZATION, employer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"jobId\":1,\"resumeId\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/v1/resumes").file("file", "%PDF-1.7".getBytes())
                        .header(HttpHeaders.AUTHORIZATION, employer))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Missing jobId/resumeId returns 400 VALIDATION_ERROR with field errors")
    void applyValidation() throws Exception {
        String seeker = bearer(4L, "seeker@jobfit.vn", Role.JOB_SEEKER);

        mockMvc.perform(post("/api/v1/applications").header(HttpHeaders.AUTHORIZATION, seeker)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.jobId").exists())
                .andExpect(jsonPath("$.fieldErrors.resumeId").exists());
    }

    @Test
    @DisplayName("Illegal status transitions surface as HTTP 409 INVALID_STATUS_TRANSITION")
    void illegalTransitionIs409() throws Exception {
        String employer = bearer(3L, "hr@techviet.vn", Role.EMPLOYER);
        when(applicationService.changeStatus(any(), eq(1L), any(), anyString()))
                .thenThrow(new ConflictException("INVALID_STATUS_TRANSITION", "Cannot change application status"));

        mockMvc.perform(patch("/api/v1/applications/1/status").header(HttpHeaders.AUTHORIZATION, employer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"HIRED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    @DisplayName("Unknown enum values in the body return 400 instead of 500")
    void invalidEnumIs400() throws Exception {
        String employer = bearer(3L, "hr@techviet.vn", Role.EMPLOYER);

        mockMvc.perform(patch("/api/v1/applications/1/status").header(HttpHeaders.AUTHORIZATION, employer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PROMOTED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Interview overlap surfaces as HTTP 409 INTERVIEW_CONFLICT")
    void interviewConflictIs409() throws Exception {
        String employer = bearer(3L, "hr@techviet.vn", Role.EMPLOYER);
        when(interviewService.schedule(any(), any(), anyString()))
                .thenThrow(new ConflictException("INTERVIEW_CONFLICT", "The interviewer already has an interview"));

        mockMvc.perform(post("/api/v1/interviews").header(HttpHeaders.AUTHORIZATION, employer)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_INTERVIEW))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INTERVIEW_CONFLICT"));
    }

    @Test
    @DisplayName(".ics download is served as text/calendar attachment")
    void icsDownload() throws Exception {
        String seeker = bearer(4L, "seeker@jobfit.vn", Role.JOB_SEEKER);
        when(interviewService.exportIcs(any(), eq(5L))).thenReturn("BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n");

        mockMvc.perform(get("/api/v1/interviews/5/ics").header(HttpHeaders.AUTHORIZATION, seeker))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/calendar"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString("jobfit-interview-5.ics")));
    }

    @Test
    @DisplayName("Resume upload without a file returns 400 FILE_REQUIRED")
    void uploadWithoutFile() throws Exception {
        String seeker = bearer(4L, "seeker@jobfit.vn", Role.JOB_SEEKER);

        mockMvc.perform(multipart("/api/v1/resumes").param("title", "CV").header(HttpHeaders.AUTHORIZATION, seeker))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("FILE_REQUIRED"));
    }
}
