package com.jobfit.interview;

import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import com.jobfit.common.PageResponse;
import com.jobfit.interview.dto.ConflictCheckResponse;
import com.jobfit.interview.dto.InterviewResponse;
import com.jobfit.interview.dto.InterviewStatusRequest;
import com.jobfit.interview.dto.RescheduleInterviewRequest;
import com.jobfit.interview.dto.ScheduleInterviewRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interview Scheduler endpoints: conflict-checked booking (409 INTERVIEW_CONFLICT), rescheduling,
 * completion/cancellation, listings, and RFC 5545 {@code .ics} download.
 */
@RestController
@RequestMapping("/api/v1/interviews")
@RequiredArgsConstructor
@Tag(name = "Interviews", description = "Conflict detection (409), .ics export, 24h reminders")
public class InterviewController {

    private static final MediaType TEXT_CALENDAR = new MediaType("text", "calendar", StandardCharsets.UTF_8);

    private final InterviewService interviewService;

    @PostMapping
    @PreAuthorize("hasRole('EMPLOYER')")
    @Operation(summary = "Schedule an interview for a SHORTLISTED application (409 on overlap)")
    public ResponseEntity<ApiResponse<InterviewResponse>> schedule(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ScheduleInterviewRequest body,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Interview scheduled successfully.",
                interviewService.schedule(principal, body, ClientIpResolver.resolve(request))));
    }

    @GetMapping("/availability")
    @PreAuthorize("hasRole('EMPLOYER')")
    @Operation(summary = "Check interviewer and candidate availability for a slot")
    public ResponseEntity<ApiResponse<ConflictCheckResponse>> availability(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam Long applicationId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end,
            @RequestParam(required = false) Long excludeInterviewId
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Availability checked.",
                interviewService.checkAvailability(principal, applicationId, start, end, excludeInterviewId)));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAnyRole('JOB_SEEKER','EMPLOYER')")
    @Operation(summary = "List my interviews (candidate: attending; employer: conducting)")
    public ResponseEntity<ApiResponse<PageResponse<InterviewResponse>>> listMine(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) InterviewStatus status,
            @RequestParam(defaultValue = "false") boolean upcoming,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) List<String> sort
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Interviews retrieved successfully.",
                interviewService.listMine(principal, status, upcoming, page, size, sort)));
    }

    @GetMapping("/application/{applicationId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List all interview rounds of an application")
    public ResponseEntity<ApiResponse<List<InterviewResponse>>> listForApplication(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long applicationId
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Interviews retrieved successfully.",
                interviewService.listForApplication(principal, applicationId)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get interview details (candidate or job employer)")
    public ResponseEntity<ApiResponse<InterviewResponse>> get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Interview retrieved successfully.", interviewService.get(principal, id)));
    }

    @PatchMapping("/{id}/reschedule")
    @PreAuthorize("hasRole('EMPLOYER')")
    @Operation(summary = "Move a scheduled interview to a new conflict-free slot")
    public ResponseEntity<ApiResponse<InterviewResponse>> reschedule(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody RescheduleInterviewRequest body,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Interview rescheduled successfully.",
                interviewService.reschedule(principal, id, body, ClientIpResolver.resolve(request))));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('EMPLOYER')")
    @Operation(summary = "Complete (with score/feedback), cancel, or mark an interview as no-show")
    public ResponseEntity<ApiResponse<InterviewResponse>> updateStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody InterviewStatusRequest body,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Interview status updated.",
                interviewService.updateStatus(principal, id, body, ClientIpResolver.resolve(request))));
    }

    @GetMapping("/{id}/ics")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Download the interview as an RFC 5545 .ics calendar file")
    public ResponseEntity<String> downloadIcs(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        String ics = interviewService.exportIcs(principal, id);
        return ResponseEntity.ok()
                .contentType(TEXT_CALENDAR)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("jobfit-interview-" + id + ".ics").build().toString())
                .body(ics);
    }
}
