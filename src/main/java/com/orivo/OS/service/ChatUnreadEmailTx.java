package com.orivo.OS.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Processes one chat member for the unread chat email (US-58-BE-1, SD-epic-5 §14.3) in its own transaction.
 *
 * @author Claude Code
 */
public interface ChatUnreadEmailTx {

    /** What happened to one member. */
    enum Outcome {
        /** Row locked by another job instance, or gone. */
        SKIPPED_LOCKED,
        /** No pending message any more (read or already covered). */
        NOTHING_PENDING,
        /** The oldest pending message is not yet older than the delay. */
        WINDOW_OPEN,
        /** Not eligible (mail off, recipient not ACTIVE / no email, toggle off): watermark advanced, no email. */
        SKIPPED_NOT_ELIGIBLE,
        /** Email already queued for the same newest message: watermark advanced. */
        DUPLICATE,
        /** Email queued and watermark advanced. */
        QUEUED
    }

    /**
     * Locks the member row ({@code FOR UPDATE SKIP LOCKED}), reloads its pending messages and, when the window is
     * over, queues one email (if eligible) and advances {@code last_emailed_at} to the newest pending message.
     *
     * @param memberId the {@code chat_channel_members} id
     * @param now      current UTC wall time
     * @param delay    window length
     * @return the outcome
     */
    Outcome process(UUID memberId, LocalDateTime now, Duration delay);
}
