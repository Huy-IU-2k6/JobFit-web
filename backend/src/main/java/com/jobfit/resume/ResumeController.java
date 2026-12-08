package com.jobfit.resume;

import com.jobfit.auth.UserPrincipal;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import com.jobfit.resume.dto.ResumeResponse;
import com.jobfit.resume.dto.ResumeUpdateRequest;
import com.jobfit.resume.dto.ResumeUploadResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Resume Manager endpoints: PDF upload with auto skill parsing, CRUD, default selection, and inline preview.
 */
@RestController
@RequestMapping("/api/v1/resumes")
@RequiredArgsConstructor
@Tag(name = "Resumes", description = "PDF CV upload (%PDF- check, 5MB), PDFBox auto skill parser, preview")
public class ResumeController {

    private final ResumeService resumeService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "Upload a PDF resume and auto-detect skills (JOB_SEEKER)")
    public ResponseEntity<ApiResponse<ResumeUploadResponse>> upload(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String summary,
            @RequestParam(required = false) Integer yearsOfExperience,
            @RequestParam(required = false) BigDecimal expectedSalary,
            HttpServletRequest request
    ) {
        ResumeUploadResponse result = resumeService.upload(principal, file, title, summary,
                yearsOfExperience, expectedSalary, ClientIpResolver.resolve(request));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Resume uploaded and parsed successfully.", result));
    }

    @GetMapping
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "List my resumes, default first (JOB_SEEKER)")
    public ResponseEntity<ApiResponse<List<ResumeResponse>>> listMine(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok("Resumes retrieved successfully.", resumeService.listMine(principal)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get a resume (owner, receiving employer, staff, or admin)")
    public ResponseEntity<ApiResponse<ResumeResponse>> get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Resume retrieved successfully.", resumeService.get(principal, id)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "Update resume details and skills (owner only)")
    public ResponseEntity<ApiResponse<ResumeResponse>> update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody ResumeUpdateRequest body,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Resume updated successfully.",
                resumeService.update(principal, id, body, ClientIpResolver.resolve(request))));
    }

    @PatchMapping("/{id}/default")
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "Set a resume as my default (owner only)")
    public ResponseEntity<ApiResponse<ResumeResponse>> setDefault(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Default resume updated.",
                resumeService.setDefault(principal, id, ClientIpResolver.resolve(request))));
    }

    @PostMapping("/{id}/reparse")
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "Re-run the skill parser on the stored PDF text (owner only)")
    public ResponseEntity<ApiResponse<ResumeUploadResponse>> reparse(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Resume re-parsed successfully.",
                resumeService.reparse(principal, id, ClientIpResolver.resolve(request))));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('JOB_SEEKER')")
    @Operation(summary = "Soft-delete a resume not used by an active application (owner only)")
    public ResponseEntity<ApiResponse<Void>> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            HttpServletRequest request
    ) {
        resumeService.delete(principal, id, ClientIpResolver.resolve(request));
        return ResponseEntity.ok(ApiResponse.ok("Resume deleted successfully."));
    }

    /**
     * Streams the PDF inline for in-browser preview. The frontend fetches it with the JWT header and
     * renders it from a blob URL.
     */
    @GetMapping(value = "/{id}/file", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Preview the resume PDF inline (owner, receiving employer, staff, or admin)")
    public ResponseEntity<byte[]> file(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        ResumeService.ResumeFile file = resumeService.loadFile(principal, id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(file.fileName()).build().toString())
                .cacheControl(CacheControl.noStore())
                .body(file.content());
    }
}
