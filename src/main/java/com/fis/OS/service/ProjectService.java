package com.fis.OS.service;

import com.fis.OS.dto.request.AssignLeadRequest;
import com.fis.OS.dto.request.CreateProjectRequest;
import com.fis.OS.dto.response.ProjectDetailResponse;
import com.fis.OS.dto.response.ProjectSummaryResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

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
    ProjectDetailResponse getProjectById(Long id);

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
    ProjectSummaryResponse advanceStage(Long projectId);

    /**
     * Assigns a new lead to the project (admin only).
     *
     * @param projectId the project ID
     * @param request   the assign lead request containing the lead's user ID
     * @return updated project summary
     */
    ProjectSummaryResponse assignLead(Long projectId, AssignLeadRequest request);

    /**
     * Returns all projects in the system (admin only).
     *
     * @return list of all project summaries
     */
    List<ProjectSummaryResponse> getAllProjects();
}
