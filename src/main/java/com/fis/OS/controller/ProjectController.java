package com.fis.OS.controller;

import com.fis.OS.dto.request.CreateProjectRequest;
import com.fis.OS.dto.request.UpdateProjectLinksRequest;
import com.fis.OS.dto.response.*;
import com.fis.OS.repository.ProjectActivityRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.service.ProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * REST controller for project management operations.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
@Slf4j
public class ProjectController {

    private final ProjectService projectService;
    private final ProjectRepository projectRepository;
    private final ProjectActivityRepository projectActivityRepository;
    private final UserRepository userRepository;

    /**
     * Returns all projects belonging to the currently authenticated customer.
     *
     * @return list of project summaries wrapped in ApiResponse
     */
    @GetMapping
    public ResponseEntity<ApiResponse<List<ProjectSummaryResponse>>> getMyProjects() {
        log.info("getMyProjects - start");
        List<ProjectSummaryResponse> projects = projectService.getMyProjects();
        log.info("getMyProjects - end");
        return ResponseEntity.ok(ApiResponse.success(projects, "Projects retrieved successfully"));
    }

    /**
     * Creates a new project for the currently authenticated customer.
     * Accepts {@code multipart/form-data}: a JSON {@code data} part and an optional {@code files} part
     * containing reference attachments (PNG, JPG, PDF — max 20 MB each).
     *
     * @param request project creation details (JSON part named {@code data})
     * @param files   optional reference files (part named {@code files})
     * @return the created project summary wrapped in ApiResponse with 201 status
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ProjectSummaryResponse>> createProject(
            @RequestPart("data") CreateProjectRequest request,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        log.info("createProject - start");
        ProjectSummaryResponse project = projectService.createProject(request, files);
        log.info("createProject - end");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(project, "Project created successfully"));
    }

    /**
     * Returns detailed information for a specific project.
     *
     * @param id the project ID
     * @return full project detail response wrapped in ApiResponse
     */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> getProjectById(@PathVariable Long id) {
        log.info("getProjectById - start");
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("getProjectById - end");
        return ResponseEntity.ok(ApiResponse.success(project, "Project retrieved successfully"));
    }

    /**
     * Returns the recent activity log for a specific project.
     *
     * @param id the project ID
     * @return list of activity responses wrapped in ApiResponse
     */
    @GetMapping("/{id}/activity")
    public ResponseEntity<ApiResponse<List<ProjectActivityResponse>>> getProjectActivity(
            @PathVariable Long id) {
        log.info("getProjectActivity - start");
        Project project = projectRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        boolean isAdmin = user.getRole() == com.fis.OS.entity.enums.Role.ADMIN;
        boolean isCustomer = project.getCustomer().getId().equals(user.getId());
        if (!isAdmin && !isCustomer) {
            throw new AppException(ErrorCode.FORBIDDEN_ACCESS);
        }
        List<ProjectActivityResponse> activities = projectActivityRepository
                .findByProjectOrderByCreatedAtDesc(project)
                .stream()
                .map(a -> ProjectActivityResponse.builder()
                        .id(a.getId())
                        .actorName(a.getActor().getFullName())
                        .action(a.getAction())
                        .createdAt(a.getCreatedAt())
                        .build())
                .toList();
        log.info("getProjectActivity - end");
        return ResponseEntity.ok(ApiResponse.success(activities, "Activity retrieved successfully"));
    }

    /**
     * Updates the design and/or documentation links for a project.
     * Accessible by the project's customer and any admin.
     *
     * @param id      the project ID
     * @param request the new link values
     * @return updated project detail wrapped in ApiResponse
     */
    @PatchMapping("/{id}/links")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> updateProjectLinks(
            @PathVariable Long id,
            @RequestBody UpdateProjectLinksRequest request) {
        log.info("updateProjectLinks - start");
        ProjectDetailResponse project = projectService.updateProjectLinks(id, request);
        log.info("updateProjectLinks - end");
        return ResponseEntity.ok(ApiResponse.success(project, "Project links updated successfully"));
    }

    /**
     * Returns all reference attachments for a specific project, with presigned download URLs.
     *
     * @param id the project ID
     * @return list of reference responses wrapped in ApiResponse
     */
    @GetMapping("/{id}/references")
    public ResponseEntity<ApiResponse<List<ProjectReferenceResponse>>> getProjectReferences(
            @PathVariable Long id) {
        log.info("getProjectReferences - start");
        List<ProjectReferenceResponse> references = projectService.getProjectReferences(id);
        log.info("getProjectReferences - end");
        return ResponseEntity.ok(ApiResponse.success(references, "References retrieved successfully"));
    }

    /**
     * Returns a single reference attachment for a project, with a presigned download URL.
     *
     * @param id          the project ID
     * @param referenceId the reference ID
     * @return the reference response wrapped in ApiResponse
     */
    @GetMapping("/{id}/references/{referenceId}")
    public ResponseEntity<ApiResponse<ProjectReferenceResponse>> getProjectReference(
            @PathVariable Long id,
            @PathVariable Long referenceId) {
        log.info("getProjectReference - start");
        ProjectReferenceResponse reference = projectService.getProjectReference(id, referenceId);
        log.info("getProjectReference - end");
        return ResponseEntity.ok(ApiResponse.success(reference, "Reference retrieved successfully"));
    }
}
