package com.jobfit.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.auth.dto.AuthResponse;
import com.jobfit.auth.dto.ChangePasswordRequest;
import com.jobfit.auth.dto.ForgotPasswordRequest;
import com.jobfit.auth.dto.GoogleCompleteRegistrationRequest;
import com.jobfit.auth.dto.GoogleLoginRequest;
import com.jobfit.auth.dto.LoginRequest;
import com.jobfit.auth.dto.RefreshTokenRequest;
import com.jobfit.auth.dto.RegisterRequest;
import com.jobfit.auth.dto.ResetPasswordRequest;
import com.jobfit.auth.dto.UpdateProfileRequest;
import com.jobfit.auth.dto.UserProfileResponse;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.common.exception.UnauthorizedException;
import com.jobfit.config.LoginRateLimitService;
import com.jobfit.notification.EmailService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Unit tests covering {@link AuthService} and {@link UserService} business rules and security guarantees.
 */
@ExtendWith(MockitoExtension.class)
class AuthAndUserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private EmailService emailService;

    @Mock
    private GoogleTokenVerifier googleTokenVerifier;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private LoginRateLimitService loginRateLimitService;
    private AuthService authService;
    private UserService userService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(10);
        JwtProperties properties = new JwtProperties();
        properties.setSecret("jobfit-unit-test-secret-key-at-least-32-bytes-long");
        properties.setAccessExpirationMs(900_000L);
        properties.setRefreshExpirationMs(604_800_000L);
        jwtService = new JwtService(properties);
        loginRateLimitService = new LoginRateLimitService(5, 1);

        authService = new AuthService(
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtService,
                loginRateLimitService,
                auditLogService,
                emailService,
                googleTokenVerifier
        );
        userService = new UserService(userRepository, refreshTokenRepository, passwordEncoder, auditLogService);
    }

    @Test
    @DisplayName("register hashes password with BCrypt(10), sanitizes HTML, and issues token pair")
    void registerSuccess() {
        when(userRepository.existsByEmailIgnoreCase("new@jobfit.vn")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(100L);
            return u;
        });

        AuthResponse response = authService.register(new RegisterRequest(
                "  NEW@JobFit.vn ",
                "Secure123!",
                "<script>alert(1)</script>Nguyen Van A",
                "+84901234567",
                Role.EMPLOYER
        ), "127.0.0.1");

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        verify(auditLogService).record(eq(100L), eq("USER"), eq(100L), eq("REGISTER"),
                isNull(), any(), eq("127.0.0.1"));
        User saved = userCaptor.getValue();

        assertThat(saved.getEmail()).isEqualTo("new@jobfit.vn");
        assertThat(saved.getFullName()).isEqualTo("Nguyen Van A");
        assertThat(saved.getRole()).isEqualTo(Role.EMPLOYER);
        assertThat(passwordEncoder.matches("Secure123!", saved.getPasswordHash())).isTrue();
        assertThat(saved.getEmailVerificationToken()).isNotBlank();
        assertThat(response.getAccessToken()).isNotBlank();
        assertThat(response.getRefreshToken()).isNotBlank();
        assertThat(response.isVerificationRequired()).isTrue();
    }

    @Test
    @DisplayName("register rejects duplicate email with 409 Conflict")
    void registerRejectsDuplicateEmail() {
        when(userRepository.existsByEmailIgnoreCase("seeker@jobfit.vn")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("seeker@jobfit.vn", "Secure123!", "Le Quoc Bao", null, Role.JOB_SEEKER),
                "127.0.0.1"
        )).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("register blocks self-registration as ADMIN or STAFF")
    void registerRejectsPrivilegedRole() {
        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("hacker@jobfit.vn", "Secure123!", "Attacker", null, Role.ADMIN),
                "127.0.0.1"
        )).isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("login records failed attempt on bad password and blocks deactivated accounts")
    void loginFailuresAndDeactivatedAccount() {
        User activeUser = User.builder()
                .id(1L)
                .email("seeker@jobfit.vn")
                .passwordHash(passwordEncoder.encode("Seeker123!"))
                .fullName("Le Quoc Bao")
                .role(Role.JOB_SEEKER)
                .active(true)
                .emailVerified(true)
                .build();

        when(userRepository.findByEmailIgnoreCase("seeker@jobfit.vn")).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> authService.login(new LoginRequest("seeker@jobfit.vn", "WrongPass1!"), "10.0.0.1"))
                .isInstanceOf(UnauthorizedException.class);

        activeUser.setActive(false);
        assertThatThrownBy(() -> authService.login(new LoginRequest("seeker@jobfit.vn", "Seeker123!"), "10.0.0.2"))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("refresh rotates token and rejects already-revoked tokens")
    void refreshRotatesAndRejectsRevoked() {
        User user = User.builder()
                .id(4L)
                .email("seeker@jobfit.vn")
                .fullName("Le Quoc Bao")
                .role(Role.JOB_SEEKER)
                .active(true)
                .emailVerified(true)
                .build();

        String rawToken = "opaque-refresh-token-value";
        RefreshToken stored = RefreshToken.builder()
                .id(10L)
                .user(user)
                .tokenHash(TokenHashUtil.sha256Hex(rawToken))
                .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(7))
                .revoked(false)
                .build();

        when(refreshTokenRepository.findByTokenHashWithUser(TokenHashUtil.sha256Hex(rawToken)))
                .thenReturn(Optional.of(stored));

        AuthResponse rotated = authService.refresh(new RefreshTokenRequest(rawToken));
        assertThat(stored.isRevoked()).isTrue();
        assertThat(rotated.getRefreshToken()).isNotEqualTo(rawToken);

        // Second attempt with the now-revoked token must fail with 401
        assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest(rawToken)))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    @DisplayName("verifyEmail marks user verified when valid token is supplied")
    void verifyEmailMarksVerified() {
        String rawToken = "verify-me-token";
        User user = User.builder()
                .id(12L)
                .email("verify@jobfit.vn")
                .emailVerified(false)
                .emailVerificationToken(TokenHashUtil.sha256Hex(rawToken))
                .emailVerificationExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusHours(2))
                .build();

        when(userRepository.findByEmailVerificationToken(TokenHashUtil.sha256Hex(rawToken)))
                .thenReturn(Optional.of(user));

        authService.verifyEmail(rawToken, "127.0.0.1");

        assertThat(user.isEmailVerified()).isTrue();
        assertThat(user.getEmailVerificationToken()).isNull();
        verify(auditLogService).record(eq(12L), eq("USER"), eq(12L), eq("VERIFY_EMAIL"),
                any(), any(), eq("127.0.0.1"));
    }

    @Test
    @DisplayName("changePassword verifies current password, updates hash, and revokes all refresh tokens")
    void changePasswordRevokesTokens() {
        User user = User.builder()
                .id(7L)
                .email("hr@techviet.vn")
                .passwordHash(passwordEncoder.encode("Employer123!"))
                .fullName("Tran Hoang Nam")
                .role(Role.EMPLOYER)
                .active(true)
                .build();

        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(refreshTokenRepository.revokeAllActiveByUserId(7L)).thenReturn(2);

        userService.changePassword(7L, new ChangePasswordRequest("Employer123!", "NewStrong123!"), "127.0.0.1");

        assertThat(passwordEncoder.matches("NewStrong123!", user.getPasswordHash())).isTrue();
        verify(refreshTokenRepository).revokeAllActiveByUserId(7L);
        verify(auditLogService).record(eq(7L), eq("USER"), eq(7L), eq("PASSWORD_CHANGE"),
                isNull(), any(), eq("127.0.0.1"));
    }

    @Test
    @DisplayName("updateProfile sanitizes full name and phone")
    void updateProfileSanitizesInputs() {
        User user = User.builder()
                .id(7L)
                .email("hr@techviet.vn")
                .fullName("Old Name")
                .role(Role.EMPLOYER)
                .active(true)
                .build();
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserProfileResponse updated = userService.updateProfile(
                7L,
                new UpdateProfileRequest("<b>Tran Hoang Nam</b>", "+84901234567"),
                "127.0.0.1"
        );

        assertThat(updated.getFullName()).isEqualTo("Tran Hoang Nam");
        assertThat(updated.getPhone()).isEqualTo("+84901234567");
        verify(auditLogService).record(eq(7L), eq("USER"), eq(7L), eq("UPDATE_PROFILE"),
                any(), any(), eq("127.0.0.1"));
    }

    @Test
    @DisplayName("loginWithGoogle returns onboarding signup token for new user, then completeGoogleRegistration creates account with chosen role and profile")
    void loginWithGoogleTwoStepOnboardingCreatesAccountWithSelectedRole() {
        when(googleTokenVerifier.verify("google-id-token"))
                .thenReturn(new GoogleTokenVerifier.GoogleUserInfo("alice@gmail.com", "Alice Nguyen", "sub-123"));
        when(userRepository.findByEmailIgnoreCase("alice@gmail.com")).thenReturn(Optional.empty());

        AuthResponse step1 = authService.loginWithGoogle(new GoogleLoginRequest("google-id-token", null), "127.0.0.1");

        assertThat(step1.isNeedsRegistration()).isTrue();
        assertThat(step1.getAccessToken()).isNull();
        assertThat(step1.getGoogleSignupToken()).isNotBlank();
        assertThat(step1.getPendingEmail()).isEqualTo("alice@gmail.com");
        assertThat(step1.getPendingFullName()).isEqualTo("Alice Nguyen");

        when(userRepository.existsByEmailIgnoreCase("alice@gmail.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(55L);
            return u;
        });

        // Privileged roles must be rejected during public Google onboarding.
        assertThatThrownBy(() -> authService.completeGoogleRegistration(
                new GoogleCompleteRegistrationRequest(step1.getGoogleSignupToken(), Role.ADMIN, "Alice", null),
                "127.0.0.1"
        )).isInstanceOf(BadRequestException.class);

        AuthResponse step2 = authService.completeGoogleRegistration(
                new GoogleCompleteRegistrationRequest(
                        step1.getGoogleSignupToken(),
                        Role.EMPLOYER,
                        "Alice HR",
                        "+84901234567"
                ),
                "127.0.0.1"
        );

        assertThat(step2.isNeedsRegistration()).isFalse();
        assertThat(step2.getAccessToken()).isNotBlank();
        assertThat(step2.getUser().getEmail()).isEqualTo("alice@gmail.com");
        assertThat(step2.getUser().getFullName()).isEqualTo("Alice HR");
        assertThat(step2.getUser().getPhone()).isEqualTo("+84901234567");
        assertThat(step2.getUser().getRole()).isEqualTo(Role.EMPLOYER);
        assertThat(step2.getUser().isEmailVerified()).isTrue();
        verify(auditLogService).record(eq(55L), eq("USER"), eq(55L), eq("REGISTER_GOOGLE"),
                isNull(), any(), eq("127.0.0.1"));
    }

    @Test
    @DisplayName("forgotPassword + resetPassword updates password, revokes sessions, and rejects token replay")
    void resetPasswordIsSingleUseAndRevokesSessions() {
        User user = User.builder()
                .id(12L)
                .email("seeker@jobfit.vn")
                .passwordHash(passwordEncoder.encode("OldPass123!"))
                .fullName("Seeker")
                .role(Role.JOB_SEEKER)
                .active(true)
                .emailVerified(true)
                .build();
        when(userRepository.findByEmailIgnoreCase("seeker@jobfit.vn")).thenReturn(Optional.of(user));
        when(userRepository.findById(12L)).thenReturn(Optional.of(user));
        when(emailService.getAppBaseUrl()).thenReturn("http://localhost");

        authService.requestPasswordReset(new ForgotPasswordRequest("seeker@jobfit.vn"), "127.0.0.1");
        verify(emailService).sendText(eq("seeker@jobfit.vn"), eq("[JobFit] Reset your password"), any());

        String resetToken = jwtService.generatePasswordResetToken(user);
        authService.resetPassword(new ResetPasswordRequest(resetToken, "BrandNew123!"), "127.0.0.1");

        assertThat(passwordEncoder.matches("BrandNew123!", user.getPasswordHash())).isTrue();
        verify(refreshTokenRepository).revokeAllActiveByUserId(12L);

        // Replaying the exact same reset token must fail because passwordHash fingerprint changed.
        assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordRequest(resetToken, "Another123!"), "127.0.0.1"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("resendVerificationEmail sends fresh token for unverified user and skips verified user")
    void resendVerificationEmailWorksForUnverifiedOnly() {
        User unverified = User.builder()
                .id(20L)
                .email("newbie@gmail.com")
                .fullName("Newbie")
                .role(Role.JOB_SEEKER)
                .active(true)
                .emailVerified(false)
                .build();
        when(userRepository.findById(20L)).thenReturn(Optional.of(unverified));
        when(emailService.getAppBaseUrl()).thenReturn("http://localhost");

        boolean sent = authService.resendVerificationEmail(20L, "127.0.0.1");

        assertThat(sent).isTrue();
        assertThat(unverified.getEmailVerificationToken()).isNotBlank();
        verify(emailService).sendText(eq("newbie@gmail.com"), eq("[JobFit] Verify your email address"), any());

        unverified.setEmailVerified(true);
        assertThat(authService.resendVerificationEmail(20L, "127.0.0.1")).isFalse();
    }

    @Test
    @DisplayName("loginWithGoogle prevents pre-account takeover by rotating password and revoking sessions on unverified accounts")
    void loginWithGooglePreventsPreAccountTakeover() {
        String attackerPassword = "AttackerPassword123!";
        User preRegistered = User.builder()
                .id(31L)
                .email("victim@gmail.com")
                .passwordHash(passwordEncoder.encode(attackerPassword))
                .fullName("Victim")
                .role(Role.JOB_SEEKER)
                .active(true)
                .emailVerified(false)
                .build();
        when(googleTokenVerifier.verify("victim-google-token"))
                .thenReturn(new GoogleTokenVerifier.GoogleUserInfo("victim@gmail.com", "Victim", "sub-999"));
        when(userRepository.findByEmailIgnoreCase("victim@gmail.com")).thenReturn(Optional.of(preRegistered));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse response = authService.loginWithGoogle(
                new GoogleLoginRequest("victim-google-token", null), "127.0.0.1");

        assertThat(response.getUser().isEmailVerified()).isTrue();
        assertThat(passwordEncoder.matches(attackerPassword, preRegistered.getPasswordHash())).isFalse();
        verify(refreshTokenRepository).revokeAllActiveByUserId(31L);
    }

    @Test
    @DisplayName("email action rate limiter blocks forgot-password and resend-verification after 5 requests per minute")
    void emailActionRateLimiterBlocksAfterBurst() {
        for (int i = 0; i < 5; i++) {
            assertThat(loginRateLimitService.tryConsumeEmailAction("/api/v1/auth/forgot-password", "10.0.0.9"))
                    .isZero();
        }
        assertThat(loginRateLimitService.tryConsumeEmailAction("/api/v1/auth/forgot-password", "10.0.0.9"))
                .isPositive();
        // Separate endpoint bucket for resend-verification is tracked independently.
        assertThat(loginRateLimitService.tryConsumeEmailAction("/api/v1/auth/resend-verification", "10.0.0.9"))
                .isZero();
    }
}
