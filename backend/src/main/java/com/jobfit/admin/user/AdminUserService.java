package com.jobfit.admin.user;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.admin.user.dto.AdminCreateUserRequest;
import com.jobfit.admin.user.dto.AdminUpdateUserRequest;
import com.jobfit.admin.user.dto.AdminUserResponse;
import com.jobfit.admin.user.dto.AdminUserSummaryResponse;
import com.jobfit.auth.RefreshTokenRepository;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.PageResponse;
import com.jobfit.common.PaginationUtils;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ResourceNotFoundException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administrative service managing full user CRUD, multi-criteria search/filtering,
 * role/status transitions, self-lockout / last-active-admin guards, and audit trail recording.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "email", "fullName", "role", "active", "emailVerified", "createdAt", "updatedAt"
    );

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    /**
     * Queries users across keyword search, 6 filter options, multi-column sort, and pagination.
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> searchUsers(
            String keyword,
            Role role,
            Boolean isActive,
            Boolean emailVerified,
            LocalDate createdFrom,
            LocalDate createdTo,
            Boolean hasPhone,
            int page,
            int size,
            List<String> sortParams
    ) {
        if (createdFrom != null && createdTo != null && createdFrom.isAfter(createdTo)) {
            throw new BadRequestException("INVALID_DATE_RANGE", "createdFrom must not be after createdTo.");
        }

        Pageable pageable = PaginationUtils.buildPageable(
                page,
                size,
                sortParams,
                ALLOWED_SORT_FIELDS,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        );

        Specification<User> spec = AdminUserSpecifications.withFilters(
                keyword, role, isActive, emailVerified, createdFrom, createdTo, hasPhone
        );
        Page<AdminUserResponse> result = userRepository.findAll(spec, pageable).map(AdminUserResponse::from);
        return PageResponse.from(result);
    }

    /**
     * Computes numeric KPI counters by role, active state, and verification status.
     */
    @Transactional(readOnly = true)
    public AdminUserSummaryResponse getSummary() {
        long total = userRepository.count();
        long active = userRepository.countByActiveTrue();
        return AdminUserSummaryResponse.builder()
                .totalUsers(total)
                .activeUsers(active)
                .inactiveUsers(Math.max(0L, total - active))
                .verifiedUsers(userRepository.countByEmailVerifiedTrue())
                .adminCount(userRepository.countByRole(Role.ADMIN))
                .staffCount(userRepository.countByRole(Role.STAFF))
                .employerCount(userRepository.countByRole(Role.EMPLOYER))
                .jobSeekerCount(userRepository.countByRole(Role.JOB_SEEKER))
                .build();
    }

    /**
     * Retrieves a single user by primary key.
     */
    @Transactional(readOnly = true)
    public AdminUserResponse getUserById(Long id) {
        return AdminUserResponse.from(findUserOrThrow(id));
    }

    /**
     * Creates a new user account with any RBAC role, hashes password with BCrypt(10), and audits creation.
     */
    @Transactional
    public AdminUserResponse createUser(AdminCreateUserRequest request, Long actorId, String clientIp) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("DUPLICATE_EMAIL", "An account with this email address already exists.");
        }

        String sanitizedName = sanitizeRequiredName(request.fullName());
        String sanitizedPhone = sanitizeOptionalPhone(request.phone());

        User user = User.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(sanitizedName)
                .phone(sanitizedPhone)
                .role(request.role())
                .active(request.active() == null || request.active())
                .emailVerified(request.emailVerified() == null || request.emailVerified())
                .build();

        User saved = userRepository.save(user);
        auditLogService.record(actorId, "USER", saved.getId(), "CREATE", null, toAuditSnapshot(saved), clientIp);
        log.info("Admin id={} created user id={} role={}", actorId, saved.getId(), saved.getRole());
        return AdminUserResponse.from(saved);
    }

    /**
     * Updates a user's profile, role, active state, and verification status while enforcing
     * self-lockout and last-active-admin protection rules.
     */
    @Transactional
    public AdminUserResponse updateUser(Long id, AdminUpdateUserRequest request, Long actorId, String clientIp) {
        User target = findUserOrThrow(id);
        Map<String, Object> oldSnapshot = toAuditSnapshot(target);

        boolean willBeActive = Boolean.TRUE.equals(request.active());
        enforceAdminSafetyRules(target, request.role(), willBeActive, actorId);

        boolean wasActive = target.isActive();
        Role previousRole = target.getRole();
        target.setFullName(sanitizeRequiredName(request.fullName()));
        target.setPhone(sanitizeOptionalPhone(request.phone()));
        target.setRole(request.role());
        target.setActive(willBeActive);
        target.setEmailVerified(Boolean.TRUE.equals(request.emailVerified()));

        User saved = userRepository.save(target);
        if ((wasActive && !willBeActive) || previousRole != request.role()) {
            refreshTokenRepository.revokeAllActiveByUserId(saved.getId());
        }

        auditLogService.record(actorId, "USER", saved.getId(), "UPDATE",
                oldSnapshot, toAuditSnapshot(saved), clientIp);
        log.info("Admin id={} updated user id={}", actorId, saved.getId());
        return AdminUserResponse.from(saved);
    }

    /**
     * Updates a user's RBAC role while preventing self-demotion and removal of the last active ADMIN.
     */
    @Transactional
    public AdminUserResponse updateUserRole(Long id, Role newRole, Long actorId, String clientIp) {
        User target = findUserOrThrow(id);
        enforceAdminSafetyRules(target, newRole, target.isActive(), actorId);

        Role previousRole = target.getRole();
        if (previousRole == newRole) {
            return AdminUserResponse.from(target);
        }

        target.setRole(newRole);
        User saved = userRepository.save(target);
        refreshTokenRepository.revokeAllActiveByUserId(saved.getId());
        auditLogService.record(actorId, "USER", saved.getId(), "ROLE_CHANGE",
                Map.of("role", previousRole.name()), Map.of("role", newRole.name()), clientIp);
        log.info("Admin id={} changed role for user id={} from {} to {}",
                actorId, saved.getId(), previousRole, newRole);
        return AdminUserResponse.from(saved);
    }

    /**
     * Soft-deactivates or reactivates a user account while preventing self-deactivation
     * and removal of the last active ADMIN.
     */
    @Transactional
    public AdminUserResponse updateUserStatus(Long id, boolean newActive, Long actorId, String clientIp) {
        User target = findUserOrThrow(id);
        enforceAdminSafetyRules(target, target.getRole(), newActive, actorId);

        boolean previousActive = target.isActive();
        if (previousActive == newActive) {
            return AdminUserResponse.from(target);
        }

        target.setActive(newActive);
        User saved = userRepository.save(target);
        if (!newActive) {
            refreshTokenRepository.revokeAllActiveByUserId(saved.getId());
        }

        auditLogService.record(actorId, "USER", saved.getId(), "STATUS_CHANGE",
                Map.of("active", previousActive), Map.of("active", newActive), clientIp);
        log.info("Admin id={} changed active status for user id={} from {} to {}",
                actorId, saved.getId(), previousActive, newActive);
        return AdminUserResponse.from(saved);
    }

    /**
     * Business rule guardrails:
     * 1. An Admin cannot deactivate themselves.
     * 2. An Admin cannot demote themselves out of the ADMIN role.
     * 3. The system must always retain at least one active ADMIN account.
     */
    private void enforceAdminSafetyRules(User target, Role targetRole, boolean targetActive, Long actorId) {
        boolean isSelf = actorId != null && actorId.equals(target.getId());
        if (isSelf && !targetActive) {
            throw new ConflictException(
                    "SELF_DEACTIVATION_FORBIDDEN",
                    "Administrators cannot deactivate their own account."
            );
        }
        if (isSelf && target.getRole() == Role.ADMIN && targetRole != Role.ADMIN) {
            throw new ConflictException(
                    "SELF_ROLE_CHANGE_FORBIDDEN",
                    "Administrators cannot demote their own ADMIN role."
            );
        }

        boolean wasActiveAdmin = target.getRole() == Role.ADMIN && target.isActive();
        boolean remainsActiveAdmin = targetRole == Role.ADMIN && targetActive;
        if (wasActiveAdmin && !remainsActiveAdmin) {
            long activeAdminCount = userRepository.countByRoleAndActiveTrue(Role.ADMIN);
            if (activeAdminCount <= 1L) {
                throw new ConflictException(
                        "LAST_ACTIVE_ADMIN_REQUIRED",
                        "Cannot demote or deactivate the last active ADMIN account."
                );
            }
        }
    }

    private User findUserOrThrow(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    private String sanitizeRequiredName(String rawName) {
        String cleaned = HtmlSanitizer.sanitizePlainText(rawName);
        if (cleaned == null || cleaned.length() < 2) {
            throw new BadRequestException("Full name contains invalid characters or is too short.");
        }
        return cleaned;
    }

    private String sanitizeOptionalPhone(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String cleaned = HtmlSanitizer.sanitizePlainText(rawPhone);
        return cleaned == null || cleaned.isBlank() ? null : cleaned;
    }

    private Map<String, Object> toAuditSnapshot(User user) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("email", user.getEmail());
        snapshot.put("fullName", user.getFullName());
        snapshot.put("phone", user.getPhone());
        snapshot.put("role", user.getRole().name());
        snapshot.put("active", user.isActive());
        snapshot.put("emailVerified", user.isEmailVerified());
        return snapshot;
    }
}
