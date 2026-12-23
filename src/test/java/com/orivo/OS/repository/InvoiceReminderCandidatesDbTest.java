package com.orivo.OS.repository;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.service.AppTime;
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
 * same project rule as {@link ReminderStagePolicy#isRemindable} (US-124, SD-epic-13 §3.6).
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
        jdbc.update("INSERT INTO users (id, full_name, email, password, role, status, created_at, updated_at) "
                + "VALUES (?, 'Reminder', ?, 'x', 'CUSTOMER', 'ACTIVE', ?, ?)",
                customer, customer + "@example.com", now, now);
        List<UUID> all = new ArrayList<>();
        List<UUID> expected = new ArrayList<>();
        for (String status : new String[]{"ACTIVE", "PAUSED", "COMPLETED", "CANCELLED"}) {
            UUID project = UUID.randomUUID();
            jdbc.update("INSERT INTO projects (id, name, type, status, step, customer_id, created_at, updated_at) "
                    + "VALUES (?, 'P', 'WEBSITE', ?, 'BUILD', ?, ?, ?)", project, status, customer, now, now);
            UUID changeRequest = UUID.randomUUID();
            jdbc.update("INSERT INTO change_requests (id, project_id, seq, title, description, "
                    + "created_at, updated_at) VALUES (?, ?, 1, 't', 'd', ?, ?)",
                    changeRequest, project, now, now);
            UUID own = invoice(project, null, "DEPOSIT", "PENDING", now);
            UUID ofChangeRequest = invoice(project, changeRequest, "DEPOSIT", "PENDING", now);
            // a reported transfer is never reminded (US-134)
            all.add(invoice(project, null, "FINAL_BALANCE", "AWAITING_CONFIRMATION", now));
            all.add(invoice(project, changeRequest, "FINAL_BALANCE", "AWAITING_CONFIRMATION", now));
            all.add(own);
            all.add(ofChangeRequest);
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

    private UUID invoice(UUID project, UUID changeRequest, String kind, String status,
                         LocalDateTime now) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO invoices (id, project_id, change_request_id, kind, amount, status, due_at, "
                + "created_at) VALUES (?, ?, ?, ?, 100, ?, ?, ?)",
                id, project, changeRequest, kind, status, now.minusDays(1), now);
        return id;
    }
}
