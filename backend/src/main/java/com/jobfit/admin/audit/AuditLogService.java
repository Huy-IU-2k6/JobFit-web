package com.jobfit.admin.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobfit.auth.User;
import com.jobfit.auth.UserRepository;
import com.jobfit.common.PageResponse;
import com.jobfit.common.PaginationUtils;
import com.jobfit.common.exception.BadRequestException;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shared Audit Trail service usable across all domain modules (auth, admin, company, skill, job,
 * resume, application, interview) to persist and query immutable before/after JSON change logs.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "createdAt", "entityName", "entityId", "action", "actorId"
    );

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    /**
     * Records an immutable audit trail entry in MySQL {@code audit_logs}.
     * Designed as a shared cross-module entry point for all JobFit services.
     *
     * @param actorId    ID of the acting user (nullable for unauthenticated/system events)
     * @param entityName logical entity type (e.g. {@code USER}, {@code JOB}, {@code APPLICATION})
     * @param entityId   ID of the affected entity (nullable when not applicable)
     * @param action     verb describing the operation (e.g. {@code CREATE}, {@code UPDATE}, {@code ROLE_CHANGE})
     * @param oldData    optional before-state object serialized as JSON (must never include passwords/tokens)
     * @param newData    optional after-state object serialized as JSON (must never include passwords/tokens)
     * @param ipAddress  originating client IP address (nullable)
     */
    @Transactional
    public void record(
            Long actorId,
            String entityName,
            Long entityId,
            String action,
            Object oldData,
            Object newData,
            String ipAddress
    ) {
        if (entityName == null || entityName.isBlank() || action == null || action.isBlank()) {
            log.warn("Skipped audit log record due to missing entityName or action");
            return;
        }
        AuditLog entry = AuditLog.builder()
                .actorId(actorId)
                .entityName(truncate(entityName.trim().toUpperCase(), 60))
                .entityId(entityId)
                .action(truncate(action.trim().toUpperCase(), 40))
                .oldData(toJson(oldData))
                .newData(toJson(newData))
                .ipAddress(ipAddress == null ? null : truncate(ipAddress.trim(), 45))
                .build();
        auditLogRepository.save(entry);
    }

    /**
     * Searches audit logs using parameterized dynamic JPA Specifications with multi-column sorting
     * and configurable pagination ({@code 10, 20, 50, 100}).
     */
    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> searchAuditLogs(
            String entityName,
            String action,
            Long actorId,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size,
            List<String> sortParams
    ) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BadRequestException("INVALID_DATE_RANGE", "fromDate must not be after toDate.");
        }

        Pageable pageable = PaginationUtils.buildPageable(
                page,
                size,
                sortParams,
                ALLOWED_SORT_FIELDS,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        );

        Specification<AuditLog> spec = buildSpecification(entityName, action, actorId, fromDate, toDate);
        Page<AuditLog> auditPage = auditLogRepository.findAll(spec, pageable);

        // Batch-load actor user summaries in one IN query to avoid N+1 lookups.
        Set<Long> actorIds = auditPage.getContent().stream()
                .map(AuditLog::getActorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, User> actorsById = actorIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(actorIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));

        Page<AuditLogResponse> mapped = auditPage.map(entry -> toResponse(entry, actorsById.get(entry.getActorId())));
        return PageResponse.from(mapped);
    }

    private Specification<AuditLog> buildSpecification(
            String entityName,
            String action,
            Long actorId,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (entityName != null && !entityName.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("entityName")), entityName.trim().toUpperCase()));
            }
            if (action != null && !action.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("action")), action.trim().toUpperCase()));
            }
            if (actorId != null) {
                predicates.add(cb.equal(root.get("actorId"), actorId));
            }
            if (fromDate != null) {
                LocalDateTime start = fromDate.atStartOfDay();
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), start));
            }
            if (toDate != null) {
                LocalDateTime end = toDate.atTime(LocalTime.MAX);
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), end));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private AuditLogResponse toResponse(AuditLog entry, User actor) {
        return AuditLogResponse.builder()
                .id(entry.getId())
                .actorId(entry.getActorId())
                .actorEmail(actor != null ? actor.getEmail() : null)
                .actorFullName(actor != null ? actor.getFullName() : null)
                .entityName(entry.getEntityName())
                .entityId(entry.getEntityId())
                .action(entry.getAction())
                .oldData(parseJson(entry.getOldData()))
                .newData(parseJson(entry.getNewData()))
                .ipAddress(entry.getIpAddress())
                .createdAt(entry.getCreatedAt())
                .build();
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String str) {
            try {
                objectMapper.readTree(str);
                return str;
            } catch (JsonProcessingException ignored) {
                // Fall through and serialize raw string as valid JSON literal.
            }
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize audit payload to JSON: {}", ex.getMessage());
            return null;
        }
    }

    private JsonNode parseJson(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(rawJson);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to parse stored audit JSON payload: {}", ex.getMessage());
            return null;
        }
    }

    private String truncate(String value, int maxLen) {
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
