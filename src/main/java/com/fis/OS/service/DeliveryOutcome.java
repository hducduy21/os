package com.fis.OS.service;

/**
 * Result of one {@link RecipientDeliveryTx#deliver(NotificationDelivery)} call.
 *
 * @author Claude Code
 */
public enum DeliveryOutcome {
    /** The in-app notification was created. */
    CREATED,
    /** The recipient already has the notification of this event (same dedup key): nothing written. */
    DUPLICATE,
    /** The recipient's preferences switch the channel off: nothing written. */
    SKIPPED_BY_PREFERENCE
}
