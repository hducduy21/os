package com.orivo.OS.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Short transactions of the email outbox worker (SD-epic-5 §4.2); every method runs in its own transaction so no
 * database lock is held while talking to SMTP.
 *
 * @author Claude Code
 */
public interface EmailOutboxTx {

    /**
     * Claims due rows ({@code FOR UPDATE SKIP LOCKED}): PENDING rows whose time has come and SENDING rows whose lease
     * expired. Each claimed row becomes SENDING with {@code attempts + 1} and {@code locked_until = now + lease}. An
     * expired SENDING row that already used every attempt becomes FAILED instead of being claimed.
     *
     * @param batchSize   maximum number of rows
     * @param lease       claim lease
     * @param maxAttempts attempts before a row is FAILED
     * @return the claimed rows
     */
    List<ClaimedEmail> claim(int batchSize, Duration lease, int maxAttempts);

    /**
     * Marks a claimed row SENT.
     *
     * @param email the claim
     * @return true when the claim was still current
     */
    boolean markSent(ClaimedEmail email);

    /**
     * Marks a claimed row CANCELLED (send-time guard failed).
     *
     * @param email  the claim
     * @param reason a short, log-safe reason
     * @return true when the claim was still current
     */
    boolean markCancelled(ClaimedEmail email, String reason);

    /**
     * Marks a claimed row FAILED (no attempt left).
     *
     * @param email the claim
     * @param error the safe error text
     * @return true when the claim was still current
     */
    boolean markFailed(ClaimedEmail email, String error);

    /**
     * Puts a claimed row back to PENDING for another attempt.
     *
     * @param email         the claim
     * @param nextAttemptAt when the next attempt may start (UTC wall time)
     * @param error         the safe error text
     * @return true when the claim was still current
     */
    boolean reschedule(ClaimedEmail email, LocalDateTime nextAttemptAt, String error);
}
