package com.orivo.OS.controller;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ProjectProgressResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ProjectProgressService;
import com.orivo.OS.service.ProjectProgressService.ProgressFile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * Admin management of project progress data (US-62, SD-epic-6 §5.3): upload (replace), export, sample.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Slf4j
public class AdminProgressController {

    private final ProjectProgressService progressService;

    /**
     * Validates the uploaded JSON file and replaces the project's progress data (nothing written when invalid).
     *
     * @param id             the project ID
     * @param file           the progress JSON file (part {@code file}, <= 2 MB)
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return 200 with the stored progress data
     */
    @PutMapping(value = "/projects/{id}/progress", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ProjectProgressResponse>> uploadProgress(
            @PathVariable UUID id,
            @RequestParam(value = "file", required = false) MultipartFile file,
            Authentication authentication) {
        log.info("uploadProgress - start: project={}", id);
        ProjectProgressResponse progress = progressService.upload(id, file, callerId(authentication));
        log.info("uploadProgress - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(progress, "Progress data uploaded successfully"));
    }

    /**
     * Downloads the stored (normalized) progress document as {@code {projectCode}-progress.json}.
     *
     * @param id the project ID
     * @return the JSON attachment
     */
    @GetMapping("/projects/{id}/progress/export")
    public ResponseEntity<byte[]> exportProgress(@PathVariable UUID id) {
        log.info("exportProgress - start: project={}", id);
        ProgressFile file = progressService.export(id);
        log.info("exportProgress - end: project={}", id);
        return attachment(file);
    }

    /**
     * Downloads the sample progress file {@code progress-sample.json} (valid schema v1).
     *
     * @return the JSON attachment
     */
    @GetMapping("/progress/sample")
    public ResponseEntity<byte[]> downloadSample() {
        log.info("downloadSample - start");
        ProgressFile file = progressService.sample();
        log.info("downloadSample - end");
        return attachment(file);
    }

    private static ResponseEntity<byte[]> attachment(ProgressFile file) {
        ContentDisposition disposition = ContentDisposition.attachment().filename(file.fileName()).build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(file.content());
    }

    static UUID callerId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return caller.getId();
    }
}
