package com.orivo.OS.service;

import com.orivo.OS.dto.response.ProjectInviteProject;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.dto.response.ProjectLeadLinkResponse;
import com.orivo.OS.dto.response.ProjectLeadSummary;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.repository.EmailOutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * Builds the projections of a {@link ProjectLead} (SD-epic-10 §7), each field by field so new entity columns are
 * never exposed by accident. Must run inside the transaction that loaded the lead (lazy references).
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class ProjectLeadMapper {

    private final LeadLinkTokens linkTokens;
    private final PortalLinks portalLinks;
    private final EmailOutboxRepository emailOutboxRepository;
    private final Clock clock;

    /**
     * Builds the full admin view.
     *
     * @param lead the lead
     * @return the detail
     */
    public ProjectLeadDetail toDetail(ProjectLead lead) {
        ProjectEntityInfo entity = lead.getEntity() == null ? new ProjectEntityInfo() : lead.getEntity();
        Project project = lead.getProject();
        User claimedBy = lead.getClaimedBy();
        return ProjectLeadDetail.builder()
                .id(lead.getId())
                .source(lead.getSource())
                .status(lead.getStatus())
                .contactName(lead.getContactName())
                .contactEmail(lead.getContactEmail())
                .contactPhone(lead.getContactPhone())
                .internalNotes(lead.getInternalNotes())
                .name(lead.getName())
                .type(lead.getType())
                .description(lead.getDescription())
                .timeline(lead.getTimeline())
                .budget(lead.getBudget())
                .budgetCurrency(ProjectMoney.orDefault(lead.getBudgetCurrency()))
                .country(lead.getCountry())
                .currentWebsiteUrl(lead.getCurrentWebsiteUrl())
                .styleDescription(lead.getStyleDescription())
                .styleReferenceUrl(lead.getStyleReferenceUrl())
                .expectedUsers(lead.getExpectedUsers())
                .contractType(lead.getContractType())
                .nda(lead.isNda())
                .features(lead.getFeatures())
                .featureSpecs(lead.getFeatureSpecs())
                .nonFunctional(lead.getNonFunctional())
                .entityType(entity.getType())
                .entityName(entity.getName())
                .entityPhone(entity.getPhone())
                .entityEmail(entity.getEmail())
                .entityAddress(entity.getAddress())
                .entityTaxId(entity.getTaxId())
                .entityTimezone(entity.getTimezone())
                .entityUserPosition(entity.getUserPosition())
                .links(lead.getLinks() == null ? new ProjectLinks() : lead.getLinks())
                .link(toLink(lead))
                .lastEmailedAt(AppTime.toInstant(lead.getLastEmailedAt()))
                .lastEmailStatus(lead.getEmailSendCount() == 0 ? null
                        : emailOutboxRepository.findLatestLeadEmailStatus(lead.getId()).orElse(null))
                .projectId(project == null ? null : project.getId())
                .projectCode(project == null ? null : project.getCode())
                .claimedAt(AppTime.toInstant(lead.getClaimedAt()))
                .claimedByName(claimedBy == null ? null : claimedBy.getFullName())
                .claimedByEmail(claimedBy == null ? null : claimedBy.getEmail())
                .cancelledAt(AppTime.toInstant(lead.getCancelledAt()))
                .createdByName(lead.getCreatedBy() == null ? null : lead.getCreatedBy().getFullName())
                .createdAt(AppTime.toInstant(lead.getCreatedAt()))
                .updatedAt(AppTime.toInstant(lead.getUpdatedAt()))
                .build();
    }

    /**
     * Builds one row of the admin list. Reads no association except the project id, so a page is a single query.
     *
     * @param lead the lead
     * @return the summary
     */
    public ProjectLeadSummary toSummary(ProjectLead lead) {
        return new ProjectLeadSummary(lead.getId(), lead.getName(), lead.getType(), lead.getContactName(),
                lead.getContactEmail(), lead.getContactPhone(), lead.getSource(), lead.getStatus(),
                lead.linkState(AppTime.nowUtc(clock)),
                lead.getProject() == null ? null : lead.getProject().getId(),
                AppTime.toInstant(lead.getCreatedAt()), lead.getCountry());
    }

    /**
     * Builds the public requirement data (whitelist, see {@link ProjectInviteProject}); contact details are masked.
     *
     * @param lead the lead
     * @return the public project data
     */
    public ProjectInviteProject toPublicProject(ProjectLead lead) {
        ProjectEntityInfo entity = lead.getEntity() == null ? new ProjectEntityInfo() : lead.getEntity();
        ProjectLinks links = lead.getLinks() == null ? new ProjectLinks() : lead.getLinks();
        return ProjectInviteProject.builder()
                .name(lead.getName())
                .type(lead.getType())
                .description(lead.getDescription())
                .timeline(lead.getTimeline())
                .budget(lead.getBudget())
                .budgetCurrency(ProjectMoney.orDefault(lead.getBudgetCurrency()))
                .country(lead.getCountry())
                .features(lead.getFeatures())
                .featureSpecs(lead.getFeatureSpecs())
                .nonFunctional(lead.getNonFunctional())
                .currentWebsiteUrl(lead.getCurrentWebsiteUrl())
                .styleDescription(lead.getStyleDescription())
                .styleReferenceUrl(lead.getStyleReferenceUrl())
                .expectedUsers(lead.getExpectedUsers())
                .contractType(lead.getContractType())
                .nda(lead.isNda())
                .entityType(entity.getType())
                .entityName(entity.getName())
                .designLink(links.getDesignLink())
                .documentsLink(links.getDocumentsLink())
                .contactName(lead.getContactName())
                .contactEmailMasked(ContactMasker.email(lead.getContactEmail()))
                .contactPhoneMasked(ContactMasker.phone(lead.getContactPhone()))
                .build();
    }

    private ProjectLeadLinkResponse toLink(ProjectLead lead) {
        ProjectLeadLinkState state = lead.linkState(AppTime.nowUtc(clock));
        boolean shown = state == ProjectLeadLinkState.ACTIVE || state == ProjectLeadLinkState.EXPIRED;
        String url = shown ? portalLinks.projectInvite(linkTokens.issue(lead.getLinkId())) : null;
        return new ProjectLeadLinkResponse(state, url, AppTime.toInstant(lead.getLinkExpiresAt()));
    }
}
