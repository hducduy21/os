package com.orivo.OS.service.impl;

import com.orivo.OS.config.LeadProperties;
import com.orivo.OS.dto.response.ProjectInviteView;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.service.LeadLinkTokens;
import com.orivo.OS.service.ProjectLeadMapper;
import com.orivo.OS.service.RequestRateLimiter;
import com.orivo.OS.support.LeadTestData;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.support.LeadTestData.NOW_UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ProjectInviteServiceImpl} (US-103).
 *
 * @author Claude Code
 */
class ProjectInviteServiceImplTest {

    private final Map<UUID, ProjectLead> leads = new HashMap<>();
    private final LeadLinkTokens tokens = LeadTestData.tokens();
    private final ProjectLeadRepository leadRepository = mock(ProjectLeadRepository.class);
    private final LeadProperties properties = new LeadProperties();
    private final ProjectInviteServiceImpl service = new ProjectInviteServiceImpl(tokens, leadRepository,
            new ProjectLeadMapper(tokens, LeadTestData.portalLinks(), mock(EmailOutboxRepository.class),
                    LeadTestData.CLOCK),
            new RequestRateLimiter(LeadTestData.CLOCK), properties, LeadTestData.CLOCK);

    @Test
    void open_returnsDataAndExpiry_noProjectId() {
        ProjectLead lead = found(LeadTestData.shared());

        ProjectInviteView view = service.view(token(lead), "1.1.1.1", UUID.randomUUID());

        assertThat(view.state()).isEqualTo(ProjectInviteView.State.OPEN);
        assertThat(view.expiresAt()).isNotNull();
        assertThat(view.projectId()).isNull();
        assertThat(view.project().getName()).isEqualTo("Shop");
    }

    @Test
    void claimed_projectIdOnlyForTheClaimer_evenAfterExpiry() {
        ProjectLead lead = found(claimed());
        lead.setLinkExpiresAt(NOW_UTC.minusDays(1));
        UUID owner = lead.getClaimedBy().getId();

        ProjectInviteView mine = service.view(token(lead), "1.1.1.1", owner);
        ProjectInviteView anonymous = service.view(token(lead), "1.1.1.1", null);
        ProjectInviteView other = service.view(token(lead), "1.1.1.1", UUID.randomUUID());

        assertThat(mine.state()).isEqualTo(ProjectInviteView.State.CLAIMED);
        assertThat(mine.projectId()).isEqualTo(lead.getProject().getId());
        assertThat(mine.project()).isNull();
        assertThat(anonymous.projectId()).isNull();
        assertThat(other.projectId()).isNull();
    }

    @Test
    void expired_is410() {
        ProjectLead lead = found(LeadTestData.shared());
        lead.setLinkExpiresAt(NOW_UTC);

        assertCode(() -> service.view(token(lead), "1.1.1.1", null), ErrorCode.PROJECT_INVITE_EXPIRED);
    }

    @Test
    void unavailableCases_allGiveTheSameError() {
        ProjectLead revoked = found(LeadTestData.shared());
        revoked.setLinkRevokedAt(NOW_UTC);
        ProjectLead cancelled = found(LeadTestData.shared());
        cancelled.setStatus(ProjectLeadStatus.CANCELLED);
        ProjectLead claimedThenRevoked = found(claimed());
        claimedThenRevoked.setLinkRevokedAt(NOW_UTC);

        for (String token : new String[]{null, "", "junk", tokens.issue(UUID.randomUUID()), token(revoked),
                token(cancelled), token(claimedThenRevoked)}) {
            assertCode(() -> service.view(token, "1.1.1.1", null), ErrorCode.PROJECT_INVITE_NOT_AVAILABLE);
        }
    }

    @Test
    void sixtyFirstView_is429_beforeTheTokenIsLookedAt() {
        ProjectLead lead = found(LeadTestData.shared());
        for (int i = 0; i < 60; i++) {
            service.view(token(lead), "1.1.1.1", null);
        }

        assertThatThrownBy(() -> service.view("junk", "1.1.1.1", null)).isInstanceOf(RateLimitedException.class);
        assertThat(service.view(token(lead), "2.2.2.2", null)).isNotNull();
    }

    private ProjectLead claimed() {
        ProjectLead lead = LeadTestData.shared();
        lead.setStatus(ProjectLeadStatus.CLAIMED);
        lead.setClaimedBy(User.builder().id(UUID.randomUUID()).build());
        lead.setProject(Project.builder().id(UUID.randomUUID()).build());
        return lead;
    }

    private String token(ProjectLead lead) {
        return tokens.issue(lead.getLinkId());
    }

    private ProjectLead found(ProjectLead lead) {
        leads.put(lead.getLinkId(), lead);
        when(leadRepository.findByLinkId(any()))
                .thenAnswer(i -> Optional.ofNullable(leads.get(i.<UUID>getArgument(0))));
        return lead;
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
