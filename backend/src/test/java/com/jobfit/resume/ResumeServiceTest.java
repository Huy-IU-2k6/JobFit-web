package com.jobfit.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.application.ApplicationRepository;
import com.jobfit.application.ApplicationStatus;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.skill.SkillRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;

/**
 * Unit tests for resume ownership, limits, deletion guard, and access to the PDF.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ResumeServiceTest {

    @Mock private ResumeRepository resumeRepository;
    @Mock private SkillRepository skillRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private FileStorageService fileStorageService;
    @Mock private PdfParserService pdfParserService;
    @Mock private AuditLogService auditLogService;

    private ResumeService service;
    private UserPrincipal seeker;
    private Resume resume;

    private static UserPrincipal principal(long id, Role role) {
        return UserPrincipal.from(User.builder().id(id).email(id + "@jobfit.vn").fullName("U" + id)
                .passwordHash("x").role(role).build());
    }

    @BeforeEach
    void setUp() {
        service = new ResumeService(resumeRepository, skillRepository, applicationRepository, fileStorageService,
                pdfParserService, auditLogService);
        seeker = principal(4L, Role.JOB_SEEKER);
        resume = Resume.builder().id(1L).seekerId(4L).title("CV").defaultResume(true).build();
        when(resumeRepository.findActiveById(1L)).thenReturn(Optional.of(resume));
    }

    @Test
    @DisplayName("A seeker can keep at most 10 resumes (409 RESUME_LIMIT_REACHED)")
    void resumeLimit() {
        when(resumeRepository.countBySeekerIdAndDeletedFalse(4L)).thenReturn(10L);
        MockMultipartFile file = new MockMultipartFile("file", "cv.pdf", "application/pdf", "%PDF-1.7".getBytes());

        assertThatThrownBy(() -> service.upload(seeker, file, "CV", null, 1, null, "ip"))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", "RESUME_LIMIT_REACHED");
        verify(fileStorageService, never()).validatePdf(any());
    }

    @Test
    @DisplayName("Resumes used by in-progress applications cannot be deleted (409)")
    void cannotDeleteResumeInUse() {
        when(applicationRepository.existsByResumeIdAndStatusIn(1L, ApplicationStatus.ACTIVE)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(seeker, 1L, "ip"))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("errorCode", "RESUME_IN_USE");
        assertThat(resume.isDeleted()).isFalse();
    }

    @Test
    @DisplayName("Soft delete hides the resume and clears its default flag")
    void softDelete() {
        service.delete(seeker, 1L, "ip");

        assertThat(resume.isDeleted()).isTrue();
        assertThat(resume.isDefaultResume()).isFalse();
    }

    @Test
    @DisplayName("Other seekers cannot manage or view the resume (403)")
    void otherSeekerForbidden() {
        UserPrincipal other = principal(50L, Role.JOB_SEEKER);

        assertThatThrownBy(() -> service.getOwnedResume(other, 1L)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.get(other, 1L)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("Employers may view a resume only if it was submitted to one of their jobs")
    void employerViewRequiresApplication() {
        UserPrincipal employer = principal(3L, Role.EMPLOYER);
        when(applicationRepository.existsByResumeIdAndEmployerId(1L, 3L)).thenReturn(false);
        assertThatThrownBy(() -> service.get(employer, 1L)).isInstanceOf(ForbiddenException.class);

        when(applicationRepository.existsByResumeIdAndEmployerId(1L, 3L)).thenReturn(true);
        assertThat(service.get(employer, 1L).id()).isEqualTo(1L);
    }
}
