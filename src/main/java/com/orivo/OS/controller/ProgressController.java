package com.orivo.OS.controller;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ProjectProgressResponse;
import com.orivo.OS.service.ProjectProgressService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Read access to a project's progress data for its owner and admins (US-62, SD-epic-6 §5.3 #2).
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/projects/{id}/progress")
@RequiredArgsConstructor
@Slf4j
public class ProgressController {

    private final ProjectProgressService progressService;

    /**
     * Returns the progress data, or {@code data: null} when nothing was uploaded. Readable at every status
     * (incl. CANCELLED).
     *
     * @param id the project ID
     * @return 200 with the progress data or null
     */
    @GetMapping
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ProjectProgressResponse>> getProgress(@PathVariable UUID id) {
        log.info("getProgress - start: project={}", id);
        ProjectProgressResponse progress = progressService.get(id);
        log.info("getProgress - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(progress,
                progress != null ? "Progress retrieved successfully" : "No progress data uploaded yet"));
    }
}
