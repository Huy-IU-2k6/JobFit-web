package com.jobfit.skill;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.common.HtmlSanitizer;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ResourceNotFoundException;
import com.jobfit.skill.dto.SkillRequest;
import com.jobfit.skill.dto.SkillResponse;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for the normalized skills taxonomy directory, including duplicate-name
 * protection, OPEN-job deletion guard, input sanitization, and audit trail recording.
 */
@Service
@RequiredArgsConstructor
public class SkillService {

    private final SkillRepository skillRepository;
    private final AuditLogService auditLogService;

    /**
     * Returns all skills sorted alphabetically with optional category and keyword filters.
     */
    @Transactional(readOnly = true)
    public List<SkillResponse> getAllSkills(String category, String keyword) {
        SkillCategory parsedCategory = parseOptionalCategory(category);
        String normalizedKeyword = (keyword == null || keyword.isBlank())
                ? null
                : keyword.trim().toLowerCase(Locale.ROOT);

        return skillRepository.findAllByOrderByNameAsc().stream()
                .filter(skill -> parsedCategory == null || skill.getCategory() == parsedCategory)
                .filter(skill -> normalizedKeyword == null
                        || (skill.getName() != null
                        && skill.getName().toLowerCase(Locale.ROOT).contains(normalizedKeyword)))
                .map(SkillResponse::from)
                .toList();
    }

    /**
     * Retrieves a single skill by ID.
     */
    @Transactional(readOnly = true)
    public SkillResponse getById(Long id) {
        return SkillResponse.from(findSkillOrThrow(id));
    }

    /**
     * Creates a new skill in the taxonomy (Admin only).
     */
    @Transactional
    public SkillResponse createSkill(SkillRequest req, Long actorId, String ipAddress) {
        String cleanName = HtmlSanitizer.sanitizePlainText(req.name());
        if (cleanName.isBlank()) {
            throw new BadRequestException("INVALID_SKILL_NAME", "Skill name must not be blank.");
        }
        if (skillRepository.existsByNameIgnoreCase(cleanName)) {
            throw new ConflictException("SKILL_ALREADY_EXISTS", "A skill with this name already exists.");
        }

        Skill skill = Skill.builder()
                .name(cleanName)
                .category(parseRequiredCategory(req.category()))
                .description(sanitizeOptional(req.description()))
                .build();

        Skill saved = skillRepository.save(skill);
        SkillResponse response = SkillResponse.from(saved);
        auditLogService.record(actorId, "SKILL", saved.getId(), "CREATE", null, response, ipAddress);
        return response;
    }

    /**
     * Updates an existing skill in the taxonomy (Admin only).
     */
    @Transactional
    public SkillResponse updateSkill(Long id, SkillRequest req, Long actorId, String ipAddress) {
        Skill skill = findSkillOrThrow(id);
        SkillResponse before = SkillResponse.from(skill);

        String cleanName = HtmlSanitizer.sanitizePlainText(req.name());
        if (cleanName.isBlank()) {
            throw new BadRequestException("INVALID_SKILL_NAME", "Skill name must not be blank.");
        }
        if (skillRepository.existsByNameIgnoreCaseAndIdNot(cleanName, id)) {
            throw new ConflictException("SKILL_ALREADY_EXISTS", "Another skill with this name already exists.");
        }

        skill.setName(cleanName);
        skill.setCategory(parseRequiredCategory(req.category()));
        skill.setDescription(sanitizeOptional(req.description()));

        Skill saved = skillRepository.save(skill);
        SkillResponse after = SkillResponse.from(saved);
        auditLogService.record(actorId, "SKILL", saved.getId(), "UPDATE", before, after, ipAddress);
        return after;
    }

    /**
     * Deletes a skill unless it is currently referenced by an active OPEN job posting.
     */
    @Transactional
    public void deleteSkill(Long id, Long actorId, String ipAddress) {
        Skill skill = findSkillOrThrow(id);
        if (skillRepository.isSkillUsedByOpenJob(id)) {
            throw new ConflictException(
                    "SKILL_IN_USE",
                    "Cannot delete a skill that is currently required by one or more OPEN jobs."
            );
        }

        SkillResponse before = SkillResponse.from(skill);
        skillRepository.delete(skill);
        auditLogService.record(actorId, "SKILL", id, "DELETE", before, null, ipAddress);
    }

    private Skill findSkillOrThrow(Long id) {
        return skillRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Skill", id));
    }

    private SkillCategory parseRequiredCategory(String rawCategory) {
        if (rawCategory == null || rawCategory.isBlank()) {
            throw new BadRequestException("INVALID_SKILL_CATEGORY", "Skill category is required.");
        }
        try {
            return SkillCategory.valueOf(rawCategory.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("INVALID_SKILL_CATEGORY", "Unsupported skill category: " + rawCategory);
        }
    }

    private SkillCategory parseOptionalCategory(String rawCategory) {
        if (rawCategory == null || rawCategory.isBlank()) {
            return null;
        }
        return parseRequiredCategory(rawCategory);
    }

    private String sanitizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String sanitized = HtmlSanitizer.sanitizePlainText(value);
        return sanitized.isBlank() ? null : sanitized;
    }
}
