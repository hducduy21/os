package com.fis.OS.repository;

import com.fis.OS.entity.EmailOutbox;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Repository of the email outbox (SD-epic-5 §5.3). The worker's claim query is added with the worker (US-51-BE-3).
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
}
