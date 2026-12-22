package com.orivo.OS.service;

import com.orivo.OS.dto.request.ProjectLeadRequest;
import com.orivo.OS.dto.response.ProjectLeadDetail;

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
     * Returns one lead, whatever its status.
     *
     * @param leadId the lead id
     * @return the lead
     */
    ProjectLeadDetail get(UUID leadId);
}
