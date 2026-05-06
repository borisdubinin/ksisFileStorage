package com.storage.controller;

import com.storage.model.DirectoryListing;
import com.storage.model.FileInfo;
import com.storage.service.FileStorageService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Single wildcard controller that handles every URL path.
 * <p>
 * The URL path itself is the logical storage address:
 * <pre>
 *   PUT    /path/to/file.txt            – upload / overwrite
 *   PUT    /path/to/file.txt            + header X-Copy-From: /src/file.txt – copy
 *   GET    /path/to/file.txt            – download file
 *   GET    /path/to/directory/          – list directory
 *   HEAD   /path/to/file.txt            – get metadata headers
 *   DELETE /path/to/file.txt            – delete file or directory
 * </pre>
 */
@RestController
@RequiredArgsConstructor
public class StorageController {

    private static final String HEADER_COPY_FROM = "X-Copy-From";
    private static final DateTimeFormatter HTTP_DATE =
            DateTimeFormatter.RFC_1123_DATE_TIME.withZone(ZoneOffset.UTC);

    private final FileStorageService storageService;

    /**
     * Upload a file OR copy from another location.
     * <p>
     * If header {@code X-Copy-From} is present the body is ignored and a server-side
     * copy is performed instead
     */
    @PutMapping("/**")
    public ResponseEntity<Void> save(
            @RequestHeader(value = HEADER_COPY_FROM, required = false) String copyFrom,
            HttpServletRequest request) throws IOException {

        String path = extractPath(request);

        if (StringUtils.hasText(copyFrom)) {
            boolean created = storageService.copy(copyFrom.trim(), path);
            return ResponseEntity
                    .status(created ? HttpStatus.CREATED : HttpStatus.NO_CONTENT)
                    .build();
        }

        try (InputStream body = request.getInputStream()) {
            boolean created = storageService.save(path, body);
            return ResponseEntity
                    .status(created ? HttpStatus.CREATED : HttpStatus.NO_CONTENT)
                    .build();
        }
    }

    /**
     * If the path resolves to a directory → return a JSON listing.
     * If the path resolves to a file      → stream the file.
     */
    @GetMapping("/**")
    public ResponseEntity<?> get(HttpServletRequest request) {
        String path = extractPath(request);

        if (storageService.isDirectory(path)) {
            DirectoryListing listing = storageService.listDirectory(path);
            return ResponseEntity.ok(listing);
        }

        Resource resource = storageService.loadAsResource(path);
        String mimeType = probeMime(resource);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + resource.getFilename() + "\"")
                .contentType(MediaType.parseMediaType(mimeType))
                .body(resource);
    }

    /**
     * Returns only headers describing the file (no body).
     * <pre>
     *   Content-Length   – size in bytes
     *   Last-Modified    – RFC-1123 timestamp
     *   Content-Type     – MIME type
     *   X-File-Path      – logical path in the storage
     * </pre>
     */
    @RequestMapping(value = "/**", method = RequestMethod.HEAD)
    public ResponseEntity<Void> head(HttpServletRequest request) {
        String path = extractPath(request);
        FileInfo info = storageService.getFileInfo(path);

        HttpHeaders headers = new HttpHeaders();

        if (info.getType() == FileInfo.FileType.FILE) {
            headers.setContentLength(info.getSizeBytes());
            if (info.getMimeType() != null) {
                headers.setContentType(MediaType.parseMediaType(info.getMimeType()));
            }
        }

        if (info.getLastModified() != null) {
            headers.set(HttpHeaders.LAST_MODIFIED, HTTP_DATE.format(info.getLastModified()));
        }

        headers.set("X-File-Path", info.getPath());
        headers.set("X-File-Type", info.getType().name());

        return ResponseEntity.ok().headers(headers).build();
    }

    @DeleteMapping("/**")
    public ResponseEntity<Void> delete(HttpServletRequest request) {
        String path = extractPath(request);
        storageService.delete(path);
        return ResponseEntity.noContent().build();
    }

    private String extractPath(HttpServletRequest request) {
        return request.getRequestURI().isEmpty() ? "/" : request.getRequestURI();
    }

    private String probeMime(Resource resource) {
        try {
            resource.getFile();
            String mime = Files.probeContentType(resource.getFile().toPath());
            if (mime != null) return mime;
        } catch (IOException ignored) {
        }
        return MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }
}
