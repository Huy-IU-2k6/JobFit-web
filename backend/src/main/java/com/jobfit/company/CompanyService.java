package com.jobfit.company;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.auth.Role;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.PageResponse;
import com.jobfit.common.PaginationUtils;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.common.exception.ResourceNotFoundException;
import com.jobfit.company.dto.CompanyRequest;
import com.jobfit.company.dto.CompanyResponse;
import com.jobfit.notification.AfterCommit;
import com.jobfit.notification.EmailService;
import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for employer company profiles, unique tax-code enforcement,
 * anti-IDOR ownership checks, Staff verification moderation, and soft deletion.
 */
@Service
@RequiredArgsConstructor
public class CompanyService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "name", "verificationStatus", "createdAt", "location"
    );

    private final CompanyRepository companyRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final EmailService emailService;

    /**
     * Searches active companies with optional keyword, verification status, sorting, and pagination.
     */
    @Transactional(readOnly = true)
    public PageResponse<CompanyResponse> listCompanies(
            String keyword,
            String verificationStatus,
            int page,
            int size,
            List<String> sortParams
    ) {
        String cleanKeyword = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        CompanyVerificationStatus parsedStatus = parseOptionalStatus(verificationStatus);

        Pageable pageable = PaginationUtils.buildPageable(
                page,
                size,
                sortParams,
                ALLOWED_SORT_FIELDS,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        );

        Page<Company> result = companyRepository.searchCompanies(cleanKeyword, parsedStatus, pageable);
        return PageResponse.from(result.map(CompanyResponse::from));
    }

    /**
     * Lists active companies owned by the authenticated employer.
     */
    @Transactional(readOnly = true)
    public List<CompanyResponse> listMyCompanies(Long employerId) {
        return companyRepository.findAllByEmployerIdAndDeletedFalseOrderByCreatedAtDesc(employerId).stream()
                .map(CompanyResponse::from)
                .toList();
    }

    /**
     * Retrieves a single active company by ID.
     */
    @Transactional(readOnly = true)
    public CompanyResponse getById(Long id) {
        return CompanyResponse.from(findActiveOrThrow(id));
    }

    /**
     * Creates a new company profile owned by the authenticated employer (starts in {@code PENDING} verification).
     */
    @Transactional
    public CompanyResponse createCompany(CompanyRequest req, Long currentUserId, String ipAddress) {
        String cleanName = requireCleanText(req.name(), "Company name");
        String cleanTaxCode = requireCleanText(req.taxCode(), "Tax code");
        String cleanIndustry = requireCleanText(req.industry(), "Industry");
        String cleanLocation = requireCleanText(req.location(), "Location");

        if (companyRepository.existsByTaxCodeIgnoreCase(cleanTaxCode)) {
            throw new ConflictException("TAX_CODE_EXISTS", "A company with this tax code already exists.");
        }

        Company company = Company.builder()
                .employerId(currentUserId)
                .name(cleanName)
                .taxCode(cleanTaxCode)
                .industry(cleanIndustry)
                .companySize(normalizeCompanySize(req.companySize()))
                .location(cleanLocation)
                .website(sanitizeOptional(req.website()))
                .description(sanitizeOptional(req.description()))
                .verificationStatus(CompanyVerificationStatus.PENDING)
                .deleted(false)
                .build();

        Company saved = companyRepository.save(company);
        CompanyResponse response = CompanyResponse.from(saved);
        auditLogService.record(currentUserId, "COMPANY", saved.getId(), "CREATE", null, response, ipAddress);
        return response;
    }

    /**
     * Updates a company profile after enforcing anti-IDOR ownership (or Staff/Admin privilege).
     */
    @Transactional
    public CompanyResponse updateCompany(
            Long id,
            CompanyRequest req,
            UserPrincipal actor,
            String ipAddress
    ) {
        Company company = findActiveOrThrow(id);
        enforceOwnershipOrPrivileged(company, actor);
        CompanyResponse before = CompanyResponse.from(company);

        String cleanName = requireCleanText(req.name(), "Company name");
        String cleanTaxCode = requireCleanText(req.taxCode(), "Tax code");
        String cleanIndustry = requireCleanText(req.industry(), "Industry");
        String cleanLocation = requireCleanText(req.location(), "Location");

        if (companyRepository.existsByTaxCodeIgnoreCaseAndIdNot(cleanTaxCode, id)) {
            throw new ConflictException("TAX_CODE_EXISTS", "Tax code is already used by another company.");
        }

        company.setName(cleanName);
        company.setTaxCode(cleanTaxCode);
        company.setIndustry(cleanIndustry);
        company.setCompanySize(normalizeCompanySize(req.companySize()));
        company.setLocation(cleanLocation);
        company.setWebsite(sanitizeOptional(req.website()));
        company.setDescription(sanitizeOptional(req.description()));

        Company saved = companyRepository.save(company);
        CompanyResponse after = CompanyResponse.from(saved);
        auditLogService.record(actor.getId(), "COMPANY", saved.getId(), "UPDATE", before, after, ipAddress);
        return after;
    }

    /**
     * Moderates a company's verification status (Staff or Admin only) and notifies the owning employer.
     */
    @Transactional
    public CompanyResponse moderateVerification(Long id, String rawStatus, Long actorId, String ipAddress) {
        Company company = findActiveOrThrow(id);
        CompanyResponse before = CompanyResponse.from(company);

        CompanyVerificationStatus targetStatus = parseRequiredStatus(rawStatus);
        company.setVerificationStatus(targetStatus);
        Company saved = companyRepository.save(company);

        CompanyResponse after = CompanyResponse.from(saved);
        auditLogService.record(actorId, "COMPANY", saved.getId(), "VERIFY_" + targetStatus.name(), before, after, ipAddress);

        if (targetStatus == CompanyVerificationStatus.VERIFIED || targetStatus == CompanyVerificationStatus.REJECTED) {
            String title = targetStatus == CompanyVerificationStatus.VERIFIED
                    ? "Company Verified"
                    : "Company Verification Rejected";
            String message = targetStatus == CompanyVerificationStatus.VERIFIED
                    ? "Your company '" + saved.getName() + "' has been verified by JobFit staff."
                    : "Your company '" + saved.getName() + "' verification was rejected. Please review your details.";
            notificationService.notify(
                    saved.getEmployerId(),
                    NotificationType.SYSTEM,
                    title,
                    message,
                    "COMPANY",
                    saved.getId()
            );
            userRepository.findById(saved.getEmployerId()).ifPresent(employer -> {
                String recipientEmail = employer.getEmail();
                AfterCommit.run(() -> emailService.sendText(recipientEmail, "[JobFit] " + title, message));
            });
        }

        return after;
    }

    /**
     * Soft-deletes a company only when it owns no active OPEN or PENDING job postings.
     */
    @Transactional
    public void softDeleteCompany(Long id, UserPrincipal actor, String ipAddress) {
        Company company = findActiveOrThrow(id);
        enforceOwnershipOrPrivileged(company, actor);

        if (companyRepository.hasActiveOrPendingJobs(id)) {
            throw new ConflictException(
                    "COMPANY_HAS_ACTIVE_JOBS",
                    "Cannot delete a company that still has OPEN or PENDING job postings."
            );
        }

        CompanyResponse before = CompanyResponse.from(company);
        company.setDeleted(true);
        companyRepository.save(company);
        auditLogService.record(actor.getId(), "COMPANY", id, "SOFT_DELETE", before, null, ipAddress);
    }

    private Company findActiveOrThrow(Long id) {
        return companyRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new ResourceNotFoundException("Company", id));
    }

    private void enforceOwnershipOrPrivileged(Company company, UserPrincipal actor) {
        boolean isPrivileged = actor.getRole() == Role.STAFF || actor.getRole() == Role.ADMIN;
        if (!isPrivileged && !actor.getId().equals(company.getEmployerId())) {
            throw new ForbiddenException("You do not have permission to modify this company.");
        }
    }

    private CompanyVerificationStatus parseRequiredStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            throw new BadRequestException("INVALID_VERIFICATION_STATUS", "Verification status is required.");
        }
        try {
            return CompanyVerificationStatus.valueOf(rawStatus.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException(
                    "INVALID_VERIFICATION_STATUS",
                    "Verification status must be PENDING, VERIFIED, or REJECTED."
            );
        }
    }

    private CompanyVerificationStatus parseOptionalStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return null;
        }
        return parseRequiredStatus(rawStatus);
    }

    private String normalizeCompanySize(String rawSize) {
        if (rawSize == null || rawSize.isBlank()) {
            return "SME_51_200";
        }
        return rawSize.trim().toUpperCase(Locale.ROOT);
    }

    private String requireCleanText(String raw, String fieldLabel) {
        String sanitized = HtmlSanitizer.sanitizePlainText(raw);
        if (sanitized.isBlank()) {
            throw new BadRequestException("INVALID_INPUT", fieldLabel + " must not be blank.");
        }
        return sanitized;
    }

    private String sanitizeOptional(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String sanitized = HtmlSanitizer.sanitizePlainText(raw);
        return sanitized.isBlank() ? null : sanitized;
    }
}
