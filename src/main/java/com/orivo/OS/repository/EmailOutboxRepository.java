package com.orivo.OS.repository;

import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.EmailOutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository of the email outbox (SD-epic-5 §4.2, §5.3).
 *
 * @author Claude Code
 */
public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, UUID> {

    /**
     * Whether an email of this business event was already queued for the recipient (any status).
     *
     * @param recipientUserId the recipient id
     * @param dedupKey        the dedup key ({@code TYPE:dedupScope})
     * @return true when a row exists
     */
    boolean existsByRecipientUserIdAndDedupKey(UUID recipientUserId, String dedupKey);

    /**
     * Status of the newest email queued for a project lead (US-104); reads no address or content.
     *
     * @param projectLeadId the lead id
     * @return the status, or empty when no email was ever queued
     */
    @Query("""
            SELECT e.status FROM EmailOutbox e
            WHERE e.projectLeadId = :projectLeadId
            ORDER BY e.createdAt DESC
            LIMIT 1
            """)
    Optional<EmailOutboxStatus> findLatestLeadEmailStatus(@Param("projectLeadId") UUID projectLeadId);

    /**
     * Locks the next due rows for this worker: PENDING rows whose {@code next_attempt_at} has come, and SENDING rows
     * whose lease has expired, oldest first. {@code FOR UPDATE SKIP LOCKED}: concurrent claims get disjoint rows.
     * Must run inside a transaction; the caller marks the rows SENDING in the same transaction.
     *
     * @param now   current UTC wall time
     * @param limit maximum number of rows
     * @return the locked rows
     */
    @Query(value = """
            SELECT * FROM email_outbox
            WHERE (status = 'PENDING' AND next_attempt_at <= :now)
               OR (status = 'SENDING' AND locked_until < :now)
            ORDER BY created_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<EmailOutbox> lockDueForClaim(@Param("now") LocalDateTime now, @Param("limit") int limit);

    /**
     * Finishes a claimed row (SENT, FAILED or CANCELLED) only if it is still the same claim (status SENDING and the
     * attempt counter of that claim), so a stale worker never overwrites a newer claim.
     *
     * @param id       the row id
     * @param attempts the attempt counter set by the claim
     * @param status   the final status
     * @param sentAt   the send time (SENT only), else null
     * @param error    the safe error text, or null
     * @param now      current UTC wall time
     * @return number of updated rows (0 or 1)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE EmailOutbox e
               SET e.status = :status, e.sentAt = :sentAt, e.lastError = :error, e.lockedUntil = null,
                   e.updatedAt = :now
             WHERE e.id = :id AND e.status = com.orivo.OS.entity.enums.EmailOutboxStatus.SENDING
               AND e.attempts = :attempts
            """)
    int finishClaim(@Param("id") UUID id, @Param("attempts") int attempts, @Param("status") EmailOutboxStatus status,
                    @Param("sentAt") LocalDateTime sentAt, @Param("error") String error,
                    @Param("now") LocalDateTime now);

    /**
     * Puts a claimed row back to PENDING for a later attempt, only if it is still the same claim.
     *
     * @param id            the row id
     * @param attempts      the attempt counter set by the claim
     * @param nextAttemptAt when the next attempt may start (UTC)
     * @param error         the safe error text
     * @param now           current UTC wall time
     * @return number of updated rows (0 or 1)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE EmailOutbox e
               SET e.status = com.orivo.OS.entity.enums.EmailOutboxStatus.PENDING, e.nextAttemptAt = :nextAttemptAt,
                   e.lastError = :error, e.lockedUntil = null, e.updatedAt = :now
             WHERE e.id = :id AND e.status = com.orivo.OS.entity.enums.EmailOutboxStatus.SENDING
               AND e.attempts = :attempts
            """)
    int rescheduleClaim(@Param("id") UUID id, @Param("attempts") int attempts,
                        @Param("nextAttemptAt") LocalDateTime nextAttemptAt, @Param("error") String error,
                        @Param("now") LocalDateTime now);
}
