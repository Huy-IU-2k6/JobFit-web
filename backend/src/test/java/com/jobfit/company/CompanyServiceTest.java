package com.jobfit.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.company.dto.CompanyRequest;
import com.jobfit.company.dto.CompanyResponse;
import com.jobfit.notification.EmailService;
import com.jobfit.notification.NotificationService;
import com.jobfit.notification.NotificationType;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CompanyServiceTest {

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailService emailService;

    private CompanyService companyService;

    @BeforeEach
    void setUp() {
        companyService = new CompanyService(
                companyRepository, auditLogService, notificationService, userRepository, emailService);
    }

    @Test
    void createCompanyRejectsDuplicateTaxCode() {
        CompanyRequest req = new CompanyRequest(
                "TechViet", "0312345678", "Software", "SME_51_200", "Ho Chi Minh City", null, null
        );
        when(companyRepository.existsByTaxCodeIgnoreCase("0312345678")).thenReturn(true);

        assertThatThrownBy(() -> companyService.createCompany(req, 10L, "127.0.0.1"))
                .isInstanceOf(ConflictException.class);
        verify(companyRepository, never()).save(any());
    }

    @Test
    void updateCompanyEnforcesAntiIdorForNonOwnerEmployer() {
        Company existing = Company.builder()
                .id(5L)
                .employerId(10L)
                .name("Owner Co")
                .taxCode("TAX-1")
                .industry("IT")
                .location("HCMC")
                .verificationStatus(CompanyVerificationStatus.PENDING)
                .deleted(false)
                .build();
        when(companyRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(existing));

        UserPrincipal intruder = principal(99L, Role.EMPLOYER);
        CompanyRequest req = new CompanyRequest(
                "Hijacked", "TAX-1", "IT", "SME_51_200", "HCMC", null, null
        );

        assertThatThrownBy(() -> companyService.updateCompany(5L, req, intruder, "127.0.0.1"))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void softDeleteCompanyBlockedWhenActiveOrPendingJobsExist() {
        Company existing = Company.builder()
                .id(5L)
                .employerId(10L)
                .name("Owner Co")
                .taxCode("TAX-1")
                .industry("IT")
                .location("HCMC")
                .deleted(false)
                .build();
        when(companyRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(existing));
        when(companyRepository.hasActiveOrPendingJobs(5L)).thenReturn(true);

        UserPrincipal owner = principal(10L, Role.EMPLOYER);

        assertThatThrownBy(() -> companyService.softDeleteCompany(5L, owner, "127.0.0.1"))
                .isInstanceOf(ConflictException.class);
        assertThat(existing.isDeleted()).isFalse();
    }

    @Test
    void moderateVerificationUpdatesStatusAndNotifiesEmployer() {
        Company existing = Company.builder()
                .id(5L)
                .employerId(10L)
                .name("TechViet")
                .taxCode("TAX-1")
                .industry("IT")
                .location("HCMC")
                .verificationStatus(CompanyVerificationStatus.PENDING)
                .deleted(false)
                .build();
        when(companyRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(existing));
        when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

        CompanyResponse updated = companyService.moderateVerification(5L, "VERIFIED", 2L, "127.0.0.1");

        assertThat(updated.verificationStatus()).isEqualTo(CompanyVerificationStatus.VERIFIED);
        verify(notificationService).notify(
                eq(10L),
                eq(NotificationType.SYSTEM),
                eq("Company Verified"),
                any(),
                eq("COMPANY"),
                eq(5L)
        );
        verify(auditLogService).record(eq(2L), eq("COMPANY"), eq(5L), eq("VERIFY_VERIFIED"), any(), any(), eq("127.0.0.1"));
    }

    private UserPrincipal principal(Long id, Role role) {
        User user = User.builder()
                .id(id)
                .email("user" + id + "@jobfit.vn")
                .passwordHash("hash")
                .fullName("User " + id)
                .role(role)
                .active(true)
                .emailVerified(true)
                .build();
        return UserPrincipal.from(user);
    }
}
