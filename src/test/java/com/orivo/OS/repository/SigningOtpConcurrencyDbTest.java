package com.orivo.OS.repository;

import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Parallel signing against the database (US-119, US-120): the row lock of the open code lets only one of two
 * transactions use it. Commits, and removes its rows afterwards.
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
class SigningOtpConcurrencyDbTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 23, 10, 0);

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Autowired
    private SigningOtpRepository codes;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final UUID userId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        TestDatabaseGuard.check(datasourceUrl);
        jdbc.update("INSERT INTO users (id, email, password, full_name, role, status, created_at, updated_at) "
                + "VALUES (?, ?, 'x', 'Signing', 'CUSTOMER', 'ACTIVE', now(), now())", userId, userId + "@example.com");
        jdbc.update("INSERT INTO projects (id, code, name, type, customer_id, status, step, created_at, updated_at) "
                        + "VALUES (?, ?, 'Signing', 'WEBSITE', ?, 'ACTIVE', 'CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN', "
                        + "now(), now())", projectId, "P-" + projectId.toString().substring(0, 8), userId);
        codes.saveAndFlush(SigningOtp.builder().id(UUID.randomUUID()).userId(userId).projectId(projectId)
                .documentRevision(1).sourceSha256("a".repeat(64)).codeHash("b".repeat(64)).createdAt(T0)
                .expiresAt(T0.plusMinutes(10)).build());
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM signing_otps WHERE project_id = ?", projectId);
        jdbc.update("DELETE FROM projects WHERE id = ?", projectId);
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void secondTransaction_waitsForTheFirstAndThenFindsNoOpenCode() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        CompletableFuture<Void> first = CompletableFuture.runAsync(() -> tx.executeWithoutResult(status -> {
            SigningOtp otp = codes.findOpenForUpdate(projectId, userId).orElseThrow();
            locked.countDown();
            await(finish);
            otp.setConsumedAt(T0.plusMinutes(1));
        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(
                () -> tx.execute(status -> codes.findOpenForUpdate(projectId, userId).isPresent()));
        // blocked on the row lock while the first transaction is open
        assertThatThrownBy(() -> second.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        finish.countDown();

        first.get(10, TimeUnit.SECONDS);
        assertThat(second.get(10, TimeUnit.SECONDS)).isFalse();
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timed out");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
