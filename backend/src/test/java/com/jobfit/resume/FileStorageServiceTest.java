package com.jobfit.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobfit.common.exception.ApiException;
import com.jobfit.common.exception.ResourceNotFoundException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

/**
 * Unit tests for the four upload checks (size, extension, MIME, %PDF- magic bytes) and safe storage.
 */
class FileStorageServiceTest {

    private static final byte[] PDF = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF".getBytes(StandardCharsets.US_ASCII);

    @TempDir
    Path uploadDir;

    private FileStorageService service;

    @BeforeEach
    void setUp() {
        service = new FileStorageService(uploadDir.toString());
    }

    @Test
    @DisplayName("Valid PDF is stored under a random UUID name inside the upload directory")
    void storesValidPdf() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "My CV (2026).pdf", "application/pdf", PDF);

        FileStorageService.StoredFile stored = service.storePdf(file);

        assertThat(stored.originalName()).isEqualTo("My CV (2026).pdf");
        assertThat(stored.fileUrl()).matches("/uploads/resumes/[0-9a-f\\-]{36}\\.pdf");
        Path onDisk = service.loadPdf(stored.fileUrl());
        assertThat(onDisk.getParent()).isEqualTo(uploadDir.toAbsolutePath().normalize());
        assertThat(Files.readAllBytes(onDisk)).isEqualTo(PDF);
    }

    @Test
    @DisplayName("An executable renamed to .pdf is blocked by the %PDF- magic-byte check")
    void rejectsDisguisedExecutable() {
        byte[] exe = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0};
        MockMultipartFile file = new MockMultipartFile("file", "cv.pdf", "application/pdf", exe);

        assertThatThrownBy(() -> service.storePdf(file))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_FILE_SIGNATURE");
    }

    @Test
    @DisplayName("Wrong extension, wrong MIME type, empty file, and >5MB are rejected")
    void rejectsInvalidUploads() {
        assertThatThrownBy(() -> service.storePdf(new MockMultipartFile("file", "cv.exe", "application/pdf", PDF)))
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_FILE_TYPE");
        assertThatThrownBy(() -> service.storePdf(new MockMultipartFile("file", "cv.pdf", "text/html", PDF)))
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_FILE_TYPE");
        assertThatThrownBy(() -> service.storePdf(new MockMultipartFile("file", "cv.pdf", "application/pdf", new byte[0])))
                .hasFieldOrPropertyWithValue("errorCode", "FILE_REQUIRED");

        byte[] big = new byte[(int) FileStorageService.MAX_FILE_SIZE_BYTES + 1];
        System.arraycopy(PDF, 0, big, 0, PDF.length);
        assertThatThrownBy(() -> service.storePdf(new MockMultipartFile("file", "cv.pdf", "application/pdf", big)))
                .hasFieldOrPropertyWithValue("errorCode", "FILE_TOO_LARGE");
    }

    @Test
    @DisplayName("Path traversal in file names never escapes the upload directory")
    void preventsPathTraversal() {
        assertThat(FileStorageService.sanitizeOriginalName("../../etc/passwd.pdf")).isEqualTo("passwd.pdf");
        assertThat(FileStorageService.sanitizeOriginalName("..\\..\\evil<script>.pdf")).isEqualTo("evil_script_.pdf");
        assertThat(FileStorageService.sanitizeOriginalName("../../evil<script>.pdf")).isEqualTo("evil_script_.pdf");
        assertThatThrownBy(() -> service.loadPdf("/uploads/resumes/../../secret.pdf"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Windows-illegal characters in client file names never cause an exception (no HTTP 500)")
    void windowsIllegalCharactersAreSanitized() throws Exception {
        assertThat(FileStorageService.sanitizeOriginalName("C:\\Users\\bao\\my:cv?*|\"v2\".pdf"))
                .isEqualTo("my_cv____v2_.pdf");
        assertThat(FileStorageService.sanitizeOriginalName("..")).isEqualTo("resume.pdf");

        MockMultipartFile file = new MockMultipartFile("file", "../../evil<script>:?.pdf", "application/pdf", PDF);
        assertThat(service.storePdf(file).originalName()).isEqualTo("evil_script___.pdf");
    }

    @Test
    @DisplayName("Missing files (e.g. seeded rows without a physical PDF) return 404")
    void missingFileIsNotFound() {
        assertThatThrownBy(() -> service.loadPdf("/uploads/resumes/cv_seeker_4_v1.pdf"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.loadPdf(null)).isInstanceOf(ResourceNotFoundException.class);
    }
}
