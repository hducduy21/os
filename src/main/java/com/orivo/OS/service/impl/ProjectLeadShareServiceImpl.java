package com.orivo.OS.service.impl;

import com.orivo.OS.config.LeadProperties;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ProjectLeadFields;
import com.orivo.OS.service.ProjectLeadGuard;
import com.orivo.OS.service.ProjectLeadMapper;
import com.orivo.OS.service.ProjectLeadShareService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Default {@link ProjectLeadShareService}. Logs carry lead ids and link states only, never a token, URL or address.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectLeadShareServiceImpl implements ProjectLeadShareService {

    private final ProjectLeadGuard guard;
    private final ProjectLeadRepository leadRepository;
    private final ProjectLeadMapper mapper;
    private final LeadProperties properties;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ProjectLeadDetail createLink(UUID leadId) {
        log.info("createLink - start: lead={}", leadId);
        ProjectLead lead = guard.lockOpen(leadId);
        ProjectLeadFields.requireShareable(lead, false);
        ProjectLeadLinkState state = lead.linkState(now());
        if (state == ProjectLeadLinkState.NONE || state == ProjectLeadLinkState.REVOKED) {
            issueNewLink(lead);
        }
        return saved(lead, "createLink");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ProjectLeadDetail renewLink(UUID leadId) {
        log.info("renewLink - start: lead={}", leadId);
        ProjectLead lead = guard.lockOpen(leadId);
        ProjectLeadLinkState state = lead.linkState(now());
        if (state == ProjectLeadLinkState.NONE || state == ProjectLeadLinkState.REVOKED) {
            throw new AppException(ErrorCode.PROJECT_LEAD_LINK_REQUIRED);
        }
        extend(lead);
        return saved(lead, "renewLink");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ProjectLeadDetail regenerateLink(UUID leadId) {
        log.info("regenerateLink - start: lead={}", leadId);
        ProjectLead lead = guard.lockOpen(leadId);
        if (lead.getLinkId() == null) {
            throw new AppException(ErrorCode.PROJECT_LEAD_LINK_REQUIRED);
        }
        ProjectLeadFields.requireShareable(lead, false);
        issueNewLink(lead);
        return saved(lead, "regenerateLink");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ProjectLeadDetail revokeLink(UUID leadId) {
        log.info("revokeLink - start: lead={}", leadId);
        ProjectLead lead = guard.lockOpen(leadId);
        if (lead.getLinkId() != null && lead.getLinkRevokedAt() == null) {
            lead.setLinkRevokedAt(now());
        }
        return saved(lead, "revokeLink");
    }

    /** A new random link id: any earlier URL of this lead stops working. */
    private void issueNewLink(ProjectLead lead) {
        lead.setLinkId(UUID.randomUUID());
        lead.setLinkRevokedAt(null);
        lead.setStatus(ProjectLeadStatus.SHARED);
        extend(lead);
    }

    private void extend(ProjectLead lead) {
        lead.setLinkExpiresAt(now().plus(properties.getLinkTtl()));
    }

    private ProjectLeadDetail saved(ProjectLead lead, String action) {
        // flushed so the response carries the new updatedAt
        ProjectLead saved = leadRepository.saveAndFlush(lead);
        ProjectLeadDetail detail = mapper.toDetail(saved);
        log.info("{} - end: lead={} link={}", action, saved.getId(), detail.getLink().state());
        return detail;
    }

    private LocalDateTime now() {
        return AppTime.nowUtc(clock);
    }
}
