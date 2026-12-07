package com.jobfit.admin.audit;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Getter;

/**
 * API response DTO representing a single immutable audit log entry with parsed JSON snapshots
 * and resolved actor identity.
 */
@Getter
@Builder
public class AuditLogResponse {

    private final Long id;
    private final Long actorId;
    private final String actorEmail;
    private final String actorFullName;
    private final String entityName;
    private final Long entityId;
    private final String action;
    private final JsonNode oldData;
    private final JsonNode newData;
    private final String ipAddress;
    private final LocalDateTime createdAt;
}
