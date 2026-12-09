package com.jobfit.skill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobfit.admin.audit.AuditLogService;
import com.jobfit.common.exception.ConflictException;
import com.jobfit.common.exception.ResourceNotFoundException;
import com.jobfit.skill.dto.SkillRequest;
import com.jobfit.skill.dto.SkillResponse;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SkillServiceTest {

    @Mock
    private SkillRepository skillRepository;

    @Mock
    private AuditLogService auditLogService;

    private SkillService skillService;

    @BeforeEach
    void setUp() {
        skillService = new SkillService(skillRepository, auditLogService);
    }

    @Test
    void getAllSkillsFiltersByCategoryAndKeyword() {
        Skill java = Skill.builder().id(1L).name("Java").category(SkillCategory.BACKEND).build();
        Skill react = Skill.builder().id(2L).name("React").category(SkillCategory.FRONTEND).build();
        when(skillRepository.findAllByOrderByNameAsc()).thenReturn(List.of(java, react));

        List<SkillResponse> result = skillService.getAllSkills("backend", "jav");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).name()).isEqualTo("Java");
        assertThat(result.get(0).category()).isEqualTo(SkillCategory.BACKEND);
    }

    @Test
    void createSkillSanitizesInputAndRecordsAuditLog() {
        SkillRequest request = new SkillRequest("<b>Spring Boot</b>", "BACKEND", "<script>alert(1)</script>Java framework");
        when(skillRepository.existsByNameIgnoreCase("Spring Boot")).thenReturn(false);
        when(skillRepository.save(any(Skill.class))).thenAnswer(inv -> {
            Skill s = inv.getArgument(0);
            s.setId(10L);
            return s;
        });

        SkillResponse created = skillService.createSkill(request, 1L, "127.0.0.1");

        assertThat(created.id()).isEqualTo(10L);
        assertThat(created.name()).isEqualTo("Spring Boot");
        assertThat(created.description()).isEqualTo("Java framework");
        verify(auditLogService).record(eq(1L), eq("SKILL"), eq(10L), eq("CREATE"), eq(null), any(), eq("127.0.0.1"));
    }

    @Test
    void createSkillRejectsDuplicateNameWithConflict() {
        when(skillRepository.existsByNameIgnoreCase("Java")).thenReturn(true);

        assertThatThrownBy(() -> skillService.createSkill(new SkillRequest("Java", "BACKEND", null), 1L, "127.0.0.1"))
                .isInstanceOf(ConflictException.class);
        verify(skillRepository, never()).save(any());
    }

    @Test
    void deleteSkillBlocksWhenReferencedByOpenJob() {
        Skill skill = Skill.builder().id(5L).name("Docker").category(SkillCategory.DEVOPS).build();
        when(skillRepository.findById(5L)).thenReturn(Optional.of(skill));
        when(skillRepository.isSkillUsedByOpenJob(5L)).thenReturn(true);

        assertThatThrownBy(() -> skillService.deleteSkill(5L, 1L, "127.0.0.1"))
                .isInstanceOf(ConflictException.class);
        verify(skillRepository, never()).delete(any());
    }

    @Test
    void getByIdThrowsNotFoundWhenMissing() {
        when(skillRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> skillService.getById(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
