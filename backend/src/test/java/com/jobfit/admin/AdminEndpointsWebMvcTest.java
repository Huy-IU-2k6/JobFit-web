package com.jobfit.admin;

import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobfit.admin.audit.AdminAuditLogController;
import com.jobfit.admin.audit.AuditLogResponse;
import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.admin.user.AdminUserController;
import com.jobfit.admin.user.AdminUserService;
import com.jobfit.admin.user.dto.AdminCreateUserRequest;
import com.jobfit.admin.user.dto.AdminUpdateUserRequest;
import com.jobfit.admin.user.dto.AdminUserResponse;
import com.jobfit.admin.user.dto.AdminUserSummaryResponse;
import com.jobfit.admin.user.dto.UpdateUserRoleRequest;
import com.jobfit.admin.user.dto.UpdateUserStatusRequest;
import com.jobfit.auth.CustomUserDetailsService;
import com.jobfit.auth.JwtAuthenticationFilter;
import com.jobfit.auth.JwtProperties;
import com.jobfit.auth.JwtService;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.GlobalExceptionHandler;
import com.jobfit.common.PageResponse;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.config.CorsConfig;
import com.jobfit.config.LoginRateLimitService;
import com.jobfit.config.RateLimitFilter;
import com.jobfit.config.SecurityConfig;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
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
 * MockMvc web-security and controller integration tests verifying RBAC enforcement
 * ({@code 401}, {@code 403}, {@code 200/201}), Bean Validation {@code fieldErrors},
 * pagination envelopes, and {@code 409 Conflict} handling on {@code /api/v1/admin/**}.
 */
@WebMvcTest(controllers = {AdminUserController.class, AdminAuditLogController.class})
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    RateLimitFilter.class,
    LoginRateLimitService.class,
    JwtAuthenticationFilter.class,
    JwtService.class,
    JwtProperties.class,
    GlobalExceptionHandler.class
})
@TestPropertySource(properties = {
    "app.jwt.secret=jobfit-admin-webmvc-test-secret-key-at-least-32-bytes",
    "app.jwt.access-expiration-ms=900000",
    "app.rate-limit.login-max-failed-attempts=5",
    "app.rate-limit.login-window-minutes=1"
})
class AdminEndpointsWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @MockBean
    private AdminUserService adminUserService;

    @MockBean
    private AuditLogService auditLogService;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    @DisplayName("Anonymous requests to admin users and audit logs are rejected with HTTP 401")
    void anonymousRequestsReturn401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/admin/audit-logs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Non-ADMIN roles (STAFF, EMPLOYER, JOB_SEEKER) receive HTTP 403 Forbidden on admin endpoints")
    void nonAdminRolesReturn403() throws Exception {
        String staffJwt = issueTokenFor(2L, "staff@jobfit.vn", Role.STAFF);
        String seekerJwt = issueTokenFor(4L, "seeker@jobfit.vn", Role.JOB_SEEKER);

        mockMvc.perform(get("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + staffJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seekerJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("ADMIN can query paginated users with filters and fetch KPI summary")
    void adminCanSearchUsersAndGetSummary() throws Exception {
        String adminJwt = issueTokenFor(1L, "admin@jobfit.vn", Role.ADMIN);

        AdminUserResponse userDto = AdminUserResponse.builder()
                .id(4L)
                .email("seeker@jobfit.vn")
                .fullName("Le Quoc Bao")
                .role(Role.JOB_SEEKER)
                .active(true)
                .emailVerified(true)
                .build();
        PageResponse<AdminUserResponse> pageResponse = PageResponse.<AdminUserResponse>builder()
                .items(List.of(userDto))
                .page(0)
                .size(10)
                .totalElements(1L)
                .totalPages(1)
                .from(1L)
                .to(1L)
                .build();

        when(adminUserService.searchUsers(
                eq("bao"),
                eq(Role.JOB_SEEKER),
                eq(true),
                eq(true),
                eq(LocalDate.of(2026, 1, 1)),
                eq(LocalDate.of(2026, 12, 31)),
                eq(true),
                eq(0),
                eq(10),
                any()
        )).thenReturn(pageResponse);

        mockMvc.perform(get("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .param("keyword", "bao")
                        .param("role", "JOB_SEEKER")
                        .param("isActive", "true")
                        .param("emailVerified", "true")
                        .param("createdFrom", "2026-01-01")
                        .param("createdTo", "2026-12-31")
                        .param("hasPhone", "true")
                        .param("page", "0")
                        .param("size", "10")
                        .param("sort", "createdAt,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].email").value("seeker@jobfit.vn"))
                .andExpect(jsonPath("$.data.from").value(1))
                .andExpect(jsonPath("$.data.to").value(1))
                .andExpect(jsonPath("$.data.totalElements").value(1));

        when(adminUserService.getSummary()).thenReturn(AdminUserSummaryResponse.builder()
                .totalUsers(50L)
                .activeUsers(48L)
                .inactiveUsers(2L)
                .verifiedUsers(46L)
                .adminCount(2L)
                .staffCount(4L)
                .employerCount(14L)
                .jobSeekerCount(30L)
                .build());

        mockMvc.perform(get("/api/v1/admin/users/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalUsers").value(50))
                .andExpect(jsonPath("$.data.adminCount").value(2));
    }

    @Test
    @DisplayName("POST /api/v1/admin/users validates payload (400 fieldErrors) and creates valid user (201)")
    void adminCreateUserValidationAndSuccess() throws Exception {
        String adminJwt = issueTokenFor(1L, "admin@jobfit.vn", Role.ADMIN);

        AdminCreateUserRequest invalid = new AdminCreateUserRequest(
                "invalid-email", "weak", "A", "invalid-phone!", null, true, true
        );
        mockMvc.perform(post("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.email", notNullValue()))
                .andExpect(jsonPath("$.fieldErrors.password", notNullValue()))
                .andExpect(jsonPath("$.fieldErrors.role", notNullValue()));

        AdminCreateUserRequest valid = new AdminCreateUserRequest(
                "newstaff@jobfit.vn", "Staff123!", "Nguyen Thi Lan", "+84912345678", Role.STAFF, true, true
        );
        when(adminUserService.createUser(any(AdminCreateUserRequest.class), eq(1L), anyString()))
                .thenReturn(AdminUserResponse.builder()
                        .id(60L)
                        .email("newstaff@jobfit.vn")
                        .fullName("Nguyen Thi Lan")
                        .role(Role.STAFF)
                        .active(true)
                        .emailVerified(true)
                        .build());

        mockMvc.perform(post("/api/v1/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(valid)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(60))
                .andExpect(jsonPath("$.data.role").value("STAFF"));
    }

    @Test
    @DisplayName("PUT/PATCH admin user endpoints propagate 200 OK and 409 Conflict guardrails cleanly")
    void adminUpdateRoleAndStatusEndpoints() throws Exception {
        String adminJwt = issueTokenFor(1L, "admin@jobfit.vn", Role.ADMIN);

        AdminUpdateUserRequest updateReq = new AdminUpdateUserRequest(
                "Updated User", "+84901112222", Role.EMPLOYER, true, true
        );
        when(adminUserService.updateUser(eq(3L), any(AdminUpdateUserRequest.class), eq(1L), anyString()))
                .thenReturn(AdminUserResponse.builder()
                        .id(3L)
                        .email("hr@techviet.vn")
                        .fullName("Updated User")
                        .role(Role.EMPLOYER)
                        .active(true)
                        .emailVerified(true)
                        .build());

        mockMvc.perform(put("/api/v1/admin/users/3")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Updated User"));

        when(adminUserService.updateUserRole(eq(1L), eq(Role.STAFF), eq(1L), anyString()))
                .thenThrow(new ConflictException(
                        "SELF_ROLE_CHANGE_FORBIDDEN", "Administrators cannot demote their own ADMIN role."
                ));

        mockMvc.perform(patch("/api/v1/admin/users/1/role")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserRoleRequest(Role.STAFF))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SELF_ROLE_CHANGE_FORBIDDEN"));

        when(adminUserService.updateUserStatus(eq(3L), anyBoolean(), eq(1L), anyString()))
                .thenReturn(AdminUserResponse.builder()
                        .id(3L)
                        .email("hr@techviet.vn")
                        .fullName("Updated User")
                        .role(Role.EMPLOYER)
                        .active(false)
                        .emailVerified(true)
                        .build());

        mockMvc.perform(patch("/api/v1/admin/users/3/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false));
    }

    @Test
    @DisplayName("GET /api/v1/admin/audit-logs returns filtered paginated entries with parsed JSON snapshots")
    void adminCanQueryAuditLogs() throws Exception {
        String adminJwt = issueTokenFor(1L, "admin@jobfit.vn", Role.ADMIN);

        AuditLogResponse entry = AuditLogResponse.builder()
                .id(77L)
                .actorId(1L)
                .actorEmail("admin@jobfit.vn")
                .actorFullName("Pham Gia Huy")
                .entityName("USER")
                .entityId(3L)
                .action("STATUS_CHANGE")
                .oldData(objectMapper.readTree("{\"active\":true}"))
                .newData(objectMapper.readTree("{\"active\":false}"))
                .ipAddress("127.0.0.1")
                .createdAt(LocalDateTime.of(2026, 12, 7, 15, 30))
                .build();

        PageResponse<AuditLogResponse> page = PageResponse.<AuditLogResponse>builder()
                .items(List.of(entry))
                .page(0)
                .size(20)
                .totalElements(1L)
                .totalPages(1)
                .from(1L)
                .to(1L)
                .build();

        when(auditLogService.searchAuditLogs(
                eq("USER"),
                eq("STATUS_CHANGE"),
                eq(1L),
                eq(LocalDate.of(2026, 12, 1)),
                eq(LocalDate.of(2026, 12, 7)),
                anyInt(),
                anyInt(),
                any()
        )).thenReturn(page);

        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .param("entityName", "USER")
                        .param("action", "STATUS_CHANGE")
                        .param("actorId", "1")
                        .param("fromDate", "2026-12-01")
                        .param("toDate", "2026-12-07")
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].entityName").value("USER"))
                .andExpect(jsonPath("$.data.items[0].oldData.active").value(true))
                .andExpect(jsonPath("$.data.items[0].newData.active").value(false));
    }

    private String issueTokenFor(Long id, String email, Role role) {
        User user = User.builder()
                .id(id)
                .email(email)
                .passwordHash("$2a$10$dummy")
                .fullName("Test " + role.name())
                .role(role)
                .active(true)
                .emailVerified(true)
                .build();
        when(customUserDetailsService.loadUserByUsername(email)).thenReturn(UserPrincipal.from(user));
        return jwtService.generateAccessToken(user);
    }
}
