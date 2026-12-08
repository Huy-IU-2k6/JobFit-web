package com.jobfit.application;

import com.jobfit.admin.audit.AuditLogService;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records rejected (illegal) status-transition attempts in {@code audit_logs}.
 *
 * <p>Runs in its own {@code REQUIRES_NEW} transaction so the audit row survives the rollback of the
 * business transaction that is aborted with HTTP 409.
 */
@Component
@RequiredArgsConstructor
public class ApplicationAuditRecorder {

    private final AuditLogService auditLogService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRejectedTransition(
            Long actorId,
            Long applicationId,
            ApplicationStatus from,
            ApplicationStatus requested,
            String reason,
            String clientIp
    ) {
        Map<String, Object> attempted = new LinkedHashMap<>();
        attempted.put("status", requested == null ? null : requested.name());
        attempted.put("reason", reason);
        auditLogService.record(actorId, ApplicationService.ENTITY, applicationId, "INVALID_TRANSITION",
                Map.of("status", from.name()), attempted, clientIp);
    }
}
