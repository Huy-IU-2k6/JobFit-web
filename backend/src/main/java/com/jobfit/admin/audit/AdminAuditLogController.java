package com.jobfit.admin.audit;

import com.jobfit.common.ApiResponse;
import com.jobfit.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Administrative REST controller exposing filterable, sortable, and paginated audit logs
 * under {@code /api/v1/admin/audit-logs}.
 */
@RestController
@RequestMapping("/api/v1/admin/audit-logs")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Admin Audit Logs", description = "Immutable system audit trail inspection (ADMIN only)")
public class AdminAuditLogController {

    private final AuditLogService auditLogService;

    /**
     * Queries audit logs with optional filters ({@code entityName}, {@code action}, {@code actorId},
     * {@code fromDate}, {@code toDate}), multi-column sort, and configurable page size ({@code 10, 20, 50, 100}).
     */
    @GetMapping
    @Operation(summary = "Search and filter immutable audit logs (ADMIN only)")
    public ResponseEntity<ApiResponse<PageResponse<AuditLogResponse>>> getAuditLogs(
            @RequestParam(required = false) String entityName,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) List<String> sort
    ) {
        PageResponse<AuditLogResponse> result = auditLogService.searchAuditLogs(
                entityName, action, actorId, fromDate, toDate, page, size, sort
        );
        return ResponseEntity.ok(ApiResponse.ok("Audit logs retrieved successfully.", result));
    }
}
