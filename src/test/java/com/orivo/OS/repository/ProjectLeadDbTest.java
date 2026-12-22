package com.orivo.OS.repository;

import com.orivo.OS.dto.response.ProjectInviteClaimResponse;
import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.LeadLinkTokens;
import com.orivo.OS.service.ProjectLeadClaimService;
import com.orivo.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Database tests (throwaway test DB, profile {@code test}) of project leads: list filters and LIKE escaping,
 * constraints of migrations 067/068 and parallel claims (US-101, US-104, US-105).
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
class ProjectLeadDbTest {

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Autowired
    private ProjectLeadRepository leads;
    @Autowired
    private EmailOutboxRepository outbox;
    @Autowired
    private ProjectLeadClaimService claimService;
    @Autowired
    private LeadLinkTokens tokens;
    @Autowired
    private JdbcTemplate jdbc;

    /** Unique per test, so filters only see the rows of this test. */
    private final String marker = "m" + UUID.randomUUID().toString().substring(0, 8);
    private final List<UUID> leadIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    @BeforeEach
    void guard() {
        TestDatabaseGuard.check(datasourceUrl);
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : leadIds) {
            jdbc.update("DELETE FROM email_outbox WHERE project_lead_id = ?", id);
            List<UUID> projects = jdbc.queryForList(
                    "SELECT project_id FROM project_leads WHERE id = ? AND project_id IS NOT NULL", UUID.class, id);
            jdbc.update("DELETE FROM project_leads WHERE id = ?", id);
            for (UUID project : projects) {
                jdbc.update("DELETE FROM notifications WHERE project_id = ?", project);
                jdbc.update("DELETE FROM project_activities WHERE project_id = ?", project);
                jdbc.update("DELETE FROM chat_channel_members WHERE channel_id IN "
                        + "(SELECT id FROM chat_channels WHERE project_id = ?)", project);
                jdbc.update("DELETE FROM chat_channels WHERE project_id = ?", project);
                jdbc.update("DELETE FROM projects WHERE id = ?", project);
            }
        }
        for (UUID user : userIds) {
            jdbc.update("DELETE FROM notifications WHERE user_id = ?", user);
            jdbc.update("DELETE FROM chat_channel_members WHERE user_id = ?", user);
            jdbc.update("DELETE FROM users WHERE id = ?", user);
        }
    }

    @Test
    void search_matchesFourFieldsCaseInsensitive_andWildcardsAreLiteral() {
        ProjectLead byName = save(lead().name(marker + " 50% off"));
        ProjectLead byContact = save(lead().contactName(marker.toUpperCase() + " a_b"));
        ProjectLead byEmail = save(lead().contactEmail(marker + "@example.com"));
        ProjectLead other = save(lead().name(marker + " 500 axb").status(ProjectLeadStatus.NEW)
                .source(ProjectLeadSource.WEBSITE));

        assertThat(search(null, null, marker)).containsExactlyInAnyOrder(byName.getId(), byContact.getId(),
                byEmail.getId(), other.getId());
        assertThat(search(null, null, marker + " 50%")).containsExactly(byName.getId());
        assertThat(search(null, null, marker + " a_b")).containsExactly(byContact.getId());
        assertThat(search(ProjectLeadStatus.NEW, ProjectLeadSource.WEBSITE, marker)).containsExactly(other.getId());
        assertThat(search(ProjectLeadStatus.NEW, ProjectLeadSource.ADMIN, marker)).isEmpty();
    }

    @Test
    void claimedStatusWithoutProject_violatesTheCheck() {
        assertThatThrownBy(() -> save(lead().status(ProjectLeadStatus.CLAIMED)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void outbox_dedupIsPerLead_andARowNeedsARecipientOrALead() {
        ProjectLead first = save(lead());
        ProjectLead second = save(lead());
        outbox.saveAndFlush(row(first.getId()));
        outbox.saveAndFlush(row(second.getId()));

        assertThatThrownBy(() -> outbox.saveAndFlush(row(first.getId())))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> outbox.saveAndFlush(row(null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void parallelClaims_createExactlyOneProject() throws Exception {
        List<UUID> customers = List.of(customer(), customer());
        ProjectLead lead = save(lead().name(marker).description("d").status(ProjectLeadStatus.SHARED)
                .linkId(UUID.randomUUID()).linkExpiresAt(AppTime.nowUtc().plusDays(1)));
        String token = tokens.issue(lead.getLinkId());
        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<ProjectInviteClaimResponse>> calls = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            UUID customer = customers.get(i % 2);
            calls.add(CompletableFuture.supplyAsync(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                return claimService.claim(token, customer);
            }, pool));
        }
        start.countDown();

        List<ProjectInviteClaimResponse> succeeded = new ArrayList<>();
        for (CompletableFuture<ProjectInviteClaimResponse> call : calls) {
            try {
                succeeded.add(call.get(30, TimeUnit.SECONDS));
            } catch (java.util.concurrent.ExecutionException e) {
                assertThat(e.getCause()).hasMessageContaining("already been activated");
            }
        }
        pool.shutdown();

        assertThat(succeeded).hasSize(3);
        assertThat(succeeded).extracting(ProjectInviteClaimResponse::projectId).containsOnly(
                succeeded.get(0).projectId());
        assertThat(succeeded).filteredOn(ProjectInviteClaimResponse::created).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM projects WHERE name = ?", Integer.class, marker))
                .isEqualTo(1);
    }

    private List<UUID> search(ProjectLeadStatus status, ProjectLeadSource source, String q) {
        return leads.findAll(ProjectLeadSpecifications.matching(status, source, q), PageRequest.of(0, 50))
                .map(ProjectLead::getId).getContent();
    }

    private static ProjectLead.ProjectLeadBuilder lead() {
        return ProjectLead.builder().source(ProjectLeadSource.ADMIN).status(ProjectLeadStatus.DRAFT)
                .type(ProjectType.WEBSITE);
    }

    private ProjectLead save(ProjectLead.ProjectLeadBuilder builder) {
        ProjectLead saved = leads.saveAndFlush(builder.build());
        leadIds.add(saved.getId());
        return saved;
    }

    private UUID customer() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, email, password, role, status, privacy_policy_accepted, created_at) "
                + "VALUES (?, ?, 'x', 'CUSTOMER', 'ACTIVE', true, now())", id, "lead-" + id + "@example.com");
        userIds.add(id);
        return id;
    }

    private static EmailOutbox row(UUID leadId) {
        return EmailOutbox.builder().projectLeadId(leadId).toEmail("a@b.com").language("vi")
                .notificationType("PROJECT_LEAD_INVITE").dedupKey("LEAD_INVITE:1").subject("s").bodyText("t")
                .bodyHtml("h").build();
    }
}
