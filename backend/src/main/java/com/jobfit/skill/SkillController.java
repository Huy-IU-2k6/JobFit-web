package com.jobfit.skill;

import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import com.jobfit.skill.dto.SkillRequest;
import com.jobfit.skill.dto.SkillResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for browsing and administering the normalized skills taxonomy.
 */
@RestController
@RequestMapping("/api/v1/skills")
@RequiredArgsConstructor
@Tag(name = "Skills", description = "Normalized technical and soft skill taxonomy")
public class SkillController {

    private final SkillService skillService;

    @Operation(summary = "List skills", description = "Publicly lists skills filtered optionally by category and keyword.")
    @GetMapping
    public ResponseEntity<ApiResponse<List<SkillResponse>>> getSkills(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Skills retrieved successfully.", skillService.getAllSkills(category, q)));
    }

    @Operation(summary = "Get skill by ID")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SkillResponse>> getSkillById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Skill retrieved successfully.", skillService.getById(id)));
    }

    @Operation(summary = "Create skill (Admin)")
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<SkillResponse>> createSkill(
            @Valid @RequestBody SkillRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        SkillResponse created = skillService.createSkill(req, principal.getId(), ClientIpResolver.resolve(request));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Skill created successfully.", created));
    }

    @Operation(summary = "Update skill (Admin)")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<SkillResponse>> updateSkill(
            @PathVariable Long id,
            @Valid @RequestBody SkillRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        SkillResponse updated = skillService.updateSkill(id, req, principal.getId(), ClientIpResolver.resolve(request));
        return ResponseEntity.ok(ApiResponse.ok("Skill updated successfully.", updated));
    }

    @Operation(summary = "Delete skill (Admin)")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteSkill(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        skillService.deleteSkill(id, principal.getId(), ClientIpResolver.resolve(request));
        return ResponseEntity.ok(ApiResponse.ok("Skill deleted successfully."));
    }
}
