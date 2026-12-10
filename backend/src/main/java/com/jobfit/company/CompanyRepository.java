package com.jobfit.company;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link Company} entities (soft-deleted rows are always excluded).
 */
@Repository
public interface CompanyRepository extends JpaRepository<Company, Long> {

    Optional<Company> findByIdAndDeletedFalse(Long id);

    Optional<Company> findByTaxCodeIgnoreCase(String taxCode);

    List<Company> findAllByEmployerIdAndDeletedFalseOrderByCreatedAtDesc(Long employerId);

    boolean existsByTaxCodeIgnoreCase(String taxCode);

    boolean existsByTaxCodeIgnoreCaseAndIdNot(String taxCode, Long id);

    /**
     * Multi-criteria search across active companies filtered optionally by keyword and verification status.
     */
    @Query("SELECT c FROM Company c WHERE c.deleted = false "
            + "AND (:status IS NULL OR c.verificationStatus = :status) "
            + "AND (:keyword IS NULL "
            + "OR LOWER(c.name) LIKE LOWER(CONCAT('%', :keyword, '%')) "
            + "OR LOWER(c.taxCode) LIKE LOWER(CONCAT('%', :keyword, '%')) "
            + "OR LOWER(c.industry) LIKE LOWER(CONCAT('%', :keyword, '%')) "
            + "OR LOWER(c.location) LIKE LOWER(CONCAT('%', :keyword, '%')))")
    Page<Company> searchCompanies(
            @Param("keyword") String keyword,
            @Param("status") CompanyVerificationStatus status,
            Pageable pageable
    );

    /**
     * Returns whether a company currently owns any non-deleted OPEN or PENDING job postings.
     */
    @Query("SELECT COUNT(j) > 0 FROM Job j "
            + "WHERE j.company.id = :companyId "
            + "AND j.deleted = false "
            + "AND j.status IN (com.jobfit.job.JobStatus.OPEN, com.jobfit.job.JobStatus.PENDING)")
    boolean hasActiveOrPendingJobs(@Param("companyId") Long companyId);
}
