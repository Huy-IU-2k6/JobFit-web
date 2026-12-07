package com.jobfit.admin.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.PageResponse;
import com.jobfit.common.exception.BadRequestException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * Unit tests covering {@link AuditLogService} serialization, N+1-free actor enrichment,
 * multi-column sort parsing, and pagination guardrails.
 */
@ExtendWith(MockitoExtension.class)
class AuditLogServiceTest {

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private UserRepository userRepository;

    private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        auditLogService = new AuditLogService(auditLogRepository, userRepository, new ObjectMapper());
    }

    @Test
    @DisplayName("record normalizes entity/action, serializes before/after maps to JSON, and persists entry")
    void recordSerializesPayloadsAndNormalizesMetadata() {
        auditLogService.record(
                1L,
                " user ",
                42L,
                " role_change ",
                Map.of("role", "STAFF"),
                Map.of("role", "EMPLOYER"),
                " 203.0.113.10 "
        );

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());

        AuditLog saved = captor.getValue();
        assertThat(saved.getActorId()).isEqualTo(1L);
        assertThat(saved.getEntityName()).isEqualTo("USER");
        assertThat(saved.getEntityId()).isEqualTo(42L);
        assertThat(saved.getAction()).isEqualTo("ROLE_CHANGE");
        assertThat(saved.getOldData()).contains("\"role\":\"STAFF\"");
        assertThat(saved.getNewData()).contains("\"role\":\"EMPLOYER\"");
        assertThat(saved.getIpAddress()).isEqualTo("203.0.113.10");
    }

    @Test
    @DisplayName("record preserves valid JSON string payloads without double-escaping and skips blank metadata")
    void recordPreservesValidJsonStringsAndSkipsBlankInputs() {
        auditLogService.record(1L, "JOB", 9L, "APPROVE", null, "{\"status\":\"OPEN\"}", null);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        assertThat(captor.getValue().getNewData()).isEqualTo("{\"status\":\"OPEN\"}");

        auditLogService.record(1L, " ", 9L, "APPROVE", null, null, null);
        verify(auditLogRepository).save(any(AuditLog.class)); // still invoked only once
    }

    @Test
    @DisplayName("searchAuditLogs batch-loads actor identities, parses JSON snapshots, and computes pagination stats")
    @SuppressWarnings("unchecked")
    void searchAuditLogsBatchLoadsActorsAndMapsJson() {
        AuditLog log1 = AuditLog.builder()
                .id(101L)
                .actorId(1L)
                .entityName("USER")
                .entityId(5L)
                .action("ROLE_CHANGE")
                .oldData("{\"role\":\"JOB_SEEKER\"}")
                .newData("{\"role\":\"STAFF\"}")
                .ipAddress("127.0.0.1")
                .createdAt(LocalDateTime.of(2026, 12, 7, 10, 0))
                .build();
        AuditLog log2 = AuditLog.builder()
                .id(100L)
                .actorId(null)
                .entityName("JOB")
                .entityId(12L)
                .action("EXPIRE")
                .oldData("{\"status\":\"OPEN\"}")
                .newData("{\"status\":\"EXPIRED\"}")
                .createdAt(LocalDateTime.of(2026, 12, 7, 0, 0))
                .build();

        User admin = User.builder()
                .id(1L)
                .email("admin@jobfit.vn")
                .fullName("Pham Gia Huy")
                .role(Role.ADMIN)
                .build();

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        when(auditLogRepository.findAll(any(Specification.class), pageableCaptor.capture()))
                .thenReturn(new PageImpl<>(List.of(log1, log2)));
        when(userRepository.findAllById(Set.of(1L))).thenReturn(List.of(admin));

        PageResponse<AuditLogResponse> response = auditLogService.searchAuditLogs(
                "USER",
                null,
                1L,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 7),
                0,
                20,
                List.of("entityName,asc", "createdAt,desc")
        );

        Pageable usedPageable = pageableCaptor.getValue();
        assertThat(usedPageable.getPageSize()).isEqualTo(20);
        assertThat(usedPageable.getSort().getOrderFor("entityName")).isEqualTo(Sort.Order.asc("entityName"));
        assertThat(usedPageable.getSort().getOrderFor("createdAt")).isEqualTo(Sort.Order.desc("createdAt"));

        assertThat(response.getItems()).hasSize(2);
        assertThat(response.getFrom()).isEqualTo(1L);
        assertThat(response.getTo()).isEqualTo(2L);
        assertThat(response.getTotalElements()).isEqualTo(2L);

        AuditLogResponse first = response.getItems().get(0);
        assertThat(first.getActorEmail()).isEqualTo("admin@jobfit.vn");
        assertThat(first.getActorFullName()).isEqualTo("Pham Gia Huy");
        assertThat(first.getOldData().get("role").asText()).isEqualTo("JOB_SEEKER");
        assertThat(first.getNewData().get("role").asText()).isEqualTo("STAFF");

        AuditLogResponse second = response.getItems().get(1);
        assertThat(second.getActorId()).isNull();
        assertThat(second.getActorEmail()).isNull();
    }

    @Test
    @DisplayName("searchAuditLogs rejects inverted date ranges, unsupported page sizes, and non-whitelisted sort fields")
    void searchAuditLogsValidatesQueryParameters() {
        assertThatThrownBy(() -> auditLogService.searchAuditLogs(
                null, null, null,
                LocalDate.of(2026, 12, 10),
                LocalDate.of(2026, 12, 1),
                0, 20, null
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("fromDate");

        assertThatThrownBy(() -> auditLogService.searchAuditLogs(
                null, null, null, null, null, 0, 15, null
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("10, 20, 50, 100");

        assertThatThrownBy(() -> auditLogService.searchAuditLogs(
                null, null, null, null, null, 0, 10, List.of("passwordHash,asc")
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unsupported sort field");

        verify(auditLogRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }
}
