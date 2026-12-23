package com.orivo.OS.service;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.dto.response.ProjectLeadSummary;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EmailOutboxStatus;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.support.LeadTestData;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.support.LeadTestData.NOW_UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ProjectLeadMapper}, including the public whitelist.
 *
 * @author Claude Code
 */
class ProjectLeadMapperTest {

    private final LeadLinkTokens tokens = LeadTestData.tokens();
    private final EmailOutboxRepository outbox = mock(EmailOutboxRepository.class);
    private final ProjectLeadMapper mapper =
            new ProjectLeadMapper(tokens, LeadTestData.portalLinks(), outbox, LeadTestData.CLOCK);

    @Test
    void detail_link_urlOnlyForActiveAndExpired() {
        ProjectLead lead = LeadTestData.shared();
        String url = "https://orivo.test/project-invite#" + tokens.issue(lead.getLinkId());

        assertThat(mapper.toDetail(lead).getLink().url()).isEqualTo(url);
        lead.setLinkExpiresAt(NOW_UTC);
        assertThat(mapper.toDetail(lead).getLink().state()).isEqualTo(ProjectLeadLinkState.EXPIRED);
        assertThat(mapper.toDetail(lead).getLink().url()).isEqualTo(url);
        lead.setLinkRevokedAt(NOW_UTC);
        assertThat(mapper.toDetail(lead).getLink().url()).isNull();
        assertThat(mapper.toDetail(LeadTestData.draft()).getLink().state()).isEqualTo(ProjectLeadLinkState.NONE);
        assertThat(mapper.toDetail(LeadTestData.draft()).getLink().url()).isNull();
    }

    @Test
    void detail_neverEmailed_doesNotQueryTheOutbox() {
        ProjectLeadDetail detail = mapper.toDetail(LeadTestData.draft());

        assertThat(detail.getLastEmailStatus()).isNull();
        assertThat(detail.getBudgetCurrency()).isEqualTo(BudgetCurrency.VND);
        assertThat(detail.getLinks()).isNotNull();
        verifyNoInteractions(outbox);
    }

    @Test
    void detail_emailedAndClaimed() {
        ProjectLead lead = LeadTestData.shared();
        lead.setEmailSendCount(1);
        lead.setStatus(ProjectLeadStatus.CLAIMED);
        lead.setProject(Project.builder().id(UUID.randomUUID()).code("P-1").build());
        lead.setClaimedBy(User.builder().fullName("Nam").email("nam@x.com").build());
        when(outbox.findLatestLeadEmailStatus(lead.getId())).thenReturn(Optional.of(EmailOutboxStatus.SENT));

        ProjectLeadDetail detail = mapper.toDetail(lead);

        assertThat(detail.getLastEmailStatus()).isEqualTo(EmailOutboxStatus.SENT);
        assertThat(detail.getProjectCode()).isEqualTo("P-1");
        assertThat(detail.getClaimedByName()).isEqualTo("Nam");
        assertThat(detail.getClaimedByEmail()).isEqualTo("nam@x.com");
    }

    @Test
    void summary_unnamedWebsiteLead() {
        ProjectLead lead = LeadTestData.draft();
        lead.setName(null);

        ProjectLeadSummary summary = mapper.toSummary(lead);

        assertThat(summary.name()).isNull();
        assertThat(summary.linkState()).isEqualTo(ProjectLeadLinkState.NONE);
        assertThat(summary.projectId()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void publicProject_hasExactlyTheAllowedKeys_andMasksContacts() {
        ProjectLead lead = LeadTestData.shared();
        lead.setInternalNotes("SECRET-NOTES");
        lead.setEntity(ProjectEntityInfo.builder().name("Orivo").taxId("SECRET-TAX").address("SECRET-ADDRESS")
                .email("SECRET@e.com").phone("SECRET-PHONE").build());
        ProjectLinks links = new ProjectLinks();
        links.setDesignLink("https://design");
        links.setDocumentsLink("https://docs");
        links.setRepoLink("https://SECRET-repo");
        links.setMeetingLink("https://SECRET-meet");
        links.setBoardLink("https://SECRET-board");
        lead.setLinks(links);

        String json = new ObjectMapper().writeValueAsString(mapper.toPublicProject(lead));
        Map<String, Object> keys = new ObjectMapper().readValue(json, Map.class);

        assertThat(keys.keySet()).containsExactlyInAnyOrder("name", "type", "description", "timeline", "budget",
                "budgetCurrency", "features", "featureSpecs", "nonFunctional", "currentWebsiteUrl",
                "styleDescription", "styleReferenceUrl", "expectedUsers", "contractType", "nda", "entityType",
                "entityName", "designLink", "documentsLink", "contactName", "contactEmailMasked",
                "contactPhoneMasked", "country");
        assertThat(keys).containsEntry("contactEmailMasked", "n***@example.com")
                .containsEntry("contactPhoneMasked", "***567");
        assertThat(json).doesNotContain("SECRET", "nam@example.com", "0901234567", lead.getId().toString());
    }

    @Test
    void everyLeadView_carriesTheCountry() {
        ProjectLead lead = LeadTestData.shared();
        lead.setCountry(CustomerCountry.GLOBAL);

        assertThat(mapper.toPublicProject(lead).getCountry()).isEqualTo(CustomerCountry.GLOBAL);
        assertThat(mapper.toSummary(lead).country()).isEqualTo(CustomerCountry.GLOBAL);
        assertThat(mapper.toDetail(lead).getCountry()).isEqualTo(CustomerCountry.GLOBAL);
    }
}
