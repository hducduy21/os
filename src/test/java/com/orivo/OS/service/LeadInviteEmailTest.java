package com.orivo.OS.service;

import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.support.LeadTestData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.orivo.OS.support.LeadTestData.NOW_UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the lead invite email: renderer, send-time finalizer, send guard and layout (US-104).
 *
 * @author Claude Code
 */
class LeadInviteEmailTest {

    private final LeadInviteEmailRenderer renderer = new LeadInviteEmailRenderer(new NotificationMessages());
    private final ProjectLeadRepository leadRepository = mock(ProjectLeadRepository.class);
    private final LeadLinkTokens tokens = LeadTestData.tokens();
    private final LeadInviteEmailFinalizer finalizer = new LeadInviteEmailFinalizer(leadRepository, tokens,
            LeadTestData.portalLinks(), LeadTestData.CLOCK);
    private final EmailSendGuard guard = new EmailSendGuard(null, null, null, leadRepository, LeadTestData.CLOCK);

    @ParameterizedTest
    @EnumSource(EmailLanguage.class)
    void render_showsRequirementData_withoutNotesOrContactData(EmailLanguage language) {
        ProjectLead lead = LeadTestData.shared();
        lead.setInternalNotes("SECRET-NOTES");
        lead.setTimeline(ProjectTimeline.URGENT);
        lead.setFeatures(List.of("Cart", "Pay"));

        RenderedEmail email = renderer.render(lead, language);

        assertThat(email.subject()).contains("Shop");
        assertThat(email.bodyText()).contains("Nam", "Shop", "An online shop", "- Cart", "- Pay",
                LeadInviteEmailFinalizer.URL_PLACEHOLDER);
        assertThat(email.bodyText() + email.bodyHtml())
                .doesNotContain("SECRET-NOTES", "nam@example.com", "0901234567", "email.", "{", "null");
    }

    @Test
    void render_escapesHtmlAndKeepsSubjectOnOneLine() {
        ProjectLead lead = LeadTestData.shared();
        lead.setName("Evil\r\nBcc: x@y.com <b>");
        lead.setContactName("<script>alert(1)</script>");
        lead.setDescription("<img src=x onerror=1>\nsecond");

        RenderedEmail email = renderer.render(lead, EmailLanguage.EN);

        assertThat(email.subject()).doesNotContain("\r", "\n");
        assertThat(email.bodyHtml()).doesNotContain("<script>", "<img", "<b>").contains("&lt;img", "<br>second");
    }

    @Test
    void render_truncatesDescriptionAndFeatures() {
        ProjectLead lead = LeadTestData.shared();
        lead.setDescription("d".repeat(1500));
        lead.setFeatures(IntStream.range(0, 23).mapToObj(i -> "feature-" + i).toList());

        String text = renderer.render(lead, EmailLanguage.EN).bodyText();

        assertThat(text).contains("d".repeat(999) + "…").doesNotContain("d".repeat(1000));
        assertThat(text).contains("feature-19", "and 3 more").doesNotContain("feature-20");
    }

    @Test
    void render_listsSpecNamesWhenNoFeatures() {
        ProjectLead lead = LeadTestData.shared();
        lead.setFeatureSpecs(List.of(FeatureSpec.builder().name("Login spec").build()));

        assertThat(renderer.render(lead, null).bodyText()).contains("- Login spec");
    }

    @Test
    void finalize_putsTheCurrentLinkIntoBothParts() {
        ProjectLead lead = found(LeadTestData.shared());
        String url = "https://orivo.test/project-invite#" + tokens.issue(lead.getLinkId());

        ClaimedEmail ready = finalizer.finalizeForSend(email(lead.getId())).orElseThrow();

        assertThat(ready.bodyText()).isEqualTo("open " + url);
        assertThat(ready.bodyHtml()).isEqualTo("<a href=\"" + url + "\">x</a>");
        assertThat(ready.projectLeadId()).isEqualTo(lead.getId());
    }

    @Test
    void finalize_inactiveLinkOrMissingLead_isEmpty() {
        ProjectLead lead = found(LeadTestData.shared());
        lead.setLinkRevokedAt(NOW_UTC);
        assertThat(finalizer.finalizeForSend(email(lead.getId()))).isEmpty();

        UUID gone = UUID.randomUUID();
        when(leadRepository.findById(gone)).thenReturn(Optional.empty());
        assertThat(finalizer.finalizeForSend(email(gone))).isEmpty();
    }

    @Test
    void finalize_userEmail_passesThrough() {
        ClaimedEmail user = email(null);

        assertThat(finalizer.finalizeForSend(user)).containsSame(user);
        verifyNoInteractions(leadRepository);
    }

    @Test
    void guard_leadRow_sentOnlyWhileSharedAndActive() {
        ProjectLead lead = found(LeadTestData.shared());
        assertThat(guard.cancelReason(email(lead.getId()))).isEmpty();

        lead.setLinkExpiresAt(NOW_UTC);
        assertThat(guard.cancelReason(email(lead.getId()))).contains(EmailSendGuard.LEAD_LINK_NOT_ACTIVE);

        lead.setLinkExpiresAt(NOW_UTC.plusDays(1));
        lead.setStatus(ProjectLeadStatus.CLAIMED);
        assertThat(guard.cancelReason(email(lead.getId()))).contains(EmailSendGuard.LEAD_LINK_NOT_ACTIVE);

        UUID gone = UUID.randomUUID();
        when(leadRepository.findById(gone)).thenReturn(Optional.empty());
        assertThat(guard.cancelReason(email(gone))).contains(EmailSendGuard.LEAD_LINK_NOT_ACTIVE);
    }

    @Test
    void layout_withoutPreferences_printsNoPreferencesLine() {
        EmailLayout.Content content = new EmailLayout.Content("en", "h", "g", "m", List.of(), "b", "u", "hint",
                "footer", null, null, "brand");

        assertThat(EmailLayout.text(content)).endsWith("footer\n").doesNotContain("null");
        assertThat(EmailLayout.html(content)).doesNotContain("null");
    }

    @Test
    void claimedEmail_toString_hasNoAddressOrBody() {
        assertThat(email(UUID.randomUUID()).toString()).doesNotContain("to@x.com", "open ", UserStatus.ACTIVE.name());
    }

    private ProjectLead found(ProjectLead lead) {
        when(leadRepository.findById(lead.getId())).thenReturn(Optional.of(lead));
        return lead;
    }

    private static ClaimedEmail email(UUID leadId) {
        return new ClaimedEmail(UUID.randomUUID(), null, LeadInviteEmailRenderer.NOTIFICATION_TYPE, null, null,
                "to@x.com", "s", "open " + LeadInviteEmailFinalizer.URL_PLACEHOLDER,
                "<a href=\"" + LeadInviteEmailFinalizer.URL_PLACEHOLDER + "\">x</a>", 1, null, null, leadId);
    }
}
