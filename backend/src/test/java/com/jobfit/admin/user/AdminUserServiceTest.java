package com.jobfit.admin.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.admin.user.dto.AdminCreateUserRequest;
import com.jobfit.admin.user.dto.AdminUpdateUserRequest;
import com.jobfit.admin.user.dto.AdminUserResponse;
import com.jobfit.admin.user.dto.AdminUserSummaryResponse;
import com.jobfit.auth.RefreshTokenRepository;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.PageResponse;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ResourceNotFoundException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Unit tests covering {@link AdminUserService} CRUD, search/pagination validation,
 * self-lockout / last-active-admin guardrails, token revocation, and audit trail logging.
 */
@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AuditLogService auditLogService;

    private PasswordEncoder passwordEncoder;
    private AdminUserService adminUserService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(10);
        adminUserService = new AdminUserService(
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                auditLogService
        );
    }

    @Test
    @DisplayName("createUser normalizes email, hashes password with BCrypt, sanitizes HTML, and audits creation")
    void createUserSuccess() {
        when(userRepository.existsByEmailIgnoreCase("staff2@jobfit.vn")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(55L);
            return u;
        });

        AdminUserResponse created = adminUserService.createUser(
                new AdminCreateUserRequest(
                        "  Staff2@JobFit.vn ",
                        "StaffPass123!",
                        "<script>alert(1)</script>Tran Minh Quan",
                        "+84901234567",
                        Role.STAFF,
                        true,
                        true
                ),
                1L,
                "192.168.1.10"
        );

        ArgumentCaptor<User> savedCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(savedCaptor.capture());
        User saved = savedCaptor.getValue();

        assertThat(saved.getEmail()).isEqualTo("staff2@jobfit.vn");
        assertThat(saved.getFullName()).isEqualTo("Tran Minh Quan");
        assertThat(passwordEncoder.matches("StaffPass123!", saved.getPasswordHash())).isTrue();
        assertThat(created.getId()).isEqualTo(55L);
        assertThat(created.getRole()).isEqualTo(Role.STAFF);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> snapshotCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditLogService).record(eq(1L), eq("USER"), eq(55L), eq("CREATE"),
                isNull(), snapshotCaptor.capture(), eq("192.168.1.10"));
        assertThat(snapshotCaptor.getValue()).doesNotContainKey("passwordHash");
        assertThat(snapshotCaptor.getValue()).containsEntry("role", "STAFF");
    }

    @Test
    @DisplayName("createUser rejects duplicate email with 409 Conflict")
    void createUserRejectsDuplicateEmail() {
        when(userRepository.existsByEmailIgnoreCase("admin@jobfit.vn")).thenReturn(true);

        assertThatThrownBy(() -> adminUserService.createUser(
                new AdminCreateUserRequest(
                        "admin@jobfit.vn", "Admin123!", "Duplicate Admin", null, Role.ADMIN, true, true
                ),
                1L,
                "127.0.0.1"
        )).isInstanceOf(ConflictException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    @DisplayName("getSummary aggregates KPI counters across roles and active/verified flags")
    void getSummaryComputesCounters() {
        when(userRepository.count()).thenReturn(50L);
        when(userRepository.countByActiveTrue()).thenReturn(47L);
        when(userRepository.countByEmailVerifiedTrue()).thenReturn(45L);
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(2L);
        when(userRepository.countByRole(Role.STAFF)).thenReturn(4L);
        when(userRepository.countByRole(Role.EMPLOYER)).thenReturn(14L);
        when(userRepository.countByRole(Role.JOB_SEEKER)).thenReturn(30L);

        AdminUserSummaryResponse summary = adminUserService.getSummary();

        assertThat(summary.getTotalUsers()).isEqualTo(50L);
        assertThat(summary.getActiveUsers()).isEqualTo(47L);
        assertThat(summary.getInactiveUsers()).isEqualTo(3L);
        assertThat(summary.getVerifiedUsers()).isEqualTo(45L);
        assertThat(summary.getAdminCount()).isEqualTo(2L);
        assertThat(summary.getStaffCount()).isEqualTo(4L);
        assertThat(summary.getEmployerCount()).isEqualTo(14L);
        assertThat(summary.getJobSeekerCount()).isEqualTo(30L);
    }

    @Test
    @DisplayName("searchUsers validates date range and configurable page sizes (10, 20, 50, 100)")
    @SuppressWarnings("unchecked")
    void searchUsersValidatesAndReturnsPage() {
        User user = User.builder()
                .id(4L)
                .email("seeker@jobfit.vn")
                .fullName("Le Quoc Bao")
                .role(Role.JOB_SEEKER)
                .active(true)
                .emailVerified(true)
                .build();

        when(userRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(user), PageRequest.of(0, 10), 1));

        PageResponse<AdminUserResponse> result = adminUserService.searchUsers(
                "bao", Role.JOB_SEEKER, true, true,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31),
                false, 0, 10, List.of("createdAt", "desc")
        );

        assertThat(result.getItems()).hasSize(1);
        assertThat(result.getFrom()).isEqualTo(1L);
        assertThat(result.getTo()).isEqualTo(1L);

        assertThatThrownBy(() -> adminUserService.searchUsers(
                null, null, null, null,
                LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1),
                null, 0, 20, null
        )).isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> adminUserService.searchUsers(
                null, null, null, null, null, null, null, 0, 25, null
        )).isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("updateUserRole blocks self-demotion and removing the last active ADMIN with 409 Conflict")
    void updateUserRoleEnforcesAdminGuardrails() {
        User soleAdmin = User.builder()
                .id(1L)
                .email("admin@jobfit.vn")
                .fullName("Pham Gia Huy")
                .role(Role.ADMIN)
                .active(true)
                .build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(soleAdmin));

        // Self-demotion blocked
        assertThatThrownBy(() -> adminUserService.updateUserRole(1L, Role.STAFF, 1L, "127.0.0.1"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("demote their own ADMIN role");

        // Another actor trying to demote the last active ADMIN is also blocked
        when(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(1L);
        assertThatThrownBy(() -> adminUserService.updateUserRole(1L, Role.STAFF, 99L, "127.0.0.1"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("last active ADMIN");

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("updateUserRole succeeds for non-last ADMIN, revokes refresh tokens, and audits ROLE_CHANGE")
    void updateUserRoleSuccess() {
        User secondAdmin = User.builder()
                .id(2L)
                .email("admin2@jobfit.vn")
                .fullName("Backup Admin")
                .role(Role.ADMIN)
                .active(true)
                .build();
        when(userRepository.findById(2L)).thenReturn(Optional.of(secondAdmin));
        when(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(2L);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminUserResponse updated = adminUserService.updateUserRole(2L, Role.STAFF, 1L, "127.0.0.1");

        assertThat(updated.getRole()).isEqualTo(Role.STAFF);
        verify(refreshTokenRepository).revokeAllActiveByUserId(2L);
        verify(auditLogService).record(
                eq(1L), eq("USER"), eq(2L), eq("ROLE_CHANGE"),
                eq(Map.of("role", "ADMIN")), eq(Map.of("role", "STAFF")), eq("127.0.0.1")
        );
    }

    @Test
    @DisplayName("updateUserStatus blocks self-deactivation and last active ADMIN deactivation with 409 Conflict")
    void updateUserStatusEnforcesAdminGuardrails() {
        User admin = User.builder()
                .id(1L)
                .email("admin@jobfit.vn")
                .fullName("Pham Gia Huy")
                .role(Role.ADMIN)
                .active(true)
                .build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> adminUserService.updateUserStatus(1L, false, 1L, "127.0.0.1"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("deactivate their own account");

        when(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(1L);
        assertThatThrownBy(() -> adminUserService.updateUserStatus(1L, false, 99L, "127.0.0.1"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("last active ADMIN");
    }

    @Test
    @DisplayName("updateUserStatus deactivates target user, revokes active refresh tokens, and audits STATUS_CHANGE")
    void updateUserStatusDeactivatesAndRevokesTokens() {
        User employer = User.builder()
                .id(3L)
                .email("hr@techviet.vn")
                .fullName("Tran Hoang Nam")
                .role(Role.EMPLOYER)
                .active(true)
                .build();
        when(userRepository.findById(3L)).thenReturn(Optional.of(employer));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminUserResponse updated = adminUserService.updateUserStatus(3L, false, 1L, "10.0.0.5");

        assertThat(updated.isActive()).isFalse();
        verify(refreshTokenRepository).revokeAllActiveByUserId(3L);
        verify(auditLogService).record(
                eq(1L), eq("USER"), eq(3L), eq("STATUS_CHANGE"),
                eq(Map.of("active", true)), eq(Map.of("active", false)), eq("10.0.0.5")
        );
    }

    @Test
    @DisplayName("updateUser updates fields, revokes tokens on deactivation, and throws 404 when missing")
    void updateUserAndNotFound() {
        User seeker = User.builder()
                .id(10L)
                .email("seeker10@jobfit.vn")
                .fullName("Old Name")
                .role(Role.JOB_SEEKER)
                .active(true)
                .emailVerified(false)
                .build();
        when(userRepository.findById(10L)).thenReturn(Optional.of(seeker));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminUserResponse updated = adminUserService.updateUser(
                10L,
                new AdminUpdateUserRequest("<b>New Clean Name</b>", "+84987654321", Role.STAFF, false, true),
                1L,
                "127.0.0.1"
        );

        assertThat(updated.getFullName()).isEqualTo("New Clean Name");
        assertThat(updated.getRole()).isEqualTo(Role.STAFF);
        assertThat(updated.isActive()).isFalse();
        assertThat(updated.isEmailVerified()).isTrue();
        verify(refreshTokenRepository).revokeAllActiveByUserId(10L);
        verify(auditLogService).record(eq(1L), eq("USER"), eq(10L), eq("UPDATE"), any(), any(), eq("127.0.0.1"));

        when(userRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> adminUserService.getUserById(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
