package com.jobfit.skill;

import com.jobfit.skill.dto.SkillRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/skills")
@RequiredArgsConstructor
public class SkillController {

    private final SkillService skillService;

    @GetMapping
    public ResponseEntity> getSkills(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q
    ) {
        List<Skill> skills = skillService.getAllSkills(category, q);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", skills
        ));
    }

    @GetMapping("/{id}")
    public ResponseEntity> getSkillById(@PathVariable Long id) {
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", skillService.getById(id)
        ));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity> createSkill(@Valid @RequestBody SkillRequest req) {
        Skill created = skillService.createSkill(req);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "success", true,
                "data", created
        ));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity> updateSkill(
            @PathVariable Long id,
            @Valid @RequestBody SkillRequest req
    ) {
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", skillService.updateSkill(id, req)
        ));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity> deleteSkill(@PathVariable Long id) {
        skillService.deleteSkill(id);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Skill deleted successfully"
        ));
    }
}
