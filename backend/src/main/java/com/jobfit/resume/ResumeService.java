package com.jobfit.resume;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.application.ApplicationRepository;
import com.jobfit.application.ApplicationStatus;
import com.jobfit.auth.Role;
import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ForbiddenException;
import com.jobfit.common.exception.ResourceNotFoundException;
import com.jobfit.resume.dto.ResumeResponse;
import com.jobfit.resume.dto.ResumeSkillRequest;
import com.jobfit.resume.dto.ResumeUpdateRequest;
import com.jobfit.resume.dto.ResumeUploadResponse;
import com.jobfit.skill.Skill;
import com.jobfit.skill.SkillRepository;
import java.math.BigDecimal;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Resume management: secure PDF upload, PDFBox auto skill parsing, skill editing, default resume selection,
 * soft delete with active-application guard, and access-controlled PDF preview.
 */
@Service
@RequiredArgsConstructor
public class ResumeService {

    static final int MAX_RESUMES_PER_SEEKER = 10;
    static final int DEFAULT_PARSED_PROFICIENCY = 3;
    private static final String ENTITY = "RESUME";

    private final ResumeRepository resumeRepository;
    private final SkillRepository skillRepository;
    private final ApplicationRepository applicationRepository;
    private final FileStorageService fileStorageService;
    private final PdfParserService pdfParserService;
    private final AuditLogService auditLogService;

    /**
     * Uploads a PDF, creates a resume, extracts its text with PDFBox, and attaches detected skills.
     * The seeker's first resume automatically becomes the default.
     */
    @Transactional
    public ResumeUploadResponse upload(
            UserPrincipal principal,
            MultipartFile file,
            String title,
            String summary,
            Integer yearsOfExperience,
            BigDecimal expectedSalary,
            String clientIp
    ) {
        long existing = resumeRepository.countBySeekerIdAndDeletedFalse(principal.getId());
        if (existing >= MAX_RESUMES_PER_SEEKER) {
            throw new ConflictException("RESUME_LIMIT_REACHED",
                    "You can keep at most " + MAX_RESUMES_PER_SEEKER + " resumes. Delete an old one first.");
        }
        validateMetadata(yearsOfExperience, expectedSalary);

        byte[] content = fileStorageService.validatePdf(file);
        String parsedText = pdfParserService.extractText(content);
        FileStorageService.StoredFile stored = fileStorageService.store(content, file.getOriginalFilename());

        String cleanTitle = cleanTitle(title, stored.originalName());
        Resume resume = resumeRepository.saveAndFlush(Resume.builder()
                .seekerId(principal.getId())
                .title(cleanTitle)
                .summary(HtmlSanitizer.sanitizePlainText(summary))
                .yearsOfExperience(yearsOfExperience == null ? 0 : yearsOfExperience)
                .expectedSalary(expectedSalary)
                .fileName(stored.originalName())
                .fileUrl(stored.fileUrl())
                .parsedText(parsedText)
                .defaultResume(existing == 0)
                .build());

        List<Skill> detected = pdfParserService.detectSkills(parsedText, skillRepository.findAllByOrderByNameAsc());
        List<String> added = attachSkills(resume, detected);
        Resume saved = resumeRepository.save(resume);

        auditLogService.record(principal.getId(), ENTITY, saved.getId(), "UPLOAD", null,
                auditSnapshot(saved, detected.size()), clientIp);
        return new ResumeUploadResponse(ResumeResponse.from(saved), names(detected), added);
    }

    /**
     * Re-runs the skill parser on the stored text and adds any newly detected skills (existing ones are kept).
     */
    @Transactional
    public ResumeUploadResponse reparse(UserPrincipal principal, Long resumeId, String clientIp) {
        Resume resume = getOwnedResume(principal, resumeId);
        if (resume.getParsedText() == null || resume.getParsedText().isBlank()) {
            throw new BadRequestException("NO_PARSED_TEXT", "This resume has no extracted PDF text to parse.");
        }
        List<Skill> detected = pdfParserService.detectSkills(resume.getParsedText(),
                skillRepository.findAllByOrderByNameAsc());
        List<String> added = attachSkills(resume, detected);
        auditLogService.record(principal.getId(), ENTITY, resume.getId(), "REPARSE", null,
                Map.of("detectedSkills", names(detected), "addedSkills", added), clientIp);
        return new ResumeUploadResponse(ResumeResponse.from(resume), names(detected), added);
    }

    /**
     * Lists the seeker's active resumes (default first).
     */
    @Transactional(readOnly = true)
    public List<ResumeResponse> listMine(UserPrincipal principal) {
        return resumeRepository.findActiveBySeekerId(principal.getId()).stream()
                .map(ResumeResponse::from)
                .toList();
    }

    /**
     * Returns a resume visible to the caller (owner, employer who received it, or staff/admin).
     */
    @Transactional(readOnly = true)
    public ResumeResponse get(UserPrincipal principal, Long resumeId) {
        Resume resume = findActive(resumeId);
        assertCanView(principal, resume);
        return ResumeResponse.from(resume);
    }

    /**
     * Updates resume metadata and replaces its skill list.
     */
    @Transactional
    public ResumeResponse update(UserPrincipal principal, Long resumeId, ResumeUpdateRequest request, String clientIp) {
        Resume resume = getOwnedResume(principal, resumeId);
        Map<String, Object> before = auditSnapshot(resume, resume.getSkills().size());

        resume.setTitle(cleanTitle(request.title(), resume.getFileName()));
        resume.setSummary(HtmlSanitizer.sanitizePlainText(request.summary()));
        resume.setYearsOfExperience(request.yearsOfExperience());
        resume.setExpectedSalary(request.expectedSalary());
        if (request.skills() != null) {
            replaceSkills(resume, request.skills());
        }
        Resume saved = resumeRepository.save(resume);
        auditLogService.record(principal.getId(), ENTITY, saved.getId(), "UPDATE", before,
                auditSnapshot(saved, saved.getSkills().size()), clientIp);
        return ResumeResponse.from(saved);
    }

    /**
     * Makes a resume the seeker's default (exactly one default per seeker).
     */
    @Transactional
    public ResumeResponse setDefault(UserPrincipal principal, Long resumeId, String clientIp) {
        Resume resume = getOwnedResume(principal, resumeId);
        if (!resume.isDefaultResume()) {
            resumeRepository.clearDefault(principal.getId());
            resume.setDefaultResume(true);
            resumeRepository.save(resume);
            auditLogService.record(principal.getId(), ENTITY, resume.getId(), "SET_DEFAULT", null,
                    Map.of("isDefault", true), clientIp);
        }
        return ResumeResponse.from(resume);
    }

    /**
     * Soft-deletes a resume. Resumes attached to in-progress applications cannot be deleted (HTTP 409).
     * If the default resume is deleted, the most recently updated remaining resume becomes the default.
     */
    @Transactional
    public void delete(UserPrincipal principal, Long resumeId, String clientIp) {
        Resume resume = getOwnedResume(principal, resumeId);
        if (applicationRepository.existsByResumeIdAndStatusIn(resumeId, ApplicationStatus.ACTIVE)) {
            throw new ConflictException("RESUME_IN_USE",
                    "This resume is attached to an application in progress and cannot be deleted.");
        }
        boolean wasDefault = resume.isDefaultResume();
        resume.setDeleted(true);
        resume.setDefaultResume(false);
        resumeRepository.saveAndFlush(resume);
        if (wasDefault) {
            resumeRepository.findFirstBySeekerIdAndDeletedFalseOrderByUpdatedAtDesc(principal.getId())
                    .ifPresent(next -> next.setDefaultResume(true));
        }
        auditLogService.record(principal.getId(), ENTITY, resumeId, "SOFT_DELETE",
                Map.of("isDeleted", false), Map.of("isDeleted", true), clientIp);
    }

    /**
     * Loads the stored PDF for inline preview after authorization.
     */
    @Transactional(readOnly = true)
    public ResumeFile loadFile(UserPrincipal principal, Long resumeId) {
        Resume resume = findActive(resumeId);
        assertCanView(principal, resume);
        Path path = fileStorageService.loadPdf(resume.getFileUrl());
        try {
            return new ResumeFile(resume.getFileName() == null ? "resume.pdf" : resume.getFileName(),
                    Files.readAllBytes(path));
        } catch (IOException ex) {
            throw new ResourceNotFoundException("The PDF file for this resume could not be read.");
        }
    }

    /**
     * Returns an active resume owned by the caller, or throws 404/403.
     */
    @Transactional(readOnly = true)
    public Resume getOwnedResume(UserPrincipal principal, Long resumeId) {
        Resume resume = findActive(resumeId);
        if (!resume.getSeekerId().equals(principal.getId())) {
            throw new ForbiddenException("You can only manage your own resumes.");
        }
        return resume;
    }

    private Resume findActive(Long resumeId) {
        return resumeRepository.findActiveById(resumeId)
                .orElseThrow(() -> new ResourceNotFoundException("Resume", resumeId));
    }

    private void assertCanView(UserPrincipal principal, Resume resume) {
        Role role = principal.getRole();
        boolean allowed = resume.getSeekerId().equals(principal.getId())
                || role == Role.ADMIN
                || role == Role.STAFF
                || (role == Role.EMPLOYER
                        && applicationRepository.existsByResumeIdAndEmployerId(resume.getId(), principal.getId()));
        if (!allowed) {
            throw new ForbiddenException("You do not have permission to view this resume.");
        }
    }

    private List<String> attachSkills(Resume resume, List<Skill> detected) {
        List<String> added = new ArrayList<>();
        for (Skill skill : detected) {
            if (resume.addSkill(skill, DEFAULT_PARSED_PROFICIENCY, BigDecimal.ZERO)) {
                added.add(skill.getName());
            }
        }
        return added;
    }

    private void replaceSkills(Resume resume, List<ResumeSkillRequest> requested) {
        Set<Long> seen = new HashSet<>();
        for (ResumeSkillRequest item : requested) {
            if (!seen.add(item.skillId())) {
                throw new BadRequestException("DUPLICATE_SKILL", "Each skill can be listed only once.");
            }
        }
        Map<Long, Skill> skills = skillRepository.findByIdIn(seen).stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity()));
        if (skills.size() != seen.size()) {
            throw new BadRequestException("UNKNOWN_SKILL", "One or more selected skills do not exist.");
        }
        Map<Long, ResumeSkillRequest> wanted = new LinkedHashMap<>();
        requested.forEach(item -> wanted.put(item.skillId(), item));

        resume.getSkills().removeIf(rs -> !wanted.containsKey(rs.getSkill().getId()));
        for (ResumeSkill existing : resume.getSkills()) {
            ResumeSkillRequest item = wanted.remove(existing.getSkill().getId());
            existing.setProficiencyLevel(item.proficiencyLevel());
            existing.setYearsUsed(item.yearsUsed() == null ? BigDecimal.ZERO : item.yearsUsed());
        }
        wanted.values().forEach(item ->
                resume.addSkill(skills.get(item.skillId()), item.proficiencyLevel(), item.yearsUsed()));
    }

    private static void validateMetadata(Integer yearsOfExperience, BigDecimal expectedSalary) {
        if (yearsOfExperience != null && (yearsOfExperience < 0 || yearsOfExperience > 60)) {
            throw new BadRequestException("INVALID_EXPERIENCE", "Years of experience must be between 0 and 60.");
        }
        if (expectedSalary != null && expectedSalary.signum() < 0) {
            throw new BadRequestException("INVALID_SALARY", "Expected salary cannot be negative.");
        }
    }

    private static String cleanTitle(String title, String fallbackFileName) {
        String cleaned = HtmlSanitizer.sanitizePlainText(title);
        if (cleaned == null || cleaned.isBlank()) {
            String base = fallbackFileName == null ? "My Resume" : fallbackFileName.replaceAll("(?i)\\.pdf$", "");
            cleaned = base.isBlank() ? "My Resume" : base;
        }
        return cleaned.length() > 200 ? cleaned.substring(0, 200) : cleaned;
    }

    private static List<String> names(List<Skill> skills) {
        return skills.stream().map(Skill::getName).toList();
    }

    private static Map<String, Object> auditSnapshot(Resume resume, int skillCount) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("title", resume.getTitle());
        snapshot.put("yearsOfExperience", resume.getYearsOfExperience());
        snapshot.put("expectedSalary", resume.getExpectedSalary());
        snapshot.put("fileName", resume.getFileName());
        snapshot.put("isDefault", resume.isDefaultResume());
        snapshot.put("skillCount", skillCount);
        return snapshot;
    }

    /**
     * PDF bytes and display name returned for inline preview.
     */
    public record ResumeFile(String fileName, byte[] content) {
    }
}
