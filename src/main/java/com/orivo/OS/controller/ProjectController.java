package com.orivo.OS.controller;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.dto.request.CreateProjectRequest;
import com.orivo.OS.dto.request.PriceConfirmationRequest;
import com.orivo.OS.dto.response.*;
import com.orivo.OS.repository.ProjectActivityRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.entity.Project;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ProjectService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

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
            @RequestPart("data") @Valid CreateProjectRequest request,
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
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> getProjectById(@PathVariable UUID id) {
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
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<List<ProjectActivityResponse>>> getProjectActivity(
            @PathVariable UUID id) {
        log.info("getProjectActivity - start");
        Project project = projectRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        List<ProjectActivityResponse> activities = projectActivityRepository
                .findByProjectOrderByCreatedAtDesc(project)
                .stream()
                .map(a -> ProjectActivityResponse.builder()
                        .id(a.getId())
                        .actorName(a.getActor().getFullName())
                        .action(a.getAction())
                        .changes(a.getChanges())
                        .createdAt(AppTime.toInstant(a.getCreatedAt()))
                        .build())
                .toList();
        log.info("getProjectActivity - end");
        return ResponseEntity.ok(ApiResponse.success(activities, "Activity retrieved successfully"));
    }

    /**
     * Confirms the admin's price estimate for a project, or asks for a re-estimate
     * (project's customer only). CONFIRMED issues the 50% deposit invoice.
     *
     * @param id      the project ID
     * @param request the new status (CONFIRMED or RE_ESTIMATE)
     * @return updated project detail wrapped in ApiResponse
     */
    @PostMapping("/{id}/price-confirmation")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> submitPriceDecision(
            @PathVariable UUID id,
            @RequestBody @Valid PriceConfirmationRequest request) {
        log.info("submitPriceDecision - start");
        ProjectDetailResponse project = projectService.submitPriceDecision(id, request);
        log.info("submitPriceDecision - end");
        return ResponseEntity.ok(ApiResponse.success(project, "Price decision submitted successfully"));
    }

    /**
     * Updates the design and/or documentation links for a project.
     * Accessible by the project's customer and any admin.
     *
     * @param id      the project ID
     * @param request the new link values (null keys are ignored)
     * @return updated project detail wrapped in ApiResponse
     */
    @PatchMapping("/{id}/links")
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> updateProjectLinks(
            @PathVariable UUID id,
            @RequestBody @Valid ProjectLinks request) {
        log.info("updateProjectLinks - start");
        ProjectDetailResponse project = projectService.updateProjectLinks(id, request);
        log.info("updateProjectLinks - end");
        return ResponseEntity.ok(ApiResponse.success(project, "Project links updated successfully"));
    }

    /**
     * Returns all reference attachments for a specific project. Each item's url links back to
     * the single-reference endpoint rather than R2 directly.
     *
     * @param id the project ID
     * @return list of reference responses wrapped in ApiResponse
     */
    @GetMapping("/{id}/references")
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<List<ProjectReferenceResponse>>> getProjectReferences(
            @PathVariable UUID id) {
        log.info("getProjectReferences - start");
        List<ProjectReferenceResponse> references = projectService.getProjectReferences(id);
        log.info("getProjectReferences - end");
        return ResponseEntity.ok(ApiResponse.success(references, "References retrieved successfully"));
    }

    /**
     * Returns a single reference attachment for a project, with its content Base64-encoded inline
     * instead of an R2 URL.
     *
     * @param id          the project ID
     * @param referenceId the reference ID
     * @return the reference response wrapped in ApiResponse
     */
    @GetMapping("/{id}/references/{referenceId}")
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ProjectReferenceResponse>> getProjectReference(
            @PathVariable UUID id,
            @PathVariable UUID referenceId) {
        log.info("getProjectReference - start");
        ProjectReferenceResponse reference = projectService.getProjectReference(id, referenceId);
        log.info("getProjectReference - end");
        return ResponseEntity.ok(ApiResponse.success(reference, "Reference retrieved successfully"));
    }

    /**
     * Uploads one or more reference files (or a folder of files, selected as multiple parts) to
     * a project's references. Accessible by the project's customer and any admin.
     *
     * @param id    the project ID
     * <p>{@code consumes} is intentionally not restricted and the part is optional: a request
     * without a multipart body or without a {@code files} part reaches the service, which answers
     * 400 {@code NO_FILES_PROVIDED} (BUG-018) instead of a framework 415/500.
     *
     * @param files the reference files to upload (part named {@code files}; PNG, JPG, PDF — max 20 MB each)
     * @return the newly added reference responses wrapped in ApiResponse with 201 status
     */
    @PostMapping("/{id}/references")
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<List<ProjectReferenceResponse>>> addProjectReferences(
            @PathVariable UUID id,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        log.info("addProjectReferences - start");
        List<ProjectReferenceResponse> references = projectService.addProjectReferences(id, files);
        log.info("addProjectReferences - end");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(references, "References uploaded successfully"));
    }
}
