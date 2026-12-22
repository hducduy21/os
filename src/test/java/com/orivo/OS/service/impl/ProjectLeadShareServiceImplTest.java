package com.orivo.OS.service.impl;

import com.orivo.OS.config.LeadProperties;
import com.orivo.OS.config.MailDeliveryGate;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.service.LeadInviteEmailFinalizer;
import com.orivo.OS.service.LeadInviteEmailRenderer;
import com.orivo.OS.service.LeadLinkTokens;
import com.orivo.OS.service.NotificationMessages;
import com.orivo.OS.service.ProjectLeadGuard;
import com.orivo.OS.service.ProjectLeadMapper;
import com.orivo.OS.support.LeadTestData;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.support.LeadTestData.NOW_UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ProjectLeadShareServiceImpl} (US-103, US-104).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectLeadShareServiceImplTest {

    @Mock
    private ProjectLeadRepository leadRepository;
    @Mock
    private EmailOutboxRepository emailOutboxRepository;
    @Mock
    private EntityManager entityManager;
    @Mock
    private MailDeliveryGate mailDeliveryGate;

    private final LeadLinkTokens tokens = LeadTestData.tokens();
    private final LeadProperties properties = new LeadProperties();
    private ProjectLeadShareServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProjectLeadShareServiceImpl(new ProjectLeadGuard(leadRepository, entityManager),
                leadRepository,
                new ProjectLeadMapper(tokens, LeadTestData.portalLinks(), emailOutboxRepository, LeadTestData.CLOCK),
                new LeadInviteEmailRenderer(new NotificationMessages()), emailOutboxRepository, mailDeliveryGate,
                properties, LeadTestData.CLOCK);
        lenient().when(mailDeliveryGate.isEnabled()).thenReturn(true);
        lenient().when(leadRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void createLink_draft_becomesSharedFor30Days() {
        ProjectLead lead = found(LeadTestData.draft());

        ProjectLeadDetail detail = service.createLink(lead.getId());

        assertThat(lead.getStatus()).isEqualTo(ProjectLeadStatus.SHARED);
        assertThat(lead.getLinkExpiresAt()).isEqualTo(NOW_UTC.plusDays(30));
        assertThat(detail.getLink().state()).isEqualTo(ProjectLeadLinkState.ACTIVE);
        assertThat(detail.getLink().url()).endsWith(tokens.issue(lead.getLinkId()));
    }

    @Test
    void createLink_existingActiveOrExpired_isUnchanged() {
        ProjectLead lead = found(LeadTestData.shared());
        UUID linkId = lead.getLinkId();
        String url = service.createLink(lead.getId()).getLink().url();
        assertThat(service.createLink(lead.getId()).getLink().url()).isEqualTo(url);
        assertThat(lead.getLinkExpiresAt()).isEqualTo(NOW_UTC.plusDays(10));

        lead.setLinkExpiresAt(NOW_UTC.minusDays(1));
        service.createLink(lead.getId());

        assertThat(lead.getLinkId()).isEqualTo(linkId);
        assertThat(lead.getLinkExpiresAt()).isEqualTo(NOW_UTC.minusDays(1));
    }

    @Test
    void createLink_afterRevoke_givesANewUrl() {
        ProjectLead lead = found(LeadTestData.shared());
        UUID old = lead.getLinkId();
        service.revokeLink(lead.getId());

        ProjectLeadDetail detail = service.createLink(lead.getId());

        assertThat(lead.getLinkId()).isNotEqualTo(old);
        assertThat(lead.getLinkRevokedAt()).isNull();
        assertThat(detail.getLink().state()).isEqualTo(ProjectLeadLinkState.ACTIVE);
    }

    @Test
    void createLink_incomplete_changesNothing() {
        ProjectLead lead = found(LeadTestData.draft());
        lead.setDescription(null);

        assertThatThrownBy(() -> service.createLink(lead.getId()))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PROJECT_LEAD_INCOMPLETE));
        assertThat(lead.getLinkId()).isNull();
        assertThat(lead.getStatus()).isEqualTo(ProjectLeadStatus.DRAFT);
        verify(leadRepository, never()).saveAndFlush(any());
    }

    @Test
    void renew_expired_extendsTheSameUrl() {
        ProjectLead lead = found(LeadTestData.shared());
        UUID linkId = lead.getLinkId();
        lead.setLinkExpiresAt(NOW_UTC.minusDays(1));

        ProjectLeadDetail detail = service.renewLink(lead.getId());

        assertThat(lead.getLinkId()).isEqualTo(linkId);
        assertThat(lead.getLinkExpiresAt()).isEqualTo(NOW_UTC.plusDays(30));
        assertThat(detail.getLink().state()).isEqualTo(ProjectLeadLinkState.ACTIVE);
    }

    @Test
    void renew_withoutOrWithRevokedLink_is409() {
        ProjectLead draft = found(LeadTestData.draft());
        assertCode(() -> service.renewLink(draft.getId()), ErrorCode.PROJECT_LEAD_LINK_REQUIRED);

        ProjectLead revoked = found(LeadTestData.shared());
        revoked.setLinkRevokedAt(NOW_UTC);
        assertCode(() -> service.renewLink(revoked.getId()), ErrorCode.PROJECT_LEAD_LINK_REQUIRED);
    }

    @Test
    void regenerate_killsTheOldToken_alsoAfterRevoke() {
        ProjectLead lead = found(LeadTestData.shared());
        UUID old = lead.getLinkId();
        lead.setLinkRevokedAt(NOW_UTC);

        service.regenerateLink(lead.getId());

        assertThat(lead.getLinkId()).isNotEqualTo(old);
        assertThat(lead.getLinkRevokedAt()).isNull();
        assertThat(lead.getLinkExpiresAt()).isEqualTo(NOW_UTC.plusDays(30));
    }

    @Test
    void regenerate_withoutLink_is409() {
        ProjectLead lead = found(LeadTestData.draft());

        assertCode(() -> service.regenerateLink(lead.getId()), ErrorCode.PROJECT_LEAD_LINK_REQUIRED);
    }

    @Test
    void revoke_isIdempotent_andNoLinkIsNotAnError() {
        ProjectLead lead = found(LeadTestData.shared());
        service.revokeLink(lead.getId());
        lead.setLinkRevokedAt(NOW_UTC.minusHours(1));
        service.revokeLink(lead.getId());
        assertThat(lead.getLinkRevokedAt()).isEqualTo(NOW_UTC.minusHours(1));

        ProjectLead draft = found(LeadTestData.draft());
        service.revokeLink(draft.getId());
        assertThat(draft.getLinkRevokedAt()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"CLAIMED, PROJECT_LEAD_ALREADY_CLAIMED", "CANCELLED, PROJECT_LEAD_CANCELLED"})
    void closedLead_rejectsEveryWrite(ProjectLeadStatus status, ErrorCode code) {
        ProjectLead lead = found(LeadTestData.shared());
        lead.setStatus(status);

        assertCode(() -> service.createLink(lead.getId()), code);
        assertCode(() -> service.renewLink(lead.getId()), code);
        assertCode(() -> service.regenerateLink(lead.getId()), code);
        assertCode(() -> service.revokeLink(lead.getId()), code);
        assertCode(() -> service.sendEmail(lead.getId(), EmailLanguage.VI), code);
        verify(leadRepository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @CsvSource({"DRAFT", "EXPIRED", "REVOKED", "ACTIVE"})
    void sendEmail_eachLinkState_queuesOneRowWithoutTheToken(String state) {
        ProjectLead lead = found("DRAFT".equals(state) ? LeadTestData.draft() : LeadTestData.shared());
        UUID old = lead.getLinkId();
        if ("EXPIRED".equals(state)) {
            lead.setLinkExpiresAt(NOW_UTC.minusDays(1));
        }
        if ("REVOKED".equals(state)) {
            lead.setLinkRevokedAt(NOW_UTC);
        }

        ProjectLeadDetail detail = service.sendEmail(lead.getId(), null);

        ArgumentCaptor<EmailOutbox> row = ArgumentCaptor.forClass(EmailOutbox.class);
        verify(emailOutboxRepository).save(row.capture());
        assertThat(detail.getLink().state()).isEqualTo(ProjectLeadLinkState.ACTIVE);
        assertThat(lead.getStatus()).isEqualTo(ProjectLeadStatus.SHARED);
        if ("ACTIVE".equals(state)) {
            assertThat(lead.getLinkId()).isEqualTo(old);
            assertThat(lead.getLinkExpiresAt()).isEqualTo(NOW_UTC.plusDays(10));
        } else {
            assertThat(lead.getLinkExpiresAt()).isEqualTo(NOW_UTC.plusDays(30));
            if ("EXPIRED".equals(state)) {
                assertThat(lead.getLinkId()).isEqualTo(old);
            } else {
                assertThat(lead.getLinkId()).isNotEqualTo(old);
            }
        }
        assertThat(lead.getEmailSendCount()).isEqualTo(1);
        assertThat(lead.getLastEmailedAt()).isEqualTo(NOW_UTC);
        assertThat(row.getValue().getProjectLeadId()).isEqualTo(lead.getId());
        assertThat(row.getValue().getRecipientUserId()).isNull();
        assertThat(row.getValue().getToEmail()).isEqualTo("nam@example.com");
        assertThat(row.getValue().getLanguage()).isEqualTo(EmailLanguage.DEFAULT.code());
        assertThat(row.getValue().getDedupKey()).isEqualTo("LEAD_INVITE:1");
        assertThat(row.getValue().getBodyText() + row.getValue().getBodyHtml())
                .contains(LeadInviteEmailFinalizer.URL_PLACEHOLDER)
                .doesNotContain(tokens.issue(lead.getLinkId()));
    }

    @Test
    void sendEmail_cooldownBoundary() {
        ProjectLead lead = found(LeadTestData.shared());
        lead.setEmailSendCount(1);
        lead.setLastEmailedAt(NOW_UTC.minusSeconds(59));

        assertThatThrownBy(() -> service.sendEmail(lead.getId(), EmailLanguage.EN))
                .isInstanceOfSatisfying(RateLimitedException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(1));
        verify(emailOutboxRepository, never()).save(any());

        lead.setLastEmailedAt(NOW_UTC.minusSeconds(60));
        service.sendEmail(lead.getId(), EmailLanguage.EN);
        assertThat(lead.getEmailSendCount()).isEqualTo(2);
    }

    @Test
    void sendEmail_mailDisabled_changesNothing() {
        ProjectLead lead = found(LeadTestData.draft());
        when(mailDeliveryGate.isEnabled()).thenReturn(false);

        assertCode(() -> service.sendEmail(lead.getId(), null), ErrorCode.MAIL_NOT_AVAILABLE);

        assertThat(lead.getLinkId()).isNull();
        verify(emailOutboxRepository, never()).save(any());
    }

    @Test
    void sendEmail_withoutContactEmail_changesNothing() {
        ProjectLead lead = found(LeadTestData.draft());
        lead.setContactEmail(null);

        assertCode(() -> service.sendEmail(lead.getId(), null), ErrorCode.PROJECT_LEAD_INCOMPLETE);

        assertThat(lead.getLinkId()).isNull();
        assertThat(lead.getEmailSendCount()).isZero();
        verify(emailOutboxRepository, never()).save(any());
    }

    private ProjectLead found(ProjectLead lead) {
        when(leadRepository.findById(lead.getId())).thenReturn(Optional.of(lead));
        return lead;
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
