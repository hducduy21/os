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
     * Replaces all editable data of an open lead. A {@code NEW} website lead becomes {@code DRAFT}; the source, the
     * link and the {@code SHARED} status are kept, and a shared lead must keep its description.
     *
     * @param leadId  the lead id
     * @param request the full new data
     * @param adminId the editing admin
     * @return the updated lead
     */
    ProjectLeadDetail update(UUID leadId, ProjectLeadRequest request, UUID adminId);

    /**
     * Cancels an open lead: its link stops working, the row is kept.
     *
     * @param leadId  the lead id
     * @param adminId the cancelling admin
     * @return the cancelled lead
     */
    ProjectLeadDetail cancel(UUID leadId, UUID adminId);

    /**
     * Returns one lead, whatever its status.
     *
     * @param leadId the lead id
     * @return the lead
     */
    ProjectLeadDetail get(UUID leadId);
}
