package com.orivo.OS.repository;

import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.EmailOutboxStatus;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ClaimedEmail;
import com.orivo.OS.service.EmailOutboxTx;
import com.orivo.OS.service.impl.EmailOutboxWorker;
import com.orivo.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Database tests (throwaway test DB, profile {@code test}, mail disabled) of the email outbox: unique recipient +
 * dedup key, {@code FOR UPDATE SKIP LOCKED} claims, leases and claim-guarded updates.
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
class EmailOutboxRepositoryDbTest {

    private static final Duration LEASE = Duration.ofMinutes(15);

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Autowired
    private EmailOutboxRepository repository;
    @Autowired
    private EmailOutboxTx outboxTx;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ApplicationContext context;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        TestDatabaseGuard.check(datasourceUrl);
        jdbc.update("INSERT INTO users (id, email, password, role, status, privacy_policy_accepted, created_at) "
                        + "VALUES (?, ?, 'x', ?, 'ACTIVE', true, now())",
                userId, "outbox-" + userId + "@example.com", "CUSTOMER");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM email_outbox WHERE recipient_user_id = ?", userId);
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void mailDisabled_noSenderAndNoWorker() {
        assertThat(context.getBeanNamesForType(JavaMailSender.class)).isEmpty();
        assertThat(context.getBeanNamesForType(EmailOutboxWorker.class)).isEmpty();
    }

    @Test
    void uniqueRecipientAndDedupKey_rejectsSecondRow() {
        repository.saveAndFlush(row("K", past()));

        assertThat(repository.existsByRecipientUserIdAndDedupKey(userId, "K")).isTrue();
        assertThatThrownBy(() -> repository.saveAndFlush(row("K", past())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void claim_takesOnlyDueRows_andDoesNotReclaimAHeldLease() {
        UUID due = repository.saveAndFlush(row("due", past())).getId();
        repository.saveAndFlush(row("later", AppTime.nowUtc().plusHours(1)));

        assertThat(outboxTx.claim(20, LEASE, 3)).extracting(ClaimedEmail::id).containsExactly(due);
        assertThat(outboxTx.claim(20, LEASE, 3)).isEmpty();
    }

    @Test
    void claim_expiredLease_isReclaimedAndStaleWorkerCannotOverwrite() {
        UUID id = repository.saveAndFlush(row("lease", past())).getId();
        ClaimedEmail first = outboxTx.claim(20, LEASE, 3).get(0);
        jdbc.update("UPDATE email_outbox SET locked_until = ? WHERE id = ?", past(), id);

        ClaimedEmail second = outboxTx.claim(20, LEASE, 3).get(0);

        assertThat(second.id()).isEqualTo(id);
        assertThat(second.attempts()).isEqualTo(2);
        assertThat(outboxTx.markSent(first)).isFalse();
        assertThat(outboxTx.markSent(second)).isTrue();
        EmailOutbox stored = repository.findById(id).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(EmailOutboxStatus.SENT);
        assertThat(stored.getSentAt()).isNotNull();
        assertThat(stored.getLockedUntil()).isNull();
    }

    @Test
    void reschedule_putsRowBackToPendingUntilDue() {
        UUID id = repository.saveAndFlush(row("retry", past())).getId();
        ClaimedEmail claimed = outboxTx.claim(20, LEASE, 3).get(0);

        assertThat(outboxTx.reschedule(claimed, AppTime.nowUtc().plusMinutes(1), "MailSendException")).isTrue();

        EmailOutbox stored = repository.findById(id).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(EmailOutboxStatus.PENDING);
        assertThat(stored.getLastError()).isEqualTo("MailSendException");
        assertThat(outboxTx.claim(20, LEASE, 3)).isEmpty();
    }

    @Test
    void lockDueForClaim_concurrentTransactions_getDisjointRows() {
        for (int i = 0; i < 4; i++) {
            repository.saveAndFlush(row("c" + i, past()));
        }
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        tx.executeWithoutResult(status -> {
            List<UUID> mine = repository.lockDueForClaim(AppTime.nowUtc(), 2).stream().map(EmailOutbox::getId)
                    .toList();
            // another worker while these rows are still locked: skips them without waiting
            List<UUID> theirs = CompletableFuture
                    .supplyAsync(() -> outboxTx.claim(20, LEASE, 3).stream().map(ClaimedEmail::id).toList())
                    .orTimeout(20, TimeUnit.SECONDS).join();

            assertThat(mine).hasSize(2);
            assertThat(theirs).hasSize(2).doesNotContainAnyElementsOf(mine);
            status.setRollbackOnly();
        });
    }

    private static LocalDateTime past() {
        return AppTime.nowUtc().minusMinutes(1);
    }

    private EmailOutbox row(String dedupKey, LocalDateTime nextAttemptAt) {
        return EmailOutbox.builder().recipientUserId(userId).toEmail("c@example.com").language("vi")
                .notificationType("PAYMENT_RECEIVED").dedupKey(dedupKey).subject("s").bodyText("t").bodyHtml("<p>h</p>")
                .nextAttemptAt(nextAttemptAt).build();
    }
}
