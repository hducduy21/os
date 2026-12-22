package com.orivo.OS.service.impl;

import static org.mockito.Mockito.mock;
import com.orivo.OS.config.MailProperties;
import com.orivo.OS.service.ClaimedEmail;
import com.orivo.OS.service.EmailMessageSender;
import com.orivo.OS.service.EmailOutboxTx;
import com.orivo.OS.service.EmailSendGuard;
import com.orivo.OS.service.LeadInviteEmailFinalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link EmailOutboxWorker} with a mocked sender.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class EmailOutboxWorkerTest {

    private static final Instant NOW = Instant.parse("2026-12-16T03:00:00Z");
    private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
    private static final String ERROR = "MailSendException";

    @Mock
    private EmailOutboxTx outboxTx;
    @Mock
    private EmailSendGuard guard;
    @Mock
    private EmailMessageSender sender;

    private final MailProperties properties = new MailProperties();
    private EmailOutboxWorker worker;

    @BeforeEach
    void setUp() {
        worker = new EmailOutboxWorker(outboxTx, guard,
                // emails without a lead pass through unchanged
                new LeadInviteEmailFinalizer(null, null, null, null), sender, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void run_claimsConfiguredBatch_sendsAndMarksSent() {
        ClaimedEmail email = email(1);
        claim(email);
        when(outboxTx.markSent(email)).thenReturn(true);

        worker.run();

        verify(sender).send(email);
        verify(outboxTx).markSent(email);
    }

    @Test
    void run_nothingClaimed_doesNothing() {
        claim();

        worker.run();

        verifyNoInteractions(guard, sender);
    }

    @Test
    void run_claimFails_doesNotThrow() {
        when(outboxTx.claim(20, Duration.ofMinutes(15), 3)).thenThrow(new IllegalStateException("db down"));

        worker.run();

        verifyNoInteractions(guard, sender);
    }

    @Test
    void run_firstFailure_reschedulesAfterOneMinute() {
        ClaimedEmail email = email(1);
        claim(email);
        doThrow(new MailSendException("x")).when(sender).send(email);

        worker.run();

        verify(outboxTx).reschedule(email, NOW_UTC.plusMinutes(1), ERROR);
        verify(outboxTx, never()).markSent(any());
        verify(outboxTx, never()).markFailed(any(), any());
    }

    @Test
    void run_secondFailure_reschedulesAfterFiveMinutes() {
        ClaimedEmail email = email(2);
        claim(email);
        doThrow(new MailSendException("x")).when(sender).send(email);

        worker.run();

        verify(outboxTx).reschedule(email, NOW_UTC.plusMinutes(5), ERROR);
    }

    @Test
    void run_thirdFailure_marksFailedWithoutRetry() {
        ClaimedEmail email = email(3);
        claim(email);
        doThrow(new MailSendException("x")).when(sender).send(email);

        worker.run();

        verify(outboxTx).markFailed(email, ERROR);
        verify(outboxTx, never()).reschedule(any(), any(), any());
    }

    @Test
    void run_inactiveRecipient_cancelsWithoutSending() {
        ClaimedEmail email = email(1);
        claim(email);
        when(guard.cancelReason(email)).thenReturn(Optional.of(EmailSendGuard.RECIPIENT_NOT_ACTIVE));

        worker.run();

        verify(outboxTx).markCancelled(email, EmailSendGuard.RECIPIENT_NOT_ACTIVE);
        verifyNoInteractions(sender);
    }

    @Test
    void run_oneRowFailingUnexpectedly_doesNotStopTheOthers() {
        ClaimedEmail broken = email(1);
        ClaimedEmail failing = email(1);
        ClaimedEmail good = email(1);
        claim(broken, failing, good);
        when(guard.cancelReason(broken)).thenThrow(new IllegalStateException("boom"));
        when(guard.cancelReason(failing)).thenReturn(Optional.empty());
        when(guard.cancelReason(good)).thenReturn(Optional.empty());
        doThrow(new MailSendException("x")).when(sender).send(failing);

        worker.run();

        verify(sender).send(good);
        verify(outboxTx).markSent(good);
        verify(sender, never()).send(broken);
    }

    @Test
    void processSafely_sentButClaimLost_stillCountsAsSent() {
        ClaimedEmail email = email(1);
        when(outboxTx.markSent(email)).thenReturn(false);

        assertThat(worker.processSafely(email)).isTrue();
    }

    @Test
    void backoff_lastValueRepeats_emptyFallsBackToFiveMinutes() {
        assertThat(worker.backoff(0)).isEqualTo(Duration.ofMinutes(1));
        assertThat(worker.backoff(7)).isEqualTo(Duration.ofMinutes(5));
        properties.setBackoff(List.of());
        assertThat(worker.backoff(1)).isEqualTo(Duration.ofMinutes(5));
    }

    private void claim(ClaimedEmail... emails) {
        when(outboxTx.claim(20, Duration.ofMinutes(15), 3)).thenReturn(List.of(emails));
    }

    private static ClaimedEmail email(int attempts) {
        return new ClaimedEmail(UUID.randomUUID(), UUID.randomUUID(), "PAYMENT_RECEIVED", null, null,
                "c@example.com", "s", "t", "h", attempts);
    }

    @Test
    void run_leadEmailWithDeadLink_cancelsWithoutSending() {
        ClaimedEmail email = new ClaimedEmail(UUID.randomUUID(), null, "PROJECT_LEAD_INVITE", null, null, "a@b.com",
                "s", "t", "h", 1, null, null, UUID.randomUUID());
        LeadInviteEmailFinalizer finalizer = mock(LeadInviteEmailFinalizer.class);
        when(finalizer.finalizeForSend(email)).thenReturn(Optional.empty());
        claim(email);

        new EmailOutboxWorker(outboxTx, guard, finalizer, sender, properties, Clock.fixed(NOW, ZoneOffset.UTC))
                .run();

        verify(outboxTx).markCancelled(email, EmailSendGuard.LEAD_LINK_NOT_ACTIVE);
        verifyNoInteractions(sender);
    }
}
