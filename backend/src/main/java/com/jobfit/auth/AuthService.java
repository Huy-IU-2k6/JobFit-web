package com.jobfit.auth;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.auth.dto.AuthResponse;
import com.jobfit.auth.dto.LoginRequest;
import com.jobfit.auth.dto.LogoutRequest;
import com.jobfit.auth.dto.RefreshTokenRequest;
import com.jobfit.auth.dto.RegisterRequest;
import com.jobfit.auth.dto.UserProfileResponse;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.common.exception.UnauthorizedException;
import com.jobfit.config.LoginRateLimitService;
import com.jobfit.notification.AfterCommit;
import com.jobfit.notification.EmailService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Core authentication service handling self-registration, BCrypt login with brute-force tracking,
 * refresh token rotation, logout revocation, and email verification.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final long EMAIL_VERIFICATION_TTL_HOURS = 24L;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginRateLimitService loginRateLimitService;
    private final AuditLogService auditLogService;
    private final EmailService emailService;

    /**
     * Registers a new {@code JOB_SEEKER} or {@code EMPLOYER} account, hashes the password with BCrypt(10),
     * generates an email verification token, records an audit event, and issues an initial JWT token pair.
     */
    @Transactional
    public AuthResponse register(RegisterRequest request, String clientIp) {
        String normalizedEmail = normalizeEmail(request.email());
        Role targetRole = request.role() == null ? Role.JOB_SEEKER : request.role();

        if (targetRole != Role.JOB_SEEKER && targetRole != Role.EMPLOYER) {
            throw new BadRequestException(
                    "INVALID_REGISTRATION_ROLE",
                    "Public registration is only permitted for JOB_SEEKER or EMPLOYER accounts."
            );
        }

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException(
                    "DUPLICATE_EMAIL",
                    "An account with this email address already exists."
            );
        }

        String sanitizedName = HtmlSanitizer.sanitizePlainText(request.fullName());
        if (sanitizedName == null || sanitizedName.length() < 2) {
            throw new BadRequestException("Full name contains invalid characters or is too short.");
        }
        String sanitizedPhone = sanitizeOptionalPhone(request.phone());
        String rawVerificationToken = TokenHashUtil.generateOpaqueToken(32);

        User user = User.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(sanitizedName)
                .phone(sanitizedPhone)
                .role(targetRole)
                .active(true)
                .emailVerified(false)
                .emailVerificationToken(TokenHashUtil.sha256Hex(rawVerificationToken))
                .emailVerificationExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusHours(EMAIL_VERIFICATION_TTL_HOURS))
                .build();

        User savedUser = userRepository.save(user);
        Map<String, Object> registerSnapshot = new LinkedHashMap<>();
        registerSnapshot.put("email", savedUser.getEmail());
        registerSnapshot.put("fullName", savedUser.getFullName());
        registerSnapshot.put("role", savedUser.getRole().name());
        auditLogService.record(savedUser.getId(), "USER", savedUser.getId(), "REGISTER",
                null, registerSnapshot, clientIp);
        String verifyUrl = emailService.getAppBaseUrl() + "/verify-email?token=" + rawVerificationToken;
        String recipientEmail = savedUser.getEmail();
        String recipientName = savedUser.getFullName();
        AfterCommit.run(() -> emailService.sendText(
                recipientEmail,
                "[JobFit] Verify your email address",
                "Welcome to JobFit, " + recipientName + "!\n\n"
                        + "Please verify your email address within 24 hours by clicking the link below:\n\n"
                        + verifyUrl
        ));
        log.info("Registered new user id={} role={}", savedUser.getId(), savedUser.getRole());

        return issueTokenPair(savedUser);
    }

    /**
     * Authenticates a user by email and password, enforcing Bucket4j failed-attempt tracking
     * and active account status.
     */
    @Transactional
    public AuthResponse login(LoginRequest request, String clientIp) {
        String normalizedEmail = normalizeEmail(request.email());
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);

        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            loginRateLimitService.recordFailedAttempt(clientIp);
            log.warn("Failed login attempt for email={} from ip={}", normalizedEmail, clientIp);
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password.");
        }

        if (!user.isActive()) {
            log.warn("Blocked login for deactivated user id={} from ip={}", user.getId(), clientIp);
            throw new ForbiddenException("This account has been deactivated. Please contact an administrator.");
        }

        loginRateLimitService.reset(clientIp);
        Map<String, Object> loginSnapshot = new LinkedHashMap<>();
        loginSnapshot.put("email", user.getEmail());
        loginSnapshot.put("role", user.getRole().name());
        loginSnapshot.put("result", "SUCCESS");
        auditLogService.record(user.getId(), "USER", user.getId(), "LOGIN",
                null, loginSnapshot, clientIp);
        log.info("Successful login for user id={} role={} from ip={}", user.getId(), user.getRole(), clientIp);

        return issueTokenPair(user);
    }

    /**
     * Rotates a valid, non-revoked, non-expired refresh token into a fresh Access + Refresh token pair.
     */
    @Transactional
    public AuthResponse refresh(RefreshTokenRequest request) {
        String tokenHash = TokenHashUtil.sha256Hex(request.refreshToken().trim());
        RefreshToken existing = refreshTokenRepository.findByTokenHashWithUser(tokenHash)
                .orElseThrow(() -> new UnauthorizedException("INVALID_REFRESH_TOKEN", "Refresh token is invalid."));

        if (existing.isRevoked() || existing.isExpired()) {
            throw new UnauthorizedException("TOKEN_EXPIRED", "Refresh token has expired or been revoked.");
        }

        User user = existing.getUser();
        if (!user.isActive()) {
            existing.setRevoked(true);
            refreshTokenRepository.save(existing);
            throw new ForbiddenException("This account has been deactivated. Please contact an administrator.");
        }

        // Rotate refresh token: revoke the consumed token before issuing a replacement
        existing.setRevoked(true);
        refreshTokenRepository.save(existing);

        return issueTokenPair(user);
    }

    /**
     * Revokes the submitted refresh token or all active refresh tokens owned by the authenticated user.
     */
    @Transactional
    public void logout(LogoutRequest request, Long currentUserId) {
        if (request != null && request.refreshToken() != null && !request.refreshToken().isBlank()) {
            String tokenHash = TokenHashUtil.sha256Hex(request.refreshToken().trim());
            refreshTokenRepository.findByTokenHashWithUser(tokenHash).ifPresent(token -> {
                if (token.getUser().getId().equals(currentUserId)) {
                    token.setRevoked(true);
                    refreshTokenRepository.save(token);
                }
            });
        } else {
            refreshTokenRepository.revokeAllActiveByUserId(currentUserId);
        }
        log.info("Logged out user id={}", currentUserId);
    }

    /**
     * Verifies a user's email address using the one-time verification token issued during registration.
     */
    @Transactional
    public void verifyEmail(String rawToken, String clientIp) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BadRequestException("Verification token is required.");
        }
        String tokenHash = TokenHashUtil.sha256Hex(rawToken.trim());
        User user = userRepository.findByEmailVerificationToken(tokenHash)
                .orElseThrow(() -> new BadRequestException("INVALID_VERIFICATION_TOKEN",
                        "Verification token is invalid or has already been used."));

        if (user.getEmailVerificationExpiresAt() != null
                && LocalDateTime.now(ZoneOffset.UTC).isAfter(user.getEmailVerificationExpiresAt())) {
            throw new BadRequestException("EXPIRED_VERIFICATION_TOKEN",
                    "Verification token has expired. Please request a new verification email.");
        }

        user.setEmailVerified(true);
        user.setEmailVerificationToken(null);
        user.setEmailVerificationExpiresAt(null);
        userRepository.save(user);
        auditLogService.record(user.getId(), "USER", user.getId(), "VERIFY_EMAIL",
                Map.of("emailVerified", false), Map.of("emailVerified", true), clientIp);
        log.info("Verified email for user id={}", user.getId());
    }

    private AuthResponse issueTokenPair(User user) {
        String accessToken = jwtService.generateAccessToken(user);
        String rawRefreshToken = jwtService.generateOpaqueRefreshToken();

        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .tokenHash(TokenHashUtil.sha256Hex(rawRefreshToken))
                .expiresAt(jwtService.calculateRefreshTokenExpiry())
                .revoked(false)
                .build();
        refreshTokenRepository.save(refreshToken);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(rawRefreshToken)
                .expiresIn(jwtService.getAccessExpirationSeconds())
                .user(UserProfileResponse.from(user))
                .verificationRequired(!user.isEmailVerified())
                .build();
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String sanitizeOptionalPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String sanitized = HtmlSanitizer.sanitizePlainText(phone);
        return sanitized == null || sanitized.isBlank() ? null : sanitized;
    }
}
