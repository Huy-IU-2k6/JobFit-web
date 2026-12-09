package com.jobfit.skill;

import com.jobfit.skill.dto.SkillRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SkillService {

    private final SkillRepository skillRepository;

    @Transactional(readOnly = true)
    public List<Skill> getAllSkills(String category, String keyword) {
        return skillRepository.findAllByOrderByNameAsc().stream()
                .filter(s -> category == null || category.isBlank()
                        || (s.getCategory() != null && s.getCategory().equalsIgnoreCase(category.trim())))
                .filter(s -> keyword == null || keyword.isBlank()
                        || (s.getName() != null && s.getName().toLowerCase().contains(keyword.trim().toLowerCase())))
                .toList();
    }

    @Transactional(readOnly = true)
    public Skill getById(Long id) {
        return skillRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Skill not found"));
    }

    @Transactional
    public Skill createSkill(SkillRequest req) {
        String cleanName = req.name().trim();
        if (skillRepository.existsByNameIgnoreCase(cleanName)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Skill already exists");
        }

        Skill skill = new Skill();
        skill.setName(cleanName);
        skill.setCategory(req.category().trim().toUpperCase());
        skill.setDescription(req.description() != null ? req.description().trim() : null);

        return skillRepository.save(skill);
    }

    @Transactional
    public Skill updateSkill(Long id, SkillRequest req) {
        Skill skill = getById(id);
        String cleanName = req.name().trim();

        if (skillRepository.existsByNameIgnoreCaseAndIdNot(cleanName, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another skill with this name already exists");
        }

        skill.setName(cleanName);
        skill.setCategory(req.category().trim().toUpperCase());
        skill.setDescription(req.description() != null ? req.description().trim() : null);

        return skillRepository.save(skill);
    }

    @Transactional
    public void deleteSkill(Long id) {
        Skill skill = getById(id);

        if (skillRepository.isSkillUsedByOpenJob(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot delete skill currently used by OPEN jobs"
            );
        }

        skillRepository.delete(skill);
    }
}
