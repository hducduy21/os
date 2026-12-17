package com.orivo.OS.service;

/**
 * Result of one {@link RecipientDeliveryTx#deliver(NotificationDelivery)} call.
 *
 * @author Claude Code
 */
public enum DeliveryOutcome {
    /** At least one channel wrote a row (in-app notification and/or queued email). */
    CREATED,
    /** Nothing written and at least one wanted channel already had this event (same dedup key). */
    DUPLICATE,
    /** Nothing written: channels off by preference, mail disabled or recipient not eligible for email. */
    SKIPPED_BY_PREFERENCE
}
