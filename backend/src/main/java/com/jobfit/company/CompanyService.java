package com.jobfit.company;

import com.jobfit.company.dto.CompanyRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CompanyService {

    private static final Set<String> VALID_STATUSES = Set.of("PENDING", "VERIFIED", "REJECTED");

    private final CompanyRepository companyRepository;

    @Transactional(readOnly = true)
    public Page<Company> listCompanies(String keyword, String verificationStatus, Pageable pageable) {
        String cleanKeyword = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        String cleanStatus = (verificationStatus == null || verificationStatus.isBlank())
                ? null
                : verificationStatus.trim().toUpperCase();

        return companyRepository.searchCompanies(cleanKeyword, cleanStatus, pageable);
    }

    @Transactional(readOnly = true)
    public List<Company> listMyCompanies(Long employerId) {
        return companyRepository.findAll().stream()
                .filter(c -> Boolean.FALSE.equals(c.getIsDeleted()))
                .filter(c -> employerId != null && employerId.equals(c.getEmployerId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Company getById(Long id) {
        return companyRepository.findByIdAndIsDeletedFalse(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Company not found"));
    }

    @Transactional
    public Company createCompany(CompanyRequest req, Long currentUserId) {
        String cleanName = req.name().trim();
        String cleanTaxCode = normalizeNullable(req.taxCode());

        if (cleanTaxCode != null && companyRepository.existsByTaxCodeIgnoreCase(cleanTaxCode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tax code already exists");
        }

        Company company = new Company();
        company.setEmployerId(currentUserId);
        company.setName(cleanName);
        company.setTaxCode(cleanTaxCode);
        company.setIndustry(normalizeNullable(req.industry()));
        company.setCompanySize(normalizeNullable(req.companySize()));
        company.setLocation(normalizeNullable(req.location()));
        company.setWebsite(normalizeNullable(req.website()));
        company.setVerificationStatus("PENDING");
        company.setIsDeleted(false);

        return companyRepository.save(company);
    }

    @Transactional
    public Company updateCompany(Long id, CompanyRequest req, Long currentUserId, boolean isPrivileged) {
        Company company = getById(id);
        checkOwnership(company, currentUserId, isPrivileged);

        String cleanName = req.name().trim();
        String cleanTaxCode = normalizeNullable(req.taxCode());

        if (cleanTaxCode != null && companyRepository.existsByTaxCodeIgnoreCaseAndIdNot(cleanTaxCode, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tax code already used by another company");
        }

        company.setName(cleanName);
        company.setTaxCode(cleanTaxCode);
        company.setIndustry(normalizeNullable(req.industry()));
        company.setCompanySize(normalizeNullable(req.companySize()));
        company.setLocation(normalizeNullable(req.location()));
        company.setWebsite(normalizeNullable(req.website()));

        return companyRepository.save(company);
    }

    @Transactional
    public Company moderateVerification(Long id, String status) {
        Company company = getById(id);
        String normalizedStatus = status == null ? "" : status.trim().toUpperCase();

        if (!VALID_STATUSES.contains(normalizedStatus)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid verificationStatus. Allowed: PENDING, VERIFIED, REJECTED"
            );
        }

        company.setVerificationStatus(normalizedStatus);
        return companyRepository.save(company);
    }

    @Transactional
    public void softDeleteCompany(Long id, Long currentUserId, boolean isPrivileged) {
        Company company = getById(id);
        checkOwnership(company, currentUserId, isPrivileged);

        if (companyRepository.hasActiveOrPendingJobs(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot delete company that still has OPEN or PENDING jobs"
            );
        }

        company.setIsDeleted(true);
        companyRepository.save(company);
    }

    private void checkOwnership(Company company, Long currentUserId, boolean isPrivileged) {
        if (isPrivileged) {
            return;
        }
        if (currentUserId == null || !currentUserId.equals(company.getEmployerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have permission for this company");
        }
    }

    private String normalizeNullable(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
