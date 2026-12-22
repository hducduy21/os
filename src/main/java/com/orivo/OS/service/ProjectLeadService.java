package com.orivo.OS.service;

import com.orivo.OS.dto.request.ProjectLeadRequest;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.dto.response.ProjectLeadPage;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;

import java.util.UUID;

/**
 * Admin management of project leads (US-101/US-102, SD-epic-10 §6.1, §7).
 *
 * @author Claude Code
 */
public interface ProjectLeadService {

    /**
     * Creates a lead ({@code ADMIN}, {@code DRAFT}). No project, project code or chat channel is created.
     *
     * @param request the lead data
     * @param adminId the acting admin
     * @return the created lead
     */
    ProjectLeadDetail create(ProjectLeadRequest request, UUID adminId);

    /**
     * Lists leads, newest first.
     *
     * @param status optional exact status
     * @param source optional exact source
     * @param q      optional search text (name, contact name, email, phone); at most 255 characters
     * @param page   zero-based page index
     * @param size   page size, 1 to 100
     * @return the page
     */
    ProjectLeadPage list(ProjectLeadStatus status, ProjectLeadSource source, String q, int page, int size);

    /**
     * Returns one lead, whatever its status.
     *
     * @param leadId the lead id
     * @return the lead
     */
    ProjectLeadDetail get(UUID leadId);
}
