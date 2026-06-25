package com.fis.OS.service;

import com.fis.OS.dto.request.AssignLeadRequest;
import com.fis.OS.dto.request.CreateProjectRequest;
import com.fis.OS.dto.request.SetPriceRequest;
import com.fis.OS.dto.request.UpdateProjectLinksRequest;
import com.fis.OS.dto.response.ProjectDetailResponse;
import com.fis.OS.dto.response.ProjectReferenceResponse;
import com.fis.OS.dto.response.ProjectSummaryResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Service interface for project lifecycle management.
 *
 * @author Claude Code
 */
public interface ProjectService {

    /**
     * Returns a list of projects belonging to the currently authenticated customer.
     *
     * @return list of project summaries
     */
    List<ProjectSummaryResponse> getMyProjects();

    /**
     * Returns detailed information for a specific project.
     * Throws FORBIDDEN_ACCESS if the caller is not the project's customer or an admin.
     *
     * @param id the project ID
     * @return full project detail response
     */
    ProjectDetailResponse getProjectById(UUID id);

    /**
     * Creates a new project for the currently authenticated customer, uploads any reference files to R2,
     * and auto-creates a deposit invoice.
     *
     * @param request project creation details
     * @param files   optional reference files (PNG, JPG, PDF — max 20 MB each)
     * @return summary of the created project
     */
    ProjectSummaryResponse createProject(CreateProjectRequest request, List<MultipartFile> files);

    /**
     * Advances the project to the next stage (admin only).
     *
     * @param projectId the project ID
     * @return updated project summary
     */
    ProjectSummaryResponse advanceStage(UUID projectId);

    /**
     * Assigns a new lead to the project (admin only).
     *
     * @param projectId the project ID
     * @param request   the assign lead request containing the lead's user ID
     * @return updated project summary
     */
    ProjectSummaryResponse assignLead(UUID projectId, AssignLeadRequest request);

    /**
     * Returns all projects in the system (admin only).
     *
     * @return list of all project summaries
     */
    List<ProjectSummaryResponse> getAllProjects();

    /**
     * Sets the quoted price on a project (admin only) and auto-creates a 50% deposit invoice.
     *
     * @param projectId the project ID
     * @param request   the price to set
     * @return updated project summary
     */
    ProjectSummaryResponse setPrice(UUID projectId, SetPriceRequest request);

    /**
     * Returns all reference files for a project. Each item's url is a relative link to the
     * single-reference endpoint, not a direct R2 link.
     * Throws FORBIDDEN_ACCESS if the caller is not the project's customer or an admin.
     *
     * @param projectId the project ID
     * @return list of reference responses
     */
    List<ProjectReferenceResponse> getProjectReferences(UUID projectId);

    /**
     * Returns a single reference file for a project, with its content Base64-encoded inline.
     * Throws FORBIDDEN_ACCESS if the caller is not the project's customer or an admin.
     * Throws PROJECT_REFERENCE_NOT_FOUND if the reference does not exist in this project.
     *
     * @param projectId   the project ID
     * @param referenceId the reference ID
     * @return the reference response with Base64-encoded content
     */
    ProjectReferenceResponse getProjectReference(UUID projectId, UUID referenceId);

    /**
     * Uploads one or more reference files to an existing project and persists them as
     * {@code ProjectReference} attachments. Each item's url is a relative link to the
     * single-reference endpoint, not a direct R2 link.
     * Throws FORBIDDEN_ACCESS if the caller is not the project's customer or an admin.
     * Throws NO_FILES_PROVIDED if {@code files} is null or empty.
     *
     * @param projectId the project ID
     * @param files     the reference files to upload (PNG, JPG, PDF — max 20 MB each)
     * @return the newly added reference responses
     */
    List<ProjectReferenceResponse> addProjectReferences(UUID projectId, List<MultipartFile> files);

    /**
     * Updates the design and/or documentation links for a project.
     * Both the project's customer and any admin may call this.
     *
     * @param projectId the project ID
     * @param request   the new link values (null fields are ignored)
     * @return updated project detail response
     */
    ProjectDetailResponse updateProjectLinks(UUID projectId, UpdateProjectLinksRequest request);
}
