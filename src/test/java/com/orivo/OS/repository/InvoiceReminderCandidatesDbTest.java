package com.orivo.OS.repository;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.PeriodInvoiceTotals;
import com.orivo.OS.service.ReminderCandidate;
import com.orivo.OS.service.ReminderStagePolicy;
import com.orivo.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Database test (throwaway test DB, profile {@code test}; rolled back) that the reminder candidate query keeps the
 * same project rule as {@link ReminderStagePolicy#isRemindable} (US-124, SD-epic-13 §3.6; US-141), and of the
 * grouped period invoice totals (US-141).
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class InvoiceReminderCandidatesDbTest {

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private InvoiceRepository invoiceRepository;

    private final UUID customer = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        TestDatabaseGuard.check(datasourceUrl);
    }

    @Test
    void candidates_matchTheReminderRuleForEveryStatusAndInvoiceOrigin() {
        LocalDateTime now = AppTime.nowUtc();
        user(now);
        List<UUID> all = new ArrayList<>();
        List<UUID> expected = new ArrayList<>();
        for (String status : new String[]{"ACTIVE", "PAUSED", "COMPLETED", "CANCELLED"}) {
            UUID project = project(status, now);
            UUID changeRequest = UUID.randomUUID();
            jdbc.update("INSERT INTO change_requests (id, project_id, seq, title, description, "
                    + "created_at, updated_at) VALUES (?, ?, 1, 't', 'd', ?, ?)",
                    changeRequest, project, now, now);
            UUID own = invoice(project, null, "DEPOSIT", "PENDING", now);
            UUID ofChangeRequest = invoice(project, changeRequest, "DEPOSIT", "PENDING", now);
            // a reported transfer is never reminded (US-134)
            all.add(invoice(project, null, "FINAL_BALANCE", "AWAITING_CONFIRMATION", now));
            all.add(invoice(project, changeRequest, "FINAL_BALANCE", "AWAITING_CONFIRMATION", now));
            UUID period = invoice(project, null, "PERIOD", "PENDING", now);
            all.add(invoice(project, null, "PERIOD", "AWAITING_CONFIRMATION", now));
            all.add(own);
            all.add(ofChangeRequest);
            all.add(period);
            if (status.equals("ACTIVE") || status.equals("CANCELLED")) {
                expected.add(period);
            }
            if (status.equals("ACTIVE")) {
                expected.add(own);
            }
            if (status.equals("ACTIVE") || status.equals("COMPLETED")) {
                expected.add(ofChangeRequest);
            }
        }

        List<UUID> found = invoiceRepository.findReminderCandidates(InvoiceStatus.PENDING, now.plusDays(1)).stream()
                .map(ReminderCandidate::invoiceId).filter(all::contains).toList();
        List<UUID> remindable = invoiceRepository.findAllById(all).stream()
                .filter(ReminderStagePolicy::isRemindable).map(Invoice::getId).toList();

        assertThat(found).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(remindable).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void periodTotals_oneRowPerProjectWithoutCancelledAndOtherKinds() {
        LocalDateTime now = AppTime.nowUtc();
        user(now);
        UUID first = project("ACTIVE", now);
        UUID second = project("CANCELLED", now);
        UUID onlyVoided = project("ACTIVE", now);
        UUID notAsked = project("ACTIVE", now);
        period(first, "PAID", 3, now);
        period(first, "PENDING", 5, now);
        period(first, "CANCELLED", 50, now);
        invoice(first, null, "DEPOSIT", "PAID", now);
        period(second, "AWAITING_CONFIRMATION", 2, now);
        period(onlyVoided, "CANCELLED", 1, now);
        period(notAsked, "PENDING", 1, now);

        List<PeriodInvoiceTotals> rows =
                invoiceRepository.sumPeriodInvoicesByProject(List.of(first, second, onlyVoided));

        assertThat(rows).extracting(PeriodInvoiceTotals::projectId).containsExactlyInAnyOrder(first, second);
        assertThat(rows).filteredOn(row -> row.projectId().equals(first)).singleElement().satisfies(row -> {
            assertThat(row.invoiceCount()).isEqualTo(2);
            assertThat(row.storyPoints()).isEqualTo(8);
            assertThat(row.billed()).isEqualByComparingTo("200");
            assertThat(row.paid()).isEqualByComparingTo("100");
        });
        assertThat(rows).filteredOn(row -> row.projectId().equals(second)).singleElement()
                .satisfies(row -> assertThat(row.paid()).isEqualByComparingTo("0"));
    }

    private void user(LocalDateTime now) {
        jdbc.update("INSERT INTO users (id, full_name, email, password, role, status, created_at, updated_at) "
                + "VALUES (?, 'Reminder', ?, 'x', 'CUSTOMER', 'ACTIVE', ?, ?)",
                customer, customer + "@example.com", now, now);
    }

    private UUID project(String status, LocalDateTime now) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO projects (id, name, type, status, step, customer_id, created_at, updated_at) "
                + "VALUES (?, 'P', 'WEBSITE', ?, 'BUILD', ?, ?, ?)", id, status, customer, now, now);
        return id;
    }

    private void period(UUID project, String status, int points, LocalDateTime now) {
        UUID id = invoice(project, null, "PERIOD", status, now);
        jdbc.update("UPDATE invoices SET story_points = ? WHERE id = ?", points, id);
    }

    private UUID invoice(UUID project, UUID changeRequest, String kind, String status,
                         LocalDateTime now) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO invoices (id, project_id, change_request_id, kind, amount, status, due_at, "
                + "created_at) VALUES (?, ?, ?, ?, 100, ?, ?, ?)",
                id, project, changeRequest, kind, status, now.minusDays(1), now);
        return id;
    }
}
