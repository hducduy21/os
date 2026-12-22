package com.orivo.OS.service;

import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.entity.enums.EmailLanguage;

import java.util.UUID;

/**
 * Sharing of a project lead with its future customer (US-103, SD-epic-10 §3, §6.1). Every method locks the lead and
 * answers 409 {@code PROJECT_LEAD_ALREADY_CLAIMED} / {@code PROJECT_LEAD_CANCELLED} on a closed lead.
 *
 * @author Claude Code
 */
public interface ProjectLeadShareService {

    /**
     * Creates the share link when there is none or it is revoked; an active or expired link is returned unchanged.
     *
     * @param leadId the lead id
     * @return the lead with its link
     */
    ProjectLeadDetail createLink(UUID leadId);

    /**
     * Extends an active or expired link to now + the configured lifetime; the URL does not change.
     *
     * @param leadId the lead id
     * @return the lead with its link
     */
    ProjectLeadDetail renewLink(UUID leadId);

    /**
     * Replaces the link (also a revoked one) by a new URL; the old URL stops working.
     *
     * @param leadId the lead id
     * @return the lead with its link
     */
    ProjectLeadDetail regenerateLink(UUID leadId);

    /**
     * Revokes the link; does nothing when there is no link or it is already revoked.
     *
     * @param leadId the lead id
     * @return the lead with its link
     */
    ProjectLeadDetail revokeLink(UUID leadId);

    /**
     * Queues the project email to the lead's contact (US-104). A missing or revoked link is created and an expired one
     * extended first. Checks, in order: lead open, mail delivery active (409 {@code MAIL_NOT_AVAILABLE}), required
     * fields incl. the contact email (400 {@code PROJECT_LEAD_INCOMPLETE}), cooldown (429). Nothing changes on error.
     *
     * @param leadId   the lead id
     * @param language the email language; null = default
     * @return the lead with its link and email state
     */
    ProjectLeadDetail sendEmail(UUID leadId, EmailLanguage language);
}
