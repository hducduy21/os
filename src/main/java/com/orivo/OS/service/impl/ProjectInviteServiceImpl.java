package com.orivo.OS.service.impl;

import com.orivo.OS.config.LeadProperties;
import com.orivo.OS.dto.response.ProjectInviteView;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ClientIps;
import com.orivo.OS.service.LeadLinkTokens;
import com.orivo.OS.service.ProjectInviteService;
import com.orivo.OS.service.ProjectLeadMapper;
import com.orivo.OS.service.RequestRateLimiter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/**
 * Default {@link ProjectInviteService}. Never logs the token or any lead data.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectInviteServiceImpl implements ProjectInviteService {

    /** Rate limit bucket of the public view. */
    static final String VIEW_BUCKET = "invite-view";

    private final LeadLinkTokens linkTokens;
    private final ProjectLeadRepository leadRepository;
    private final ProjectLeadMapper mapper;
    private final RequestRateLimiter rateLimiter;
    private final LeadProperties properties;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public ProjectInviteView view(String token, String clientIp, UUID viewerId) {
        log.info("view - start");
        rateLimiter.acquire(VIEW_BUCKET, ClientIps.keyOf(clientIp), properties.getViewMaxPerIp(),
                properties.getViewWindow());
        ProjectLead lead = linkTokens.verify(token).flatMap(leadRepository::findByLinkId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_INVITE_NOT_AVAILABLE));
        ProjectLeadLinkState state = lead.linkState(AppTime.nowUtc(clock));
        if (state == ProjectLeadLinkState.NONE || state == ProjectLeadLinkState.REVOKED) {
            throw new AppException(ErrorCode.PROJECT_INVITE_NOT_AVAILABLE);
        }
        if (lead.getStatus() == ProjectLeadStatus.CLAIMED) {
            boolean owner = viewerId != null && viewerId.equals(lead.getClaimedBy().getId());
            log.info("view - end: lead={} claimed", lead.getId());
            return new ProjectInviteView(ProjectInviteView.State.CLAIMED, null,
                    owner ? lead.getProject().getId() : null, null);
        }
        if (state == ProjectLeadLinkState.EXPIRED) {
            throw new AppException(ErrorCode.PROJECT_INVITE_EXPIRED);
        }
        ProjectInviteView view = new ProjectInviteView(ProjectInviteView.State.OPEN,
                AppTime.toInstant(lead.getLinkExpiresAt()), null, mapper.toPublicProject(lead));
        log.info("view - end: lead={} open", lead.getId());
        return view;
    }
}
