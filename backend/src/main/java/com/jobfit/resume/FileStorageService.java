package com.jobfit.resume;

import com.jobfit.common.exception.ApiException;
import com.jobfit.common.exception.BadRequestException;
import com.jobfit.common.exception.ResourceNotFoundException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Secure PDF storage for resumes.
 *
 * <p>An upload is accepted only when all four checks pass: size &lt;= 5MB, {@code .pdf} extension,
 * {@code application/pdf} MIME type, and the {@code %PDF-} magic bytes at offset 0 (which blocks executables
 * or scripts renamed to {@code .pdf}). Files are stored under a random UUID name, so user-supplied file names
 * never reach the file system, and every resolved path is verified to stay inside the upload directory.
 */
@Slf4j
@Service
public class FileStorageService {

    public static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
    static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("application/pdf");
    private static final String PUBLIC_PREFIX = "/uploads/resumes/";
    private static final int MAX_ORIGINAL_NAME_LENGTH = 255;

    private final Path rootDir;

    public FileStorageService(@Value("${app.upload.dir:./uploads/resumes}") String uploadDir) {
        this.rootDir = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    /**
     * Validates and stores a resume PDF.
     *
     * @param file uploaded multipart file
     * @return stored file descriptor (sanitized original name and public file URL)
     */
    public StoredFile storePdf(MultipartFile file) {
        return store(validatePdf(file), file.getOriginalFilename());
    }

    /**
     * Stores already-validated PDF bytes under a random UUID file name.
     *
     * @param content      validated PDF bytes
     * @param originalName client-supplied file name (only kept, sanitized, for display)
     * @return stored file descriptor
     */
    public StoredFile store(byte[] content, String originalName) {
        if (!hasPdfMagicBytes(content)) {
            throw new BadRequestException("INVALID_FILE_SIGNATURE",
                    "The file content is not a real PDF (missing %PDF- signature).");
        }
        String storedName = UUID.randomUUID() + ".pdf";
        try {
            Files.createDirectories(rootDir);
            Path target = resolveInsideRoot(storedName);
            try (InputStream in = new ByteArrayInputStream(content)) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            log.error("Failed to store resume file: {}", ex.getMessage());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "FILE_STORAGE_ERROR",
                    "The resume file could not be stored. Please try again.");
        }
        return new StoredFile(sanitizeOriginalName(originalName), PUBLIC_PREFIX + storedName, content);
    }

    /**
     * Validates size, extension, MIME type, and magic bytes; returns the file bytes when valid.
     */
    public byte[] validatePdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("FILE_REQUIRED", "Please choose a PDF file to upload.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "The PDF must be 5MB or smaller.");
        }
        String originalName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        if (!originalName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new BadRequestException("INVALID_FILE_TYPE", "Only .pdf files are accepted.");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new BadRequestException("INVALID_FILE_TYPE", "The file MIME type must be application/pdf.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException ex) {
            throw new BadRequestException("FILE_UNREADABLE", "The uploaded file could not be read.");
        }
        if (!hasPdfMagicBytes(content)) {
            throw new BadRequestException("INVALID_FILE_SIGNATURE",
                    "The file content is not a real PDF (missing %PDF- signature).");
        }
        return content;
    }

    /**
     * Resolves a stored file URL (e.g. {@code /uploads/resumes/abc.pdf}) to an existing path inside the upload root.
     *
     * @throws ResourceNotFoundException when the file is missing on disk
     */
    public Path loadPdf(String fileUrl) {
        if (fileUrl == null || fileUrl.isBlank()) {
            throw new ResourceNotFoundException("This resume has no uploaded PDF file.");
        }
        String normalizedUrl = fileUrl.replace('\\', '/');
        String fileName = normalizedUrl.substring(normalizedUrl.lastIndexOf('/') + 1);
        if (fileName.isBlank() || !fileName.matches("[A-Za-z0-9._\\-]+")) {
            throw new ResourceNotFoundException("The PDF file for this resume is no longer available.");
        }
        Path path = resolveInsideRoot(fileName);
        if (!Files.isRegularFile(path)) {
            throw new ResourceNotFoundException("The PDF file for this resume is no longer available.");
        }
        return path;
    }

    static boolean hasPdfMagicBytes(byte[] content) {
        return content != null
                && content.length >= PDF_MAGIC.length
                && Arrays.equals(Arrays.copyOf(content, PDF_MAGIC.length), PDF_MAGIC);
    }

    private Path resolveInsideRoot(String fileName) {
        Path resolved = rootDir.resolve(fileName).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new BadRequestException("INVALID_FILE_PATH", "Invalid file path.");
        }
        return resolved;
    }

    static String sanitizeOriginalName(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "resume.pdf";
        }
        // Plain string handling only: Paths.get() throws InvalidPathException on Windows for characters
        // such as < > : " | ? * in client-supplied names, which would surface as HTTP 500.
        String normalized = originalName.replace('\\', '/');
        String baseName = normalized.substring(normalized.lastIndexOf('/') + 1);
        String cleaned = baseName.replaceAll("[^A-Za-z0-9._ \\-()]", "_").trim();
        if (cleaned.isEmpty() || cleaned.equals(".") || cleaned.equals("..")) {
            cleaned = "resume.pdf";
        }
        return cleaned.length() > MAX_ORIGINAL_NAME_LENGTH
                ? cleaned.substring(cleaned.length() - MAX_ORIGINAL_NAME_LENGTH)
                : cleaned;
    }

    /**
     * Descriptor of a stored PDF.
     *
     * @param originalName sanitized client file name for display
     * @param fileUrl      public reference stored in {@code resumes.file_url}
     * @param content      validated file bytes (for immediate parsing)
     */
    public record StoredFile(String originalName, String fileUrl, byte[] content) {
    }
}
