package com.orivo.OS.service.impl;

import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.EmailOutboxStatus;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ClaimedEmail;
import com.orivo.OS.service.EmailOutboxTx;
import com.orivo.OS.service.NotificationFormat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Default {@link EmailOutboxTx}: each method is one {@code REQUIRES_NEW} transaction. Status updates after the claim
 * apply only while the row is still the same claim (SENDING with the claim's attempt counter).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailOutboxTxImpl implements EmailOutboxTx {

    /** {@code last_error} of a row whose lease expired after its last attempt. */
    static final String LEASE_EXPIRED = "LeaseExpired";

    private final EmailOutboxRepository repository;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<ClaimedEmail> claim(int batchSize, Duration lease, int maxAttempts) {
        log.debug("claim - start: batch={}", batchSize);
        LocalDateTime now = AppTime.nowUtc(clock);
        List<EmailOutbox> rows = repository.lockDueForClaim(now, batchSize);
        List<ClaimedEmail> claimed = new ArrayList<>(rows.size());
        for (EmailOutbox row : rows) {
            if (row.getStatus() == EmailOutboxStatus.SENDING && row.getAttempts() >= maxAttempts) {
                row.setStatus(EmailOutboxStatus.FAILED);
                row.setLockedUntil(null);
                row.setLastError(LEASE_EXPIRED);
                log.warn("claim - failed after expired lease: outbox={} type={} user={}", row.getId(),
                        row.getNotificationType(), row.getRecipientUserId());
                continue;
            }
            row.setStatus(EmailOutboxStatus.SENDING);
            row.setAttempts(row.getAttempts() + 1);
            row.setLockedUntil(now.plus(lease));
            claimed.add(new ClaimedEmail(row.getId(), row.getRecipientUserId(), row.getNotificationType(),
                    row.getInvoiceId(), row.getProjectId(), row.getToEmail(), row.getSubject(), row.getBodyText(),
                    row.getBodyHtml(), row.getAttempts(), row.getChatChannelId(), row.getCreatedAt(),
                    row.getProjectLeadId()));
        }
        log.debug("claim - end: locked={} claimed={}", rows.size(), claimed.size());
        return claimed;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markSent(ClaimedEmail email) {
        LocalDateTime now = AppTime.nowUtc(clock);
        return repository.finishClaim(email.id(), email.attempts(), EmailOutboxStatus.SENT, now, null, now) == 1;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markCancelled(ClaimedEmail email, String reason) {
        return repository.finishClaim(email.id(), email.attempts(), EmailOutboxStatus.CANCELLED, null,
                safe(reason), AppTime.nowUtc(clock)) == 1;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markFailed(ClaimedEmail email, String error) {
        return repository.finishClaim(email.id(), email.attempts(), EmailOutboxStatus.FAILED, null, safe(error),
                AppTime.nowUtc(clock)) == 1;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean reschedule(ClaimedEmail email, LocalDateTime nextAttemptAt, String error) {
        return repository.rescheduleClaim(email.id(), email.attempts(), nextAttemptAt, safe(error),
                AppTime.nowUtc(clock)) == 1;
    }

    private static String safe(String error) {
        return NotificationFormat.truncate(error, EmailOutbox.LAST_ERROR_MAX);
    }
}
