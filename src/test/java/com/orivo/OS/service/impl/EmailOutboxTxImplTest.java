package com.orivo.OS.service.impl;

import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.EmailOutboxStatus;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.service.ClaimedEmail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link EmailOutboxTxImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class EmailOutboxTxImplTest {

    private static final Instant NOW = Instant.parse("2026-12-16T03:00:00Z");
    private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
    private static final Duration LEASE = Duration.ofMinutes(15);

    @Mock
    private EmailOutboxRepository repository;

    private EmailOutboxTxImpl tx;

    @BeforeEach
    void setUp() {
        tx = new EmailOutboxTxImpl(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void claim_marksSendingCountsAttemptAndSetsLease() {
        EmailOutbox row = row(EmailOutboxStatus.PENDING, 0);
        when(repository.lockDueForClaim(NOW_UTC, 20)).thenReturn(List.of(row));

        List<ClaimedEmail> claimed = tx.claim(20, LEASE, 3);

        assertThat(claimed).singleElement().satisfies(c -> {
            assertThat(c.id()).isEqualTo(row.getId());
            assertThat(c.attempts()).isEqualTo(1);
            assertThat(c.toEmail()).isEqualTo("c@example.com");
        });
        assertThat(row.getStatus()).isEqualTo(EmailOutboxStatus.SENDING);
        assertThat(row.getLockedUntil()).isEqualTo(NOW_UTC.plus(LEASE));
    }

    @Test
    void claim_expiredLeaseOnLastAttempt_failsInsteadOfClaiming() {
        EmailOutbox exhausted = row(EmailOutboxStatus.SENDING, 3);
        EmailOutbox retryable = row(EmailOutboxStatus.SENDING, 2);
        when(repository.lockDueForClaim(NOW_UTC, 20)).thenReturn(List.of(exhausted, retryable));

        List<ClaimedEmail> claimed = tx.claim(20, LEASE, 3);

        assertThat(claimed).singleElement().satisfies(c -> assertThat(c.attempts()).isEqualTo(3));
        assertThat(exhausted.getStatus()).isEqualTo(EmailOutboxStatus.FAILED);
        assertThat(exhausted.getLockedUntil()).isNull();
        assertThat(exhausted.getLastError()).isEqualTo(EmailOutboxTxImpl.LEASE_EXPIRED);
    }

    @Test
    void finishingMethods_passClaimGuardAndReturnWhetherStillCurrent() {
        UUID id = UUID.randomUUID();
        ClaimedEmail email = new ClaimedEmail(id, UUID.randomUUID(), "PAYMENT_RECEIVED", null, null, "c@example.com",
                "s", "t", "h", 2);
        String longError = "e".repeat(600);
        String cut = "e".repeat(499) + "\u2026";
        when(repository.finishClaim(id, 2, EmailOutboxStatus.SENT, NOW_UTC, null, NOW_UTC)).thenReturn(1);
        when(repository.finishClaim(id, 2, EmailOutboxStatus.CANCELLED, null, "why", NOW_UTC)).thenReturn(1);
        when(repository.finishClaim(id, 2, EmailOutboxStatus.FAILED, null, cut, NOW_UTC)).thenReturn(0);
        when(repository.rescheduleClaim(id, 2, NOW_UTC.plusMinutes(5), cut, NOW_UTC)).thenReturn(1);

        assertThat(tx.markSent(email)).isTrue();
        assertThat(tx.markCancelled(email, "why")).isTrue();
        assertThat(tx.markFailed(email, longError)).isFalse();
        assertThat(tx.reschedule(email, NOW_UTC.plusMinutes(5), longError)).isTrue();
        verify(repository).rescheduleClaim(id, 2, NOW_UTC.plusMinutes(5), cut, NOW_UTC);
    }

    private static EmailOutbox row(EmailOutboxStatus status, int attempts) {
        return EmailOutbox.builder().id(UUID.randomUUID()).recipientUserId(UUID.randomUUID())
                .toEmail("c@example.com").notificationType("PAYMENT_RECEIVED").subject("s").bodyText("t")
                .bodyHtml("h").status(status).attempts(attempts).build();
    }
}
