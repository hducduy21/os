package com.orivo.OS.service.impl;

import com.orivo.OS.config.MailEnabledCondition;
import com.orivo.OS.config.MailProperties;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ClaimedEmail;
import com.orivo.OS.service.EmailMessageSender;
import com.orivo.OS.service.EmailOutboxTx;
import com.orivo.OS.service.EmailSendGuard;
import com.orivo.OS.service.LeadInviteEmailFinalizer;
import com.orivo.OS.service.MailErrors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Conditional;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Email outbox worker (US-51-BE-3, SD-epic-5 §4.2). Exists only when mail is enabled and a host is set. Every
 * {@code app.mail.worker-delay} it claims up to {@code app.mail.batch-size} due rows ({@code FOR UPDATE SKIP LOCKED}
 * + lease, own short transaction) and handles each claimed row on its own: send-time guard (recipient ACTIVE, else
 * CANCELLED) -> SMTP send -> SENT; on failure PENDING again after the backoff (1 min, 5 min), or FAILED with a safe
 * {@code last_error} and a WARN log once {@code app.mail.max-attempts} is reached. One failing row never stops the
 * others; a crash leaves SENDING rows that are claimed again after the lease (at-least-once). Logs ids/types only.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@Conditional(MailEnabledCondition.class)
@RequiredArgsConstructor
public class EmailOutboxWorker {

    private final EmailOutboxTx outboxTx;
    private final EmailSendGuard guard;
    private final LeadInviteEmailFinalizer leadInviteFinalizer;
    private final EmailMessageSender sender;
    private final MailProperties properties;
    private final Clock clock;

    /**
     * One worker run; never throws.
     *
     * @author Claude Code
     */
    @Scheduled(fixedDelayString = "${app.mail.worker-delay:PT15S}", initialDelayString = "${app.mail.worker-delay:PT15S}")
    public void run() {
        List<ClaimedEmail> claimed;
        try {
            claimed = outboxTx.claim(properties.getBatchSize(), properties.getLease(), maxAttempts());
        } catch (RuntimeException e) {
            log.error("run - claim failed", e);
            return;
        }
        if (claimed.isEmpty()) {
            return;
        }
        log.info("run - start: claimed={}", claimed.size());
        int sent = 0;
        for (ClaimedEmail email : claimed) {
            if (processSafely(email)) {
                sent++;
            }
        }
        log.info("run - end: claimed={} sent={}", claimed.size(), sent);
    }

    /**
     * Handles one claimed row; any unexpected failure is logged and the row is left to its lease.
     *
     * @param email the claimed row
     * @return true when the email was sent
     */
    boolean processSafely(ClaimedEmail email) {
        try {
            return process(email);
        } catch (RuntimeException e) {
            log.error("processSafely - failed: outbox={} type={} user={}", email.id(), email.notificationType(),
                    email.recipientUserId(), e);
            return false;
        }
    }

    private boolean process(ClaimedEmail email) {
        Optional<String> cancelReason = guard.cancelReason(email);
        if (cancelReason.isPresent()) {
            outboxTx.markCancelled(email, cancelReason.get());
            log.info("process - cancelled: outbox={} type={} user={} reason={}", email.id(),
                    email.notificationType(), email.recipientUserId(), cancelReason.get());
            return false;
        }
        // invite emails of project leads get their link here; it is never stored (SD-epic-10 §4.4)
        Optional<ClaimedEmail> ready = leadInviteFinalizer.finalizeForSend(email);
        if (ready.isEmpty()) {
            outboxTx.markCancelled(email, EmailSendGuard.LEAD_LINK_NOT_ACTIVE);
            log.info("process - cancelled: outbox={} type={} reason={}", email.id(), email.notificationType(),
                    EmailSendGuard.LEAD_LINK_NOT_ACTIVE);
            return false;
        }
        try {
            sender.send(ready.get());
        } catch (RuntimeException e) {
            handleSendFailure(email, MailErrors.describe(e));
            return false;
        }
        if (!outboxTx.markSent(email)) {
            log.warn("process - sent but claim no longer current: outbox={}", email.id());
        }
        log.info("process - sent: outbox={} type={} user={} attempt={}", email.id(), email.notificationType(),
                email.recipientUserId(), email.attempts());
        return true;
    }

    private void handleSendFailure(ClaimedEmail email, String error) {
        if (email.attempts() >= maxAttempts()) {
            outboxTx.markFailed(email, error);
            log.warn("handleSendFailure - failed: outbox={} type={} user={} attempts={} error={}", email.id(),
                    email.notificationType(), email.recipientUserId(), email.attempts(), error);
            return;
        }
        LocalDateTime next = AppTime.nowUtc(clock).plus(backoff(email.attempts()));
        outboxTx.reschedule(email, next, error);
        log.info("handleSendFailure - retry: outbox={} type={} user={} attempt={} error={}", email.id(),
                email.notificationType(), email.recipientUserId(), email.attempts(), error);
    }

    /**
     * Delay before the next attempt after {@code attempts} failed attempts: {@code backoff[attempts - 1]}, the last
     * configured value repeating (default 1 min, 5 min).
     *
     * @param attempts attempts made so far (>= 1)
     * @return the delay
     */
    Duration backoff(int attempts) {
        List<Duration> steps = properties.getBackoff();
        if (steps == null || steps.isEmpty()) {
            return Duration.ofMinutes(5);
        }
        int index = Math.min(Math.max(attempts, 1), steps.size()) - 1;
        return steps.get(index);
    }

    private int maxAttempts() {
        return Math.max(1, properties.getMaxAttempts());
    }
}
