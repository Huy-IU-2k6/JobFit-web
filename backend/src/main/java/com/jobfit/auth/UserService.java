package com.jobfit.auth;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.auth.dto.ChangePasswordRequest;
import com.jobfit.auth.dto.UpdateProfileRequest;
import com.jobfit.auth.dto.UserProfileResponse;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ResourceNotFoundException;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service handling authenticated self-service user profile operations and password changes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    /**
     * Fetches the profile of the currently authenticated user.
     */
    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(Long userId) {
        User user = findUserOrThrow(userId);
        return UserProfileResponse.from(user);
    }

    /**
     * Updates the current user's sanitized full name and optional phone number.
     */
    @Transactional
    public UserProfileResponse updateProfile(Long userId, UpdateProfileRequest request, String clientIp) {
        User user = findUserOrThrow(userId);

        Map<String, Object> oldSnapshot = new LinkedHashMap<>();
        oldSnapshot.put("fullName", user.getFullName());
        oldSnapshot.put("phone", user.getPhone());

        String sanitizedName = HtmlSanitizer.sanitizePlainText(request.fullName());
        if (sanitizedName == null || sanitizedName.length() < 2) {
            throw new BadRequestException("Full name contains invalid characters or is too short.");
        }
        String sanitizedPhone = (request.phone() == null || request.phone().isBlank())
                ? null
                : HtmlSanitizer.sanitizePlainText(request.phone());

        user.setFullName(sanitizedName);
        user.setPhone(sanitizedPhone != null && sanitizedPhone.isBlank() ? null : sanitizedPhone);

        User saved = userRepository.save(user);
        Map<String, Object> newSnapshot = new LinkedHashMap<>();
        newSnapshot.put("fullName", saved.getFullName());
        newSnapshot.put("phone", saved.getPhone());
        auditLogService.record(userId, "USER", userId, "UPDATE_PROFILE", oldSnapshot, newSnapshot, clientIp);

        log.info("Updated profile for user id={}", saved.getId());
        return UserProfileResponse.from(saved);
    }

    /**
     * Verifies the user's current password, encodes and persists the new BCrypt(10) password,
     * revokes all active refresh tokens to invalidate prior sessions, and records an audit event.
     */
    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request, String clientIp) {
        User user = findUserOrThrow(userId);

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("INVALID_CURRENT_PASSWORD", "Current password is incorrect.");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BadRequestException("SAME_PASSWORD",
                    "New password must be different from your current password.");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);

        int revokedCount = refreshTokenRepository.revokeAllActiveByUserId(userId);
        auditLogService.record(userId, "USER", userId, "PASSWORD_CHANGE",
                null, Map.of("revokedRefreshTokens", revokedCount), clientIp);
        log.info("Changed password for user id={} and revoked {} active refresh token(s)", userId, revokedCount);
    }

    private User findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }
}
