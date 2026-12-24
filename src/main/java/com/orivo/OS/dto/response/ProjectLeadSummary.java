package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectType;

import java.time.Instant;
import java.util.UUID;

/**
 * One row of the admin lead list (US-101, SD-epic-10 §6.1).
 *
 * @param id           the lead id
 * @param name         the project name; null for a website lead no admin has edited yet
 * @param type         the project type
 * @param contactName  the contact name, or null
 * @param contactEmail the contact email, or null
 * @param contactPhone the contact phone, or null
 * @param source       where the lead comes from
 * @param status       the lead status
 * @param linkState    the computed link state
 * @param projectId    the created project of a claimed lead, else null
 * @param createdAt    creation time
 * @param country      the country of the prospect
 * @author Claude Code
 */
public record ProjectLeadSummary(UUID id, String name, ProjectType type, String contactName, String contactEmail,
                                 String contactPhone, ProjectLeadSource source, ProjectLeadStatus status,
                                 ProjectLeadLinkState linkState, UUID projectId, Instant createdAt,
                                 CustomerCountry country) {
}
