package com.orivo.OS.entity.enums;

/**
 * Delivery state of an {@link com.orivo.OS.entity.EmailOutbox} row (SD-epic-5 §4.2, §5.3).
 *
 * @author Claude Code
 */
public enum EmailOutboxStatus {
    /** Waiting to be sent at or after {@code next_attempt_at}. */
    PENDING,
    /** Claimed by a worker until {@code locked_until}; reclaimable when the lease has expired. */
    SENDING,
    /** Accepted by the SMTP server. */
    SENT,
    /** Gave up after {@code app.mail.max-attempts} attempts. */
    FAILED,
    /** Not sent on purpose: the send-time guard failed (e.g. recipient no longer ACTIVE). */
    CANCELLED
}
